# OdinDeck

**OdinDeck** is a visuals-first, gamepad-native **Android 15 Home Launcher** engineered for the **AYN Odin 3 Pro** (16:9 landscape, 120Hz, rooted Android 15) and modern Android handhelds.

## Highlights

- **iiSU-Inspired Handheld UI:** Horizontal platform carousel, 1:1 square cover art grid, dynamic blurred hero backgrounds (`18dp` blur + `250ms` crossfade), Light/Dark modes, importable JSON theme packs, full Android App Drawer, and 100% gamepad-first navigation (including optional Nintendo/Xbox A/B swap).
- **Native RomM Client (v5.4+ / v4.8+):**
  - Downloaded games render in **full vibrant color**; not-downloaded games render **desaturated & semi-transparent** (`saturation = 0f, alpha = 0.48f`) with a subtle cloud badge.
  - **Android 15 UIDT Resumable Downloader:** Multi-GB ROM downloads run via `JobScheduler` User-Initiated Data Transfer (`RomDownloadJobService`) immune to Android 15's 6-hour `dataSync` timeout, with HTTP `Range` + `If-Range` resume, `StatFs` free-space verification, streaming `.zip`/`.7z` extraction (with zip-slip protection), and automatic multi-disc `.m3u` generation.
  - **Bidirectional Save Sync:** RomM `/api/sync/negotiate` protocol with explicit `slot = "autosave"`, rolling **3-snapshot local backups**, 3-way conflict modal, offline queue, and a 3-tier Android 15 storage adapter (`Direct POSIX` → opt-in `Root libsu` → opt-in `Shizuku`).
  - **RetroAchievements:** Combines RomM `ra_id` + `hash_match` validation with direct RetroAchievements Web API caching.
- **PC Streaming (Artemis + Apollo + Playnite Bridge):**
  - Dedicated **PC / Artemis** platform card showing *all* owned PC games (Steam, Epic, GOG, Xbox, standalone) from the included Playnite 10 companion plugin (`playnite-bridge/`).
  - Installed PC games appear in full color and launch directly into Artemis (`com.limelight.root.noir` / `com.limelight.noir`); uninstalled PC games appear desaturated and trigger host install (`steam://install/<id>` / `PlayniteApi.InstallGame`) while opening Artemis into Steam Big Picture or Playnite Fullscreen.
  - Built-in **Wake-on-LAN** magic packet sender with live online reachability polling.
- **Unified Filter & Sort Bar:** Filter both RomM and PC libraries by **Name**, **Install Status** (`All` / `Installed` / `Not Installed`), **Sort** (`Recent`, `A–Z`, `Z–A`, `Added`, `Most Played`), and **Controller Support** (`Any` / `Full Controller` / `Partial+`).
- **17 Pre-Configured Android Emulators:** Dolphin, melonDS, RetroArch, Azahar, DuckStation, PPSSPP, ARMSX2, NetherSX2, ARMSX3, XenDroid, XenDroid+, Eden, Sudachi, Flycast, M64Plus FZ, Vita3K, and Cemu.

---

## Rebranding

All app branding is centralized in `gradle.properties` and exposed through `BrandConfig.kt`:

```properties
APP_NAME=OdinDeck
APP_ID=dev.odindeck.launcher
BRIDGE_NAME=OdinDeckPlayniteBridge
GITHUB_OWNER=Tortugas12
```

---

## Setup Guide

### 1. Build & Sideload on AYN Odin 3 Pro

```bash
./gradlew assembleDebug
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

For signed release builds, copy `keystore.properties.example` to `keystore.properties` (excluded by `.gitignore`) and run `./gradlew assembleRelease`.

On first launch, follow the **Onboarding Wizard** to:
1. Set OdinDeck as your **Default Home App** (`ROLE_HOME`).
2. Grant **All Files Access** (`MANAGE_EXTERNAL_STORAGE`) for `/storage/emulated/0/ROMs/` and microSD access.

### 2. Pair with RomM & Enable Android 15 Save Sync

1. Open **Settings → RomM Server**.
2. Enter your RomM server LAN IP or domain (OdinDeck auto-probes `http://` for LAN IPs and `https://` for domains).
3. Authenticate using an **8-digit Pairing Code** (RomM 4.8+), **QR Device Auth** (RomM 5.0+), or a manual `rmm_` **Client API Token**.
4. For emulators storing saves inside locked `Android/data/<pkg>/files/` folders (e.g., DuckStation, NetherSX2, Dolphin, Eden), enable **Root (`libsu`)** or **Shizuku** in **Settings → Gamepad, Storage & Android 15 Save Bridge**.

### 3. Install `OdinDeckPlayniteBridge` (Playnite 10) + Connect Apollo & Artemis

1. Build `playnite-bridge/OdinDeckPlayniteBridge.csproj` on Windows (targets `.NET Framework 4.6.2` + `PlayniteSDK 6.19.0`) and copy the output folder (`OdinDeckPlayniteBridge.dll` + `extension.yaml`) into `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\`.
2. Restart Playnite 10 and open **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge** to view or regenerate your **Shared LAN Bearer Token** (default port `47995`).
3. Allow inbound TCP port `47995` on Private networks in Windows Firewall (no admin `netsh urlacl` required):
   ```powershell
   New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge" -Direction Inbound -Protocol TCP -LocalPort 47995 -Action Allow -Profile Private
   ```
4. In OdinDeck **Settings → PC Streaming**, enter your PC LAN IP, Apollo Web Admin credentials (port `47990`), Playnite Bridge Bearer Token, optional Wake-on-LAN MAC address, and your Apollo Steam Big Picture `AppUUID`.
5. Install **Artemis** (`com.limelight.noir` or `com.limelight.root.noir`) on your Odin 3 Pro.

### 4. Custom Theme Packs

Place custom theme folders under `/storage/emulated/0/OdinDeck/Themes/<packId>/theme.json` matching the `ThemePack` JSON schema (see `android/app/src/main/assets/themes/default/dark.json` for a complete template).

---

## Odin 3 Pro Device Smoke Test Checklist

- **RomM Sync & Visual States:** Sync library, confirm uninstalled ROMs render desaturated/semi-transparent (`saturation = 0f, alpha = 0.48f`), download a multi-GB PS2/GameCube ROM (pause and resume mid-download), verify tile flips to full color and launches cleanly in ARMSX2/Dolphin.
- **Offline Boot:** Enable Airplane Mode, cold-start OdinDeck as Home launcher, confirm instant boot with cached square covers and working local game launches.
- **Save Sync & Conflict Guard:** Play & save, verify RomM upload + 3-snapshot local backup; simulate divergence and confirm the 3-way conflict modal protects data.
- **Artemis + Playnite + Apollo:** Verify installed PC games render full color and launch directly into Artemis; click an uninstalled Steam game and confirm host install triggers while Artemis opens Steam Big Picture; test Wake-on-LAN when PC is asleep.
- **Filtering & Gamepad Navigation:** Navigate every screen, filter by Name + Installed + Recent + Full Controller Support, switch Light/Dark + custom theme pack, and launch an Android app using only Odin 3 Pro controls.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).
