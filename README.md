# OdinDeck

**OdinDeck** is a flagship, visuals-first, gamepad-native **Android 15 Home Launcher** engineered for the **AYN Odin 3 Pro** (16:9 landscape, 120Hz, Android 15) and modern Android handhelds.

## Highlights (`v0.3.0` / `rev_02`)

- **7-Tab Console Navigation, Fixed L1/R1 Cycling & Smart Back Priority:**
  - Persistent top HUD bar with dedicated routes for all 7 tabs: **`Home` | `All Games` | `Systems` | `Streaming` | `Apps` | `BIOS` | `Downloads`**, plus live **Battery % + Charging**, **Wi-Fi**, **Clock**, and sync/download indicators.
  - Smooth `L1`/`R1` wrap-around across all 7 tabs even when PC Streaming is not yet configured.
  - Strict **Back-button priority**: dismisses `QuickActionsModal` first → closes the Filter Bar (`Y`) if open while staying on the current screen → pops sub-screens (`Detail`, `System Catalog`, `Settings`) back to the active tab root → stays on top-level tab roots without jumping to `Home`.
  - **Default Startup Tab:** Choose any of the 7 tabs as your cold-start destination in **Settings → System & Home**.
- **Redesigned `Home` Hub (Stats + Unified Favorites):**
  - **Spotlight Quick-Resume Banner** with instant `A` relaunch, playtime, last played, and RetroAchievements progress.
  - **4-Tile Console Stats Bar:** Live **Total Playtime**, **Installed Games**, **Total Library** (RomM + Local + PC + Streaming), and **Favorites** (favorite games + pinned apps).
  - **Unified Favorites:** Favorite games and pinned Android apps (real icons + names, zero package names) together on Home, followed by a compact **Continue Playing** strip.
- **Dedicated `Systems` Screen with Themed Default Vector Icons + Custom Icon Override:**
  - Crisp, theme-aware custom Compose Canvas vector icons for every platform family (Nintendo, Sony, Microsoft, Sega, PC, Arcade, and fallback) that automatically match the active `ThemePack`.
  - Override any system's icon with a custom image (copied safely into internal storage via SAF `image/*` picker) or reset back to the themed default at any time.
- **Unified `All Games` & Dedicated `Streaming` Tab:**
  - **`All Games`** combines RomM, Local ROMs, PC Shortcuts, and PC Streaming titles with full search, install, controller, and sort filters.
  - **`Streaming`** displays your Playnite/Apollo PC Streaming catalog with Wake-on-LAN controls when connected, or a clean **"Connect PC Streaming"** setup card with a direct **"Open Streaming Settings"** deep-link when disconnected.
- **21 Pre-Configured Emulators, PC Shortcuts & Per-Game Emulator Selector:**
  - Added **XenDroid+ Fork** (`xendroid.compose.fork` / `xendroid.compose.fork.opt`), **hakuX** (Original Xbox), **Xenia** (Xbox 360), **GameNative** (PC shortcuts), and **DroidDeck** (PC shortcuts) alongside Dolphin, melonDS, RetroArch, Azahar, DuckStation, PPSSPP, ARMSX2, NetherSX2, ARMSX3, XenDroid, Eden, Sudachi, Flycast, M64Plus FZ, Vita3K, and Cemu.
  - Place `.steam`, `.gamenative`, `.droiddeck`, or `.pcgame` shortcut files in `<BaseRomFolder>/pc/` (or `steam/`, `windows/`) to browse and launch PC titles under **Systems → PC** and **All Games**.
  - **Per-Game Emulator Selector:** Switch any game's emulator directly from **Game Detail** (`Use System Default`, `Compatible Emulators`, or `Other Installed Emulators`) with instant persistence.
- **Least-Privilege SAF Storage, Native RomM Client, Manual BIOS Browser & Bidirectional Save Sync:**
  - Zero `MANAGE_EXTERNAL_STORAGE` — uses Android SAF (`OpenDocumentTree`) for Base ROM, Base BIOS, and Themes folders.
  - Native RomM 8-digit pairing + API token auth, Android 15 UIDT resumable ROM downloads, strictly manual RomM BIOS browser, and bidirectional save sync with 3-snapshot rolling backups and opt-in Root (`libsu`) / Shizuku support.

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

A signed release APK is included at `releases/OdinDeck-v0.3.0-signed.apk`. To build from source:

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
4. In OdinDeck **Settings → PC Streaming** (or tap **Open Streaming Settings** from the **Streaming** tab), enter your PC LAN IP, Apollo Web Admin credentials (port `47990`), Playnite Bridge Bearer Token, optional Wake-on-LAN MAC address, and your Apollo Steam Big Picture `AppUUID`.
5. Install **Artemis** (`com.limelight.noir` or `com.limelight.root.noir`) on your Odin 3 Pro.

### 4. Custom Theme Packs

Grant an optional **Themes Folder** in **Settings → Storage & Folders** containing `<packId>/theme.json` matching the `ThemePack` JSON schema (see `android/app/src/main/assets/themes/default/dark.json` for a complete high-contrast dark template).

---

## Odin 3 Pro Device Smoke Test Checklist (`v0.3.0`)

- **7-Tab Navigation & Back Fix:** Press `L1`/`R1` continuously across all 7 tabs (`Home | All Games | Systems | Streaming | Apps | BIOS | Downloads`) with Streaming disconnected — confirm smooth wrap-around and clean **"Open Streaming Settings"** card on Streaming. Open Filter Bar (`Y`), press `Back` — confirm only the filter bar closes. Press `Back` on any tab root — confirm it stays on that tab instead of jumping to Home.
- **Home & Default Startup Tab:** Confirm Home displays live Stats + Pinned Favorites (games + apps); change **Default Startup Tab** in **Settings → System & Home**, cold-restart app, and confirm it launches directly to the chosen tab.
- **Systems, Custom Icons & Per-Game Emulator:** Open **Systems**, confirm themed default icons for every platform, override one system icon with a custom image, open a game detail screen, and switch its per-game emulator.
- **XenDroid+ Fork, hakuX, Xenia & PC Shortcuts:** Verify `xendroid.compose.fork` is detected in **Settings → Emulators**; verify **GameNative** & **DroidDeck** appear under **Apps → Emulators** and launch `.steam` shortcuts under **Systems → PC**.
- **RomM, Local ROMs, BIOS & Save Sync:** Verify RomM pairing, SAF ROM/BIOS folder scanning, manual BIOS downloads, and post-exit playtime/save sync.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).
