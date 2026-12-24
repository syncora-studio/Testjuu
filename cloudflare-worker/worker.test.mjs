import test from "node:test";
import assert from "node:assert/strict";
import worker, {
  validatePublicHttpUrl,
  parseContentRangeTotal,
  extractVideoMetadata,
} from "./worker.js";

test("blocks localhost, private IPs, and non-http schemes against SSRF", () => {
  assert.equal(validatePublicHttpUrl("http://127.0.0.1/secret").ok, false);
  assert.equal(validatePublicHttpUrl("http://localhost:8080/api").ok, false);
  assert.equal(validatePublicHttpUrl("http://169.254.169.254/latest/meta-data").ok, false);
  assert.equal(validatePublicHttpUrl("http://192.168.1.10/video.mp4").ok, false);
  assert.equal(validatePublicHttpUrl("file:///etc/passwd").ok, false);
  assert.equal(validatePublicHttpUrl("javascript:alert(1)").ok, false);
  assert.equal(validatePublicHttpUrl("https://vkvideo.ru/video787385537_456272083").ok, true);
});

test("parses full file size from Content-Range header", () => {
  assert.equal(parseContentRangeTotal("bytes 0-1023/123456789"), 123456789);
  assert.equal(parseContentRangeTotal("bytes 0-1023/*"), 0);
  assert.equal(parseContentRangeTotal(""), 0);
});

test("extracts title, poster, meta videos, JSON-LD, and inline stream URLs", () => {
  const html = `
    <html>
      <head>
        <title>Fallback Title</title>
        <meta property="og:title" content="Demo Movie &amp; Trailer" />
        <meta property="og:image" content="/thumb.jpg" />
        <meta property="og:video:secure_url" content="https://cdn.example.com/main/master.m3u8" />
        <script type="application/ld+json">
          {"contentUrl":"https://cdn.example.com/video_1080p.mp4","embedUrl":"https://vkvideo.ru/video123_456"}
        </script>
      </head>
      <body></body>
    </html>
  `;
  const meta = extractVideoMetadata(html, "https://site.example.com/watch/1");
  assert.equal(meta.title, "Demo Movie & Trailer");
  assert.equal(meta.poster, "https://site.example.com/thumb.jpg");
  assert.ok(meta.videos.includes("https://cdn.example.com/main/master.m3u8"));
  assert.ok(meta.videos.includes("https://cdn.example.com/video_1080p.mp4"));
  assert.ok(meta.videos.includes("https://vkvideo.ru/video123_456"));
});

test("health endpoint reports TURN configuration status without exposing secrets", async () => {
  const res = await worker.fetch(new Request("https://worker.example.com/health"), {
    ALLOWED_ORIGINS: "https://app.example.com",
  });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.ok, true);
  assert.equal(body.turnConfigured, false);
});

test("turn endpoint rejects unauthorized origins", async () => {
  const res = await worker.fetch(
    new Request("https://worker.example.com/turn", {
      headers: { Origin: "https://evil.example.com" },
    }),
    { ALLOWED_ORIGINS: "https://app.example.com" }
  );
  assert.equal(res.status, 403);
});
