# MV Client mod

The in-game part of MV Client: a Fabric mod for **Minecraft 1.21.11**.
The launcher installs it by itself in MV mode; you don't need to copy anything.

## What it does

- **MV menu** with Right Shift: HUD, Mods, Shaders, Map, Benchmark, Profiles, Performance.
- **HUD in Minecraft style**: FPS, CPS, coordinates, armor, potions, ping, compass,
  keystrokes, clock, memory, server, FPS graph. "Edit HUD" lets you drag modules,
  resize them with the mouse wheel and reset them with right click.
- **Mods**: zoom (C), toggle sprint, fullbright, lower fire, no hurt camera.
- **Minimap and waypoints**: B adds a waypoint; a death waypoint is added for you.
- **Benchmark** with average FPS and 1% / 0.1% lows, saved in the menu.
- **Shader presets** (Light, Balanced, Ultra): downloaded from Modrinth only when you
  pick one, checked with SHA-1, switched on with Iris.
- **Server profiles**: a saved set of settings that turns on when you join a server.
- **Performance**: switch pack mods off; the launcher applies it at the next launch
  through `config/mvclient-launcher.json`.
- 13 languages, the same as the launcher.

Settings are stored in `config/mvclient.json` inside the game folder. The mod sends
nothing anywhere; its only network request is the shader download you ask for.

## Build

Requirements: JDK 25 to run Gradle and Fabric Loom (the jar targets Java 21).

```sh
./gradlew build
```

The jar is in `build/libs/`. Release builds are made by `.github/workflows/release.yml`.

Uses Mojang's official mappings. Optional integration with Iris (compile-only).
