// Self-contained QR Code generator (ISO/IEC 18004, Byte mode, EC Level M, Versions 1..10).
// Renders crisp inline SVG with zero external network calls or dependencies.

const GF_EXP = new Uint8Array(512);
const GF_LOG = new Uint8Array(256);

(function initGaloisField() {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) {
    GF_EXP[i] = GF_EXP[i - 255];
  }
})();

function gfMul(a, b) {
  if (a === 0 || b === 0) return 0;
  return GF_EXP[GF_LOG[a] + GF_LOG[b]];
}

function rsGeneratorPoly(degree) {
  let poly = new Uint8Array([1]);
  for (let i = 0; i < degree; i++) {
    const next = new Uint8Array(poly.length + 1);
    const factor = GF_EXP[i];
    for (let j = 0; j < poly.length; j++) {
      next[j] ^= poly[j];
      next[j + 1] ^= gfMul(poly[j], factor);
    }
    poly = next;
  }
  return poly;
}

export function computeReedSolomonEcc(data, ecLen) {
  const gen = rsGeneratorPoly(ecLen);
  const res = new Uint8Array(ecLen);
  for (let i = 0; i < data.length; i++) {
    const factor = data[i] ^ res[0];
    res.copyWithin(0, 1);
    res[ecLen - 1] = 0;
    if (factor !== 0) {
      for (let j = 0; j < ecLen; j++) {
        res[j] ^= gfMul(gen[j + 1], factor);
      }
    }
  }
  return res;
}

// EC Level M specs for Versions 1..10:
// [version, dataCodewords, ecPerBlock, numBlocksGroup1, dataPerBlockG1, numBlocksGroup2, dataPerBlockG2, alignmentCenters]
const VERSION_SPECS_M = [
  null,
  { v: 1, dataBytes: 16, ecPerBlock: 10, g1: 1, d1: 16, g2: 0, d2: 0, align: [] },
  { v: 2, dataBytes: 28, ecPerBlock: 16, g1: 1, d1: 28, g2: 0, d2: 0, align: [6, 18] },
  { v: 3, dataBytes: 44, ecPerBlock: 26, g1: 1, d1: 44, g2: 0, d2: 0, align: [6, 22] },
  { v: 4, dataBytes: 64, ecPerBlock: 18, g1: 2, d1: 32, g2: 0, d2: 0, align: [6, 26] },
  { v: 5, dataBytes: 86, ecPerBlock: 24, g1: 2, d1: 43, g2: 0, d2: 0, align: [6, 30] },
  { v: 6, dataBytes: 108, ecPerBlock: 16, g1: 4, d1: 27, g2: 0, d2: 0, align: [6, 34] },
  { v: 7, dataBytes: 124, ecPerBlock: 18, g1: 4, d1: 31, g2: 0, d2: 0, align: [6, 22, 38] },
  { v: 8, dataBytes: 154, ecPerBlock: 22, g1: 2, d1: 38, g2: 2, d2: 39, align: [6, 24, 42] },
  { v: 9, dataBytes: 182, ecPerBlock: 22, g1: 3, d1: 36, g2: 2, d2: 37, align: [6, 26, 46] },
  { v: 10, dataBytes: 216, ecPerBlock: 26, g1: 4, d1: 43, g2: 1, d2: 44, align: [6, 28, 50] },
];

// BCH(18,6) version info bits for versions 7..10
const VERSION_INFO_BITS = {
  7: 0x07c94,
  8: 0x085bc,
  9: 0x09a99,
  10: 0x0a4d3,
};

function selectVersion(byteLen) {
  for (let v = 1; v < VERSION_SPECS_M.length; v++) {
    const spec = VERSION_SPECS_M[v];
    const countBits = v <= 9 ? 8 : 16;
    const totalBitsNeeded = 4 + countBits + byteLen * 8;
    if (totalBitsNeeded <= spec.dataBytes * 8) return spec;
  }
  throw new RangeError(`QR payload too long (${byteLen} bytes; max supported is 213 bytes).`);
}

function encodeDataCodewords(bytes, spec) {
  const countBits = spec.v <= 9 ? 8 : 16;
  const bits = [];
  const pushBits = (val, len) => {
    for (let i = len - 1; i >= 0; i--) {
      bits.push((val >>> i) & 1);
    }
  };

  pushBits(0b0100, 4); // Byte mode indicator
  pushBits(bytes.length, countBits);
  for (let i = 0; i < bytes.length; i++) {
    pushBits(bytes[i], 8);
  }

  const maxBits = spec.dataBytes * 8;
  const terminatorLen = Math.min(4, maxBits - bits.length);
  pushBits(0, terminatorLen);
  while (bits.length % 8 !== 0) bits.push(0);

  const codewords = new Uint8Array(spec.dataBytes);
  let idx = 0;
  for (let i = 0; i < bits.length; i += 8) {
    let b = 0;
    for (let j = 0; j < 8; j++) b = (b << 1) | bits[i + j];
    codewords[idx++] = b;
  }
  const padBytes = [0xec, 0x11];
  let p = 0;
  while (idx < spec.dataBytes) {
    codewords[idx++] = padBytes[p & 1];
    p++;
  }
  return codewords;
}

function interleaveWithEcc(dataCodewords, spec) {
  const blocks = [];
  const eccBlocks = [];
  let offset = 0;

  for (let i = 0; i < spec.g1; i++) {
    const slice = dataCodewords.subarray(offset, offset + spec.d1);
    blocks.push(slice);
    eccBlocks.push(computeReedSolomonEcc(slice, spec.ecPerBlock));
    offset += spec.d1;
  }
  for (let i = 0; i < spec.g2; i++) {
    const slice = dataCodewords.subarray(offset, offset + spec.d2);
    blocks.push(slice);
    eccBlocks.push(computeReedSolomonEcc(slice, spec.ecPerBlock));
    offset += spec.d2;
  }

  const maxDataLen = Math.max(spec.d1, spec.d2);
  const out = [];
  for (let i = 0; i < maxDataLen; i++) {
    for (const b of blocks) {
      if (i < b.length) out.push(b[i]);
    }
  }
  for (let i = 0; i < spec.ecPerBlock; i++) {
    for (const eb of eccBlocks) {
      out.push(eb[i]);
    }
  }
  return out;
}

function createEmptyGrid(size) {
  return Array.from({ length: size }, () => new Uint8Array(size));
}

function setModule(modules, isFunc, r, c, dark) {
  modules[r][c] = dark ? 1 : 0;
  isFunc[r][c] = 1;
}

function placeFinderPattern(modules, isFunc, top, left) {
  for (let dr = -1; dr <= 7; dr++) {
    for (let dc = -1; dc <= 7; dc++) {
      const r = top + dr;
      const c = left + dc;
      if (r < 0 || c < 0 || r >= modules.length || c >= modules.length) continue;
      const inOuter = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
      const onBorder = dr === 0 || dr === 6 || dc === 0 || dc === 6;
      const inCenter = dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4;
      setModule(modules, isFunc, r, c, inOuter && (onBorder || inCenter));
    }
  }
}

function placeAlignmentPattern(modules, isFunc, centerR, centerC) {
  for (let dr = -2; dr <= 2; dr++) {
    for (let dc = -2; dc <= 2; dc++) {
      const dark = Math.max(Math.abs(dr), Math.abs(dc)) !== 1;
      setModule(modules, isFunc, centerR + dr, centerC + dc, dark);
    }
  }
}

function placeFunctionPatterns(modules, isFunc, spec) {
  const size = modules.length;
  placeFinderPattern(modules, isFunc, 0, 0);
  placeFinderPattern(modules, isFunc, 0, size - 7);
  placeFinderPattern(modules, isFunc, size - 7, 0);

  // Timing patterns
  for (let i = 8; i < size - 8; i++) {
    const dark = (i & 1) === 0;
    if (!isFunc[6][i]) setModule(modules, isFunc, 6, i, dark);
    if (!isFunc[i][6]) setModule(modules, isFunc, i, 6, dark);
  }

  // Alignment patterns (skip corners overlapping finder patterns)
  const centers = spec.align;
  for (let i = 0; i < centers.length; i++) {
    for (let j = 0; j < centers.length; j++) {
      const r = centers[i];
      const c = centers[j];
      const overlapsTL = r <= 8 && c <= 8;
      const overlapsTR = r <= 8 && c >= size - 9;
      const overlapsBL = r >= size - 9 && c <= 8;
      if (!overlapsTL && !overlapsTR && !overlapsBL) {
        placeAlignmentPattern(modules, isFunc, r, c);
      }
    }
  }

  // Reserve format info areas
  for (let i = 0; i <= 8; i++) {
    if (!isFunc[8][i]) isFunc[8][i] = 1;
    if (!isFunc[i][8]) isFunc[i][8] = 1;
  }
  for (let i = size - 8; i < size; i++) {
    isFunc[8][i] = 1;
    isFunc[i][8] = 1;
  }
  // Dark module
  setModule(modules, isFunc, size - 8, 8, true);

  // Version info (v >= 7)
  if (spec.v >= 7) {
    const vBits = VERSION_INFO_BITS[spec.v];
    for (let i = 0; i < 18; i++) {
      const dark = ((vBits >>> i) & 1) === 1;
      const a = Math.floor(i / 3);
      const b = (i % 3) + size - 11;
      setModule(modules, isFunc, a, b, dark);
      setModule(modules, isFunc, b, a, dark);
    }
  }
}

function formatBitsForMask(mask) {
  // EC Level M indicator = 00
  const data = (0b00 << 3) | (mask & 7);
  let rem = data << 10;
  const poly = 0x537;
  for (let i = 14; i >= 10; i--) {
    if ((rem >>> i) & 1) rem ^= poly << (i - 10);
  }
  return ((data << 10) | rem) ^ 0x5412;
}

function placeFormatInfo(modules, mask) {
  const size = modules.length;
  const bits = formatBitsForMask(mask);
  const bit = (i) => ((bits >>> i) & 1) === 1;

  for (let i = 0; i <= 5; i++) modules[8][i] = bit(i) ? 1 : 0;
  modules[8][7] = bit(6) ? 1 : 0;
  modules[8][8] = bit(7) ? 1 : 0;
  modules[7][8] = bit(8) ? 1 : 0;
  for (let i = 9; i < 15; i++) modules[14 - i][8] = bit(i) ? 1 : 0;

  for (let i = 0; i < 8; i++) modules[size - 1 - i][8] = bit(i) ? 1 : 0;
  for (let i = 8; i < 15; i++) modules[8][size - 15 + i] = bit(i) ? 1 : 0;
  modules[size - 8][8] = 1;
}

function placeDataBits(modules, isFunc, stream) {
  const size = modules.length;
  let bitIdx = 0;
  const totalBits = stream.length * 8;
  let up = true;

  for (let right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5;
    for (let step = 0; step < size; step++) {
      const r = up ? size - 1 - step : step;
      for (let lr = 0; lr < 2; lr++) {
        const c = right - lr;
        if (isFunc[r][c]) continue;
        let dark = 0;
        if (bitIdx < totalBits) {
          dark = (stream[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1;
          bitIdx++;
        }
        modules[r][c] = dark;
      }
    }
    up = !up;
  }
}

function maskCondition(mask, r, c) {
  switch (mask) {
    case 0: return ((r + c) & 1) === 0;
    case 1: return (r & 1) === 0;
    case 2: return c % 3 === 0;
    case 3: return (r + c) % 3 === 0;
    case 4: return ((Math.floor(r / 2) + Math.floor(c / 3)) & 1) === 0;
    case 5: return ((r * c) % 2) + ((r * c) % 3) === 0;
    case 6: return ((((r * c) % 2) + ((r * c) % 3)) & 1) === 0;
    case 7: return ((((r + c) % 2) + ((r * c) % 3)) & 1) === 0;
    default: return false;
  }
}

function applyMask(base, isFunc, mask) {
  const size = base.length;
  const out = createEmptyGrid(size);
  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      out[r][c] = !isFunc[r][c] && maskCondition(mask, r, c) ? base[r][c] ^ 1 : base[r][c];
    }
  }
  placeFormatInfo(out, mask);
  return out;
}

function computePenalty(grid) {
  const n = grid.length;
  let score = 0;

  // Rule 1: adjacent runs >= 5
  const scanLine = (isRow) => {
    for (let i = 0; i < n; i++) {
      let runVal = -1;
      let runLen = 0;
      for (let j = 0; j < n; j++) {
        const v = isRow ? grid[i][j] : grid[j][i];
        if (v === runVal) {
          runLen++;
        } else {
          if (runLen >= 5) score += 3 + (runLen - 5);
          runVal = v;
          runLen = 1;
        }
      }
      if (runLen >= 5) score += 3 + (runLen - 5);
    }
  };
  scanLine(true);
  scanLine(false);

  // Rule 2: 2x2 blocks
  for (let r = 0; r < n - 1; r++) {
    for (let c = 0; c < n - 1; c++) {
      const v = grid[r][c];
      if (v === grid[r][c + 1] && v === grid[r + 1][c] && v === grid[r + 1][c + 1]) {
        score += 3;
      }
    }
  }

  // Rule 3: finder-like patterns
  const pA = [1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0];
  const pB = [0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1];
  for (let i = 0; i < n; i++) {
    for (let j = 0; j <= n - 11; j++) {
      let matchRowA = true, matchRowB = true, matchColA = true, matchColB = true;
      for (let k = 0; k < 11; k++) {
        const rv = grid[i][j + k];
        const cv = grid[j + k][i];
        if (rv !== pA[k]) matchRowA = false;
        if (rv !== pB[k]) matchRowB = false;
        if (cv !== pA[k]) matchColA = false;
        if (cv !== pB[k]) matchColB = false;
      }
      if (matchRowA || matchRowB) score += 40;
      if (matchColA || matchColB) score += 40;
    }
  }

  // Rule 4: dark module ratio
  let darkCount = 0;
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (grid[r][c]) darkCount++;
    }
  }
  const total = n * n;
  const pctDiff = Math.floor(Math.abs(darkCount * 100 - total * 50) / (total * 5));
  score += pctDiff * 10;
  return score;
}

export function encodeQrMatrix(text) {
  const input = String(text ?? "");
  const bytes = new TextEncoder().encode(input);
  const spec = selectVersion(bytes.length);
  const size = 17 + spec.v * 4;
  const dataCodewords = encodeDataCodewords(bytes, spec);
  const stream = interleaveWithEcc(dataCodewords, spec);

  const base = createEmptyGrid(size);
  const isFunc = createEmptyGrid(size);
  placeFunctionPatterns(base, isFunc, spec);
  placeDataBits(base, isFunc, stream);

  let bestGrid = null;
  let bestScore = Number.POSITIVE_INFINITY;
  for (let mask = 0; mask < 8; mask++) {
    const candidate = applyMask(base, isFunc, mask);
    const penalty = computePenalty(candidate);
    if (penalty < bestScore) {
      bestScore = penalty;
      bestGrid = candidate;
    }
  }
  return { version: spec.v, size, modules: bestGrid };
}

export function qrMatrixToSvgString(matrix, { quietZone = 3, fg = "#0f1115", bg = "#ffffff", ariaLabel = "QR code" } = {}) {
  const total = matrix.size + quietZone * 2;
  const parts = [];
  for (let r = 0; r < matrix.size; r++) {
    let runStart = -1;
    for (let c = 0; c <= matrix.size; c++) {
      const dark = c < matrix.size && matrix.modules[r][c] === 1;
      if (dark && runStart === -1) {
        runStart = c;
      } else if (!dark && runStart !== -1) {
        parts.push(`M${runStart + quietZone} ${r + quietZone}h${c - runStart}v1h-${c - runStart}z`);
        runStart = -1;
      }
    }
  }
  const safeLabel = String(ariaLabel || "QR code").replace(/[<>&"]/g, "");
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${total} ${total}" shape-rendering="crispEdges" role="img" aria-label="${safeLabel}"><rect width="${total}" height="${total}" fill="${bg}"/><path d="${parts.join("")}" fill="${fg}"/></svg>`;
}

export function renderQrSvg(container, text, options = {}) {
  if (!container) return null;
  const matrix = encodeQrMatrix(text);
  const svgStr = qrMatrixToSvgString(matrix, options);
  const doc = new DOMParser().parseFromString(svgStr, "image/svg+xml");
  const svgNode = doc.documentElement;
  if (svgNode && svgNode.nodeName.toLowerCase() === "svg") {
    container.replaceChildren(document.importNode(svgNode, true));
  }
  return matrix;
}
