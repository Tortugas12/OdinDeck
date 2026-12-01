# OdinDeck

**OdinDeck** is a flagship, visuals-first, gamepad-native **Android 15 Home Launcher** engineered for the **AYN Odin 3 Pro** (16:9 landscape, 120Hz, Android 15) and modern Android handhelds.

## Highlights (`v0.2.0` / `rev_01`)

- **Flagship Console Identity & 120Hz Motion:**
  - High-contrast Deep-Space Obsidian default dark theme with glowing cyan-to-ice focus rings, 120Hz spring physics (`OdinDeckMotion`), smooth L1/R1 directional tab transitions, and subtle gamepad haptics + zero-asset procedural UI sound effects.
  - **Live Console HUD Bar:** Persistent top strip with interactive **L1/R1** tabs (`Home` | `Systems` | `PC` | `Apps` | `BIOS` | `Downloads`), live **Battery % + Charging**, **Wi-Fi** status, **Clock**, and active sync/download indicator.
  - **Two-Pane Console Settings:** Focusable left category rail + spacious right detail pane built for effortless D-pad/stick navigation.
- **Real Playtime Tracking & Spotlight Quick-Resume:**
  - Persistent `PlaySessionTracker` tracks real gameplay duration across emulator/Artemis exits (ignoring accidental `< 5s` bounces, capping overnight sleep at `12h`), updates Room playtime & session counts, and automatically triggers post-exit RomM cloud save sync.
  - **Home Spotlight Stage:** Prominent Quick-Resume hero banner showing playtime, last played time, RetroAchievements progress, **`A` Quick Resume** instant relaunch, and **`X` Quick Actions** overlay.
- **Least-Privilege SAF Storage (Zero `MANAGE_EXTERNAL_STORAGE`) & Standalone Local ROMs:**
  - Uses Android Storage Access Framework (`OpenDocumentTree`) grants exclusively for your **Base ROM Folder**, **Base BIOS Folder**, and optional **Themes Folder** — zero "All Files Access" permission required.
  - Works completely standalone with local ROMs organized in platform subfolders (`snes/`, `ps2/`, `gc/`, `switch/`, etc.) and automatically reconciles local ROMs with RomM when paired.
- **Native RomM Client (v5.4+ / v4.8+) & Manual BIOS Browser:**
  - Verified pairing state in Settings (`Connected` badge + server URL + username + Test/Sync/Disconnect controls) with automatic catalog sync after 8-digit pairing.
  - Downloaded games render in **full vibrant color**; not-downloaded games render **desaturated & semi-transparent** (`saturation = 0f, alpha = 0.48f`) with a cloud badge.
  - **Android 15 UIDT Resumable Downloader:** Multi-GB ROM downloads run via `JobScheduler` User-Initiated Data Transfer (`RomDownloadJobService`) with URL-encoded filenames, HTTP `Range` + `If-Range` resume, app-private staging streamed cleanly into SAF `<BaseRomFolder>/<platformSlug>/`, streaming `.zip`/`.7z` extraction, and `.m3u` generation.
  - **Strictly Manual RomM BIOS Manager:** Browse `/api/firmware` grouped by platform with verified badges, `missing_from_fs` / HTTP `500` guards, and on-demand download/delete into your SAF Base BIOS Folder (nested or flat layout).
  - **Bidirectional Save Sync:** RomM `/api/sync/negotiate` protocol with explicit `slot = "autosave"`, rolling **3-snapshot local backups**, 3-way conflict modal, offline queue, and a 3-tier Android 15 storage adapter (`Direct POSIX` → opt-in `Root libsu` → opt-in `Shizuku`).
- **Android Games, Emulators & Apps Folders + Clean App Drawer:**
  - Auto-categorizes installed Android apps into **Android Games**, **Emulators**, and **Android Apps** folder cards on Home (with user overrides + hidden apps).
  - Clean 5-column app drawer rendering crisp `48dp` app icons + app names only (zero raw package names), category filter chips, and gamepad `X` instant recategorize/pin/hide menu.
- **PC Streaming (Artemis + Apollo + Playnite Bridge):**
  - Dedicated **PC** HUD tab & platform card showing *all* owned PC games (Steam, Epic, GOG, Xbox, standalone) from the included Playnite 10 companion plugin (`playnite-bridge/`), with Wake-on-LAN support and automatic Steam Big Picture / Playnite install triggers.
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

### 1. Install Signed APK or Build Locally

A signed release APK is included at `releases/OdinDeck-v0.2.0-signed.apk`. To build from source:

```bash
./gradlew assembleDebug
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

For signed release builds, copy `keystore.properties.example` to `keystore.properties` (excluded by `.gitignore`) and run `./gradlew assembleRelease`.

On first launch, follow the **Onboarding Wizard** to:
1. Set OdinDeck as your **Default Home App** (`ROLE_HOME`).
2. Pick your **Base ROM Folder** (and optional **Base BIOS Folder** in Settings) via Android SAF — no "All Files Access" needed.

### 2. Pair with RomM, Browse BIOS & Enable Android 15 Save Sync

1. Open **Settings → RomM & BIOS**.
2. Enter your RomM server LAN IP or domain (OdinDeck auto-probes `http://` for LAN IPs and `https://` for domains).
3. Authenticate using an **8-digit Pairing Code** (RomM 4.8+) or a manual `rmm_` **Client API Token**; Settings immediately displays your verified **Connected** badge and syncs your catalog.
4. Tap **Open BIOS Manager** (or switch to the **BIOS** HUD tab via `L1`/`R1`) to manually browse and download firmware files into your SAF Base BIOS Folder.
5. For emulators storing saves inside locked `Android/data/<pkg>/files/` folders (e.g., DuckStation, NetherSX2, Dolphin, Eden), enable **Root (`libsu`)** or **Shizuku** in **Settings → Storage & Folders**.

### 3. Install `OdinDeckPlayniteBridge` (Playnite 10) + Connect Apollo & Artemis

1. Build `playnite-bridge/OdinDeckPlayniteBridge.csproj` on Windows (targets `.NET Framework 4.6.2` + `PlayniteSDK 6.19.0`) and copy the output folder (`OdinDeckPlayniteBridge.dll` + `extension.yaml`) into `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\`.
2. Restart Playnite 10 and open **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge** to view or regenerate your **Shared LAN Bearer Token** (default port `47995`).
3. Allow inbound TCP port `47995` on Private networks in Windows Firewall:
   ```powershell
   New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge" -Direction Inbound -Protocol TCP -LocalPort 47995 -Action Allow -Profile Private
   ```
4. In OdinDeck **Settings → PC Streaming**, enter your PC LAN IP, Apollo Web Admin credentials (port `47990`), Playnite Bridge Bearer Token, optional Wake-on-LAN MAC address, and your Apollo Steam Big Picture `AppUUID`.
5. Install **Artemis** (`com.limelight.noir` or `com.limelight.root.noir`) on your Odin 3 Pro.

### 4. Custom Theme Packs

Grant an optional **Themes Folder** in **Settings → Storage & Folders** containing `<packId>/theme.json` matching the `ThemePack` JSON schema (see `android/app/src/main/assets/themes/default/dark.json` for a complete high-contrast dark template).

---

## Odin 3 Pro Device Smoke Test Checklist (`v0.2.0`)

- **Console HUD & Dark Theme:** Cold-boot on Default Dark Theme; confirm crisp high-contrast typography, live Battery/Wi-Fi/Clock HUD, smooth `L1`/`R1` tab switching, and subtle haptics/SFX.
- **Spotlight Quick Resume & Playtime:** Launch a game, play 1+ minute, exit back to OdinDeck; confirm playtime counter increments, post-exit save sync triggers, and pressing `A` on the Home Spotlight card immediately relaunches the game.
- **RomM 8-Digit Pairing:** Pair via 8-digit code; confirm Settings immediately shows green **Connected** badge + URL + username, library auto-syncs, and no stale `"RomM server is not configured"` snackbar appears.
- **Least-Privilege SAF, Local ROMs & Manual BIOS:** Confirm zero "All Files Access" prompt; pick Base ROM & Base BIOS folders; confirm local ROMs load standalone, RomM downloads with spaces save into `<BaseRomFolder>/<platformSlug>/`, and BIOS Manager downloads individual BIOS files on demand.
- **Android App Folders & Clean Drawer:** Confirm **Android Games**, **Emulators**, and **Android Apps** folder cards on Home, crisp icons + app names with zero package names, and instant recategorization via `X`.
- **Artemis + Playnite + Apollo:** Verify installed PC games render full color and launch directly into Artemis; verify Wake-on-LAN works when PC is asleep.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).
