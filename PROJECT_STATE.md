# PROJECT_STATE — LightWars AR (Offline LAN)

Last Updated: 2026-12-28 (Commit #1 — Base Scaffold)

## Architecture Summary

- **Language / UI**: Kotlin `2.2.21` + Jetpack Compose (BOM `2025.12.00`, Material 3 `1.4.0`)
- **AR / 3D Rendering**: `io.github.sceneview:arsceneview:2.3.5` (Google Filament `1.68.2` + `com.google.ar:core:1.52.0`, 16 KB page-aligned native libraries)
- **Networking (Zero Internet)**: Pure Android `NsdManager` (mDNS) + coroutine-backed `java.net.DatagramSocket` (UDP port `47777`)
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`
  - *Note*: `compileSdk = 36` is required by `androidx.core:core-ktx:1.17.0`, `androidx.compose.ui:ui:1.10.0`, and `androidx.activity:activity-compose:1.12.2` pulled by SceneView `2.3.5`. SceneView `4.x` (`4.84.0`) was evaluated and deferred because it requires JDK 21, AGP `9.4.1`, Kotlin `2.3.20+`, and `compileSdk = 37`.
- **CI/CD**: `.github/workflows/build-apk.yml` — builds and unit-tests on every push on `ubuntu-latest` (JDK 17), uploads debug APK artifact, publishes GitHub Release on `v*` tags.

## Module Progress

| Package | Responsibility | Status |
|---|---|---|
| `ar/` | ARCore session, anchor calibration, SceneView rendering, availability check | Contracts + `ArAvailabilityChecker` |
| `network/` | Offline LAN discovery (`NsdManager`) + UDP `DatagramSocket` state sync | Contracts + `UdpLanTransport` |
| `weapons/` | Weapon specs, recoil, reload, ammo state, projectiles/hitscan | Contracts scaffolded |
| `combat/` | Health/shields, hit registration, eliminations, match state | Contracts scaffolded |
| `ai/` | Offline drone/bot AI for solo training and squad fill | Contracts scaffolded |
| `ui/` | Jetpack Compose theme, HUD, lobby, reticle, settings screens | `LightWarsTheme` + `StarterHomeScreen` |
| `audio/` | Low-latency `SoundPool` effects & haptic feedback | Contracts scaffolded |
| `settings/` | Offline user preferences & calibration flags | `GameSettings` + unit tests |

## Next Milestones

1. Implement `NsdManager` discovery + LAN lobby screen (`network/` + `ui/`) with API 34+ `registerServiceInfoCallback` support and fallback for API 26–33.
2. Integrate live `ARScene` camera preview, plane detection, and shared origin anchor calibration (`ar/`).
3. Add weapon firing loop, muzzle tracer visuals, SoundPool SFX, and hitscan combat (`weapons/` + `combat/` + `audio/`).
4. Add offline target drones / AI bots (`ai/`).
5. Tag `v0.1.0` to publish first GitHub Release APK.
