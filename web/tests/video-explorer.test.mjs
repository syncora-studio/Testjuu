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
