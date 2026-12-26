# Turbo Lyon

An iOS-inspired **Glass UI Game Turbo** for Android — built in **Kotlin + Jetpack Compose** with real telemetry, zero fake RAM-boost gimmicks, and zero ads.

## Features (v1)
- **Glass UI Design System:** Frosted translucent cards, specular borders, ambient depth orbs, spring-animated switches, and a floating pill bottom dock.
- **Game Hub:** Auto-detects installed games, lets you manually add/remove any app, pin favorites, and launch with per-game profiles (*Balanced*, *Performance*, *Ultra Focus*).
- **Real-Time Telemetry Monitor:**
  - Live **TCP Ping & Jitter**
  - **Download / Upload Speed** (`TrafficStats`)
  - **RAM Usage** (`ActivityManager`)
  - **Battery %, Temperature (°C) & Charging State**
  - **Wi-Fi Signal Strength & Link Speed**
  - Rolling sparkline charts & local **Gaming Session History**
- **Floating In-Game Sidebar & HUD:** Draggable edge-swipe handle opening a translucent glass control card right over any game (live stats, DND, rotation lock, keep screen awake, brightness slider, quick stop).
- **Safe Restore:** Automatically restores your previous DND, rotation, and brightness settings when Turbo stops.

## Roadmap (v2)
- **Shizuku Pro Mode** (real FPS metrics, refresh rate presets, animation scale controls, standby management — still no root).

## Cloud Build (GitHub Actions)
Push this repo to GitHub — the included workflow (`.github/workflows/build-apk.yml`) automatically builds `app-debug.apk` on Ubuntu and uploads it as the **`TurboLyon-debug-apk`** artifact.
