# PROJECT_STATE — LightWars AR (Offline LAN)

Last Updated: 2026-12-28 (Milestone 5 — Complete App Interface, Menus, HUD & Settings)

## Architecture Summary

- **App Version**: `0.5.0-ui-complete` (`versionCode = 5`), locked to `sensorLandscape`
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
  - `WeaponRegistry` / `WeaponController`: **VX-9 Pulse Rifle**, **M44 Scatter Blaster**, **K-7 Rail Sniper** (`2.5×` ADS zoom), **Arc Plasma Pistol** (infinite ammo + overheat/vent).
  - `HitboxSystem` / `CombatController` / `HapticsController`: Head sphere (`2×` crit) + Torso capsule (`1×`), `100 HP + 50 Energy Shield` (`4s` regen delay), `5s` respawn timer, `2s` spawn shield, Android `VibrationEffect` haptics.
  - `DroneWaveManager`: Escalating waves of floating, strafing neon target drones with fire-back cooldowns.
  - `SynthSoundEngine` (`WavSynth` + `SoundPool`): 10 synthesized 16-bit PCM WAV SFX — zero external audio assets.
- **Complete App Interface, HUD & Persistent Settings**:
  - **Menu Flow**: Animated `SplashPermissionsScreen` → `MainMenuScreen` (Host LAN, Join LAN, Solo Drone Waves, Armory/Loadout Preview, How to Calibrate w/ printable marker, Settings) → `LanLobbyScreen` (animated scanning radar server browser + Match Lobby) → `ArArenaScreen` → `MatchEndScoreboard` (K/D/HS/ACC%/MVP, Play Again, Return to Lobby).
  - **Tactical AR HUD** (75%+ camera view unobstructed): Dynamic crosshair + hitmarkers (white/gold/red), directional curved red damage arc + low-HP vignette, top bar (timer, scores/wave, ping, Pause, one-tap `RE-SYNC`), auto-fading 4-line killfeed, segmented glowing HP+Shield bars, rotating circular **AR Motion Radar**, translucent **FIRE / ADS / RELOAD / SWAP** controls, **Calibration Overlay**, and **Pause Overlay**.
  - **Settings (`SettingsRepository`, SharedPreferences)**: `30 FPS (Cool)` / `60 FPS`, AR Depth Occlusion ON/OFF, Graphics Quality (`Low`/`Med`/`High`), Aim/Gyro sensitivity, Left/Right-handed HUD swap, HUD opacity, Vibration ON/OFF, Callsign, Master & SFX volume sliders, Team Color preference.
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`
- **CI/CD**: `.github/workflows/build-apk.yml` — builds and unit-tests on every push on `ubuntu-latest` (JDK 17), uploads debug APK artifact, publishes GitHub Release on `v*` tags.

## Module Progress

| Package | Responsibility | Status |
|---|---|---|
| `ar/` | `ARSessionController`, `SharedOriginCalibrator` + `reSyncOrigin()`, `DepthOcclusionChecker`, `NoArSimulationController` | **Complete** + unit tests |
| `network/` | `LanDiscoveryManager`, `LanProtocol`, `HybridLanEngine` (TCP + 30Hz UDP), `MatchManager` | **Complete** + loopback tests |
| `weapons/` | `WeaponRegistry` (4 sci-fi blasters), `WeaponController` (ammo, reload, overheat/vent, 2.5× ADS, cone pellets) | **Complete** + unit tests |
| `combat/` | `HitboxSystem`, `CombatController`, `HapticsController` | **Complete** + unit tests |
| `ai/` | `DroneWaveManager` | **Complete** + unit tests |
| `audio/` | `WavSynth` + `SynthSoundEngine` (10 procedural WAV SFX) | **Complete** + unit tests |
| `ui/` | `SplashPermissionsScreen`, `MainMenuScreen`, `ArmoryScreen`, `HowToCalibrateScreen`, `SettingsScreen`, `LanLobbyScreen` (radar browser + lobby), `ArArenaScreen` (tactical HUD + calibration/pause overlays), `WeaponRigAndVfx`, `TacticalHudComponents`, `MatchEndScoreboard` | **Milestone 5 Complete** + unit tests |
| `settings/` | `GameSettings` + `SettingsRepository` (SharedPreferences) | **Milestone 5 Complete** + unit tests |

## Printable Calibration Marker

- Repo root: `calibration_marker.png` (`1024×1024`, recommended `20 cm × 20 cm`)
- Asset copy: `app/src/main/assets/calibration_marker.png`

## Next Steps

1. Tag `v1.0.0` (or `v0.5.0`) to trigger an official downloadable GitHub Release APK.
2. Field-test on 2 Android phones over a Mobile Hotspot with the printed/displayed `calibration_marker.png`.
3. Optional polish: bump GitHub Actions workflow actions (`setup-java@v5`, Node 24 actions) and add ProGuard/R8 release signing.
