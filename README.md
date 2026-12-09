<p align="center">
  <img src="branding/logo.svg" width="140" alt="MV Client">
</p>

<h1 align="center">MV Client</h1>

<p align="center">
  A light, fast launcher for every Minecraft: Java Edition version, with an
  optimised performance pack and one-click shaders where the game supports them.<br>
  Windows · macOS · Linux · 13 languages · no accounts, no tracking.
</p>

<p align="center"><b>Website:</b> https://lemon101-ctrl.github.io/Minecraft-MV-Client/</p>

---

## 🇮🇹 Cos'è

MV Client è un launcher per Minecraft: Java Edition (Windows, macOS, Linux).

- Avvia **qualsiasi versione** del gioco, dalle più vecchie all'ultima.
- Dove è supportato aggiunge da solo un **pacchetto prestazioni** (Sodium, Lithium,
  FerriteCore, EntityCulling, ImmediatelyFast, More Culling, BadOptimizations, C2ME,
  Krypton, Clumps, Dynamic FPS) e gli **shader con Iris**.
- Scarica da solo la **Java giusta** e sceglie la memoria in base al tuo PC.
- **Si gioca col tuo account Microsoft** tramite il launcher ufficiale: MV prepara tutto
  e lo apre con l'installazione "MV Client" già selezionata, tu premi Gioca.
- **Nessun dato raccolto**: non esiste un server MV, niente statistiche o cookie.

- **Mod MV in gioco** (per ora su Minecraft 1.21.11): menu con Shift destro, HUD in stile
  Minecraft da spostare, zoom, minimappa con waypoint, benchmark con grafico FPS,
  preset shader con un clic, profili per server.

Le novità di ogni versione sono in [CHANGELOG.md](CHANGELOG.md).

## 🇬🇧 What it is

MV Client is a launcher for Minecraft: Java Edition on Windows, macOS and Linux.
It plays every game version, and on versions where the mods exist it installs a
performance pack from Modrinth (Sodium, Lithium, FerriteCore, EntityCulling,
ImmediatelyFast, More Culling, BadOptimizations, C2ME, Krypton, Clumps, Dynamic FPS)
plus Iris for shaders. It downloads the right Java
runtime, picks memory settings for your PC, and hands the start-up to the official
Minecraft Launcher (with an "MV Client" installation already selected), so players sign
in with their own Microsoft account there.
It has no servers and collects no data.

On Minecraft 1.21.11 MV mode also installs the **MV in-game mod**: Right Shift menu,
movable Minecraft-style HUD, zoom, minimap with waypoints, benchmark with FPS graph,
one-click shader presets and per-server profiles. See [CHANGELOG.md](CHANGELOG.md).

## Repository layout

| Folder | What's inside |
| --- | --- |
| `launcher/` | The launcher: Tauri 2 (Rust) + TypeScript, 13 languages with RTL |
| `website/` | The GitHub Pages site (static, self-hosted fonts, no third-party requests) |
| `mod/` | The in-game Fabric mod for Minecraft 1.21.11 ([details](mod/README.md)) |
| `branding/` | Logo files |
| `docs/` | Setup guides: [Microsoft sign-in](docs/microsoft-login.md), [auto-update](docs/auto-update.md) |
| `.github/workflows/` | Website deploy, launcher builds for all three systems, mod build |

## Building the launcher

Requirements: Node.js 20+, Rust (stable), and on Linux the WebKitGTK packages
(`libwebkit2gtk-4.1-dev librsvg2-dev libssl-dev`).

```sh
cd launcher
npm install
npm run tauri dev      # run in development
npm run tauri build    # build an installer for this system
```

Optional: `MV_AZURE_CLIENT_ID=<uuid>` enables direct Microsoft sign-in inside MV
(see [docs/microsoft-login.md](docs/microsoft-login.md)). Without it, MV starts the game
through the official Minecraft Launcher.
`MV_CLIENT_HOME=<folder>` changes where game files are stored.

Releases for all systems are built by GitHub Actions when a `v*` tag is pushed.
The release also contains the mod jar and `mv-mod.json`, the list the launcher
reads to install the mod. Release notes come from the matching section of
[CHANGELOG.md](CHANGELOG.md).

## Building the mod

Requirements: JDK 25 (Gradle and Fabric Loom need it; the mod itself targets Java 21).

```sh
cd mod
./gradlew build        # jar in mod/build/libs/
```

To try a local build with the launcher: `MV_MOD_JAR=/path/to/the.jar npm run tauri dev`.

## Privacy

MV Client has no backend. The launcher only talks to the services it needs:
Microsoft/Xbox/Mojang (sign-in and game files), Modrinth and Fabric (performance pack),
GitHub (updates and the MV mod). The mod itself only contacts Modrinth, and only
when you pick a shader preset. Your sign-in token stays in your system keychain. The website is a
static page with no analytics, no cookies and no external fonts or scripts.

## Credits

Performance and shader mods are made by their own authors and downloaded from
Modrinth: Sodium, Lithium, FerriteCore, EntityCulling, ImmediatelyFast, More Culling
(with Cloth Config), BadOptimizations, C2ME, Krypton, Clumps, Iris, Dynamic FPS,
Fabric API, and the Fabric loader. Shader presets download packs by
their own authors: MakeUp Ultra Fast, Complementary Reimagined and Complementary Unbound.

## Disclaimer

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
