# PROJECT_STATE — LightWars AR (Offline LAN)

Last Updated: 2026-12-28 (Milestone 3 — 100% Offline LAN Multiplayer Engine)

## Architecture Summary

- **App Version**: `0.3.0-lan-mp` (`versionCode = 3`), locked to `sensorLandscape`
- **Language / UI**: Kotlin `2.2.21` + Jetpack Compose (BOM `2025.12.00`, Material 3 `1.4.0`)
- **AR / 3D Rendering**: `io.github.sceneview:arsceneview:2.3.5` (Google Filament `1.68.2` + `com.google.ar:core:1.52.0`, 16 KB page-aligned native libraries)
- **Shared-Space Calibration**: 100% offline `AugmentedImageDatabase` (`assets/calibration_marker.png`, also copied to repo root `calibration_marker.png`, `20 cm` physical width) — zero Cloud Anchors
- **Real-World Cover Occlusion**: `DepthOcclusionChecker` using ARCore `acquireDepthImage16Bits()` at screen center `(0.5, 0.5)` with `0.15 m` tolerance and guaranteed native `Image.close()`
- **Offline LAN Multiplayer (Zero Internet)**:
  - Discovery (`LanDiscoveryManager`): UDP broadcast beacons (`47775`) across `255.255.255.255` + all active subnet broadcast interfaces (hotspot-safe), `WifiManager.MulticastLock`, `NsdManager` (`_lightwars._tcp.`) fallback (API 34+ & legacy), plus validated manual IPv4 entry.
  - Reliable Control (`HybridLanEngine` TCP `47776`): Lobby join/leave, callsigns, team selection, ready status, match start/end, weapon hits, damage, kills, respawns, scoreboard sync, and ping/latency heartbeats.
  - Real-Time Sync (`HybridLanEngine` UDP `47777` at `30 Hz`): Compact binary `LWP1` packets carrying shared-space `(x, y, z)`, camera yaw/pitch, firing state, and laser tracer endpoints.
  - Match Rules (`MatchManager`): **Team Deathmatch (Red vs Blue)**, **Free-For-All**, and **Solo Drone Waves**, configurable timer (default `5 min`), kill limit (`25`), timeout eviction, and rematch loop.
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`
- **CI/CD**: `.github/workflows/build-apk.yml` — builds and unit-tests on every push on `ubuntu-latest` (JDK 17), uploads debug APK artifact, publishes GitHub Release on `v*` tags.

## Module Progress

| Package | Responsibility | Status |
|---|---|---|
| `ar/` | `ARSessionController` (`DepthMode.AUTOMATIC`, `FocusMode.AUTO`), `SharedOriginCalibrator` (offline marker transform + `reSyncOrigin()`), `DepthOcclusionChecker` (`acquireDepthImage16Bits()` @ `(0.5,0.5)` w/ `0.15m` tolerance), `NoArSimulationController` | **Milestone 2 Complete** + unit tests |
| `network/` | `LanDiscoveryManager` (UDP broadcast + hotspot subnet + `MulticastLock` + `NsdManager` + manual IP), `LanProtocol`, `HybridLanEngine` (host-authoritative TCP + 30Hz UDP), `MatchManager` (TDM / FFA / Solo Waves) | **Milestone 3 Complete** + loopback integration tests |
| `weapons/` | Weapon specs, recoil, reload, ammo state, projectiles/hitscan | Contracts scaffolded |
| `combat/` | Health/shields, hit registration, eliminations, match state | Contracts scaffolded |
| `ai/` | Offline drone/bot AI for solo training and squad fill | Contracts scaffolded |
| `ui/` | Landscape `StarterHomeScreen`, `LanLobbyScreen` (Host / Join / Solo / manual IP / roster / ping), `ArArenaScreen` (Live AR + No-AR Simulation viewport, crosshair reticle, one-tap `RE-SYNC`, shot occlusion test) | **Milestone 3 Complete** |
| `audio/` | Low-latency `SoundPool` effects & haptic feedback | Contracts scaffolded |
| `settings/` | Offline user preferences & calibration flags | `GameSettings` + unit tests |

## Printable Calibration Marker

- Repo root copy: `calibration_marker.png` (`1024x1024`, high-contrast asymmetric fiducial with `FORWARD -Z` arrow and `ORIGIN (0,0,0)` center)
- Bundled asset: `app/src/main/assets/calibration_marker.png`
- Recommended print / display size: `20 cm × 20 cm` placed flat on a table or floor (`+Y` up, arrow pointing toward arena `-Z` forward).

## Next Milestones

1. Render remote players & laser tracers from `HybridLanEngine.remotePoses` inside SceneView `ARScene` and `SimulationViewport`.
2. Add weapon firing loop, muzzle tracer visuals, SoundPool SFX, and depth-occlusion-aware hitscan combat (`weapons/` + `combat/` + `audio/`).
3. Add offline target drones / AI bots (`ai/`) driving `Solo Drone Waves`.
4. Tag `v0.3.0` (or `v0.4.0`) to publish a GitHub Release APK.
