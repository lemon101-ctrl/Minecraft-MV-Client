// MV Client website. No analytics, no cookies, no third-party requests.
// The only thing ever stored is the language you pick yourself (localStorage, on your device).
(() => {
  const LANGS = ["en", "it", "ar", "es", "fr", "de", "pt", "ru", "tr", "pl", "zh", "ja", "ko"];
  const NAMES = { en: "English", it: "Italiano", ar: "العربية", es: "Español", fr: "Français", de: "Deutsch", pt: "Português", ru: "Русский", tr: "Türkçe", pl: "Polski", zh: "简体中文", ja: "日本語", ko: "한국어" };
  const REL = "https://github.com/lemon101-ctrl/Minecraft-MV-Client/releases/latest/download/";
  const OS = detectOS();
  let dict = null;

  function detectOS() {
    const p = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || navigator.userAgent;
    if (/win/i.test(p)) return { key: "windows", name: "Windows", file: "MV-Client-Windows-x64-Setup.exe" };
    if (/mac|iphone|ipad/i.test(p)) return { key: "mac", name: "macOS", file: "MV-Client-macOS-AppleSilicon.dmg" };
    if (/linux|x11/i.test(p) && !/android/i.test(navigator.userAgent)) return { key: "linux", name: "Linux", file: "MV-Client-Linux-x86_64.AppImage" };
    return null; // phones and tablets: show all options
  }

  function pickLang() {
    const q = new URLSearchParams(location.search).get("lang");
    if (q && LANGS.includes(q)) return q;
    try {
      const saved = localStorage.getItem("mv-lang");
      if (saved && LANGS.includes(saved)) return saved;
    } catch (_) {}
    for (const l of navigator.languages || [navigator.language]) {
      const base = (l || "").toLowerCase().split("-")[0];
      if (LANGS.includes(base)) return base;
    }
    return "en";
  }

  function t(key, vars) {
    let s = (dict && dict[key]) || key;
    if (vars) for (const k in vars) s = s.split("{" + k + "}").join(vars[k]);
    return s;
  }

  async function setLang(code) {
    try {
      const res = await fetch("i18n/" + code + ".json", { cache: "force-cache" });
      dict = await res.json();
    } catch (_) {
      return;
    }
    document.documentElement.lang = code;
    document.documentElement.dir = code === "ar" ? "rtl" : "ltr";
    document.querySelectorAll("[data-i18n]").forEach((el) => (el.textContent = t(el.dataset.i18n)));
    document.querySelectorAll("[data-i18n-alt]").forEach((el) => (el.alt = t(el.dataset.i18nAlt)));
    document.querySelectorAll("[data-i18n-content]").forEach((el) => el.setAttribute("content", t(el.dataset.i18nContent)));
    document.title = t("meta.title");
    updateCTA();
  }

  function updateCTA() {
    const label = document.getElementById("cta-label");
    const btn = document.getElementById("cta-main");
    if (OS) {
      label.textContent = t("hero.cta", { os: OS.name });
      btn.href = REL + OS.file;
    } else {
      label.textContent = t("hero.cta_generic");
      btn.href = "#download";
    }
  }

  // language picker
  const sel = document.getElementById("lang");
  sel.innerHTML = LANGS.map((c) => `<option value="${c}">${NAMES[c]}</option>`).join("");
  const initial = pickLang();
  sel.value = initial;
  sel.addEventListener("change", () => {
    try { localStorage.setItem("mv-lang", sel.value); } catch (_) {}
    setLang(sel.value);
  });
  if (initial !== "en") setLang(initial);
  else fetch("i18n/en.json").then((r) => r.json()).then((d) => { dict = d; updateCTA(); }).catch(() => {});

  // highlight the download card for this computer
  if (OS) {
    const card = document.querySelector(`.dl[data-os="${OS.key}"]`);
    if (card) card.classList.add("mine");
  }

  // nav border on scroll
  const nav = document.querySelector(".nav");
  const onScroll = () => nav.classList.toggle("scrolled", window.scrollY > 8);
  addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  // gentle reveal on scroll
  if ("IntersectionObserver" in window && !matchMedia("(prefers-reduced-motion: reduce)").matches) {
    const io = new IntersectionObserver((entries) => {
      for (const e of entries) if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
    }, { threshold: 0.12 });
    document.querySelectorAll(".section-head, .card, .split-shot, .steps li").forEach((el) => { el.classList.add("reveal"); io.observe(el); });
  }
})();
