/* Syncora — Cinema Pulse Motion & Micro-Interaction Controller
 * GPU-friendly animations:
 *  - One-shot cold-boot logo splash (< 820ms, skippable, sessionStorage-gated, reduced-motion safe)
 *  - Staggered scroll & dynamic room-card entrance observer
 *  - Subtle cursor-tracked coral light sheen on primary CTAs
 *  - Gentle live timecode pulse on the Hero Live Room Preview card
 */
(function initCinemaPulse() {
  const prefersReduced =
    typeof window !== "undefined" &&
    window.matchMedia &&
    window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  // 1. Cold-boot animated splash reveal
  function runSplash() {
    const splash = document.getElementById("cp-splash");
    if (!splash) return;

    const SEEN_KEY = "syncora_cp_splash_seen_v1";
    let alreadySeen = false;
    try {
      alreadySeen = sessionStorage.getItem(SEEN_KEY) === "1";
    } catch (_) {
      alreadySeen = false;
    }

    if (prefersReduced || alreadySeen) {
      splash.remove();
      document.documentElement.classList.add("cp-ready");
      return;
    }

    let dismissed = false;
    const dismiss = () => {
      if (dismissed) return;
      dismissed = true;
      try {
        sessionStorage.setItem(SEEN_KEY, "1");
      } catch (_) {}
      splash.classList.add("cp-splash-exit");
      document.documentElement.classList.add("cp-ready");
      window.setTimeout(() => splash.remove(), 360);
    };

    const timer = window.setTimeout(dismiss, 780);
    const skip = () => {
      window.clearTimeout(timer);
      dismiss();
    };
    splash.addEventListener("click", skip, { once: true });
    document.addEventListener("keydown", skip, { once: true });
  }

  // 2. Staggered IntersectionObserver reveals for landing sections & room cards
  function setupReveals() {
    const revealSelectors =
      ".studio-features article, .studio-step-card, .stream-card, .featured-room-banner, .studio-download .studio-actions";

    const markVisible = (el, idx) => {
      if (!el || el.classList.contains("cp-in")) return;
      const delay = Math.min(idx * 45, 220);
      el.style.setProperty("--cp-delay", `${delay}ms`);
      el.classList.add("cp-in");
    };

    if (prefersReduced || !("IntersectionObserver" in window)) {
      document.querySelectorAll(revealSelectors).forEach((el) => el.classList.add("cp-in"));
      return;
    }

    const observer = new IntersectionObserver(
      (entries) => {
        let localIdx = 0;
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            markVisible(entry.target, localIdx++);
            observer.unobserve(entry.target);
          }
        });
      },
      { rootMargin: "0px 0px -40px 0px", threshold: 0.08 }
    );

    const observeAll = (root) => {
      const nodes = root.querySelectorAll
        ? root.querySelectorAll(revealSelectors)
        : [];
      nodes.forEach((el) => {
        if (!el.classList.contains("cp-in") && !el.dataset.cpObserved) {
          el.dataset.cpObserved = "1";
          el.classList.add("cp-reveal");
          observer.observe(el);
        }
      });
    };

    observeAll(document);

    // Watch dynamic room list & featured banner updates
    const roomsRoot = document.getElementById("rooms-grid");
    const featuredRoot = document.getElementById("featured-room-slot");
    if ("MutationObserver" in window) {
      const mo = new MutationObserver(() => observeAll(document));
      if (roomsRoot) mo.observe(roomsRoot, { childList: true });
      if (featuredRoot) mo.observe(featuredRoot, { childList: true });
    }
  }

  // 3. Magnetic light sheen cursor tracking on primary Cinema Pulse buttons
  function setupSheenTracking() {
    if (prefersReduced || !window.matchMedia("(hover: hover)").matches) return;
    const selector = ".studio-primary, #nav-signin-btn, .featured-watch-btn, #open-create-btn";
    document.addEventListener(
      "pointermove",
      (ev) => {
        const target = ev.target && ev.target.closest ? ev.target.closest(selector) : null;
        if (!target) return;
        const rect = target.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return;
        const x = ((ev.clientX - rect.left) / rect.width) * 100;
        const y = ((ev.clientY - rect.top) / rect.height) * 100;
        target.style.setProperty("--mx", `${x.toFixed(1)}%`);
        target.style.setProperty("--my", `${y.toFixed(1)}%`);
      },
      { passive: true }
    );
  }

  // 4. Subtle live preview timer inside the Hero Live Room card
  function setupHeroPreviewClock() {
    const timeEl = document.getElementById("cp-preview-time");
    const barEl = document.getElementById("cp-preview-fill");
    if (!timeEl || !barEl || prefersReduced) return;

    const total = 152; // 02:32 preview loop
    let seconds = 42;
    const fmt = (s) => {
      const m = Math.floor(s / 60);
      const r = s % 60;
      return `${String(m).padStart(2, "0")}:${String(r).padStart(2, "0")}`;
    };

    const tick = () => {
      if (document.hidden) return;
      seconds = (seconds + 1) % total;
      timeEl.textContent = `${fmt(seconds)} / 02:32`;
      barEl.style.transform = `scaleX(${(seconds / total).toFixed(4)})`;
    };
    tick();
    window.setInterval(tick, 1000);
  }

  runSplash();
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      setupReveals();
      setupSheenTracking();
      setupHeroPreviewClock();
    });
  } else {
    setupReveals();
    setupSheenTracking();
    setupHeroPreviewClock();
  }
})();
