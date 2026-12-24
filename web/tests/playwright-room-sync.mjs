import http from "node:http";
import assert from "node:assert/strict";
import { readFile, stat } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const WEB_ROOT = path.resolve(__dirname, "..");

async function loadPlaywright() {
  const candidates = [
    process.env.PLAYWRIGHT_MODULE,
    "playwright",
    "/tmp/pw-test/node_modules/playwright/index.mjs",
  ].filter(Boolean);
  for (const spec of candidates) {
    try {
      const target = spec.startsWith("/") ? pathToFileURL(spec).href : spec;
      return await import(target);
    } catch {}
  }
  throw new Error(
    "Playwright is not available. Install playwright or set PLAYWRIGHT_MODULE."
  );
}

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".webp": "image/webp",
  ".mp4": "video/mp4",
  ".m3u8": "application/vnd.apple.mpegurl",
  ".ts": "video/mp2t",
  ".md": "text/markdown; charset=utf-8",
};

function startWebServer() {
  const server = http.createServer(async (req, res) => {
    try {
      const urlPath = decodeURIComponent((req.url || "/").split("?")[0]);
      const rel = urlPath === "/" ? "index.html" : urlPath.replace(/^\/+/, "");
      let filePath = path.resolve(WEB_ROOT, rel);
      if (!filePath.startsWith(WEB_ROOT)) {
        res.writeHead(403).end("Forbidden");
        return;
      }
      let info = await stat(filePath).catch(() => null);
      if (info?.isDirectory()) {
        filePath = path.join(filePath, "index.html");
        info = await stat(filePath).catch(() => null);
      }
      if (!info || !info.isFile()) {
        res.writeHead(404).end("Not found");
        return;
      }
      const ext = path.extname(filePath).toLowerCase();
      const mime = MIME_TYPES[ext] || "application/octet-stream";
      const data = await readFile(filePath);
      const range = req.headers.range;
      if (range && /^bytes=\d+-\d*$/.test(range)) {
        const [startStr, endStr] = range.replace("bytes=", "").split("-");
        const start = Number(startStr);
        const end = endStr ? Math.min(data.length - 1, Number(endStr)) : data.length - 1;
        res.writeHead(206, {
          "Content-Type": mime,
          "Content-Range": `bytes ${start}-${end}/${data.length}`,
          "Accept-Ranges": "bytes",
          "Content-Length": end - start + 1,
        });
        res.end(data.subarray(start, end + 1));
        return;
      }
      res.writeHead(200, {
        "Content-Type": mime,
        "Accept-Ranges": "bytes",
        "Content-Length": data.length,
      });
      res.end(data);
    } catch (err) {
      res.writeHead(500).end(String(err));
    }
  });

  return new Promise((resolve) => {
    server.listen(0, "127.0.0.1", () => {
      const addr = server.address();
      resolve({ server, baseUrl: `http://127.0.0.1:${addr.port}` });
    });
  });
}

function createFirestoreHub() {
  const docs = new Map();
  const subs = new Map();
  let autoId = 0;

  function deepCloneWithTimestamps(val, nowMs) {
    if (val === null || val === undefined || typeof val !== "object") return val;
    if (val.__type === "serverTimestamp") return { __syncoraTs: nowMs };
    if (Array.isArray(val)) return val.map((item) => deepCloneWithTimestamps(item, nowMs));
    const out = {};
    for (const [k, v] of Object.entries(val)) {
      out[k] = deepCloneWithTimestamps(v, nowMs);
    }
    return out;
  }

  function applyPatch(existing, patch, merge = false) {
    const nowMs = Date.now();
    const base = merge && existing ? { ...existing } : {};
    for (const [k, v] of Object.entries(patch || {})) {
      if (v && typeof v === "object" && v.__type === "arrayUnion") {
        const cur = Array.isArray(base[k]) ? [...base[k]] : [];
        for (const item of v.vals || []) {
          if (!cur.includes(item)) cur.push(item);
        }
        base[k] = cur;
      } else {
        base[k] = deepCloneWithTimestamps(v, nowMs);
      }
    }
    return base;
  }

  function toSortValue(v) {
    if (v && typeof v === "object" && typeof v.__syncoraTs === "number") return v.__syncoraTs;
    return v ?? 0;
  }

  function matchWhere(docData, c) {
    const val = docData?.[c.field];
    if (c.op === "==") return val === c.value;
    if (c.op === "array-contains") return Array.isArray(val) && val.includes(c.value);
    return true;
  }

  function evaluateTarget(target) {
    if (target.__type === "doc") {
      const data = docs.get(target.path);
      return {
        kind: "doc",
        id: target.path.split("/").pop(),
        exists: Boolean(data),
        data: data ? { ...data } : null,
      };
    }
    const colPath = target.path;
    const prefix = `${colPath}/`;
    const depth = colPath.split("/").length + 1;
    let items = [];
    for (const [p, data] of docs.entries()) {
      if (!p.startsWith(prefix)) continue;
      if (p.split("/").length !== depth) continue;
      items.push({ id: p.split("/").pop(), data: { ...data } });
    }
    const constraints = target.constraints || [];
    for (const c of constraints) {
      if (c.__type === "where") {
        items = items.filter((it) => matchWhere(it.data, c));
      }
    }
    for (const c of constraints) {
      if (c.__type === "orderBy") {
        const dir = c.dir === "desc" ? -1 : 1;
        items.sort((a, b) => {
          const av = toSortValue(a.data[c.field]);
          const bv = toSortValue(b.data[c.field]);
          return av < bv ? -dir : av > bv ? dir : 0;
        });
      }
    }
    for (const c of constraints) {
      if (c.__type === "limitToLast") {
        items = items.slice(-Math.max(0, Number(c.n) || 0));
      }
    }
    return { kind: "query", docs: items };
  }

  function notifyAll() {
    for (const sub of subs.values()) {
      const payload = evaluateTarget(sub.target);
      sub.notify(payload);
    }
  }

  return {
    seedDoc(docPath, data) {
      docs.set(docPath, deepCloneWithTimestamps(data, Date.now()));
    },
    getDocData(docPath) {
      return docs.get(docPath) || null;
    },
    async handleRpc(op, args, notifyFn) {
      if (op === "getDoc") {
        return evaluateTarget(args.ref);
      }
      if (op === "setDoc") {
        const prev = docs.get(args.ref.path);
        docs.set(args.ref.path, applyPatch(prev, args.data, Boolean(args.opts?.merge)));
        notifyAll();
        return null;
      }
      if (op === "updateDoc") {
        const prev = docs.get(args.ref.path);
        if (!prev) throw new Error(`Document not found: ${args.ref.path}`);
        docs.set(args.ref.path, applyPatch(prev, args.data, true));
        notifyAll();
        return null;
      }
      if (op === "addDoc") {
        const id = `auto_${++autoId}`;
        const docPath = `${args.colRef.path}/${id}`;
        docs.set(docPath, applyPatch(null, args.data, false));
        notifyAll();
        return id;
      }
      if (op === "deleteDoc") {
        docs.delete(args.ref.path);
        notifyAll();
        return null;
      }
      if (op === "subscribe") {
        subs.set(args.subId, { target: args.target, notify: notifyFn });
        return evaluateTarget(args.target);
      }
      if (op === "unsubscribe") {
        subs.delete(args.subId);
        return null;
      }
      throw new Error(`Unsupported RPC op: ${op}`);
    },
  };
}

function buildPageInitScript(user) {
  return ({ userObj }) => {
    const callbacks = new Map();
    let nextSubId = 1;

    function hydrateTimestamps(val) {
      if (val === null || val === undefined || typeof val !== "object") return val;
      if (typeof val.__syncoraTs === "number") {
        const ms = val.__syncoraTs;
        return { toMillis: () => ms };
      }
      if (Array.isArray(val)) return val.map(hydrateTimestamps);
      const out = {};
      for (const [k, v] of Object.entries(val)) {
        out[k] = hydrateTimestamps(v);
      }
      return out;
    }

    function toSnapshot(raw) {
      if (raw.kind === "doc") {
        const dataObj = raw.data ? hydrateTimestamps(raw.data) : undefined;
        return {
          id: raw.id,
          metadata: { hasPendingWrites: false },
          exists: () => Boolean(raw.exists),
          data: () => dataObj,
        };
      }
      return {
        metadata: { hasPendingWrites: false },
        docs: (raw.docs || []).map((d) => {
          const dataObj = hydrateTimestamps(d.data);
          return {
            id: d.id,
            exists: () => true,
            data: () => dataObj,
          };
        }),
      };
    }

    window.__syncoraDispatchSnapshot = (subId, rawPayload) => {
      const cb = callbacks.get(subId);
      if (cb) cb(toSnapshot(rawPayload));
    };

    const joinPath = (base, segs) => [base, ...segs].filter(Boolean).join("/");
    const refOrQuery = (arg, segs) => {
      if (typeof arg === "string") return joinPath(arg, segs);
      if (arg && typeof arg.path === "string") return joinPath(arg.path, segs);
      return joinPath("", segs);
    };

    const auth = { currentUser: userObj };
    const authListeners = new Set();

    window.__SYNCORA_FIREBASE_SERVICES__ = {
      app: { name: "playwright-test" },
      auth,
      db: { __type: "db" },
      authApi: {
        GoogleAuthProvider: class {
          setCustomParameters() {}
        },
        onAuthStateChanged(_auth, fn) {
          authListeners.add(fn);
          queueMicrotask(() => fn(auth.currentUser));
          return () => authListeners.delete(fn);
        },
        async signInWithPopup() { return { user: auth.currentUser }; },
        async signInWithRedirect() {},
        async getRedirectResult() { return null; },
        async signOut() {
          auth.currentUser = null;
          for (const fn of authListeners) fn(null);
        },
      },
      fsApi: {
        doc(parent, ...segs) {
          return { __type: "doc", path: refOrQuery(parent, segs) };
        },
        collection(parent, ...segs) {
          return { __type: "collection", path: refOrQuery(parent, segs) };
        },
        query(colRef, ...constraints) {
          return {
            __type: "query",
            path: colRef.path,
            constraints: constraints.filter(Boolean),
          };
        },
        where(field, op, value) {
          return { __type: "where", field, op, value };
        },
        orderBy(field, dir = "asc") {
          return { __type: "orderBy", field, dir };
        },
        limitToLast(n) {
          return { __type: "limitToLast", n };
        },
        serverTimestamp() {
          return { __type: "serverTimestamp" };
        },
        arrayUnion(...vals) {
          return { __type: "arrayUnion", vals };
        },
        async getDoc(ref) {
          const raw = await window.__syncoraRpc("getDoc", { ref });
          return toSnapshot(raw);
        },
        async setDoc(ref, data, opts) {
          await window.__syncoraRpc("setDoc", { ref, data, opts });
        },
        async updateDoc(ref, data) {
          await window.__syncoraRpc("updateDoc", { ref, data });
        },
        async addDoc(colRef, data) {
          const id = await window.__syncoraRpc("addDoc", { colRef, data });
          return { __type: "doc", path: `${colRef.path}/${id}`, id };
        },
        async deleteDoc(ref) {
          await window.__syncoraRpc("deleteDoc", { ref });
        },
        onSnapshot(target, onNext) {
          const subId = `sub_${nextSubId++}`;
          callbacks.set(subId, onNext);
          window.__syncoraRpc("subscribe", { subId, target }).then((initial) => {
            if (callbacks.has(subId) && initial) {
              onNext(toSnapshot(initial));
            }
          });
          return () => {
            callbacks.delete(subId);
            window.__syncoraRpc("unsubscribe", { subId });
          };
        },
      },
    };
  };
}

async function createRoomClient(browser, hub, baseUrl, user, roomCode) {
  const context = await browser.newContext();
  const page = await context.newPage();
  const pageErrors = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));

  await page.exposeFunction("__syncoraRpc", async (op, args) => {
    return hub.handleRpc(op, args, (payload) => {
      page.evaluate(
        ({ id, data }) => window.__syncoraDispatchSnapshot?.(id, data),
        { id: args.subId, data: payload }
      ).catch(() => {});
    });
  });

  await page.addInitScript(buildPageInitScript(user), { userObj: user });
  await page.goto(`${baseUrl}/?room=${roomCode}`, { waitUntil: "domcontentloaded" });
  await page.waitForSelector("#room-view:not(.hidden)", { timeout: 15000 });
  await page.waitForFunction(
    () => {
      const vid = document.getElementById("native-video");
      return Boolean(vid && !vid.classList.contains("hidden") && vid.readyState >= 1);
    },
    null,
    { timeout: 15000 }
  );
  return { context, page, pageErrors };
}

async function main() {
  const { chromium } = await loadPlaywright();
  const { server, baseUrl } = await startWebServer();
  const browser = await chromium.launch({
    headless: true,
    args: ["--autoplay-policy=no-user-gesture-required"],
  });

  const hub = createFirestoreHub();
  const roomCode = "SYNC01";
  const hostUser = { uid: "host-1", displayName: "Host Viewer", photoURL: "" };
  const peerUser = { uid: "peer-1", displayName: "Peer Viewer", photoURL: "" };

  hub.seedDoc(`users/${hostUser.uid}`, {
    userId: hostUser.uid,
    displayName: hostUser.displayName,
    profileCompleted: true,
    username: "hostviewer",
    friendCode: "HOST01",
  });
  hub.seedDoc(`users/${peerUser.uid}`, {
    userId: peerUser.uid,
    displayName: peerUser.displayName,
    profileCompleted: true,
    username: "peerviewer",
    friendCode: "PEER01",
  });
  hub.seedDoc(`rooms/${roomCode}`, {
    hostUid: hostUser.uid,
    title: "Playwright Sync Room",
    memberUids: [hostUser.uid],
    mediaUrl: `${baseUrl}/lab/media/test-a.mp4`,
    mediaTitle: "Local Test MP4",
    mediaType: "DIRECT",
    youtubeId: "",
    posterUrl: "",
    playing: false,
    positionMs: 0,
    playbackRate: 1.0,
    syncSeq: 1,
    stateUpdatedBy: hostUser.uid,
    stateUpdatedAt: { __type: "serverTimestamp" },
    createdAt: { __type: "serverTimestamp" },
    updatedAt: { __type: "serverTimestamp" },
  });

  let hostClient = null;
  let peerClient = null;
  try {
    hostClient = await createRoomClient(browser, hub, baseUrl, hostUser, roomCode);
    peerClient = await createRoomClient(browser, hub, baseUrl, peerUser, roomCode);

    // 1. Trigger Play on Host and verify Peer receives playing=true and advances time.
    await hostClient.page.click("#play-pause-btn");
    await peerClient.page.waitForFunction(
      () => {
        const vid = document.getElementById("native-video");
        return Boolean(vid && !vid.paused && vid.currentTime > 0.05);
      },
      null,
      { timeout: 10000 }
    );
    const roomAfterPlay = hub.getDocData(`rooms/${roomCode}`);
    assert.equal(roomAfterPlay.playing, true, "Room document should broadcast playing=true");

    // 2. Trigger Pause on Host and verify Peer receives playing=false and pauses video.
    await hostClient.page.click("#play-pause-btn");
    await peerClient.page.waitForFunction(
      () => {
        const vid = document.getElementById("native-video");
        return Boolean(vid && vid.paused);
      },
      null,
      { timeout: 10000 }
    );
    const roomAfterPause = hub.getDocData(`rooms/${roomCode}`);
    assert.equal(roomAfterPause.playing, false, "Room document should broadcast playing=false");

    assert.deepEqual(hostClient.pageErrors, [], `Host page errors: ${hostClient.pageErrors}`);
    assert.deepEqual(peerClient.pageErrors, [], `Peer page errors: ${peerClient.pageErrors}`);
    console.log("PASS: Two-browser Playwright room play/pause sync verified.");
  } finally {
    await hostClient?.context.close().catch(() => {});
    await peerClient?.context.close().catch(() => {});
    await browser.close().catch(() => {});
    server.close();
  }
}

main().catch((err) => {
  console.error("FAIL:", err);
  process.exit(1);
});
