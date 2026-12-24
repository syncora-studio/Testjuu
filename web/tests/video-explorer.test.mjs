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

test("attachNetworkMediaObserver intercepts fetch, XHR (text + arraybuffer), and cleans up hooks", async () => {
  const {
    attachNetworkMediaObserver,
    isMediaContentType,
    sniffManifestType,
  } = await import("../scripts/video-explorer.js");

  assert.equal(isMediaContentType("video/mp4; codecs=avc1"), true);
  assert.equal(isMediaContentType("application/vnd.apple.mpegurl"), true);
  assert.equal(isMediaContentType("application/dash+xml"), true);
  assert.equal(isMediaContentType("text/html; charset=utf-8"), false);
  assert.equal(sniffManifestType("\uFEFF#EXTM3U\n#EXT-X-VERSION:3"), "HLS");
  assert.equal(sniffManifestType("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\">"), "DASH");
  assert.equal(sniffManifestType("<html><body>nope</body></html>"), "");

  const fetchResponseMap = new Map([
    [
      "https://stream.example.org/api/playlist?id=9",
      {
        url: "https://stream.example.org/api/playlist?id=9",
        headers: { get: (k) => (k.toLowerCase() === "content-type" ? "text/plain" : "120") },
        clone() {
          return {
            text: async () => "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1200000\nchunk.m3u8",
          };
        },
      },
    ],
    [
      "https://stream.example.org/download?id=42",
      {
        url: "https://stream.example.org/download?id=42",
        headers: { get: (k) => (k.toLowerCase() === "content-type" ? "video/mp4" : "0") },
      },
    ],
  ]);

  const origFetch = async (url) => fetchResponseMap.get(url);

  class FakeXHR {
    constructor() {
      this._listeners = {};
      this.responseType = "";
      this.responseText = "";
      this.response = null;
      this.responseURL = "";
      this._ct = "";
    }
    addEventListener(evt, fn) {
      this._listeners[evt] = this._listeners[evt] || [];
      this._listeners[evt].push(fn);
    }
    getResponseHeader(name) {
      return name.toLowerCase() === "content-type" ? this._ct : null;
    }
    open(_method, url) {
      this.responseURL = url;
    }
    send() {
      for (const fn of this._listeners.load || []) fn();
    }
  }

  let perfCallback = null;
  let perfDisconnected = false;
  class FakePerformanceObserver {
    constructor(cb) {
      perfCallback = cb;
    }
    observe() {}
    disconnect() {
      perfDisconnected = true;
    }
  }

  const fakeWin = {
    location: { href: "https://stream.example.org/watch/ep1" },
    document: { baseURI: "https://stream.example.org/watch/ep1", title: "Episode 1" },
    fetch: origFetch,
    XMLHttpRequest: FakeXHR,
    PerformanceObserver: FakePerformanceObserver,
  };

  const captured = [];
  const detach = attachNetworkMediaObserver(fakeWin, (entry) => captured.push(entry));

  // Trigger fetch HLS manifest sniff + fetch video/mp4 MIME detection
  await fakeWin.fetch("https://stream.example.org/api/playlist?id=9");
  await fakeWin.fetch("https://stream.example.org/download?id=42");
  await new Promise((r) => setTimeout(r, 15));

  // Trigger XHR arraybuffer DASH manifest sniff
  const xhrDash = new fakeWin.XMLHttpRequest();
  xhrDash.responseType = "arraybuffer";
  xhrDash.response = new TextEncoder().encode("<MPD type=\"static\"></MPD>").buffer;
  xhrDash._ct = "application/octet-stream";
  xhrDash.open("GET", "https://stream.example.org/api/manifest?ep=1");
  xhrDash.send();

  // Trigger PerformanceObserver entry for PHP MP4 endpoint
  perfCallback?.({
    getEntries: () => [{ name: "https://www.ccdko80.com/get_video.php?videos=c11/EP1.mp4" }],
  });

  const byUrl = new Map(captured.map((item) => [item.url, item]));
  assert.equal(byUrl.get("https://stream.example.org/api/playlist?id=9")?.type, "HLS");
  assert.equal(byUrl.get("https://stream.example.org/api/playlist?id=9")?.source, "FETCH");
  assert.equal(byUrl.get("https://stream.example.org/download?id=42")?.type, "MP4");
  assert.equal(byUrl.get("https://stream.example.org/download?id=42")?.source, "FETCH");
  assert.equal(byUrl.get("https://stream.example.org/api/manifest?ep=1")?.type, "DASH");
  assert.equal(byUrl.get("https://stream.example.org/api/manifest?ep=1")?.source, "XHR");
  assert.equal(byUrl.get("https://www.ccdko80.com/get_video.php?videos=c11/EP1.mp4")?.type, "MP4");
  assert.equal(byUrl.get("https://www.ccdko80.com/get_video.php?videos=c11/EP1.mp4")?.source, "NET");

  // Detach restores original hooks and disconnects PerformanceObserver
  detach();
  assert.equal(fakeWin.fetch, origFetch);
  assert.equal(perfDisconnected, true);
});

test("attachRedirectGuard blocks external window.open and target=_blank redirects and restores hooks", async () => {
  const { attachRedirectGuard, registrableDomain } = await import("../scripts/video-explorer.js");

  assert.equal(registrableDomain("sub.example.com"), "example.com");
  assert.equal(registrableDomain("cdn.player.co.uk"), "player.co.uk");

  let clickHandler = null;
  const origOpen = () => "should-not-run";
  let anchorClicks = 0;
  class FakeAnchor {
    click() {
      anchorClicks += 1;
    }
  }

  const fakeWin = {
    location: { href: "https://watch.example.com/movie/1" },
    open: origOpen,
    HTMLAnchorElement: FakeAnchor,
    document: {
      baseURI: "https://watch.example.com/movie/1",
      addEventListener(evt, fn) {
        if (evt === "click") clickHandler = fn;
      },
      removeEventListener(evt, fn) {
        if (evt === "click" && clickHandler === fn) clickHandler = null;
      },
    },
  };

  const blocked = [];
  const detach = attachRedirectGuard(fakeWin, (url) => blocked.push(url));

  // External popup via window.open is blocked and reported
  assert.equal(fakeWin.open("https://ads.badsite.xyz/pop"), null);
  assert.deepEqual(blocked, ["https://ads.badsite.xyz/pop"]);

  // External target="_blank" click event is cancelled and reported
  let prevented = false;
  clickHandler?.({
    target: {
      closest: () => ({
        getAttribute: (k) => (k === "href" ? "https://other.site.net/offer" : k === "target" ? "_blank" : null),
      }),
    },
    preventDefault() { prevented = true; },
    stopPropagation() {},
    stopImmediatePropagation() {},
  });
  assert.equal(prevented, true);
  assert.equal(blocked[1], "https://other.site.net/offer");

  // Same-site target="_blank" link is NOT blocked
  let sameSitePrevented = false;
  clickHandler?.({
    target: {
      closest: () => ({
        getAttribute: (k) => (k === "href" ? "https://cdn.example.com/ep2" : k === "target" ? "_blank" : null),
      }),
    },
    preventDefault() { sameSitePrevented = true; },
    stopPropagation() {},
    stopImmediatePropagation() {},
  });
  assert.equal(sameSitePrevented, false);

  // Programmatic anchor.click() to external target="_blank" is blocked
  const externalAnchor = new FakeAnchor();
  externalAnchor.getAttribute = (k) => (k === "href" ? "https://popup.example.org/x" : k === "target" ? "_blank" : null);
  externalAnchor.click();
  assert.equal(anchorClicks, 0);
  assert.equal(blocked[2], "https://popup.example.org/x");

  // Cleanup restores original open & removes click listener
  detach();
  assert.equal(fakeWin.open, origOpen);
  assert.equal(clickHandler, null);
});

test("detects query-string thumb suffixes, encoded proxy HLS URLs, and protocol-relative or \\u002f script links", async () => {
  const { explorePageMedia, isDirectVideoUrl, isHlsStreamUrl } = await import("../scripts/video-explorer.js");

  const withThumb = "https://www.ccdko80.com/get_video.php?videos=c11/EP1.mp4&thumb=poster.jpg";
  const encodedProxy = "https://proxy.example.org/fetch?url=https%3A%2F%2Fcdn.example.org%2Fmaster.m3u8%3Ftoken%3Dabc";
  assert.equal(isDirectVideoUrl(withThumb), true);
  assert.equal(isDirectVideoUrl(encodedProxy), true);
  assert.equal(isHlsStreamUrl(encodedProxy), true);

  const scriptNode = {
    textContent: `
      const a = "//cdn.example.org/hls/ep2.m3u8";
      const b = "https:\\u002f\\u002fmedia.example.org\\u002fclip.mp4\\u0026hd=1";
      const c = "/videos/trailer.mp4";
    `,
  };
  const fakeDoc = {
    baseURI: "https://watch.example.org/ep/2",
    title: "Ep 2",
    querySelectorAll: (sel) => (sel === "script:not([src])" ? [scriptNode] : []),
  };
  const found = explorePageMedia(fakeDoc, null).map((x) => x.url);
  assert.equal(found.includes("https://cdn.example.org/hls/ep2.m3u8"), true);
  assert.equal(found.includes("https://media.example.org/clip.mp4&hd=1"), true);
  assert.equal(found.includes("https://watch.example.org/videos/trailer.mp4"), true);
});

test("detects multi-server data-embed attributes, lazy iframes, and AJAX server-switch payloads", async () => {
  const { explorePageMedia, attachNetworkMediaObserver } = await import("../scripts/video-explorer.js");

  const serverBtn = {
    getAttribute: (k) => (k === "data-embed" ? "https://vidtube.one/embed-99.html" : k === "title" ? "Server 1" : null),
    textContent: "Server 1",
  };
  const lazyFrame = {
    getAttribute: (k) => (k === "data-src" ? "https://some-cdn.xyz/embed-abc123.html" : null),
    src: "",
  };
  const fakeDoc = {
    baseURI: "https://dramacafe-tv1.click/watch.php?vid=a8c521110",
    title: "Watch Episode",
    querySelectorAll: (sel) => {
      if (sel.includes("[data-embed]")) return [serverBtn];
      if (sel === "iframe") return [lazyFrame];
      return [];
    },
  };
  const discovered = explorePageMedia(fakeDoc, null).map((x) => x.url);
  assert.equal(discovered.includes("https://vidtube.one/embed-99.html"), true);
  assert.equal(discovered.includes("https://some-cdn.xyz/embed-abc123.html"), true);

  // AJAX server-switch JSON payload returning an escaped HLS URL
  const origFetch = async () => ({
    url: "https://dramacafe-tv1.click/ajax/server.php",
    headers: { get: (k) => (k.toLowerCase() === "content-type" ? "application/json" : "80") },
    clone() {
      return {
        text: async () => '{"status":true,"file":"https:\\/\\/cdn.server.xyz\\/hls\\/master.m3u8?token=ok"}',
      };
    },
  });
  const fakeWin = {
    location: { href: "https://dramacafe-tv1.click/watch.php?vid=a8c521110" },
    document: { baseURI: "https://dramacafe-tv1.click/watch.php?vid=a8c521110", title: "Watch Episode" },
    fetch: origFetch,
  };
  const live = [];
  const detach = attachNetworkMediaObserver(fakeWin, (entry) => live.push(entry));
  await fakeWin.fetch("https://dramacafe-tv1.click/ajax/server.php");
  await new Promise((r) => setTimeout(r, 15));
  detach();
  assert.equal(live.some((e) => e.url === "https://cdn.server.xyz/hls/master.m3u8?token=ok" && e.type === "HLS"), true);
});

test("recognizes vkvideo and similar watch clip reel and embed URLs without false positives", async () => {
  const { isStreamCandidateUrl, classifyMediaType } = await import("../scripts/video-explorer.js");

  const supported = [
    "https://vkvideo.ru/video787385537_456272083",
    "https://vkvideo.ru/video-12345_67890?list=abc",
    "https://vk.com/video787385537_456272083",
    "https://vk.com/video_ext.php?oid=-123&id=456&hash=abc",
    "https://vk.com/feed?z=video-12345_67890",
    "https://ok.ru/video/123456789",
    "https://my.mail.ru/mail/user/video/123/456.html",
    "https://rutube.ru/video/abcdef123456/",
    "https://video.sibnet.ru/shell.php?videoid=123456",
    "https://vimeo.com/123456789",
    "https://www.dailymotion.com/video/x8abcde",
    "https://dai.ly/x8abcde",
    "https://streamable.com/abc123",
    "https://www.twitch.tv/videos/123456789",
    "https://kick.com/video/abcd-1234",
    "https://archive.org/details/big_buck_bunny",
    "https://rumble.com/v123abc-test.html",
    "https://www.bitchute.com/video/AbCdEf/",
    "https://www.bilibili.com/video/BV1xx411c7mD/",
    "https://odysee.com/@chan:a/vid:b",
    "https://www.loom.com/share/abc123def",
    "https://drive.google.com/file/d/1AbCdEf/view",
    "https://www.facebook.com/watch/?v=123456789",
    "https://www.tiktok.com/@creator/video/7123456789012345678",
    "https://www.instagram.com/reel/C12345678/",
    "https://pixeldrain.com/u/abc123",
    "https://gofile.io/d/abc123",
  ];
  for (const url of supported) {
    assert.equal(isStreamCandidateUrl(url), true, `Expected candidate: ${url}`);
    assert.equal(classifyMediaType(url), "EMBED", `Expected EMBED type: ${url}`);
  }

  assert.equal(isStreamCandidateUrl("https://vkvideo.ru/"), false);
  assert.equal(isStreamCandidateUrl("https://streamable.com/pricing"), false);
  assert.equal(isStreamCandidateUrl("https://www.facebook.com/watch/"), false);
  assert.equal(isStreamCandidateUrl("https://example.org/blog/my-video-post"), false);
});

test("extracts iframe src, canonicalizes mega.nz links with fragment key, and reads blob MSE video metadata", async () => {
  const {
    extractEmbedSrc,
    canonicalizeMediaUrl,
    isStreamCandidateUrl,
    isEmbedFrameUrl,
    explorePageMedia,
  } = await import("../scripts/video-explorer.js");

  const megaFile = "https://mega.nz/file/ZMBUVKTK#XGoF3c_Uw8aFlNMyQkK6rND5TR3Q3noogT-m3tJnw9g";
  const megaEmbed = "https://mega.nz/embed/ZMBUVKTK#XGoF3c_Uw8aFlNMyQkK6rND5TR3Q3noogT-m3tJnw9g";
  const iframeSnippet = `<iframe src="${megaEmbed}" width="640" height="360" frameborder="0" allowfullscreen></iframe>`;

  assert.equal(extractEmbedSrc(iframeSnippet), megaEmbed);
  assert.equal(canonicalizeMediaUrl(megaFile), megaEmbed);
  assert.equal(isStreamCandidateUrl(megaFile), true);
  assert.equal(isEmbedFrameUrl(megaFile), true);
  assert.equal(isEmbedFrameUrl("https://cdn.example.org/movie.mp4"), false);

  const blobVideo = {
    currentSrc: "blob:https://mega.nz/75defdc5-7613-4e8d-a786-980d0258e304",
    videoWidth: 1920,
    videoHeight: 1080,
    duration: 5400,
    getAttribute: (k) => (k === "title" ? "Mega Feature" : null),
    querySelector: () => null,
  };
  const fakeDoc = {
    baseURI: megaFile,
    title: "Mega Feature",
    querySelectorAll: (sel) => (sel === "video" ? [blobVideo] : []),
  };
  const detected = explorePageMedia(fakeDoc, null);
  assert.equal(detected.length, 1);
  assert.equal(detected[0].url, megaEmbed);
  assert.equal(detected[0].width, 1920);
  assert.equal(detected[0].height, 1080);
  assert.equal(detected[0].duration, 5400);
});


