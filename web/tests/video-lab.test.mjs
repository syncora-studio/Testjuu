import test from "node:test";
import assert from "node:assert/strict";
import { readFile, stat } from "node:fs/promises";

const lab = new URL("../lab/", import.meta.url);

test("lab page exposes two distinct local video fixtures", async () => {
  const html = await readFile(new URL("index.html", lab), "utf8");
  const sources = [...html.matchAll(/<video\b[^>]*\bsrc="([^"]+)"/g)].map(match => match[1]);
  assert.equal(new Set(sources).size, 2);
  for (const source of sources) {
    assert.ok((await stat(new URL(source, lab))).size > 1024);
  }
});

test("HLS playlist references the included segments", async () => {
  const playlist = await readFile(new URL("media/test.m3u8", lab), "utf8");
  assert.ok(playlist.startsWith("#EXTM3U"));
  const segments = playlist.split(/\r?\n/).filter(line => line && !line.startsWith("#"));
  assert.ok(segments.length > 0);
  for (const segment of segments) {
    assert.ok((await stat(new URL("media/" + segment, lab))).size > 1024);
  }
});
