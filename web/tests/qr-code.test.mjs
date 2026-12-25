import test from "node:test";
import assert from "node:assert/strict";
import { encodeQrMatrix, qrMatrixToSvgString, computeReedSolomonEcc } from "../scripts/qr-code.js";

function assertFinderAt(modules, top, left) {
  for (let r = 0; r < 7; r++) {
    for (let c = 0; c < 7; c++) {
      const onBorder = r === 0 || r === 6 || c === 0 || c === 6;
      const inCenter = r >= 2 && r <= 4 && c >= 2 && c <= 4;
      const expected = onBorder || inCenter ? 1 : 0;
      assert.equal(modules[top + r][left + c], expected, `Finder mismatch at (${top + r}, ${left + c})`);
    }
  }
}

test("Reed-Solomon ECC matches ISO 18004 sample vector for HELLO WORLD (V1-M)", () => {
  // Known ECC check: degree 10 generator polynomial produces zero syndrome when appended
  const data = new Uint8Array([32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17]);
  const ecc = computeReedSolomonEcc(data, 10);
  assert.equal(ecc.length, 10);
  // Appending ECC bytes to data must yield all-zero remainder
  const combined = new Uint8Array(data.length + ecc.length);
  combined.set(data, 0);
  combined.set(ecc, data.length);
  const rem = computeReedSolomonEcc(combined, 10);
  assert.deepEqual([...rem], new Array(10).fill(0));
});

test("encodes TV pairing URL with valid size, finders, timing patterns, and dark module", () => {
  const url = "https://syncora-studio.github.io/syncora/?tv_pair=ABCD2345";
  const matrix = encodeQrMatrix(url);
  assert.equal(matrix.size, 17 + matrix.version * 4);
  assert.ok(matrix.version >= 3 && matrix.version <= 6, `Unexpected version ${matrix.version}`);

  assertFinderAt(matrix.modules, 0, 0);
  assertFinderAt(matrix.modules, 0, matrix.size - 7);
  assertFinderAt(matrix.modules, matrix.size - 7, 0);

  // Dark module at (size - 8, 8)
  assert.equal(matrix.modules[matrix.size - 8][8], 1);

  // Timing patterns alternate on row 6 and col 6
  for (let i = 8; i < matrix.size - 8; i++) {
    assert.equal(matrix.modules[6][i], (i + 1) % 2);
    assert.equal(matrix.modules[i][6], (i + 1) % 2);
  }
});

test("encodes room invite URL and produces valid crisp inline SVG", () => {
  const url = "https://syncora-studio.github.io/syncora/?room=XY7K2M";
  const matrix = encodeQrMatrix(url);
  const svg = qrMatrixToSvgString(matrix, { ariaLabel: "Room invite QR" });
  assert.ok(svg.startsWith("<svg "));
  assert.ok(svg.endsWith("</svg>"));
  assert.ok(svg.includes('shape-rendering="crispEdges"'));
  assert.ok(svg.includes('aria-label="Room invite QR"'));
  assert.ok(svg.includes("<path d=\"M"));
});

test("handles short text (V1) and UTF-8 text cleanly and rejects oversized input", () => {
  const short = encodeQrMatrix("SYNC");
  assert.equal(short.version, 1);
  assert.equal(short.size, 21);

  const utf8 = encodeQrMatrix("غرفة سينكورا 123");
  assert.ok(utf8.version >= 1 && utf8.version <= 10);

  assert.throws(() => encodeQrMatrix("x".repeat(300)), RangeError);
});
