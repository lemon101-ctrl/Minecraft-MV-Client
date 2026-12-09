# Changelog

All notable changes to MV Client. Versions follow the launcher version
(`launcher/src-tauri/tauri.conf.json`). The section of a version is used as the
text of its GitHub Release.

## [0.1.0] - unreleased

First release. It contains the three development phases.

### Phase 1: launcher, website, release builds

- **Launcher** (Tauri + Rust) for Windows, macOS (Apple Silicon and Intel) and Linux.
- Every Minecraft: Java Edition version, from the latest release back to Alpha and Beta,
  downloaded from Mojang's servers with checksum checks on every file.
- **MV mode** on versions Sodium supports (1.16 and newer): Fabric plus a performance
  pack downloaded from Modrinth (Sodium, Lithium, FerriteCore, EntityCulling,
  ImmediatelyFast, Fabric API) with optional Iris Shaders and Dynamic FPS.
  Other versions start as Vanilla. The launcher shows which is which.
- The right Java runtime (the same builds Mojang uses) is downloaded for each version,
  with memory settings based on the PC's RAM and a lighter interface on PCs with 4 GB or less.
- Premium interface in 13 languages, with right-to-left layout for Arabic.
- Auto-update support, switched on once a signing key is configured
  (see `docs/auto-update.md`).
- **Website** for GitHub Pages, in the same 13 languages, with no cookies, analytics or trackers.
- **Release builds**: pushing a `v*` tag builds the installers for all systems and
  publishes them in a GitHub Release.

### Phase 2: the MV in-game mod (Minecraft 1.21.11)

The launcher installs it in MV mode on Minecraft 1.21.11. Other versions will follow.

- **MV menu** (Right Shift) with pages for HUD, Mods, Shaders, Map, Benchmark,
  Profiles and Performance. Every module can be switched on or off.
- **HUD in Minecraft style**: FPS, CPS, coordinates with biome, armor, potion effects,
  ping, compass, keystrokes, clock, memory, server address and an FPS graph.
  The HUD editor lets you drag modules (with snapping), resize them with the mouse
  wheel and reset them. Accent colour, background and text shadow can be changed.
- **Mods**: zoom (C, with smooth zoom and mouse-wheel zoom level), toggle sprint,
  fullbright, lower fire overlay, no hurt camera shake.
- **Minimap and waypoints**: square or round minimap that can rotate with the player,
  waypoints (B) on the minimap and the compass, automatic death waypoint, rename and
  delete from the menu. Works in the Nether.
- **Benchmark and FPS graph**: timed benchmark (10, 20, 30 or 60 seconds, optional
  camera rotation) that measures average FPS, 1% and 0.1% lows and keeps the results.
- **Shader presets**: Light (MakeUp Ultra Fast), Balanced (Complementary Reimagined)
  and Ultra (Complementary Unbound). A pack is downloaded from Modrinth only when you
  pick it, checked with SHA-1 and switched on with Iris.
- **Server profiles**: save your settings as a profile and link it to a server. It is
  applied when you join and your previous settings come back when you leave.
- **Performance page**: switch the pack's performance mods off or on. The launcher
  applies it at the next launch.
- All texts in the same 13 languages.
- The mod makes no network requests except the shader downloads you ask for.

### Phase 3: Microsoft sign-in

- Sign-in uses Microsoft's device-code flow: the launcher never sees the password.
  The login is kept in the system's secure credential store (Windows Credential
  Manager, macOS Keychain, Secret Service on Linux).
- The code is ready. To switch it on, the project needs its own Azure application ID
  approved by Mojang (see `docs/microsoft-login.md`). Until then the Sign in button
  explains that sign-in is not configured yet.

### Privacy

- No MV servers, no accounts, no analytics, no cookies, no tracking: in the launcher,
  the mod and the website. Nothing is collected, so no privacy policy is needed.

---

### In italiano

**Fase 1:** launcher per Windows, macOS e Linux con tutte le versioni di Minecraft,
modalità MV con Sodium e le altre mod di prestazioni, Java automatico, 13 lingue,
aggiornamento automatico (da attivare con la chiave di firma), sito su GitHub Pages
e build automatiche delle release.

**Fase 2:** mod MV in gioco per Minecraft 1.21.11: menu (Shift destro), HUD stile
Minecraft con editor, zoom e altre mod, minimappa e waypoint, benchmark con grafico
FPS, preset shader con un clic, profili per server, pagina Prestazioni. 13 lingue.

**Fase 3:** accesso Microsoft pronto nel codice. Per attivarlo serve un ID
applicazione Azure approvato da Mojang (`docs/microsoft-login.md`).

**Privacy:** nessuna raccolta di dati in launcher, mod e sito.
