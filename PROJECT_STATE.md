# PROJECT_STATE — LightWars AR (Offline LAN)

Last Updated: 2026-12-28 (Milestone 2 — AR Core, Shared Origin & Cover Occlusion)

## Architecture Summary

- **App Version**: `0.2.0-ar-core` (`versionCode = 2`), locked to `sensorLandscape`
- **Language / UI**: Kotlin `2.2.21` + Jetpack Compose (BOM `2025.12.00`, Material 3 `1.4.0`)
- **AR / 3D Rendering**: `io.github.sceneview:arsceneview:2.3.5` (Google Filament `1.68.2` + `com.google.ar:core:1.52.0`, 16 KB page-aligned native libraries)
- **Shared-Space Calibration**: 100% offline `AugmentedImageDatabase` (`assets/calibration_marker.png`, also copied to repo root `calibration_marker.png`, `20 cm` physical width) — zero Cloud Anchors
- **Real-World Cover Occlusion**: `DepthOcclusionChecker` using ARCore `acquireDepthImage16Bits()` at screen center `(0.5, 0.5)` with `0.15 m` tolerance and guaranteed native `Image.close()`
- **Networking (Zero Internet)**: Pure Android `NsdManager` (mDNS) + coroutine-backed `java.net.DatagramSocket` (UDP port `47777`)
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`
- **CI/CD**: `.github/workflows/build-apk.yml` — builds and unit-tests on every push on `ubuntu-latest` (JDK 17), uploads debug APK artifact, publishes GitHub Release on `v*` tags.

## Module Progress

| Package | Responsibility | Status |
|---|---|---|
| `ar/` | `ARSessionController` (`DepthMode.AUTOMATIC`, `FocusMode.AUTO`), `SharedOriginCalibrator` (offline marker transform + `reSyncOrigin()`), `DepthOcclusionChecker` (`acquireDepthImage16Bits()` @ `(0.5,0.5)` w/ `0.15m` tolerance), `NoArSimulationController` | **Milestone 2 Complete** + unit tests |
| `network/` | Offline LAN discovery (`NsdManager`) + UDP `DatagramSocket` state sync | Contracts + `UdpLanTransport` |
| `weapons/` | Weapon specs, recoil, reload, ammo state, projectiles/hitscan | Contracts scaffolded |
| `combat/` | Health/shields, hit registration, eliminations, match state | Contracts scaffolded |
| `ai/` | Offline drone/bot AI for solo training and squad fill | Contracts scaffolded |
| `ui/` | Landscape `StarterHomeScreen`, `ArArenaScreen` (Live AR + No-AR Simulation viewport, crosshair reticle, one-tap `RE-SYNC`, shot occlusion test) | **Milestone 2 Complete** |
| `audio/` | Low-latency `SoundPool` effects & haptic feedback | Contracts scaffolded |
| `settings/` | Offline user preferences & calibration flags | `GameSettings` + unit tests |

## Printable Calibration Marker

- Repo root copy: `calibration_marker.png` (`1024x1024`, high-contrast asymmetric fiducial with `FORWARD -Z` arrow and `ORIGIN (0,0,0)` center)
- Bundled asset: `app/src/main/assets/calibration_marker.png`
- Recommended print / display size: `20 cm × 20 cm` placed flat on a table or floor (`+Y` up, arrow pointing toward arena `-Z` forward).

## Next Milestones

1. Implement `NsdManager` discovery + LAN lobby screen (`network/` + `ui/`) with API 34+ `registerServiceInfoCallback` support and fallback for API 26–33.
2. Broadcast player shared-origin poses over UDP (`47777`) and render remote players/drones in SceneView `ARScene`.
3. Add weapon firing loop, muzzle tracer visuals, SoundPool SFX, and cover-aware hitscan combat (`weapons/` + `combat/` + `audio/`).
4. Add offline target drones / AI bots (`ai/`).
5. Tag `v0.2.0` (or `v0.3.0`) to publish a GitHub Release APK.
