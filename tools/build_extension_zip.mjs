#!/usr/bin/env node
// Zero-dependency builder for Syncora Video Explorer (MV3 Chrome/Edge extension).
// 1. Generates crisp PNG icons (16/48/128) in browser-extension/icons/
// 2. Minifies & applies MV3-compliant safe obfuscation (comment/whitespace stripping
//    + hex/unicode string literal encoding — no eval, no remote code, store-safe)
// 3. Verifies every generated JS file with `node --check`
// 4. Packages files with manifest.json at ZIP ROOT into web/browser-extension.zip

import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import zlib from "node:zlib";
import { execFileSync } from "node:child_process";

const ROOT = process.cwd();
const SRC_DIR = path.join(ROOT, "browser-extension");
const ICONS_DIR = path.join(SRC_DIR, "icons");
const OUT_ZIP = path.join(ROOT, "web", "browser-extension.zip");

// --- Pure Node PNG generator (Syncora dark glass + glowing emerald play mark) ---
function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i += 1) {
    c ^= buf[i];
    for (let k = 0; k < 8; k += 1) {
      c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
    }
  }
  return (c ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, "ascii");
  const body = Buffer.concat([typeBuf, data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body), 0);
  return Buffer.concat([len, body, crc]);
}

function pointInTriangle(px, py, ax, ay, bx, by, cx, cy) {
  const d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
  const d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
  const d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
  const hasNeg = d1 < 0 || d2 < 0 || d3 < 0;
  const hasPos = d1 > 0 || d2 > 0 || d3 > 0;
  return !(hasNeg && hasPos);
}

function renderIconPng(size) {
  const raw = Buffer.alloc(size * (size * 4 + 1));
  const rCorner = size * 0.24;
  const cx = size * 0.5;
  const cy = size * 0.5;
  const ax = size * 0.39, ay = size * 0.28;
  const bx = size * 0.39, by = size * 0.72;
  const tx = size * 0.72, ty = size * 0.5;

  for (let y = 0; y < size; y += 1) {
    const rowStart = y * (size * 4 + 1);
    raw[rowStart] = 0;
    for (let x = 0; x < size; x += 1) {
      const idx = rowStart + 1 + x * 4;
      // Rounded square SDF
      const qx = Math.max(Math.abs(x + 0.5 - cx) - (size * 0.5 - rCorner - 0.5), 0);
      const qy = Math.max(Math.abs(y + 0.5 - cy) - (size * 0.5 - rCorner - 0.5), 0);
      const dist = Math.hypot(qx, qy) - rCorner;
      if (dist > 0.6) {
        raw[idx] = 0; raw[idx + 1] = 0; raw[idx + 2] = 0; raw[idx + 3] = 0;
        continue;
      }
      const alpha = Math.max(0, Math.min(1, 0.6 - dist));
      const grad = (x + y) / (2 * size);
      let r = Math.round(20 + (34 - 20) * grad);
      let g = Math.round(24 + (42 - 24) * grad);
      let b = Math.round(32 + (54 - 32) * grad);

      // Subtle emerald glow border
      if (dist > -Math.max(1.2, size * 0.045)) {
        r = 46; g = 196; b = 122;
      } else {
        // Inner soft radial glow
        const gd = Math.hypot(x + 0.5 - cx, y + 0.5 - cy) / (size * 0.5);
        const glow = Math.max(0, 1 - gd) * 0.28;
        r = Math.min(255, Math.round(r + 35 * glow));
        g = Math.min(255, Math.round(g + 165 * glow));
        b = Math.min(255, Math.round(b + 90 * glow));
      }

      // Crisp play triangle
      if (pointInTriangle(x + 0.5, y + 0.5, ax, ay, bx, by, tx, ty)) {
        r = 240; g = 246; b = 252;
      }

      raw[idx] = r;
      raw[idx + 1] = g;
      raw[idx + 2] = b;
      raw[idx + 3] = Math.round(alpha * 255);
    }
  }

  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(size, 0);
  ihdr.writeUInt32BE(size, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;

  const idat = zlib.deflateSync(raw, { level: 9 });
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    pngChunk("IHDR", ihdr),
    pngChunk("IDAT", idat),
    pngChunk("IEND", Buffer.alloc(0)),
  ]);
}

// --- Lexer-safe JS minifier + MV3-compliant string escaping ---
// Safely handles comments, single/double quotes, template literals, and regex literals
// without altering runtime semantics, CSP compliance, or Chrome Web Store eligibility.
function encodeQuotedString(rawLiteral) {
  const quote = rawLiteral[0];
  const inner = rawLiteral.slice(1, -1);
  // Keep very short strings, directives, and strings containing backslashes readable/safe
  if (inner.length < 3 || inner === "use strict" || inner.includes("\\")) {
    return rawLiteral;
  }
  let out = "";
  for (let i = 0; i < inner.length; i += 1) {
    const code = inner.charCodeAt(i);
    if (code >= 0x20 && code <= 0x7e) {
      out += `\\x${code.toString(16).padStart(2, "0")}`;
    } else if (code > 0x7e && code <= 0xffff) {
      out += `\\u${code.toString(16).padStart(4, "0")}`;
    } else {
      out += inner[i];
    }
  }
  return `${quote}${out}${quote}`;
}

function canStartRegex(prevToken) {
  if (!prevToken) return true;
  if (prevToken.type === "punct") {
    return !/^[)\]}]$/.test(prevToken.value) && prevToken.value !== "++" && prevToken.value !== "--";
  }
  if (prevToken.type === "word") {
    return /^(?:return|throw|case|in|of|typeof|void|delete|new|else|do|yield|await|instanceof)$/.test(prevToken.value);
  }
  return false;
}

function minifyAndObfuscateJs(src, { obfuscateStrings = true } = {}) {
  const tokens = [];
  let i = 0;
  const n = src.length;

  while (i < n) {
    const ch = src[i];
    const next = src[i + 1];

    // Whitespace
    if (ch === " " || ch === "\t" || ch === "\r" || ch === "\n") {
      let hasNewline = ch === "\n" || ch === "\r";
      i += 1;
      while (i < n && (src[i] === " " || src[i] === "\t" || src[i] === "\r" || src[i] === "\n")) {
        if (src[i] === "\n" || src[i] === "\r") hasNewline = true;
        i += 1;
      }
      if (hasNewline) tokens.push({ type: "nl", value: "\n" });
      continue;
    }

    // Single-line comment
    if (ch === "/" && next === "/") {
      i += 2;
      while (i < n && src[i] !== "\n" && src[i] !== "\r") i += 1;
      continue;
    }

    // Block comment
    if (ch === "/" && next === "*") {
      i += 2;
      while (i < n && !(src[i] === "*" && src[i + 1] === "/")) i += 1;
      i += 2;
      continue;
    }

    // String literal
    if (ch === "'" || ch === '"') {
      const start = i;
      i += 1;
      while (i < n) {
        if (src[i] === "\\") { i += 2; continue; }
        if (src[i] === ch) { i += 1; break; }
        i += 1;
      }
      const lit = src.slice(start, i);
      tokens.push({ type: "str", value: obfuscateStrings ? encodeQuotedString(lit) : lit });
      continue;
    }

    // Template literal (preserve contents including ${...} safely)
    if (ch === "`") {
      const start = i;
      i += 1;
      let depth = 0;
      while (i < n) {
        if (src[i] === "\\") { i += 2; continue; }
        if (src[i] === "$" && src[i + 1] === "{") { depth += 1; i += 2; continue; }
        if (depth > 0 && src[i] === "}") { depth -= 1; i += 1; continue; }
        if (depth === 0 && src[i] === "`") { i += 1; break; }
        i += 1;
      }
      tokens.push({ type: "tpl", value: src.slice(start, i) });
      continue;
    }

    // Regex literal
    const lastSig = [...tokens].reverse().find((t) => t.type !== "nl");
    if (ch === "/" && canStartRegex(lastSig)) {
      const start = i;
      i += 1;
      let inClass = false;
      while (i < n) {
        const c = src[i];
        if (c === "\\") { i += 2; continue; }
        if (c === "[") { inClass = true; i += 1; continue; }
        if (c === "]") { inClass = false; i += 1; continue; }
        if (c === "/" && !inClass) { i += 1; break; }
        i += 1;
      }
      while (i < n && /[a-z]/i.test(src[i])) i += 1;
      tokens.push({ type: "regex", value: src.slice(start, i) });
      continue;
    }

    // Identifier / keyword / number
    if (/[A-Za-z0-9_$]/.test(ch)) {
      const start = i;
      i += 1;
      while (i < n && /[A-Za-z0-9_$]/.test(src[i])) i += 1;
      tokens.push({ type: "word", value: src.slice(start, i) });
      continue;
    }

    // Multi-char punctuation
    const two = src.slice(i, i + 2);
    const three = src.slice(i, i + 3);
    if (three === "===" || three === "!==" || three === ">>>" || three === "..." || three === "??=" || three === "||=" || three === "&&=") {
      tokens.push({ type: "punct", value: three });
      i += 3;
      continue;
    }
    if (/^(?:==|!=|<=|>=|&&|\|\||\?\?|\?\.|=>|\+\+|--|<<|>>|\+=|-=|\*=|\/=|%=)/.test(two)) {
      tokens.push({ type: "punct", value: two });
      i += 2;
      continue;
    }
    tokens.push({ type: "punct", value: ch });
    i += 1;
  }

  // Re-emit cleanly preserving ASI-safe newlines where needed
  let out = "";
  let prev = null;
  let pendingNl = false;

  for (const tok of tokens) {
    if (tok.type === "nl") {
      pendingNl = true;
      continue;
    }
    if (prev) {
      const prevEnd = prev.value[prev.value.length - 1];
      const curStart = tok.value[0];
      const bothWordLike = /[A-Za-z0-9_$]/.test(prevEnd) && /[A-Za-z0-9_$]/.test(curStart);
      const regexClash = (prevEnd === "+" && curStart === "+") || (prevEnd === "-" && curStart === "-") || (prevEnd === "/" && (curStart === "/" || curStart === "*"));
      const needsNl = pendingNl && (
        prev.type === "word" || prev.type === "str" || prev.type === "tpl" || prev.type === "regex" ||
        prev.value === ")" || prev.value === "]" || prev.value === "}" || prev.value === "++" || prev.value === "--"
      ) && (
        tok.type === "word" || tok.type === "str" || tok.type === "tpl" || tok.type === "regex" ||
        tok.value === "(" || tok.value === "[" || tok.value === "{" || tok.value === "!" || tok.value === "~"
      );
      if (needsNl && !/^[.;,?:]$/.test(tok.value) && !(prev.type === "word" && /^(?:return|throw|break|continue)$/.test(prev.value) === false && /^[({[]$/.test(tok.value) && /^(?:if|for|while|switch|catch|with)$/.test(prev.value))) {
        out += "\n";
      } else if (bothWordLike || regexClash) {
        out += " ";
      }
    }
    out += tok.value;
    prev = tok;
    pendingNl = false;
  }
  return out;
}

function minifyCss(src) {
  return src
    .replace(/\/\*[\s\S]*?\*\//g, "")
    .replace(/\s+/g, " ")
    .replace(/\s*([{}:;,>~])\s*/g, "$1")
    .replace(/;}/g, "}")
    .trim();
}

function minifyHtml(src) {
  return src
    .replace(/<!--[\s\S]*?-->/g, "")
    .replace(/>\s+</g, "><")
    .trim();
}

function build() {
  fs.mkdirSync(ICONS_DIR, { recursive: true });
  for (const size of [16, 48, 128]) {
    fs.writeFileSync(path.join(ICONS_DIR, `icon${size}.png`), renderIconPng(size));
  }

  const stage = fs.mkdtempSync(path.join(os.tmpdir(), "syncora-ext-"));
  try {
    fs.mkdirSync(path.join(stage, "icons"), { recursive: true });
    for (const size of [16, 48, 128]) {
      fs.copyFileSync(
        path.join(ICONS_DIR, `icon${size}.png`),
        path.join(stage, "icons", `icon${size}.png`)
      );
    }

    // Minify manifest JSON
    const manifestObj = JSON.parse(fs.readFileSync(path.join(SRC_DIR, "manifest.json"), "utf8"));
    fs.writeFileSync(path.join(stage, "manifest.json"), JSON.stringify(manifestObj));

    // Minify HTML & CSS
    fs.writeFileSync(path.join(stage, "popup.html"), minifyHtml(fs.readFileSync(path.join(SRC_DIR, "popup.html"), "utf8")));
    fs.writeFileSync(path.join(stage, "popup.css"), minifyCss(fs.readFileSync(path.join(SRC_DIR, "popup.css"), "utf8")));

    // Minify & obfuscate JS files + verify syntax
    for (const file of ["background.js", "content.js", "popup.js"]) {
      const raw = fs.readFileSync(path.join(SRC_DIR, file), "utf8");
      const out = minifyAndObfuscateJs(raw, { obfuscateStrings: true });
      const dest = path.join(stage, file);
      fs.writeFileSync(dest, out, "utf8");
      execFileSync(process.execPath, ["--check", dest], { stdio: "inherit" });
    }

    // Package with manifest.json at ZIP ROOT
    fs.mkdirSync(path.dirname(OUT_ZIP), { recursive: true });
    if (fs.existsSync(OUT_ZIP)) fs.unlinkSync(OUT_ZIP);
    execFileSync("zip", ["-r", "-9", OUT_ZIP, "."], { cwd: stage, stdio: "inherit" });

    // Sanity check zip structure
    const stat = fs.statSync(OUT_ZIP);
    console.log(`Built ${path.relative(ROOT, OUT_ZIP)} (${stat.size} bytes)`);
  } finally {
    fs.rmSync(stage, { recursive: true, force: true });
  }
}

build();
