# PROJECT_STATE — LightWars AR (Offline LAN)

Last Updated: 2026-12-28 (Milestone 4 — Weapons, Combat, Graphics VFX, Solo Drones & Audio)

## Architecture Summary

- **App Version**: `0.4.0-combat` (`versionCode = 4`), locked to `sensorLandscape`
- **Language / UI**: Kotlin `2.2.21` + Jetpack Compose (BOM `2025.12.00`, Material 3 `1.4.0`)
- **AR / 3D Rendering**: `io.github.sceneview:arsceneview:2.3.5` (Google Filament `1.68.2` + `com.google.ar:core:1.52.0`, 16 KB page-aligned native libraries)
- **Shared-Space Calibration**: 100% offline `AugmentedImageDatabase` (`assets/calibration_marker.png`, also copied to repo root `calibration_marker.png`, `20 cm` physical width) — zero Cloud Anchors
- **Real-World Cover Occlusion**: `DepthOcclusionChecker` using ARCore `acquireDepthImage16Bits()` at screen center `(0.5, 0.5)` with `0.15 m` tolerance and guaranteed native `Image.close()`
- **Offline LAN Multiplayer (Zero Internet)**:
  - Discovery (`LanDiscoveryManager`): UDP broadcast beacons (`47775`) + hotspot subnet sweep + `WifiManager.MulticastLock` + `NsdManager` fallback + manual IPv4 entry.
  - Reliable Control (`HybridLanEngine` TCP `47776`): Lobby, teams, ready, match start/end, hits, damage, kills, respawns, scoreboard sync, ping/latency heartbeats.
  - Real-Time Sync (`HybridLanEngine` UDP `47777` at `30 Hz`): Compact binary `LWP1` packets with shared-space poses, firing state, and laser tracer coordinates.
  - Match Rules (`MatchManager`): TDM (Red vs Blue), Free-For-All, Solo Drone Waves, configurable timer (`5 min`), kill limit (`25`), `5s` respawn timer, rematch loop.
- **Weapons, Combat, Drones & Procedural Audio**:
  - `WeaponRegistry` / `WeaponController`: **VX-9 Pulse Rifle** (full-auto, 30 mag, 18 dmg, 650 RPM, cyan, 1.6s reload), **M44 Scatter Blaster** (semi-auto, 6 shells, 8×14 cone pellets, orange), **K-7 Rail Sniper** (4-cell, 75/150 crit, 1.2s cooldown, 2.5× ADS zoom, white-cyan), **Arc Plasma Pistol** (infinite ammo, 22 dmg, overheat + manual vent, magenta).
  - `HitboxSystem` / `CombatController` / `HapticsController`: Head sphere (`2×` crit) + Torso capsule (`1×`), `100 HP + 50 Energy Shield` (`4s` regen delay), `5s` respawn timer, `2s` spawn shield, Android `VibrationEffect` haptics.
  - `DroneWaveManager`: Escalating waves of floating, strafing neon target drones with fire-back cooldowns for solo offline play.
  - `SynthSoundEngine` (`WavSynth` + `SoundPool`): In-code synthesized 16-bit PCM WAV SFX (all 4 blasters, hitmarker, headshot ping, shield break, reload click, low-HP alarm, elimination chime) — zero external audio assets.
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`
- **CI/CD**: `.github/workflows/build-apk.yml` — builds and unit-tests on every push on `ubuntu-latest` (JDK 17), uploads debug APK artifact, publishes GitHub Release on `v*` tags.

## Module Progress

| Package | Responsibility | Status |
|---|---|---|
| `ar/` | `ARSessionController`, `SharedOriginCalibrator` + `reSyncOrigin()`, `DepthOcclusionChecker`, `NoArSimulationController` | **Milestone 2 Complete** + unit tests |
| `network/` | `LanDiscoveryManager`, `LanProtocol`, `HybridLanEngine` (TCP + 30Hz UDP), `MatchManager` | **Milestone 3 Complete** + loopback tests |
| `weapons/` | `WeaponRegistry` (4 sci-fi blasters), `WeaponController` (ammo, reload, overheat/vent, 2.5× ADS, cone pellets) | **Milestone 4 Complete** + unit tests |
| `combat/` | `HitboxSystem` (head sphere + torso capsule), `CombatController` (100 HP / 50 shield / regen / respawn / spawn shield), `HapticsController` | **Milestone 4 Complete** + unit tests |
| `ai/` | `DroneWaveManager` (escalating strafing neon drones + fire-back) | **Milestone 4 Complete** + unit tests |
| `audio/` | `WavSynth` + `SynthSoundEngine` (10 procedural `SoundPool` WAV SFX) | **Milestone 4 Complete** + unit tests |
| `ui/` | `StarterHomeScreen`, `LanLobbyScreen`, `ArArenaScreen`, `WeaponRigAndVfx` (4 blaster rigs, recoil/sway/reload, muzzle flash, laser trails, sparks, damage popups, 2.5× ADS scope, team hologram fire-pulses) | **Milestone 4 Complete** |
| `settings/` | `GameSettings` local preferences | Complete + unit tests |

## Printable Calibration Marker

- Repo root: `calibration_marker.png` (`1024×1024`, recommended `20 cm × 20 cm`)
- Asset copy: `app/src/main/assets/calibration_marker.png`

## Next Milestones

1. Add `SettingsScreen` UI for callsign, audio volume, haptics toggle, and AR depth toggle.
2. Add end-of-match scoreboard overlay + one-tap rematch trigger directly inside `ArArenaScreen`.
3. Tag `v0.4.0` (or `v1.0.0`) to publish the first downloadable GitHub Release APK.
