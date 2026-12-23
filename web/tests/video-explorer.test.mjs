import test from "node:test";
import assert from "node:assert/strict";
import { collectPageVideos } from "../scripts/video-explorer.js";

function video(src, title = "") {
  return {
    currentSrc: src,
    getAttribute: key => key === "title" ? title : null,
    querySelector: () => null,
  };
}

test("collects shareable media once and resolves relative URLs", () => {
  const page = {
    baseURI: "https://example.org/watch/",
    title: "Movie page",
    querySelectorAll: () => [
      video("../film.mp4", "Film"),
      video("https://example.org/film.mp4", "Duplicate"),
      video("blob:https://example.org/123"),
      video("javascript:alert(1)"),
    ],
  };
  assert.deepEqual(collectPageVideos(page), [
    { url: "https://example.org/film.mp4", title: "Film" },
  ]);
});

test("handles empty documents and source elements", () => {
  assert.deepEqual(collectPageVideos(null), []);
  const sourceVideo = {
    currentSrc: "",
    getAttribute: () => null,
    querySelector: () => ({ getAttribute: () => "/clip.webm" }),
  };
  const page = {
    baseURI: "https://example.org/",
    title: "Clips",
    querySelectorAll: () => [sourceVideo],
  };
  assert.deepEqual(collectPageVideos(page), [
    { url: "https://example.org/clip.webm", title: "Clips" },
  ]);
});

test("explorePageMedia detects get_video.php MP4, HLS playlists, metadata, scripts, and performance entries", async () => {
  const {
    explorePageMedia,
    isHlsStreamUrl,
    isDirectVideoUrl,
    extractQueryMediaTitle,
  } = await import("../scripts/video-explorer.js");

  const phpMp4 = "https://www.ccdko80.com/get_video.php?videos=c11/EP1.mp4";
  const hlsUrl = "https://cdn.example.org/live/master.m3u8?token=xyz";
  const scriptMp4 = "https://cdn.example.org/media/trailer.mp4";

  assert.equal(isDirectVideoUrl(phpMp4), true);
  assert.equal(isHlsStreamUrl(phpMp4), false);
  assert.equal(extractQueryMediaTitle(phpMp4), "EP1");
  assert.equal(isHlsStreamUrl(hlsUrl), true);
  assert.equal(isDirectVideoUrl("https://example.org/play"), false);
  assert.equal(isDirectVideoUrl("https://example.org/seg_01.ts"), false);

  const linkNode = {
    getAttribute: (k) => (k === "href" ? phpMp4 : k === "title" ? "Episode 1" : null),
    textContent: "Episode 1",
  };
  const scriptNode = {
    textContent: `const config = { file: "${scriptMp4.replace(/\//g, "\\/")}" };`,
  };
  const fakeDoc = {
    baseURI: "https://www.ccdko80.com/watch",
    title: "Watch Page",
    querySelectorAll: (sel) => {
      if (sel.includes("a[href]")) return [linkNode];
      if (sel === "script:not([src])") return [scriptNode];
      return [];
    },
  };
  const fakeWin = {
    performance: {
      getEntriesByType: (type) => (type === "resource" ? [{ name: hlsUrl }, { name: "https://cdn.example.org/seg.ts" }] : []),
    },
  };

  const results = explorePageMedia(fakeDoc, fakeWin);
  assert.equal(results.length, 3);
  assert.deepEqual(
    results.map((r) => [r.url, r.type]),
    [
      [phpMp4, "MP4"],
      [scriptMp4, "MP4"],
      [hlsUrl, "HLS"],
    ]
  );
});
