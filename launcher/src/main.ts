import "@fontsource-variable/inter";
import "@fontsource/tiny5";
import "@fontsource/ibm-plex-sans-arabic/400.css";
import "@fontsource/ibm-plex-sans-arabic/600.css";
import "./styles.css";
import { apply, currentLanguage, detect, LOCALES, setLanguage, t } from "./i18n";
import {
  call, isTauri, on, openPath, openUrl,
  type Account, type AccountStore, type AppInfo, type DeviceCode, type LaunchInfo,
  type Progress, type Settings, type VersionItem, type VersionList,
} from "./api";

const $ = <T extends HTMLElement = HTMLElement>(id: string) => document.getElementById(id) as T;

let info: AppInfo;
let settings: Settings;
let versions: VersionList | null = null;
let accounts: AccountStore = { accounts: [] };
let selectedVersion = "";
let state: "idle" | "preparing" | "running" = "idle";
let filter = "release";
let pendingCode: DeviceCode | null = null;

// ----------------------------------------------------------------- brand
const M = ["X...X", "XX.XX", "X.X.X", "X...X", "X...X", "X...X", "X...X"];
const V = ["X...X", "X...X", "X...X", "X...X", ".X.X.", ".X.X.", "..X.."];
function drawMark() {
  document.querySelectorAll(".mv-pixels").forEach((g) => drawPixels(g));
}
function drawPixels(g: Element) {
  const ns = "http://www.w3.org/2000/svg";
  M.forEach((row, r) =>
    [...(row + "." + V[r])].forEach((ch, c) => {
      if (ch !== "X") return;
      const rect = document.createElementNS(ns, "rect");
      rect.setAttribute("x", String(10 + c * 4));
      rect.setAttribute("y", String(18 + r * 4));
      rect.setAttribute("width", "4");
      rect.setAttribute("height", "4");
      g.appendChild(rect);
    }),
  );
}

/** Blocky hills drawn once at startup: pure SVG, no images to download. */
function drawSkyline() {
  const svg = $("skyline") as unknown as SVGSVGElement;
  const W = 1600, H = 300, B = 20;
  svg.setAttribute("viewBox", `0 0 ${W} ${H}`);
  const layer = (seed: number, base: number, amp: number, fill: string, top: string) => {
    let d = "", tops = "";
    for (let x = 0; x < W; x += B) {
      const n = Math.sin((x + seed) / 190) * 0.6 + Math.sin((x + seed * 3) / 70) * 0.3 + Math.sin((x + seed) / 33) * 0.1;
      const h = Math.round((base + n * amp) / B) * B;
      d += `M${x} ${H - h}h${B}V${H}h-${B}z`;
      tops += `M${x} ${H - h}h${B}v6h-${B}z`;
    }
    return `<path d="${d}" fill="${fill}"/><path d="${tops}" fill="${top}"/>`;
  };
  svg.innerHTML =
    `<defs><linearGradient id="fade" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#05070c" stop-opacity="0"/><stop offset=".8" stop-color="#05070c"/></linearGradient></defs>` +
    layer(400, 150, 70, "#0d1330", "#2a2f6b") +
    layer(0, 90, 50, "#070a15", "#1b6e52") +
    `<rect width="${W}" height="${H}" fill="url(#fade)"/>`;
}

/** 8×8 pixel avatar generated from the account id: no request to any skin server. */
function paintAvatar(canvas: HTMLCanvasElement, seed: string) {
  const ctx = canvas.getContext("2d")!;
  let h = 2166136261;
  for (const ch of seed) h = Math.imul(h ^ ch.charCodeAt(0), 16777619);
  const rnd = () => ((h = Math.imul(h ^ (h >>> 15), 2246822507) ^ Math.imul(h ^ (h >>> 13), 3266489909)) >>> 0) / 4294967296;
  const palette = [["#a98bff", "#7d63ff"], ["#3ee6a0", "#19b97a"], ["#ffcf5a", "#e2a321"], ["#6ec1ff", "#3d8bdb"]][Math.floor(rnd() * 4)];
  ctx.fillStyle = "#151a30";
  ctx.fillRect(0, 0, 8, 8);
  for (let y = 0; y < 8; y++)
    for (let x = 0; x < 4; x++) {
      const v = rnd();
      if (v < 0.55) continue;
      ctx.fillStyle = v > 0.8 ? palette[0] : palette[1];
      ctx.fillRect(x, y, 1, 1);
      ctx.fillRect(7 - x, y, 1, 1);
    }
}

// ----------------------------------------------------------------- toasts
function toast(msg: string, error = false) {
  const el = document.createElement("div");
  el.className = "toast" + (error ? " error" : "");
  el.textContent = msg;
  $("toasts").appendChild(el);
  setTimeout(() => el.remove(), error ? 7000 : 4000);
}

function errorText(e: unknown): string {
  const raw = String((e as Error)?.message ?? e);
  const code = raw.split(":")[0].trim();
  if (LOCALES.en[`err.${code}`]) return t(`err.${code}`);
  // Technical details go to the log panel, not in front of the player.
  log(`[error] ${raw}`);
  if (/error sending request|dns|connect/i.test(raw)) return t("err.offline");
  return t("err.generic");
}

// In the installed app the window should feel like an app, not a web page:
// no browser right-click menu, no reload, print or find shortcuts.
if (!import.meta.env.DEV) {
  document.addEventListener("contextmenu", (e) => {
    const el = e.target as HTMLElement;
    if (!el.closest("input, textarea, [contenteditable='true']")) e.preventDefault();
  });
  document.addEventListener("keydown", (e) => {
    const k = e.key.toLowerCase();
    const ctrl = e.ctrlKey || e.metaKey;
    if (k === "f5" || k === "f7" || (ctrl && ["r", "p", "f", "g", "u", "j"].includes(k)) || (ctrl && e.shiftKey && ["i", "c"].includes(k))) {
      e.preventDefault();
    }
  });
}

// ----------------------------------------------------------------- navigation
function navigate(view: string) {
  document.querySelectorAll<HTMLElement>(".nav-btn").forEach((b) => b.classList.toggle("active", b.dataset.nav === view));
  document.querySelectorAll<HTMLElement>(".view").forEach((v) => v.classList.toggle("active", v.dataset.view === view));
}

// ----------------------------------------------------------------- versions
const supportOf = (id: string) => versions?.versions.find((v) => v.id === id)?.support ?? "vanilla";

function renderVersion() {
  $("version-value").textContent = selectedVersion || "…";
  const s = supportOf(selectedVersion);
  const badge = $("version-badge");
  badge.className = `badge ${s}`;
  badge.textContent = t(`badge.${s}`);
  badge.title = t(`badge.${s}_hint`);
  $("mv-hint").classList.toggle("hidden", !(settings.mv_mode && s === "vanilla" && !!versions?.support_known));
  $("hero-version-line").textContent = `Minecraft ${selectedVersion} · ${t(`badge.${s}_hint`)}`;
}

function visibleVersions(): VersionItem[] {
  if (!versions) return [];
  const q = ($("version-search") as HTMLInputElement).value.trim().toLowerCase();
  return versions.versions.filter((v) => {
    if (q && !v.id.toLowerCase().includes(q)) return false;
    if (filter === "release") return v.kind === "release";
    if (filter === "snapshot") return v.kind === "snapshot";
    return v.kind.startsWith("old");
  });
}

function renderVersionList() {
  const list = $("version-list");
  list.innerHTML = "";
  const fmt = new Intl.DateTimeFormat(currentLanguage(), { year: "numeric", month: "short", day: "numeric" });
  for (const v of visibleVersions().slice(0, 400)) {
    const b = document.createElement("button");
    b.className = "version-item" + (v.id === selectedVersion ? " selected" : "");
    const date = v.release_time ? fmt.format(new Date(v.release_time)) : "";
    b.innerHTML = `<span class="vid"></span><span class="vdate"></span>${v.id === versions?.latest_release ? `<span class="latest">${t("versions.latest")}</span>` : ""}<span class="badge ${v.support}">${t(`badge.${v.support}`)}</span>`;
    (b.querySelector(".vid") as HTMLElement).textContent = v.id;
    (b.querySelector(".vdate") as HTMLElement).textContent = date;
    b.onclick = () => {
      selectedVersion = v.id;
      settings.version = v.id;
      save();
      renderVersion();
      closeModal("versions-modal");
    };
    list.appendChild(b);
  }
}

function syncFilters() {
  const f = $("version-filters");
  f.querySelector<HTMLElement>('[data-filter="snapshot"]')!.classList.toggle("hidden", !settings.show_snapshots);
  f.querySelector<HTMLElement>('[data-filter="old"]')!.classList.toggle("hidden", !settings.show_old);
  if ((filter === "snapshot" && !settings.show_snapshots) || (filter === "old" && !settings.show_old)) filter = "release";
  f.querySelectorAll<HTMLElement>("button").forEach((b) => b.classList.toggle("on", b.dataset.filter === filter));
}

async function loadVersions() {
  try {
    versions = await call<VersionList>("list_versions");
    if (!selectedVersion || !versions.versions.some((v) => v.id === selectedVersion)) selectedVersion = versions.latest_release;
    renderVersion();
  } catch (e) {
    toast(errorText(e), true);
  }
}

// ----------------------------------------------------------------- modals
function openModal(id: string) {
  $(id).classList.remove("hidden");
}
function closeModal(id: string) {
  $(id).classList.add("hidden");
}

// ----------------------------------------------------------------- accounts
function selectedAccount(): Account | undefined {
  return accounts.accounts.find((a) => a.uuid === accounts.selected);
}

/** Official launcher mode: the official Minecraft Launcher signs in and starts the game. */
function officialMode(): boolean {
  return !info.login_configured || settings.launch_mode !== "direct";
}

function renderAccount() {
  if (officialMode()) {
    $("account-name").textContent = t("official.account");
    paintAvatar($("avatar") as HTMLCanvasElement, "guest");
    const menu = $("account-menu");
    menu.innerHTML = "";
    const row = document.createElement("div");
    row.className = "menu-item menu-info";
    row.textContent = t("official.account_info");
    menu.appendChild(row);
    return;
  }
  const a = selectedAccount();
  $("account-name").textContent = a ? a.name : t("account.signin");
  paintAvatar($("avatar") as HTMLCanvasElement, a?.uuid ?? "guest");
  const menu = $("account-menu");
  menu.innerHTML = "";
  for (const acc of accounts.accounts) {
    const row = document.createElement("div");
    row.className = "menu-item" + (acc.uuid === accounts.selected ? " selected" : "");
    row.innerHTML = `<canvas class="avatar" width="8" height="8"></canvas><span class="grow"></span><button class="x"></button>`;
    paintAvatar(row.querySelector("canvas")!, acc.uuid);
    row.querySelector(".grow")!.textContent = acc.name;
    const x = row.querySelector<HTMLButtonElement>(".x")!;
    x.textContent = t("account.remove");
    x.onclick = async (ev) => {
      ev.stopPropagation();
      await call("remove_account", { uuid: acc.uuid });
      await loadAccounts();
    };
    row.onclick = async () => {
      await call("select_account", { uuid: acc.uuid });
      await loadAccounts();
      menu.classList.add("hidden");
    };
    menu.appendChild(row);
  }
  if (accounts.accounts.length) menu.appendChild(Object.assign(document.createElement("div"), { className: "menu-sep" }));
  const add = document.createElement("button");
  add.className = "menu-item";
  add.textContent = "+  " + t("account.add");
  add.onclick = () => {
    menu.classList.add("hidden");
    startLogin();
  };
  menu.appendChild(add);
}

async function loadAccounts() {
  accounts = await call<AccountStore>("accounts");
  renderAccount();
}

async function startLogin() {
  if (!info.login_configured) {
    toast(t("err.MICROSOFT_LOGIN_NOT_CONFIGURED"), true);
    return;
  }
  try {
    pendingCode = await call<DeviceCode>("login_start");
    $("device-code").textContent = pendingCode.user_code;
    openModal("login-modal");
  } catch (e) {
    toast(errorText(e), true);
  }
}

// ----------------------------------------------------------------- launch
function setPlayState(s: typeof state) {
  state = s;
  const btn = $("play-btn");
  btn.classList.toggle("busy", s === "preparing");
  btn.classList.toggle("running", s === "running");
  $("play-label").textContent = t(s === "idle" ? "home.play" : s === "preparing" ? "home.preparing" : "home.playing");
  $("launch-status").classList.toggle("show", s === "preparing");
  if (s !== "preparing") {
    $("play-fill").style.width = "0";
    $("bar-fill").style.width = "0";
  }
}

function onProgress(p: Progress) {
  const pct = p.total > 0 ? Math.round((p.done / p.total) * 100) : 100;
  $("status-text").textContent = t(`stage.${p.stage}`);
  $("status-count").textContent = p.total > 1 ? `${p.done}/${p.total} · ${pct}%` : "";
  $("bar-fill").style.width = `${pct}%`;
  $("play-fill").style.width = `${pct}%`;
}

async function playOfficial() {
  if (!settings.official_notice_seen) {
    openModal("official-modal");
    $("official-ok").onclick = () => {
      settings.official_notice_seen = true;
      save();
      closeModal("official-modal");
      playOfficial();
    };
    return;
  }
  setPlayState("preparing");
  try {
    const r = await call<LaunchInfo>("launch_official", { version: selectedVersion });
    setPlayState("idle");
    toast(t("official.opened"));
    if (r.skipped_mods.length) toast(t("mods.skipped", { list: r.skipped_mods.join(", ") }));
  } catch (e) {
    setPlayState("idle");
    toast(errorText(e), true);
  }
}

async function play() {
  if (state !== "idle") return;
  if (officialMode()) return playOfficial();
  if (!selectedAccount()) {
    toast(t("err.LOGIN_REQUIRED"));
    startLogin();
    return;
  }
  setPlayState("preparing");
  try {
    const r = await call<LaunchInfo>("launch", { version: selectedVersion });
    setPlayState("running");
    toast(t("game.started"));
    if (r.skipped_mods.length) toast(t("mods.skipped", { list: r.skipped_mods.join(", ") }));
  } catch (e) {
    setPlayState("idle");
    toast(errorText(e), true);
  }
}

const logLines: string[] = [];
function log(line: string) {
  logLines.push(line);
  if (logLines.length > 600) logLines.splice(0, logLines.length - 600);
  const pre = $("console-text");
  pre.textContent = logLines.join("\n");
  const box = $("console");
  box.scrollTop = box.scrollHeight;
}

// ----------------------------------------------------------------- performance view
const MODS: { slug: string; name: string; color: string; optional?: keyof Settings }[] = [
  { slug: "mv-client", name: "MV Client mod", color: "#a98bff" },
  { slug: "sodium", name: "Sodium", color: "#3ee6a0" },
  { slug: "lithium", name: "Lithium", color: "#9cf7cf" },
  { slug: "ferrite-core", name: "FerriteCore", color: "#ffcf5a" },
  { slug: "entityculling", name: "EntityCulling", color: "#6ec1ff" },
  { slug: "immediatelyfast", name: "ImmediatelyFast", color: "#ff9bd2" },
  { slug: "moreculling", name: "More Culling", color: "#7ee0ff" },
  { slug: "badoptimizations", name: "BadOptimizations", color: "#ffd88a" },
  { slug: "c2me-fabric", name: "C2ME", color: "#b8f28a" },
  { slug: "krypton", name: "Krypton", color: "#c9b3ff" },
  { slug: "clumps", name: "Clumps", color: "#9ff0a8" },
  { slug: "fabric-api", name: "Fabric API", color: "#d7dcf3" },
  { slug: "iris", name: "Iris Shaders", color: "#a98bff", optional: "shaders" },
  { slug: "dynamic-fps", name: "Dynamic FPS", color: "#ffb36b", optional: "dynamic_fps" },
];

function renderMods() {
  const core = $("mods-core"), opt = $("mods-optional");
  core.innerHTML = opt.innerHTML = "";
  for (const m of MODS) {
    const card = document.createElement("div");
    card.className = "mod-card glass";
    card.innerHTML = `<div class="mod-icon" style="background:${m.color}">${m.name[0]}</div><div><h4></h4><p></p></div>`;
    card.querySelector("h4")!.textContent = m.name;
    card.querySelector("p")!.textContent = t(`mod.${m.slug}`);
    if (m.optional) {
      const sw = document.createElement("input");
      sw.type = "checkbox";
      sw.className = "switch";
      sw.checked = settings[m.optional] as boolean;
      sw.onchange = () => {
        (settings as unknown as Record<string, boolean>)[m.optional!] = sw.checked;
        save();
      };
      card.appendChild(sw);
      opt.appendChild(card);
    } else {
      const lock = document.createElement("span");
      lock.className = "lock";
      lock.textContent = "●";
      lock.title = t("perf.core");
      card.appendChild(lock);
      core.appendChild(card);
    }
  }
}

// ----------------------------------------------------------------- settings view
const fmtMem = (mb: number) => (mb >= 1024 ? `${(mb / 1024).toFixed(mb % 1024 ? 1 : 0)} GB` : `${mb} MB`);

function renderSettings() {
  const lang = $("set-language") as HTMLSelectElement;
  lang.innerHTML = `<option value="auto">${t("settings.auto")}</option>` +
    Object.entries(LOCALES).map(([code, d]) => `<option value="${code}">${d.lang_name}</option>`).join("");
  lang.value = settings.language;
  const mem = $("set-memory") as HTMLInputElement;
  mem.max = String(Math.max(2048, Math.floor((info.total_memory_mb * 0.75) / 256) * 256));
  mem.value = String(settings.memory_mb);
  $("memory-out").textContent = fmtMem(settings.memory_mb);
  $("memory-hint").textContent = t("settings.memory_hint", { total: fmtMem(info.total_memory_mb), n: fmtMem(info.recommended_memory_mb) });
  ($("set-java") as HTMLInputElement).value = settings.java_path;
  ($("set-jvm") as HTMLInputElement).value = settings.jvm_args;
  ($("set-hide") as HTMLInputElement).checked = settings.hide_on_launch;
  $("mode-row").classList.toggle("hidden", !info.login_configured);
  ($("set-official") as HTMLInputElement).checked = settings.launch_mode !== "direct";
  ($("set-snapshots") as HTMLInputElement).checked = settings.show_snapshots;
  ($("set-old") as HTMLInputElement).checked = settings.show_old;
  $("data-dir").textContent = info.data_dir;
}

let saveTimer = 0;
function save() {
  clearTimeout(saveTimer);
  saveTimer = window.setTimeout(() => call("save_settings", { settings }).catch((e) => toast(errorText(e), true)), 250);
}

function bindSettings() {
  $("set-language").onchange = (e) => {
    settings.language = (e.target as HTMLSelectElement).value;
    save();
    setLanguage(detect(settings.language));
    rerender();
  };
  ($("set-memory") as HTMLInputElement).oninput = (e) => {
    settings.memory_mb = Number((e.target as HTMLInputElement).value);
    $("memory-out").textContent = fmtMem(settings.memory_mb);
    save();
  };
  ($("set-java") as HTMLInputElement).onchange = (e) => { settings.java_path = (e.target as HTMLInputElement).value; save(); };
  ($("set-jvm") as HTMLInputElement).onchange = (e) => { settings.jvm_args = (e.target as HTMLInputElement).value; save(); };
  ($("set-hide") as HTMLInputElement).onchange = (e) => { settings.hide_on_launch = (e.target as HTMLInputElement).checked; save(); };
  ($("set-official") as HTMLInputElement).onchange = (e) => {
    settings.launch_mode = (e.target as HTMLInputElement).checked ? "official" : "direct";
    save();
    renderAccount();
  };
  ($("set-snapshots") as HTMLInputElement).onchange = (e) => { settings.show_snapshots = (e.target as HTMLInputElement).checked; save(); syncFilters(); };
  ($("set-old") as HTMLInputElement).onchange = (e) => { settings.show_old = (e.target as HTMLInputElement).checked; save(); syncFilters(); };
  $("open-folder").onclick = () => openPath(info.data_dir);
}

function rerender() {
  apply();
  renderVersion();
  renderAccount();
  renderMods();
  renderSettings();
  $("console-toggle").textContent = t($("console").classList.contains("hidden") ? "console.show" : "console.hide");
  setPlayState(state);
}

// ----------------------------------------------------------------- updates
async function checkUpdates() {
  if (!isTauri) return;
  try {
    const { check } = await import("@tauri-apps/plugin-updater");
    const update = await check();
    if (!update) return;
    $("update-text").textContent = t("update.available", { v: update.version });
    $("update-banner").classList.remove("hidden");
    $("update-btn").onclick = async () => {
      $("update-btn").textContent = t("update.installing");
      await update.downloadAndInstall();
      (await import("@tauri-apps/plugin-process")).relaunch();
    };
  } catch {
    // No update channel configured yet, or offline: nothing to do.
  }
}

/** After an automatic update, say so once: the player sees that it worked. */
function showUpdated() {
  const last = localStorage.getItem("mv.lastVersion");
  if (last && last !== info.version) toast(t("update.done", { v: info.version }));
  localStorage.setItem("mv.lastVersion", info.version);
}

// ----------------------------------------------------------------- boot
async function boot() {
  drawMark();
  drawSkyline();
  info = await call<AppInfo>("app_info");
  settings = await call<Settings>("get_settings");
  // Weak PCs (≤ 4 GB RAM): turn off blur and background animation.
  if (info.total_memory_mb > 0 && info.total_memory_mb <= 4096) document.body.classList.add("lite");
  setLanguage(detect(settings.language));
  $("app-version").textContent = `v${info.version}`;
  selectedVersion = settings.version;

  document.querySelectorAll<HTMLElement>(".nav-btn").forEach((b) => (b.onclick = () => navigate(b.dataset.nav!)));
  $("version-picker").onclick = () => {
    syncFilters();
    renderVersionList();
    openModal("versions-modal");
    ($("version-search") as HTMLInputElement).focus();
  };
  $("version-search").oninput = renderVersionList;
  $("version-filters").querySelectorAll<HTMLElement>("button").forEach((b) => (b.onclick = () => { filter = b.dataset.filter!; syncFilters(); renderVersionList(); }));
  document.querySelectorAll<HTMLElement>(".modal").forEach((m) => {
    m.onclick = (e) => { if (e.target === m) m.classList.add("hidden"); };
    m.querySelector<HTMLElement>("[data-close]")!.onclick = () => m.classList.add("hidden");
  });
  const modeSwitch = $("mode-switch");
  const syncMode = () => {
    modeSwitch.classList.toggle("vanilla", !settings.mv_mode);
    modeSwitch.querySelectorAll<HTMLElement>("button").forEach((b) => b.classList.toggle("on", (b.dataset.mode === "mv") === settings.mv_mode));
    renderVersion();
  };
  modeSwitch.querySelectorAll<HTMLElement>("button").forEach((b) => (b.onclick = () => { settings.mv_mode = b.dataset.mode === "mv"; save(); syncMode(); }));
  $("play-btn").onclick = play;
  $("account-chip").onclick = (e) => { e.stopPropagation(); $("account-menu").classList.toggle("hidden"); };
  document.addEventListener("click", () => $("account-menu").classList.add("hidden"));
  $("account-menu").onclick = (e) => e.stopPropagation();
  $("login-open").onclick = () => pendingCode && openUrl(pendingCode.verification_uri);
  $("login-copy").onclick = async () => {
    if (!pendingCode) return;
    await navigator.clipboard.writeText(pendingCode.user_code).catch(() => {});
    $("login-copy").textContent = t("account.copied");
    setTimeout(() => ($("login-copy").textContent = t("account.copy")), 1500);
  };
  $("console-toggle").onclick = () => {
    const c = $("console");
    c.classList.toggle("hidden");
    $("console-toggle").textContent = t(c.classList.contains("hidden") ? "console.show" : "console.hide");
  };
  bindSettings();

  await on<Progress>("progress", onProgress);
  await on<string>("game-log", log);
  await on<{ code: number | null }>("game-exit", ({ code }) => {
    setPlayState("idle");
    if (code && code !== 0) toast(t("game.crash", { c: code }), true);
    else toast(t("game.exit"));
  });
  await on<{ ok: boolean; account?: Account; error?: string }>("login-done", async (r) => {
    closeModal("login-modal");
    pendingCode = null;
    if (r.ok) await loadAccounts();
    else toast(errorText(r.error), true);
  });

  syncMode();
  rerender();
  await Promise.all([loadAccounts(), loadVersions()]);
  showUpdated();
  checkUpdates();
  if (location.hash.length > 1) navigate(location.hash.slice(1));
}

boot().catch((e) => toast(errorText(e), true));
