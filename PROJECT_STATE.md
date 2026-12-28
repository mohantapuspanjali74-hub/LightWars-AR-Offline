# PROJECT_STATE — fps Ar offline (Offline LAN)

Last Updated: 2026-12-28 (Upgrade 3 — Full HUD Customization Editor, Presets & JSON Persistence)

## Architecture Summary

- **Display Name**: `fps Ar offline` (package ID `com.lightwars.ar` kept intact)
- **App Version**: `1.3.0` (`versionCode = 9`), locked to `sensorLandscape`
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
- **Weapons, Scopes, Combat, Drones & Procedural Audio**:
  - `WeaponRegistry` / `WeaponController`: **VX-9 Pulse Rifle** (`1.6×` holographic red-dot), **M44 Scatter Blaster** (`1.25×` tight-choke sight), **K-7 Rail Sniper** (`3.0×` full-screen rail scope w/ mil-dots, live rangefinder, breath sway & dark vignette), **Arc Plasma Pistol** (`1.3×` glowing iron/holo sight, infinite ammo + overheat/vent).
  - Dedicated **SCOPE** button supporting **Toggle** and **Hold** modes (`ScopeMode` persisted in Settings), smooth animated ADS/zoom, reduced bullet spread/recoil, and reduced aim sensitivity while scoped.
  - **High-Detail PBR Gun Graphics (`WeaponRigAndVfx`)**: Brushed gunmetal specular gradients tinted by ARCore Light Estimation (`pixelIntensity`), picatinny rails, glowing energy coils, barrel shrouds, animated heat vents, live glowing ammo/charge LED strips, equip draw-in tilt, intense muzzle flash flares, ejecting energy casings, thicker 3-layer neon-core plasma beams, and optional `assets/models/*.glb` override hook (`WeaponModelHooks`).
  - `HitboxSystem` / `CombatController` / `HapticsController`: Head sphere (`2×` crit) + Torso capsule (`1×`), `100 HP + 50 Energy Shield` (`4s` regen delay), `5s` respawn timer, `2s` spawn shield, Android `VibrationEffect` haptics.
  - `DroneWaveManager`: Escalating waves of floating, strafing neon target drones clamped **`0.6 m` closer** than any measured depth wall, enlarged hit-sphere radii (`0.42 m` base, `0.34 m` min), auto-cleared in PvP LAN matches.
  - `SynthSoundEngine` (`WavSynth` + `SoundPool`): 12 synthesized 16-bit PCM WAV SFX (including `OPTIC_ZOOM_IN` & `OPTIC_ZOOM_OUT`) — zero external audio assets.
- **Full HUD Customization (`HudLayoutConfig` + `HudLayoutEditorScreen`)**:
  - Accessible via **Customize HUD** in both **Settings** and **Pause** menu.
  - Independently customizable elements: **FIRE**, **SCOPE**, **RELOAD**, **SWAP WEAPON**, **RE-SYNC**, **MOTION RADAR**, **HP/SHIELD BAR**, **AMMO/HEAT PANEL**, and **KILLFEED**.
  - Free safe-area drag & drop, **Size** slider (`60%–160%`), **Opacity** slider (`20%–100%`), **Visibility** toggle for optional widgets, and 4 quick presets (**2-Finger Thumb**, **4-Finger Claw**, **Left-Handed**, **Reset to Default**).
  - Complete layout serialized as pure-Kotlin JSON in `SharedPreferences` (`KEY_HUD_LAYOUT_JSON`) and applied immediately in every match.
- **Build Toolchain**: Gradle `8.14.3` wrapper, AGP `8.13.2`, JDK `17` bytecode target
- **Android SDK Matrix**: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`

## Upgrade 1 Summary

1. Fixed ARCore `DEPTH16` decoding (`and 0x1FFF` mm mask), added `<= 0.30m` / `> 15.0m` noise rejection, replaced single-pixel sampling with **3×3 median depth** at rotated center UV, and increased wall-cover tolerance to **`0.45 m`** (both `DepthOcclusionChecker` and `ArArenaScreen`).
2. Updated `DroneWaveManager` to clamp spawn/strafe distance `0.6 m` closer than the nearest measured depth surface and enlarged drone hit-spheres (`0.30m → 0.42m`).
3. Replaced permanent blocked-reticle tint with a transient **`SHOT BLOCKED BY WALL (X.Xm)`** HUD banner shown only when a real wall blocks a shot; confirmed live Settings ON/OFF toggle wiring.
4. Renamed display name and APK output to **`fps Ar offline`** / **`fps-Ar-offline.apk`** across `strings.xml`, Splash screen, Main Menu header, `README.md`, and `.github/workflows/build-apk.yml` (keeping package ID `com.lightwars.ar` intact).

## Upgrade 2 Summary

1. **4-Weapon Scope System & Dedicated HUD Button**: Added dedicated `SCOPE` button on the combat HUD supporting `ScopeMode.TOGGLE` and `ScopeMode.HOLD` (persisted in `SettingsScreen`), smooth `animateFloatAsState` ADS/zoom transitions, reduced bullet spread & recoil (`WeaponController`), and 48% aim-sensitivity dampening while scoped.
2. **Per-Weapon Optic Overlays (`WeaponScopeOverlay`)**: K-7 Rail Sniper (`3.0×` full-screen scope with illuminated mil-dots, live rangefinder, breath sway & dark vignette), VX-9 Pulse Rifle (`1.6×` holographic red-dot illuminating on target lock), M44 Scatter Blaster (`1.25×` tight-choke ADS sight), and Arc Plasma Pistol (`1.3×` glowing iron/holo sight).
3. **Optic SFX (`SynthSoundEngine`)**: Added synthesized `OPTIC_ZOOM_IN` and `OPTIC_ZOOM_OUT` sound effects played on scope toggle/hold and automatic scope exit.
4. **High-Detail PBR Gun Rigs & VFX (`WeaponRigAndVfx`)**: Upgraded all 4 blasters with brushed gunmetal specular gradients tinted by ARCore `LightEstimate.pixelIntensity`, picatinny rails, glowing coils, barrel shrouds, animated heat vents, live ammo/charge LED strips, equip draw-in tilt, intense muzzle flash flares, ejecting `CasingParticleVfx` energy casings, and 3-layer neon-core plasma beams.
5. **Custom 3D Model Hook (`WeaponModelHooks`)**: Added optional `assets/models/<slug>.glb` resolver (`vx9_pulse_rifle.glb`, `m44_scatter_blaster.glb`, `k7_rail_sniper.glb`, `arc_plasma_pistol.glb`) wired in both `ArmoryScreen` and `ArArenaScreen`.

## Upgrade 3 Summary

1. **HUD Layout Model & JSON Persistence (`HudLayoutConfig` + `SettingsRepository`)**: Added `HudElementId`, `HudElementPlacement`, `HudPreset`, safe-area/scale/opacity clamping, pure-Kotlin JSON encoder/decoder (zero extra deps, malformed-JSON fallback), and `KEY_HUD_LAYOUT_JSON` persistence in `SharedPreferences`.
2. **Interactive Layout Editor (`HudLayoutEditorScreen`)**: Full-screen drag & drop editor over a live preview backdrop (grid, reticle, mock target, blaster silhouette) with a collapsible inspector dock containing **Size** (`60%–160%`), **Opacity** (`20%–100%`), **Visibility Toggle** for optional widgets (`RE-SYNC`, `MOTION RADAR`, `HP/SHIELD BAR`, `AMMO/HEAT PANEL`, `KILLFEED`; core buttons locked ON), and **4 Quick Presets** (`2-Finger Thumb`, `4-Finger Claw`, `Left-Handed`, `Reset to Default`).
3. **End-to-End Integration**: Added **Customize HUD** entries in both **Settings** (`MenuAndScreens.kt`) and **Pause** (`TacticalHudComponents.kt`), wired `AppDestination.HUD_EDITOR` in `MainActivity.kt`, and updated `ArArenaScreen.kt` to position all 9 HUD elements pixel-identically via shared `Modifier.placeHudElement(...)`.

## Module Status

| Package | Status |
|---|---|
| `ar/` | **v1.3.0 Ready** (Light Estimation) + unit tests |
| `network/` | **v1.3.0 Ready** + loopback integration tests |
| `weapons/` | **v1.3.0 Ready** (ADS modifiers, equip tilt, `.glb` hook) + unit tests |
| `combat/` | **v1.3.0 Ready** + unit tests |
| `ai/` | **v1.3.0 Ready** + unit tests |
| `audio/` | **v1.3.0 Ready** (12 WAV SFX incl. optic zoom) + unit tests |
| `ui/` | **v1.3.0 Ready** (HUD Editor, 4-weapon scopes, PBR rigs, casings) + unit tests |
| `settings/` | **v1.3.0 Ready** (`HudLayoutConfig` JSON, `ScopeMode`) + unit tests |
