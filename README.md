<img src="KestrelGraveMap.png" width="100" align="right" alt="Kestrel Grave Map">

# Kestrel Grave Map

Find your gear after a death. This server-side Fabric mod adds a toggleable **Active graves** layer to [BlueMap](https://bluemap.bluecolored.de/). Each pin shows the owner, grave number and exact block coordinates from [Universal Graves](https://modrinth.com/mod/universal-graves).

**[Download Kestrel Grave Map 1.1.0](https://github.com/pablophg/KestrelGraveMap/raw/refs/heads/main/releases/KestrelGraveMap-1.1.0.jar)** · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/kestrel-grave-map) · [SHA-256](SHA256SUMS) · [Report a problem](https://github.com/pablophg/KestrelGraveMap/issues)

| Player portrait | Skin unavailable |
| :---: | :---: |
| ![Headstone with a sample portrait](docs/portrait.png) | ![Headstone with a skull](docs/fallback.png) |

The gold pointer marks the grave. Click a headstone to see who it belongs to and where to dig.

> [!IMPORTANT]
> Everyone who can open the web map can see player portraits, grave owners and locations, including protected graves. Hiding the layer only changes your own view. Restrict access to BlueMap if these locations are private.

## Install on a dedicated server

Version 1.1.0 targets **Minecraft Java 26.4.1** on Java 25. Players can use vanilla clients. The mod was tested on a live survival server. These are the recommended builds.

| Component | Version |
| --- | --- |
| [Fabric Loader](https://fabricmc.net/use/server/) | 0.20.1 |
| [Fabric API](https://modrinth.com/mod/fabric-api/version/0.170.1%2B26.4.1) | 0.170.1+26.4.1 |
| [BlueMap for Fabric](https://modrinth.com/plugin/bluemap/version/5.31-fabric) | 5.31 |
| [Universal Graves](https://modrinth.com/mod/universal-graves/version/PNVLlaQv) | 3.14.1+26.4.1 |
| [Polymer bundled](https://modrinth.com/mod/polymer/version/0.19.1%2B26.4.1) | 0.19.1+26.4.1 |

1. Set up [BlueMap](https://bluemap.bluecolored.de/wiki/getting-started/Installation.html) and Universal Graves on the same Fabric server. Check that the map loads and graves work.
2. Stop the server, remove any older Kestrel Grave Map JAR from `mods/`, place the downloaded JAR in the server's `mods/` directory and start it again. Kestrel Grave Map has no configuration file.
3. Look for `[Kestrel Grave Map] Active graves layer ready.` in the console. Open the correct dimension in BlueMap and select **Active graves**.

## How it works

The mod listens for BlueMap to start and stop. It pauses while BlueMap is disabled and rebuilds the layer when BlueMap returns. Thanks to [TBlueF](https://github.com/BlueMap-Minecraft/BlueMapWiki/pull/190#issuecomment-8126577101) for suggesting the lifecycle callbacks.

While BlueMap is active, the mod checks Universal Graves every 40 server ticks, about two seconds at 20 TPS. It tracks the actual grave location, which may differ from where the player died. Empty or removed graves lose their pins. Existing graves reappear after server restarts and map reloads. A dimension needs a configured BlueMap map to display its pins.

Portraits use the head images BlueMap already stores for each map. Kestrel Grave Map loads and caches them off the server thread without contacting a skin service. A skull appears while the portrait loads or if the skin is unavailable. The mod retries missing images automatically. If a skull persists, check whether BlueMap shows the player's skin on that map.

If a pin is missing, check the in-game `/graves` list, verify the dimension and refresh the browser. The mod only reads grave data. It never changes ownership, timers, XP or inventory.

## Build and test

Run `python3 build.py` from a checkout with Python 3.9+ and a full JDK 21 on PATH. The script uses the JDK compiler and Python standard library. The output is `build/KestrelGraveMap-1.1.0.jar`. Running the game still requires Java 25.

The offline build compiles against minimal API test doubles. The JAR contains only this mod’s classes, Java sources, Fabric metadata and license. The tests exercise the packaged JAR with simulated maps and graves. They cover both startup orders, reloads during portrait loading, missing or corrupt skins, cache reuse, multiple dimensions and marker cleanup. A warning about an unreadable PNG is expected in the corrupt-skin test.

For a live smoke test, create a grave with an expendable item, check the marker coordinates and retrieve the item. Confirm the marker disappears.

## License and credits

[GPL-3.0-only](LICENSE). Created with AI-generated code and artwork and tested in game by the project owner. This is an independent integration. BlueMap, Universal Graves, Polymer, Fabric and Minecraft are separate projects and are not bundled.
