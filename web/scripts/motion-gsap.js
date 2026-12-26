/* Syncora — Unified GSAP Motion Controller
 * Discipline:
 *  - Single refined curve: power3.out (no bounce, no elastic overshoot)
 *  - Strictly GPU transform / opacity (no layout animation, no glowing blobs)
 *  - Instant bypass under prefers-reduced-motion: reduce
 *  - Graceful no-op fallback if GSAP CDN is unavailable
 *  - Automatic TV / Leanback detection (?tv=1 or Smart TV UA) + resize refresh
 */
(function initSyncoraMotion() {
  const prefersReduced =
    typeof window !== "undefined" &&
    window.matchMedia &&
    window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  // Detect TV / 10-foot viewing environment
  function detectTvMode() {
    try {
      const params = new URLSearchParams(window.location.search || "");
      const ua = String(navigator.userAgent || "");
      const isTv =
        params.get("tv") === "1" ||
        /\b(AndroidTV|GoogleTV|SmartTV|SMART-TV|BRAVIA|AFTB|AFTS|AFTM|Tizen|Web0S|WebOS|AppleTV|Xbox|PlayStation)\b/i.test(ua);
      if (isTv) {
        document.documentElement.dataset.tvMode = "true";
      }
    } catch (_) {}
  }

  // 1. Minimal one-shot boot mark (< 420ms, skippable, session-gated)
  function runBootMark() {
    const boot = document.getElementById("ds-boot");
    if (!boot) return;

    const SEEN_KEY = "syncora_boot_seen_v2";
    let seen = false;
    try {
      seen = sessionStorage.getItem(SEEN_KEY) === "1";
    } catch (_) {
      seen = false;
    }

    if (prefersReduced || seen) {
      boot.remove();
      document.documentElement.classList.add("ds-ready");
      return;
    }

    let closed = false;
    const close = () => {
      if (closed) return;
      closed = true;
      try {
        sessionStorage.setItem(SEEN_KEY, "1");
      } catch (_) {}
      document.documentElement.classList.add("ds-ready");
      if (window.gsap) {
        window.gsap.to(boot, {
          opacity: 0,
          duration: 0.24,
          ease: "power2.out",
          onComplete: () => boot.remove(),
        });
      } else {
        boot.style.transition = "opacity 220ms ease";
        boot.style.opacity = "0";
        window.setTimeout(() => boot.remove(), 230);
      }
    };

    if (window.gsap) {
      window.gsap.fromTo(
        boot.querySelector(".ds-boot-inner"),
        { opacity: 0, y: 6, scale: 0.96 },
        { opacity: 1, y: 0, scale: 1, duration: 0.28, ease: "power3.out" }
      );
    }

    const timer = window.setTimeout(close, 420);
    const skip = () => {
      window.clearTimeout(timer);
      close();
    };
    boot.addEventListener("click", skip, { once: true });
    document.addEventListener("keydown", skip, { once: true });
  }

  // 2. Hero & ScrollTrigger choreography
  function setupGsapChoreography() {
    if (prefersReduced || !window.gsap) return;
    const gsap = window.gsap;
    if (window.ScrollTrigger) {
      gsap.registerPlugin(window.ScrollTrigger);
    }

    // Hero entrance — clean, short, transform + opacity only
    const heroItems = document.querySelectorAll(
      "#auth-view .studio-hero-copy > *, #auth-view .cp-live-preview"
    );
    if (heroItems.length) {
      gsap.from(heroItems, {
        opacity: 0,
        y: 16,
        duration: 0.56,
        stagger: 0.06,
        ease: "power3.out",
        clearProps: "transform,opacity",
      });
    }

    // Section card reveals with ScrollTrigger (or direct fade if plugin missing)
    const sectionGroups = [
      { parent: "#features", items: "#features .studio-features article" },
      { parent: "#experience", items: "#experience .studio-step-card" },
      { parent: "#download", items: "#download .studio-section-heading, #download .studio-actions" },
    ];

    sectionGroups.forEach(({ parent, items }) => {
      const container = document.querySelector(parent);
      const nodes = document.querySelectorAll(items);
      if (!container || !nodes.length) return;

      if (window.ScrollTrigger) {
        gsap.from(nodes, {
          opacity: 0,
          y: 18,
          duration: 0.52,
          stagger: 0.07,
          ease: "power3.out",
          clearProps: "transform,opacity",
          scrollTrigger: {
            trigger: container,
            start: "top 84%",
            once: true,
          },
        });
      }
    });

    // Subtle entrance when dynamic cards are rendered inside lobby panes
    const observeLists = ["rooms-grid", "featured-room-slot", "lobby-library-grid", "friends-list", "history-list"];
    if ("MutationObserver" in window) {
      const mo = new MutationObserver((mutations) => {
        const added = [];
        mutations.forEach((m) => {
          m.addedNodes.forEach((n) => {
            if (n.nodeType === 1 && !n.dataset.dsAnimated) {
              n.dataset.dsAnimated = "1";
              added.push(n);
            }
          });
        });
        if (added.length) {
          gsap.from(added.slice(0, 12), {
            opacity: 0,
            y: 12,
            duration: 0.34,
            stagger: 0.035,
            ease: "power3.out",
            clearProps: "transform,opacity",
          });
        }
      });
      observeLists.forEach((id) => {
        const el = document.getElementById(id);
        if (el) mo.observe(el, { childList: true });
      });
    }

    // Crisp modal open transition when .hidden is removed
    if ("MutationObserver" in window) {
      const modalObserver = new MutationObserver((mutations) => {
        mutations.forEach((m) => {
          if (m.type !== "attributes" || m.attributeName !== "class") return;
          const backdrop = m.target;
          if (!backdrop.classList.contains("hidden") && backdrop.classList.contains("modal-backdrop")) {
            const card = backdrop.querySelector(".modal-card");
            gsap.fromTo(
              backdrop,
              { opacity: 0 },
              { opacity: 1, duration: 0.18, ease: "power2.out", clearProps: "opacity" }
            );
            if (card) {
              gsap.fromTo(
                card,
                { opacity: 0, y: 12, scale: 0.985 },
                { opacity: 1, y: 0, scale: 1, duration: 0.24, ease: "power3.out", clearProps: "transform,opacity" }
              );
            }
          }
        });
      });
      document.querySelectorAll(".modal-backdrop").forEach((el) => {
        modalObserver.observe(el, { attributes: true, attributeFilter: ["class"] });
      });
    }

    // Smooth resize / orientation / foldable resolution refresh
    let resizeTimer = null;
    window.addEventListener(
      "resize",
      () => {
        if (!window.ScrollTrigger) return;
        window.clearTimeout(resizeTimer);
        resizeTimer = window.setTimeout(() => window.ScrollTrigger.refresh(), 160);
      },
      { passive: true }
    );
  }

  // 3. Subtle live preview clock inside the Hero screening frame
  function setupHeroPreviewClock() {
    const timeEl = document.getElementById("cp-preview-time");
    const barEl = document.getElementById("cp-preview-fill");
    if (!timeEl || !barEl) return;

    const total = 152; // 02:32 preview loop
    let seconds = 42;
    const fmt = (s) => {
      const m = Math.floor(s / 60);
      const r = s % 60;
      return `${String(m).padStart(2, "0")}:${String(r).padStart(2, "0")}`;
    };

    const render = () => {
      timeEl.textContent = `${fmt(seconds)} / 02:32`;
      barEl.style.transform = `scaleX(${(seconds / total).toFixed(4)})`;
    };
    render();
    if (prefersReduced) return;

    window.setInterval(() => {
      if (document.hidden) return;
      seconds = (seconds + 1) % total;
      render();
    }, 1000);
  }

  detectTvMode();

  const start = () => {
    runBootMark();
    setupGsapChoreography();
    setupHeroPreviewClock();
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", start);
  } else {
    start();
  }
})();
