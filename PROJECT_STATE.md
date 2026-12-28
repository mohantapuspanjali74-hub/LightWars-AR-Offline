# PROJECT_STATE — LightWars AR (Offline LAN)

Last Updated: 2026-12-28 (Milestone 6 — v1.0.0 Release Polish, Audit & GitHub Release)

## Architecture Summary

- **App Version**: `1.0.0` (`versionCode = 6`), locked to `sensorLandscape`
- **Release Asset**: `LightWars-AR-v1.0.0.apk` (published automatically via `.github/workflows/build-apk.yml` on tag `v*`)
- **Language / UI**: Kotlin `2.2.21` + Jetpack Compose (BOM `2025.12.00`, Material 3 `1.4.0`)
- **AR / 3D Rendering**: `io.github.sceneview:arsceneview:2.3.5` (Google Filament `1.68.2` + `com.google.ar:core:1.52.0`, 16 KB page-aligned native libraries)
- **Shared-Space Calibration**: 100% offline `AugmentedImageDatabase` (`assets/calibration_marker.png`, also copied to repo root `calibration_marker.png`, `20 cm` physical width) — zero Cloud Anchors
- **Real-World Cover Occlusion**: `DepthOcclusionChecker` using ARCore `acquireDepthImage16Bits()` at screen center `(0.5, 0.5)` with `0.15 m` tolerance, guaranteed native `Image.close()`, and live Settings toggle (`setDepthOcclusionEnabled`)
- **Offline LAN Multiplayer (Zero Internet)**:
  - Discovery (`LanDiscoveryManager`): UDP broadcast beacons (`47775`) + hotspot subnet sweep + `WifiManager.MulticastLock` + `NsdManager` fallback + manual IPv4 entry + clean `release()` executor shutdown.
  - Reliable Control (`HybridLanEngine` TCP `47776`): Lobby, teams, ready (TDM & FFA), match start/end, hits, damage, kills, respawns, scoreboard sync, ping/latency heartbeats, client event forwarding.
  - Real-Time Sync (`HybridLanEngine` UDP `47777` at `30 Hz`): Compact binary `LWP1` packets with shared-space poses, firing state, and laser tracer coordinates.
  - Match Rules (`MatchManager`): TDM (Red vs Blue), Free-For-All, Solo Drone Waves, configurable timer (`5 min`), kill limit (`25`), `5s` respawn timer, rematch loop.
- **Weapons, Combat, Drones & Procedural Audio**:
  - `WeaponRegistry` / `WeaponController`: **VX-9 Pulse Rifle**, **M44 Scatter Blaster**, **K-7 Rail Sniper** (`2.5×` ADS zoom), **Arc Plasma Pistol** (infinite ammo + overheat/vent).
  - `HitboxSystem` / `CombatController` / `HapticsController`: Head sphere (`2×` crit) + Torso capsule (`1×`), `100 HP + 50 Energy Shield` (`4s` regen delay), `5s` respawn timer, `2s` spawn shield, Android `VibrationEffect` haptics.
  - `DroneWaveManager`: Escalating waves of floating, strafing neon target drones (auto-cleared in PvP LAN matches).
  - `SynthSoundEngine` (`WavSynth` + `SoundPool`): 10 synthesized 16-bit PCM WAV SFX — zero external audio assets.
- **Complete App Interface & Settings**:
  - Animated `SplashPermissionsScreen` → `MainMenuScreen` → `LanLobbyScreen` (scanning radar browser + Match Lobby) → `ArmoryScreen` → `HowToCalibrateScreen` → `SettingsScreen` (SharedPreferences) → `ArArenaScreen` (75%+ unobstructed tactical HUD, radar, killfeed, hitmarkers, directional damage arc, calibration/pause overlays) → `MatchEndScoreboard` (K/D/HS/ACC%/MVP).
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`

## Milestone 6 Audit Results

- **Zero** `TODO` / `FIXME` / stubbed implementations found across `app/src/`.
- Removed superseded dead screen `ui/StarterHomeScreen.kt`.
- Added `LanDiscoveryManager.release()` (`nsdExecutor.shutdownNow()`) and `HybridLanEngine.release()` to prevent executor/coroutine leaks on `MainActivity.onDestroy()`.
- Fixed host `Ping` handler to avoid writing stale RTT values.
- Forwarded reliable TCP combat events (`DamageApplied`, `KillEvent`, `RespawnEvent`, `MatchEnded`, `StartMatch`) to clients via `MatchManager.emitRemoteEvent(...)` and wired them into `ArArenaScreen` killfeed, damage arc, haptics, and shield-break audio.
- Added `ARSessionController.setDepthOcclusionEnabled(...)` for live Settings battery/CPU control.
- Exposed `TOGGLE READY` in Free-For-All lobbies (previously TDM-only).
- Auto-clear Solo AI drones during active multiplayer PvP matches (`players.size > 1 && mode != SOLO_DRONE_WAVES`).
- Scaled Sim-mode turn step by `settings.aimSensitivity`.
- Updated `.github/workflows/build-apk.yml` so version tags publish `LightWars-AR-<tag>.apk` (`LightWars-AR-v1.0.0.apk`).

## Module Status

| Package | Status |
|---|---|
| `ar/` | **v1.0.0 Ready** + unit tests |
| `network/` | **v1.0.0 Ready** + loopback integration tests |
| `weapons/` | **v1.0.0 Ready** + unit tests |
| `combat/` | **v1.0.0 Ready** + unit tests |
| `ai/` | **v1.0.0 Ready** + unit tests |
| `audio/` | **v1.0.0 Ready** + unit tests |
| `ui/` | **v1.0.0 Ready** + unit tests |
| `settings/` | **v1.0.0 Ready** + unit tests |
