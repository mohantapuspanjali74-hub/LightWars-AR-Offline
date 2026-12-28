# PROJECT_STATE — fps Ar offline (Offline LAN)

Last Updated: 2026-12-28 (Upgrade 1 — Depth Occlusion Fix, Drone Spawn Clamping & App Rename)

## Architecture Summary

- **Display Name**: `fps Ar offline` (package ID `com.lightwars.ar` kept intact)
- **App Version**: `1.1.0` (`versionCode = 7`), locked to `sensorLandscape`
- **APK Artifact / Release Name**: `fps-Ar-offline.apk` (uploaded on every push and `v*` tag via `.github/workflows/build-apk.yml`)
- **Language / UI**: Kotlin `2.2.21` + Jetpack Compose (BOM `2025.12.00`, Material 3 `1.4.0`)
- **AR / 3D Rendering**: `io.github.sceneview:arsceneview:2.3.5` (Google Filament `1.68.2` + `com.google.ar:core:1.52.0`, 16 KB page-aligned native libraries)
- **Shared-Space Calibration**: 100% offline `AugmentedImageDatabase` (`assets/calibration_marker.png`, also copied to repo root `calibration_marker.png`, `20 cm` physical width) — zero Cloud Anchors
- **Real-World Cover Occlusion (`DepthOcclusionChecker`)**:
  - Uses ARCore `acquireDepthImage16Bits()` with `rawSample.toInt() and 0x1FFF` millimeter extraction.
  - **3×3 median depth sample** at rotated center UV (`Coordinates2d.VIEW_NORMALIZED -> TEXTURE_NORMALIZED`).
  - Ignores invalid/noise readings (`<= 0.30 m` or `> 15.0 m`, including `0`) as "no obstacle" — never falsely blocks shots.
  - Cover tolerance increased to **`0.45 m`**, guaranteed native `Image.close()`, transient HUD warning shown **only** when a real wall blocks a shot, plus live Settings ON/OFF toggle (`setDepthOcclusionEnabled`).
- **Offline LAN Multiplayer (Zero Internet)**:
  - Discovery (`LanDiscoveryManager`): UDP broadcast beacons (`47775`) + hotspot subnet sweep + `WifiManager.MulticastLock` + `NsdManager` fallback + manual IPv4 entry + clean `release()`.
  - Reliable Control (`HybridLanEngine` TCP `47776`): Lobby, teams, ready (TDM & FFA), match start/end, hits, damage, kills, respawns, scoreboard sync, ping/latency heartbeats, client event forwarding.
  - Real-Time Sync (`HybridLanEngine` UDP `47777` at `30 Hz`): Compact binary `LWP1` packets with shared-space poses, firing state, and laser tracer coordinates.
  - Match Rules (`MatchManager`): TDM (Red vs Blue), Free-For-All, Solo Drone Waves, configurable timer (`5 min`), kill limit (`25`), `5s` respawn timer, rematch loop.
- **Weapons, Combat, Drones & Procedural Audio**:
  - `WeaponRegistry` / `WeaponController`: **VX-9 Pulse Rifle**, **M44 Scatter Blaster**, **K-7 Rail Sniper** (`2.5×` ADS zoom), **Arc Plasma Pistol** (infinite ammo + overheat/vent).
  - `HitboxSystem` / `CombatController` / `HapticsController`: Head sphere (`2×` crit) + Torso capsule (`1×`), `100 HP + 50 Energy Shield` (`4s` regen delay), `5s` respawn timer, `2s` spawn shield, Android `VibrationEffect` haptics.
  - `DroneWaveManager`: Escalating waves of floating, strafing neon target drones clamped **`0.6 m` closer** than any measured depth wall, enlarged hit-sphere radii (`0.42 m` base, `0.34 m` min), auto-cleared in PvP LAN matches.
  - `SynthSoundEngine` (`WavSynth` + `SoundPool`): 10 synthesized 16-bit PCM WAV SFX — zero external audio assets.
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`

## Upgrade 1 Summary

1. Fixed ARCore `DEPTH16` decoding (`and 0x1FFF` mm mask), added `<= 0.30m` / `> 15.0m` noise rejection, replaced single-pixel sampling with **3×3 median depth** at rotated center UV, and increased wall-cover tolerance to **`0.45 m`** (both `DepthOcclusionChecker` and `ArArenaScreen`).
2. Updated `DroneWaveManager` to clamp spawn/strafe distance `0.6 m` closer than the nearest measured depth surface and enlarged drone hit-spheres (`0.30m → 0.42m`).
3. Replaced permanent blocked-reticle tint with a transient **`SHOT BLOCKED BY WALL (X.Xm)`** HUD banner shown only when a real wall blocks a shot; confirmed live Settings ON/OFF toggle wiring.
4. Renamed display name and APK output to **`fps Ar offline`** / **`fps-Ar-offline.apk`** across `strings.xml`, Splash screen, Main Menu header, `README.md`, and `.github/workflows/build-apk.yml` (keeping package ID `com.lightwars.ar` intact).

## Module Status

| Package | Status |
|---|---|
| `ar/` | **v1.1.0 Ready** + unit tests |
| `network/` | **v1.1.0 Ready** + loopback integration tests |
| `weapons/` | **v1.1.0 Ready** + unit tests |
| `combat/` | **v1.1.0 Ready** + unit tests |
| `ai/` | **v1.1.0 Ready** + unit tests |
| `audio/` | **v1.1.0 Ready** + unit tests |
| `ui/` | **v1.1.0 Ready** + unit tests |
| `settings/` | **v1.1.0 Ready** + unit tests |
