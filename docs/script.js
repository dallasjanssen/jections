(() => {
  "use strict";

  const liveStatus = document.getElementById("live-status");
  function announce(message) {
    if (!liveStatus) return;
    liveStatus.textContent = "";
    requestAnimationFrame(() => {
      liveStatus.textContent = message;
    });
  }

  /* Color scheme toggle (two-state override following system default) */
  const metaColorScheme = document.querySelector('meta[name="color-scheme"]');
  const themeToggle = document.getElementById("theme-toggle");
  const systemDarkQuery = window.matchMedia("(prefers-color-scheme: dark)");

  function getStoredScheme() {
    try {
      const value = localStorage.getItem("color-scheme");
      return value === "light" || value === "dark" ? value : null;
    } catch {
      return null;
    }
  }

  function applyScheme(value) {
    if (!metaColorScheme) return;
    metaColorScheme.content = value === "light" || value === "dark" ? value : "light dark";
  }

  if (themeToggle && metaColorScheme) {
    themeToggle.addEventListener("click", () => {
      const stored = getStoredScheme();
      const systemScheme = systemDarkQuery.matches ? "dark" : "light";
      const currentRendered = stored ?? systemScheme;
      const target = currentRendered === "dark" ? "light" : "dark";

      try {
        if (target === systemScheme) {
          localStorage.removeItem("color-scheme");
          applyScheme(null);
          announce(`Theme set to follow system (${systemScheme}).`);
        } else {
          localStorage.setItem("color-scheme", target);
          applyScheme(target);
          announce(`Switched to ${target} theme.`);
        }
      } catch {
        applyScheme(target);
      }
    });

    window.addEventListener("storage", (event) => {
      if (event.key === "color-scheme") {
        applyScheme(event.newValue);
      }
    });
  }

  /* Feature explorer tabs (click + arrow/Home/End keys) */
  const tabs = Array.from(document.querySelectorAll('.feature-tab[role="tab"]'));

  function activateTab(tab, focusTab = false) {
    tabs.forEach((t) => {
      const isSelected = t === tab;
      t.setAttribute("aria-selected", String(isSelected));
      t.classList.toggle("is-active", isSelected);
      t.tabIndex = isSelected ? 0 : -1;

      const panelId = t.getAttribute("aria-controls");
      const panel = panelId ? document.getElementById(panelId) : null;
      if (panel) {
        panel.hidden = !isSelected;
        panel.classList.toggle("is-active", isSelected);
      }
    });

    if (focusTab) tab.focus();
  }

  tabs.forEach((tab, index) => {
    tab.addEventListener("click", () => activateTab(tab));

    tab.addEventListener("keydown", (event) => {
      let nextIndex = null;
      if (event.key === "ArrowRight") nextIndex = (index + 1) % tabs.length;
      else if (event.key === "ArrowLeft") nextIndex = (index - 1 + tabs.length) % tabs.length;
      else if (event.key === "Home") nextIndex = 0;
      else if (event.key === "End") nextIndex = tabs.length - 1;

      if (nextIndex !== null) {
        event.preventDefault();
        activateTab(tabs[nextIndex], true);
      }
    });
  });

  /* Copy-to-clipboard buttons */
  document.querySelectorAll(".copy-btn[data-copy]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const text = btn.getAttribute("data-copy") || "";
      try {
        await navigator.clipboard.writeText(text);
        const original = btn.textContent;
        btn.textContent = "Copied";
        btn.classList.add("is-copied");
        announce("Copied to clipboard.");
        window.setTimeout(() => {
          btn.textContent = original;
          btn.classList.remove("is-copied");
        }, 1800);
      } catch {
        announce("Could not copy automatically. Please select and copy the text.");
      }
    });
  });

  /* Native <dialog> lightbox */
  const lightbox = document.getElementById("lightbox");
  const lightboxImg = document.getElementById("lightbox-img");
  const lightboxCaption = document.getElementById("lightbox-caption");
  const lightboxClose = document.getElementById("lightbox-close");

  if (lightbox && lightboxImg && lightboxCaption && typeof lightbox.showModal === "function") {
    document.querySelectorAll(".gallery-card[data-full]").forEach((card) => {
      card.addEventListener("click", () => {
        const src = card.getAttribute("data-full");
        const caption = card.getAttribute("data-caption") || "";
        const thumb = card.querySelector("img");
        lightboxImg.src = src;
        lightboxImg.alt = thumb ? thumb.alt : caption;
        lightboxCaption.textContent = caption;
        lightbox.showModal();
      });
    });

    if (lightboxClose) {
      lightboxClose.addEventListener("click", () => lightbox.close());
    }

    lightbox.addEventListener("click", (event) => {
      if (event.target === lightbox) {
        lightbox.close();
      }
    });
  }
})();
