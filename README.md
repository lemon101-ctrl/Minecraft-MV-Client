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
  FerriteCore, EntityCulling, ImmediatelyFast, Dynamic FPS) e gli **shader con Iris**.
- Scarica da solo la **Java giusta** e sceglie la memoria in base al tuo PC.
- Accesso con **account Microsoft**: multiplayer e server funzionano come col launcher ufficiale.
- **Nessun dato raccolto**: non esiste un server MV, niente statistiche o cookie.

In arrivo (fase 2): mod in-game con HUD in stile Minecraft, menu mod, preset shader,
benchmark con grafico FPS, minimappa con waypoint, profili per server.

## 🇬🇧 What it is

MV Client is a launcher for Minecraft: Java Edition on Windows, macOS and Linux.
It plays every game version, and on versions where the mods exist it installs a
performance pack from Modrinth (Sodium, Lithium, FerriteCore, EntityCulling,
ImmediatelyFast, Dynamic FPS) plus Iris for shaders. It downloads the right Java
runtime, picks memory settings for your PC, and signs in with your Microsoft account.
It has no servers and collects no data.

## Repository layout

| Folder | What's inside |
| --- | --- |
| `launcher/` | The launcher: Tauri 2 (Rust) + TypeScript, 13 languages with RTL |
| `website/` | The GitHub Pages site (static, self-hosted fonts, no third-party requests) |
| `mod/` | The in-game Fabric mod (phase 2) |
| `branding/` | Logo files |
| `docs/` | Setup guides: [Microsoft sign-in](docs/microsoft-login.md), [auto-update](docs/auto-update.md) |
| `.github/workflows/` | Website deploy and launcher builds for all three systems |

## Building the launcher

Requirements: Node.js 20+, Rust (stable), and on Linux the WebKitGTK packages
(`libwebkit2gtk-4.1-dev librsvg2-dev libssl-dev`).

```sh
cd launcher
npm install
npm run tauri dev      # run in development
npm run tauri build    # build an installer for this system
```

Optional: `MV_AZURE_CLIENT_ID=<uuid>` enables Microsoft sign-in
(see [docs/microsoft-login.md](docs/microsoft-login.md)).
`MV_CLIENT_HOME=<folder>` changes where game files are stored.

Releases for all systems are built by GitHub Actions when a `v*` tag is pushed.

## Privacy

MV Client has no backend. The launcher only talks to the services it needs:
Microsoft/Xbox/Mojang (sign-in and game files), Modrinth and Fabric (performance pack),
GitHub (updates). Your sign-in token stays in your system keychain. The website is a
static page with no analytics, no cookies and no external fonts or scripts.

## Credits

Performance and shader mods are made by their own authors and downloaded from
Modrinth: Sodium, Lithium, FerriteCore, EntityCulling, ImmediatelyFast, Iris,
Dynamic FPS, Fabric API, and the Fabric loader.

## Disclaimer

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
