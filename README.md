# LightWars AR (Offline LAN)

Offline multiplayer ARCore FPS starter project built with Kotlin, Jetpack Compose, SceneView, and Google Filament — designed for zero-internet local Wi-Fi or phone hotspot matches.

## Verified Stack

- **Gradle Wrapper**: `8.14.3`
- **AGP**: `8.13.2`
- **Kotlin / Compose Compiler**: `2.2.21`
- **Compose BOM**: `2025.12.00`
- **SceneView**: `io.github.sceneview:arsceneview:2.3.5` (Filament `1.68.2`, 16 KB page-aligned)
- **ARCore**: `com.google.ar:core:1.52.0`
- **Coroutines**: `1.10.2`
- **SDK**: `minSdk 26` / `targetSdk 35` / `compileSdk 36` (JDK `17`)

See [PROJECT_STATE.md](PROJECT_STATE.md) for architecture notes and roadmap.

## Build Locally

```bash
./gradlew testDebugUnitTest assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`

## CI/CD

Every push runs `.github/workflows/build-apk.yml`, which compiles, runs unit tests, and uploads the downloadable debug APK as a workflow artifact (`LightWars-AR-Offline-debug-apk`). Pushing a tag matching `v*` publishes a GitHub Release with the APK attached.
