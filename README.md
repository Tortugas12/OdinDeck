# OdinDeck

A gamepad-first Android home launcher built for **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, USB-C/HDMI external displays, and Android phones in portrait or landscape.

OdinDeck puts local ROMs, your self-hosted **RomM** library, optional **Seerr** (Jellyseerr / Overseerr) and **Redump Importer** **Media Discovery** controls, **Playnite** PC games, remote-play apps, **Jellyfin** media, and everyday Android apps on one quiet, controller-friendly shelf—no desktop widgets or tiny touch targets required.

> **Release `v2.0.0`:** First major public release — `:app` **`v2.0.0`** (`versionCode 30`), `:viture-beast-plugin` **`v1.5.0`** (`versionCode 5`), and `playnite-bridge` **`v1.0.0`**. Signed Android APKs and the Windows `.pext` package are distributed via GitHub Releases (or built from source); prebuilt APKs are not committed to Git.

## Key Features

- **Unified Game Library, Media Discovery & Downloads Hub:** Browse local ROMs (via Android SAF), **RomM**, and **Playnite** PC games side by side across **Home**, **All Games**, **Systems**, **Streaming**, conditional **Media**, conditional **Discover**, and conditional **Downloads**, with a **RomM BIOS Manager** under **Settings → Storage & Library**. Configure optional **Seerr** (Jellyseerr / Overseerr) inside **Settings → Jellyfin Media** and **Redump Importer** inside **Settings → RomM Server** (with non-destructive enable toggles and LAN/Tailscale routing) to unlock the unified **Discover** tab (**Movies/TV** when Jellyfin + Seerr are active, **ROMs** when RomM + Redump Importer are active, and **Requests** combining active ROM downloads and Movie/TV requests) and merge live transfers in **Downloads → qBittorrent** alongside service-filtered **Device Downloads**. Turning off Jellyfin hides **Media** unless local videos are detected (showing only populated **Movies** / **TV Shows** subtabs); turning off both RomM and Jellyfin hides **Downloads**.
- **Multi-Display & Dual-Screen Support:** Routes games, emulators, and apps across single-screen handhelds, AYN Thor Pro's built-in bottom OLED Companion Deck (including 3-display mode with an external monitor or XR glasses), and USB-C/HDMI monitors or TVs with 10-foot Couch Mode scaling.
- **XR Spatial 3D SBS Interface:** Automatically switches to a 7-plane floating 3D Side-by-Side (SBS) layout on `3840×1080` / `3840×1200` displays—including dedicated 3D XMB stages for **All Games**, **Systems**, **Media (Jellyfin)**, and **Discover (Seerr & Redump Importer)**—with live XR controls in Quick Console, auto-2D playback during Jellyfin video, and pre-launch mode restore on game exit.
- **Companion & Single-Screen Media Controls:** Control Spotify, podcasts, and other Android media apps from the Companion **Media** tab, persistent mini-player strip, or Quick Console / `♪` HUD pill without stealing gamepad focus.
- **GPU Driver Manager (`Settings → Emulators`):** Detects the device's Vulkan/EGL GPU, polls pre-configured and custom GitHub Release feeds via ETag checks, matches releases against a compatibility manifest, and installs to supported emulators via Shizuku `UserService` (`uid=2000`) or Root—with automatic SAF `Drivers/` fallback on unrooted devices.
- **4-Edge Frosted-Glass Overlays & Themes:** Mutually exclusive edge overlays (**Media Card**, **Apps Drawer**, **Quick Console**, **Settings Drawer**) with 4-way edge swipe gestures, global **Quick Search (`R2` / `Ctrl+K`)**, and 11 built-in theme packs with visual swatch selection.
- **Adaptive Phone & Handheld Layouts:** Respects system rotation (`Auto` / `Landscape` / `Portrait`) on phones while keeping external monitors, TVs, and XR glasses in landscape.
- **Guided First-Run Onboarding:** Live plain-English checklist with controller-shortcut hints covering **Default Home Screen**, **Game Folder**, and optional **RomM Server / PC** setup.
- **Zero-Root PC Trackpad & Hotkeys:** Pairs with **OdinDeck Playnite Bridge** on Windows over Private LAN or Tailscale using manual single-use 6-digit pairing, DPAPI token storage, and opt-in Win32 `SendInput` remote control.

## Supported Devices & Topologies

| Device / Setup | Display Topology | Highlights |
|---|---|---|
| **AYN Odin 3 Pro** | Single-screen handheld (`#0`), optional external display / XR | `PServerBinder` Perf, Fan, and Bypass Charging toggles in Quick Console; dedicated bottom-right Anchor Recenter button |
| **AYN Thor Pro** | Dual-screen (`#0` top + built-in bottom OLED) or 3-display (`#0` black + bottom Companion + external) | Dynamic `DP Screen` classification, explicit `setLaunchDisplayId` routing, always-focusable `SecondaryDisplayActivity` |
| **VITURE Beast XR Glasses** | External `1920×1200` 2D or `3840×1080` 3D SBS | Signature-verified `:viture-beast-plugin` APK (`dev.odindeck.PLUGIN`) for 3DoF, dimming, wear detection, and UltraWide 32:9 |
| **USB-C / HDMI Monitors & TVs** | External display + handheld OLED blackout or Companion Deck | Optional 10-foot Couch Mode TV scaling and plug-and-play external launch routing |
| **Android Phones** | Portrait or landscape single-screen | Compact adaptive layouts and touch-friendly 48dp minimum interactive targets |

## Controls at a Glance

| Input | Action |
|---|---|
| **D-Pad / Left Stick** | Move between tiles, switch Home rows, scroll XMB grids, and navigate drawers |
| **`A` / `B`** *(swappable)* | Confirm / Go Back (or close the active submenu/drawer) |
| **`L1` / `R1`** | Switch top tabs (**Home → All Games → Systems → Streaming → Media → Discover → Downloads**) or Settings pages |
| **`L2` / `R2`** | Switch sub-tabs in the docked sub-bar (e.g., **Media**, **Discover**, **Downloads**) |
| **`X`** *(or long-press)* | Open game **Quick Actions** (Launch, Details, Favorite, Backlog, Collections, Sync Saves, 3D SBS Capable, Offload/Delete) |
| **`Y`** | Focus inline filter bar when at top, or open the adaptive **Filter Popup Overlay** when scrolled |
| **`Search`** *(or `Ctrl+K`)* | Open **Global Quick Search** across games, apps, streaming services, and Settings |
| **`L3`** *(or HUD `Apps` / Swipe Up)* | Open **Apps Drawer** |
| **`Select`** *(or Swipe Right)* | Open **Settings Drawer** |
| **`Start`** *(or HUD Tune / Swipe Left)* | Open **Quick Console** |
| **`R3`** *(or HUD `♪` pill / Swipe Down)* | Open **Media Overlay Card** |
| **`Home`** | Dismiss overlays and return to **Home** |
| **Bottom-Right Button** *(Odin 3 Pro)* | **VITURE Beast Anchor Recenter** when Anchor mode is active |

## Quick Setup & Install

1. **Get the APKs:**
   - **Build from source** (see below) to produce `:app` (`OdinDeck`) and optional `:viture-beast-plugin`, **or** download the latest build artifact from GitHub Actions (`build-release-apk.yml`).
   - Install with ADB (or your device file manager):
     ```bash
     adb install -r android/app/build/outputs/apk/debug/app-debug.apk
     # Optional, for VITURE Beast XR hardware integration:
     adb install -r plugins/viture-beast-plugin/build/outputs/apk/debug/viture-beast-plugin-debug.apk
     ```
   - *(Windows Playnite Bridge only)* Download `OdinDeckPlayniteBridge-v0.8.0.pext` from the GitHub Release (or [`releases/OdinDeckPlayniteBridge-v0.8.0.pext`](releases/OdinDeckPlayniteBridge-v0.8.0.pext) once rebuilt).
2. **Complete Onboarding:** Follow the on-screen checklist to set OdinDeck as your **Default Home**, select your base ROM folder via Android SAF, and optionally connect **RomM** or **Playnite Bridge**.
3. **Optional Permissions:**
   - Grant **Notification Access** from the **Media** tab or overlay for live media controls (on sideloaded Android 13+ builds, use the built-in **App Info** helper to allow restricted settings).
   - Enable **Shizuku** (or Root) if you want direct GPU driver installation and `/Android/data/` save sync.

## Integrations & Guides

| Integration | Scope | Guide |
|---|---|---|
| **Media Controls & GPU Driver Manager** | Core | [docs/integrations/companion-media-and-gpu-drivers.md](docs/integrations/companion-media-and-gpu-drivers.md) |
| **Companion App Launcher & Return Pill** | Dual-Screen / XR | [docs/integrations/companion-app-launcher.md](docs/integrations/companion-app-launcher.md) |
| **Jellyfin Media Streaming** | Core | [docs/integrations/jellyfin.md](docs/integrations/jellyfin.md) |
| **Seerr & Media Discovery (`Discover` Tab)** | Optional Core | [docs/integrations/seerr.md](docs/integrations/seerr.md) |
| **Redump Importer (`Discover` & `Downloads`)** | Optional Core | [docs/integrations/redump-importer.md](docs/integrations/redump-importer.md) |
| **VITURE Beast XR & External Displays** | External Plugin + Core | [docs/integrations/viture-beast-xr.md](docs/integrations/viture-beast-xr.md) |
| **Playnite Bridge** | Windows Companion (`.pext`) | [playnite-bridge/README.md](playnite-bridge/README.md) |

For module boundaries, display invariants, security constraints, and CI details, see [`ARCHITECTURE.md`](ARCHITECTURE.md). For release notes, see [`CHANGELOG.md`](CHANGELOG.md).

## Building from Source

Requirements: **JDK 21**, Android SDK (`local.properties`, `compileSdk 37.1` / `buildToolsVersion 37.0.0`, `minSdk 29`, `targetSdk 35`).

```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest \
  :plugin-api:ktlintCheck :plugin-api:detekt :plugin-api:testDebugUnitTest \
  :viture-beast-plugin:ktlintCheck :viture-beast-plugin:detekt :viture-beast-plugin:testDebugUnitTest \
  :app:assembleDebug :viture-beast-plugin:assembleDebug
```

- **Playnite Bridge (Windows, `net462`):**
  ```bash
  dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release
  ```
- **Hardware ADB Audit Script:** `./scripts/adb_audit_rev41.sh` (Linux/macOS) or `.\scripts\adb_audit_rev41.ps1` (Windows PowerShell)
- **Rebranding:** Update `APP_NAME`, `APP_ID`, `BRIDGE_NAME`, and `GITHUB_OWNER` in [`gradle.properties`](gradle.properties).

## Plugin & Licensing Boundary

OdinDeck is organized into three Gradle modules—`:app`, `:plugin-api`, and `:viture-beast-plugin`—keeping the main launcher and IPC contract 100% GPLv3-licensed (`GPL-3.0-only`):

- `:plugin-api` defines the AIDL/JSON contract (`dev.odindeck.PLUGIN`) secured by the signature-level permission `dev.odindeck.launcher.permission.BIND_PLUGIN_HOST` and runtime `checkSignatures` verification.
- `:viture-beast-plugin` compiles cleanly without proprietary binaries (`ADAPTER_FALLBACK` mode). To enable live VITURE hardware control locally, point `vitureSdkDir` in gitignored `local.properties` at the official VITURE XR Glasses C SDK (`v2.4.3+`); proprietary SDK files are never committed to this repo.

## Contributing & License

Pull requests and issues are welcome—keep changes formatted and passing `ktlint`, `detekt`, and unit tests before opening a PR against `main`.

Licensed under the **GNU General Public License v3.0 (`GPL-3.0-only`)** — Copyright (c) 2026 Tortugas12. See [`LICENSE`](LICENSE).
