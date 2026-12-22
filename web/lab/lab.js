import { collectPageVideos } from "../scripts/video-explorer.js";

const run = document.querySelector("#run-checks");
const copy = document.querySelector("#copy-report");
const report = document.querySelector("#report");
const results = document.querySelector("#results");
const add = document.querySelector("#add-video");

add.addEventListener("click", () => {
  const video = document.createElement("video");
  video.title = "Delayed test";
  video.controls = true;
  video.muted = true;
  video.playsInline = true;
  video.preload = "metadata";
  video.src = "./media/test-b.mp4";
  document.querySelector("#delayed-video").replaceChildren(video);
  add.disabled = true;
});

function waitForPlayback(video) {
  return new Promise((resolve) => {
    const initial = video.currentTime;
    const finish = (ok) => {
      clearTimeout(timer);
      video.removeEventListener("timeupdate", onTime);
      video.removeEventListener("error", onError);
      video.pause();
      if (Number.isFinite(initial)) video.currentTime = initial;
      resolve(ok);
    };
    const onTime = () => { if (video.currentTime > initial + 0.1) finish(true); };
    const onError = () => finish(false);
    const timer = setTimeout(() => finish(false), 8000);
    video.addEventListener("timeupdate", onTime);
    video.addEventListener("error", onError, { once: true });
    video.muted = true;
    video.play().catch(() => finish(false));
  });
}

run.addEventListener("click", async () => {
  run.disabled = true;
  copy.disabled = true;
  results.replaceChildren();
  const checks = [];
  const record = (name, passed) => {
    checks.push({ name, passed });
    const item = document.createElement("li");
    item.textContent = (passed ? "PASS · " : "FAIL · ") + name;
    results.append(item);
  };
  const videos = [...document.querySelectorAll(".videos video")];
  const found = collectPageVideos(document);
  const expected = 2;
  record("Two distinct shareable MP4 sources", found.length === expected);
  record("Video titles are present", found.every(video => Boolean(video.title)));
  for (const video of videos) {
    record(video.title + " plays", await waitForPlayback(video));
  }
  report.value = JSON.stringify({
    lab: "Syncora Video Lab",
    scope: "Page checks only",
    checkedAt: new Date().toISOString(),
    checks,
  }, null, 2);
  copy.disabled = false;
  run.disabled = false;
});

copy.addEventListener("click", async () => {
  try {
    await navigator.clipboard.writeText(report.value);
    copy.textContent = "Copied";
  } catch {
    report.focus();
    report.select();
    copy.textContent = "Report selected";
  }
});
