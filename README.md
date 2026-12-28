# fps Ar offline — 100% Offline LAN FPS

Play sci-fi laser-tag AR battles with friends **without internet, accounts, or cloud servers**. Built with Kotlin, Jetpack Compose, SceneView/Filament, and ARCore.

---

## 1. Download & Install the `.apk` on Android

1. Open the [**Releases**](https://github.com/mohantapuspanjali74-hub/LightWars-AR-Offline/releases) tab or latest [**Actions → Build Android APK**](https://github.com/mohantapuspanjali74-hub/LightWars-AR-Offline/actions) run on GitHub.
2. Download **`fps-Ar-offline.apk`** directly on your Android phone.
3. Tap the downloaded file and allow **Install unknown apps** for your browser/file manager if prompted.
4. Launch **fps Ar offline** (landscape mode), grant **Camera** and **Nearby Wi-Fi Devices** permissions, and you're ready!
   - *No ARCore on your phone?* No problem — tap **Continue (Sim Mode Ready)** or **Solo Drone Waves** to play immediately in the built-in No-AR Simulation Viewport.

> Every commit push uploads a fresh **`fps-Ar-offline`** artifact containing **`fps-Ar-offline.apk`** under [**Actions → Build Android APK**](https://github.com/mohantapuspanjali74-hub/LightWars-AR-Offline/actions).

---

## 2. Print or Display the Shared Origin Marker (`calibration_marker.png`)

**fps Ar offline** aligns every phone into the **same 3D arena `(0, 0, 0)`** completely offline — **no Cloud Anchors or internet needed**.

- **Option A — Print it:** Download [`calibration_marker.png`](calibration_marker.png) from the repo root and print it flat on matte white paper at **`20 cm × 20 cm`** (about 8 in × 8 in). Tape it flat on the floor or a central table.
- **Option B — Second Screen:** Open **Main Menu → How to Calibrate** inside the app on a spare phone/tablet (or open `calibration_marker.png` full-screen with brightness turned up) and lay it flat on the floor/table.
- **Orientation:** Point the bold **`FORWARD -Z`** arrow down the center lane of your play area.
- **Mid-Match Drift Fix:** If AR tracking drifts during gameplay, tap **`RE-SYNC`** in the top bar and glance back at the marker for 1 second — it snaps `(0, 0, 0)` back **without disconnecting**.

---

## 3. Connect 2+ Players Offline via Mobile Hotspot

1. **Create a Local Network (No Mobile Data Required):**
   - Player 1 turns on Android **Mobile Hotspot** (no internet/cellular data needed — local Wi-Fi only).
   - Player 2+ connect their phones to Player 1's hotspot Wi-Fi (or everyone connects to the same offline Wi-Fi router).
2. **Host a Match:**
   - On Player 1's phone: **Main Menu → Host LAN Match**.
   - Enter your callsign, choose **Team Deathmatch (Red/Blue)** or **Free-For-All**, pick **Timer** (`3m / 5m / 10m`) and **Kill Limit** (`15 / 25 / 40`), and tap **START HOSTING (HOTSPOT/LAN)**.
   - Note the **Device IP** shown at the top-left (usually `192.168.43.1` on Android hotspots) in case a friend needs manual IP fallback.
3. **Join the Match:**
   - On each friend's phone: **Main Menu → Join LAN Match**.
   - The live **LAN Server Browser** radar auto-discovers hosts over UDP broadcast (`47775`) + `NsdManager` mDNS. Tap the room to join!
   - *Hotspot blocks broadcasts?* Type the host's IP into the **Manual IP Fallback** box and tap **JOIN IP**.
4. **Pick Teams, Ready Up & Play:**
   - Switch **Red / Blue** teams (in TDM), tap **Toggle Ready**, then the Host taps **Start Match**.
   - Every player taps **Live AR Arena** (or **Sim Arena**), scans the shared `calibration_marker.png`, and plays!

---

## Arsenal & Controls

- **VX-9 Pulse Rifle** — Full-auto, 30 mag, 18 dmg, 650 RPM, cyan bolts, 1.6s reload
- **M44 Scatter Blaster** — Semi-auto, 6 shells, 8×14 cone pellets, orange plasma, heavy kick
- **K-7 Rail Sniper** — 4-cell beam, 75 body / 150 headshot dmg, 1.2s cooldown, `2.5×` digital ADS zoom
- **Arc Plasma Pistol** — Infinite ammo sidearm, 22 dmg, overheat gauge + manual **Vent**, magenta bolts
- **Combat Rules** — `100 HP + 50 Energy Shield` (auto-regens after `4s` out of combat), `5s` respawn timer, `2s` spawn shield, real-world depth cover occlusion (`0.15m` tolerance), and procedural `SoundPool` synth audio + `VibrationEffect` haptics.

---

## Architecture & Local Build

See [PROJECT_STATE.md](PROJECT_STATE.md) for the full module breakdown.

- **Stack**: Kotlin `2.2.21`, Jetpack Compose (BOM `2025.12.00`), SceneView `2.3.5` (Filament `1.68.2`, 16 KB aligned), ARCore `1.52.0`, Coroutines `1.10.2`
- **SDK**: `minSdk 26` / `targetSdk 35` / `compileSdk 36` (JDK `17`, Gradle `8.14.3`, AGP `8.13.2`)

```bash
./gradlew testDebugUnitTest assembleDebug
```
