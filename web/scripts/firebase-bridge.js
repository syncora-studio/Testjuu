// Resilient, lazy-loaded Firebase bridge so offline or blocked CDN states
// never prevent the PhaseSync web shell from booting and showing recovery UI.
import { FIREBASE_CONFIG } from "../config.js";

const FIREBASE_SDK_VERSION = "11.6.1";
const SDK_BASE = `https://www.gstatic.com/firebasejs/${FIREBASE_SDK_VERSION}`;
const LOAD_TIMEOUT_MS = 10000;

let cachedServices = null;
let inflightPromise = null;

function withTimeout(promise, label) {
  let timerId = null;
  const timeout = new Promise((_, reject) => {
    timerId = setTimeout(() => {
      reject(new Error(`Timed out loading ${label}. Check your internet connection.`));
    }, LOAD_TIMEOUT_MS);
  });
  return Promise.race([promise, timeout]).finally(() => {
    if (timerId !== null) clearTimeout(timerId);
  });
}

export function isMobileOrEmbeddedBrowser() {
  const ua = String(navigator.userAgent || "");
  const isTouchSmall = window.matchMedia?.("(pointer: coarse)")?.matches && window.innerWidth <= 900;
  const isMobileUa = /Android|iPhone|iPad|iPod|Mobile|Opera Mini|IEMobile/i.test(ua);
  const isInAppWebView = /FBAN|FBAV|Instagram|Line|MicroMessenger|Twitter|Snapchat|TikTok|wv\b/i.test(ua);
  const isStandalone = window.matchMedia?.("(display-mode: standalone)")?.matches || window.navigator.standalone === true;
  return {
    isMobile: isMobileUa || isTouchSmall,
    isInAppWebView,
    isStandalone,
    preferRedirect: isInAppWebView || isStandalone || /iPhone|iPad|iPod/i.test(ua),
  };
}

export function isPopupFallbackError(err) {
  const code = String(err?.code || "").toLowerCase();
  return (
    code === "auth/popup-blocked" ||
    code === "auth/operation-not-supported-in-this-environment" ||
    code === "auth/web-storage-unsupported" ||
    code === "auth/cancelled-popup-request" ||
    code === "auth/internal-error"
  );
}

export async function loadFirebaseServices() {
  if (typeof window !== "undefined" && window.__SYNCORA_FIREBASE_SERVICES__) {
    return window.__SYNCORA_FIREBASE_SERVICES__;
  }
  if (cachedServices) return cachedServices;
  if (inflightPromise) return inflightPromise;

  inflightPromise = withTimeout(
    Promise.all([
      import(`${SDK_BASE}/firebase-app.js`),
      import(`${SDK_BASE}/firebase-auth.js`),
      import(`${SDK_BASE}/firebase-firestore.js`),
    ]),
    "Firebase SDK"
  )
    .then(async ([appMod, authMod, fsMod]) => {
      const app = appMod.initializeApp({
        apiKey: FIREBASE_CONFIG.apiKey,
        authDomain: FIREBASE_CONFIG.authDomain,
        projectId: FIREBASE_CONFIG.projectId,
        storageBucket: FIREBASE_CONFIG.storageBucket,
        messagingSenderId: FIREBASE_CONFIG.messagingSenderId,
      });
      if (FIREBASE_CONFIG.appCheckSiteKey) {
        try {
          const acMod = await import(`${SDK_BASE}/firebase-appcheck.js`);
          acMod.initializeAppCheck(app, {
            provider: new acMod.ReCaptchaV3Provider(FIREBASE_CONFIG.appCheckSiteKey),
            isTokenAutoRefreshEnabled: true,
          });
        } catch (acErr) {
          console.warn("Firebase App Check initialization skipped:", acErr);
        }
      }
      const auth = authMod.getAuth(app);
      const db = fsMod.getFirestore(app, FIREBASE_CONFIG.databaseId);

      cachedServices = {
        app,
        auth,
        db,
        authApi: {
          GoogleAuthProvider: authMod.GoogleAuthProvider,
          onAuthStateChanged: authMod.onAuthStateChanged,
          signInWithPopup: authMod.signInWithPopup,
          signInWithRedirect: authMod.signInWithRedirect,
          getRedirectResult: authMod.getRedirectResult,
          signOut: authMod.signOut,
        },
        fsApi: {
          addDoc: fsMod.addDoc,
          arrayUnion: fsMod.arrayUnion,
          collection: fsMod.collection,
          deleteDoc: fsMod.deleteDoc,
          doc: fsMod.doc,
          getDoc: fsMod.getDoc,
          limitToLast: fsMod.limitToLast,
          onSnapshot: fsMod.onSnapshot,
          orderBy: fsMod.orderBy,
          query: fsMod.query,
          serverTimestamp: fsMod.serverTimestamp,
          setDoc: fsMod.setDoc,
          updateDoc: fsMod.updateDoc,
          where: fsMod.where,
        },
      };
      return cachedServices;
    })
    .catch((err) => {
      inflightPromise = null;
      throw err;
    });

  return inflightPromise;
}
