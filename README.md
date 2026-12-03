# OdinDeck

**OdinDeck** is a flagship, visuals-first, gamepad-native **Android Home Launcher** engineered for the **AYN Odin 3 Pro** (16:9 landscape, 120Hz, Android 15), **AYN Thor Pro** (dual-OLED clamshell, Android 13), and modern Android handhelds.

---

## Highlights (`v1.2.0`)

- **AYN Thor Pro Dual-Screen Companion & Unified Multi-Display Plugin (`v1.2.0`):**
  - Baked into the Tier 1 Plugin Engine (`Settings → Plugins` + `Settings → Dual-Screen`) and built on a unified `DisplayOrchestrator` / `DisplayClassifier` ready for external monitors and XR glasses.
  - **Browsing Mode (Live Game Inspector):** When browsing OdinDeck on the 6" top OLED, the 3.92" bottom OLED acts as a live inspector showing focused game cover/hero art, synopsis, playtime, RetroAchievements progress, and 1-tap touch controls (**Launch / Download**, **Favorite**, **Backlog Status**) without ever stealing top-screen gamepad focus (`FLAG_NOT_FOCUSABLE`).
  - **In-Game Mode (Swipeable 4-Card OLED Deck):** Swipe across **OLED-Safe Muted Cover Art** (true-black `#000000` vignette + subtle 3dp orbital anti-burn-in shift + compact telemetry strip), **Full Hardware & Emulation Telemetry Dashboard** (zero-root `BatteryManager` live wattage/temp, CPU cluster clocks, RAM, plus optional Shizuku/Root SurfaceFlinger FPS & Adreno GPU stats), **Live Unearned RetroAchievements Checklist** (direct from Room DB), and **Quick Touch Controls** (zero-root RetroArch UDP 1-tap hotkeys for Save/Load/Slot/FF/Screenshot/Pause/Menu + Artemis PC Trackpad & hotkeys).
  - **Auto-Yield & Hardware Safety:** Automatically yields/blanks the bottom OLED when launching dual-screen systems or emulators (**NDS, 3DS, Wii U** — Azahar, Citra, melonDS, DraStic, Cemu, plus user-editable exclusions) and provides a 1-tap **Dim / Blackout** toggle on both the companion screen and the **Quick Console Drawer**.
- **Modular Tier 1 Plugin Engine & GitHub Actions CI Release Signing (`v1.1.0`):**
  - Enable or disable optional integrations cleanly in **Settings → Plugins** (`RomM Server`, `PC Streaming`, `Streaming Services`, `Tailscale VPN`, `USBAnywhere`, `RetroAchievements`, and `Dual-Screen Companion`) without deleting saved games or credentials.
  - Disabling **Streaming Services** or **RomM Server** dynamically hides the `Streaming` or `BIOS` HUD tabs and corresponding settings pages; core features (**Local ROMs, Emulators, Storage & Library, Artwork Scrapers**) remain always active.
  - Automated **GitHub Actions CI** (`.github/workflows/build-release-apk.yml`) runs `ktlintCheck`, `detekt`, and JUnit 5 unit tests on every push to `main` or `feature/**` and builds a signed release APK automatically.
- **True Fullscreen Immersive Mode, Dynamic HUD, Anchored Bottom Bar & Full Drawer Gamepad Navigation:**
  - Runs edge-to-edge in full immersive mode (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`) with pinned `L1`/`R1` touch chips, live **Battery % + Charging**, **Wi-Fi**, emerald **`TS` (Tailscale)** badge, **Clock**, and unified activity pill (`DL` / `Scraping X/Y` / `Syncing`).
  - **Anchored 3-Zone Bottom Hint Bar:** Pins `L1 / R1` (Tabs) on the far-left and `Select` (Apps) · `Start` (Quick Menu) · `Home` on the far-right while contextual hints (`A`, `B`, `X`, `Y`) sit cleanly in the center.
  - **Simultaneous Floating Side Drawers with Full Gamepad Focus Trapping:** Both the **Left App Drawer (`Select`)** and **Right Quick Console Drawer (`Start`)** trap D-pad focus cleanly with zero invisible scrim traps and deterministic focus handoff when opened individually or simultaneously.
- **Unified Game & System Folder Favorites + Wider Landscape Popups:**
  - Favorite both **games** and **system folders** (including **PC Streaming**) from **Quick Actions** (`X` / long-press), **Game Details**, **System Options**, or the 1-tap header heart inside any **System Catalog**.
- **RomM, Local ROMs, PC Streaming & Streaming Apps Hub:**
  - Least-privilege **Android SAF** storage (`Base ROM` & `Base BIOS` folders), direct-to-SAF ROM streaming, **Smart Storage Manager** 1-tap ROM Offload, Tailscale VPN-compatible **Android 15 UIDT** downloads, and dual-endpoint LAN + Tailscale failover.
  - **Apollo / Artemis / Playnite Bridge** PC streaming with UDP LAN discovery, 6-digit pairing, Wake-on-LAN, and optional **USBAnywhere** USB/IP companion.
  - **6-Service Streaming Hub** (`Artemis`, `PXPlay`, `XBXPlay`, `Xbox Cloud`, `Steam Link`, optional `USBAnywhere`) with **4 bundled 256×256 WebP icon packs** (144 assets + procedural `Canvas` fallbacks), **4-source Artwork Scraper**, and **OLED True Black** / **Dynamic Console** theming.

---

## Downloads & Automated Builds

- **GitHub Actions Signed APKs:** Every push to `main` or `feature/**` builds a signed Release APK artifact (`odindeck-apk-<run>`) via `.github/workflows/build-release-apk.yml`.
- **Prebuilt Releases (`releases/`):**
  - Android Release APK (`releases/OdinDeck-v<version>-release.apk`)
  - Playnite Bridge `.pext` (`releases/OdinDeckPlayniteBridge-v0.7.0.pext`) and raw DLLs (`releases/playnite-bridge/`).

---

## Installation & Setup Guide

### 1. Install OdinDeck on Your Android Handheld

#### Option A — Install Prebuilt or CI Release APK (Recommended)
1. Download the signed release APK from **GitHub Actions Artifacts** or `releases/`.
2. Transfer or download the APK onto your **AYN Odin 3 Pro** or **AYN Thor Pro** and install it (enable *Install unknown apps* if prompted).

#### Option B — Build from Source
```bash
git clone https://github.com/Tortugas12/OdinDeck.git
cd OdinDeck
cp keystore.properties.example keystore.properties # edit with your keystore path/passwords
./gradlew :app:assembleRelease
```
The signed APK is output to `android/app/build/outputs/apk/release/app-release.apk`.

#### First Launch
- Complete the quick **Onboarding Wizard** (select your SAF Base ROM folder and optional RomM / PC Streaming setup).
- Optionally set **OdinDeck** as your default Android **Home App** (`Settings → System & Device → Set as Default Home App`).

### 2. AYN Thor Pro Dual-Screen Setup
1. Ensure **Dual-Screen Companion** is enabled in **Settings → Plugins** (enabled by default).
2. Open **Settings → Dual-Screen** to verify your bottom 3.92" `1240×1080` OLED is detected as `Built-in Companion`, customize auto-yield exclusions, and toggle OLED burn-in pixel shift.
3. *(Optional for RetroArch Telemetry & 1-Tap Hotkeys)* In RetroArch, enable **Settings → Network → Network Commands** (`network_cmd_enable = "true"`, default UDP port `55355`) and tap **Test UDP** in **Settings → Dual-Screen**.
4. *(Optional for System-Wide FPS, Adreno GPU Stats & Direct Artemis Trackpad)* Start **Shizuku** (no root required) and grant OdinDeck permission in **Settings → Storage & Library / System**.

### 3. Gamepad Controls Quick Reference

| Control | Action |
| :--- | :--- |
| **D-Pad / Left Stick** | Navigate grids, drawers, settings, and popups |
| **A** *(or B in Nintendo layout)* | Open Game Details / Select / Launch |
| **B** *(or A in Nintendo layout)* | Back / Dismiss modal, filter bar, or active drawer |
| **X** *(or Long-Press)* | Quick Actions (Games), System Options (Systems), App Options (App Drawer) |
| **Y** | Toggle Unified Filter Bar (All Games & System Catalogs) |
| **L1 / R1** | Switch top HUD tabs or Settings categories |
| **Select** | Toggle floating **Left App Drawer** (full D-pad navigation) |
| **Start** | Toggle floating **Right Quick Console Drawer** (full D-pad navigation) |
| **Home / Mode Button** | Return to **Home** tab and close overlays |

### 4. Install `OdinDeckPlayniteBridge` on Windows (Playnite 10) & Pair PC Streaming
1. Download `releases/OdinDeckPlayniteBridge-v0.7.0.pext` and double-click it to install into Playnite 10, then restart Playnite.
2. In Playnite → **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge**, click **Configure Windows Firewall** (opens TCP `47995` and UDP `47996`) and generate a **6-Digit Pairing Code**.
3. On your handheld, open **Settings → PC Streaming**, tap **Auto-Discover PC**, enter the 6-digit code, and tap **Pair**.

### 5. Optional: USBAnywhere, RomM, Scrapers & Themes
- Enable or disable **USBAnywhere**, **RomM Server**, **Tailscale VPN**, or **RetroAchievements** anytime in **Settings → Plugins**.
- Configure **SteamGridDB**, **ScreenScraper**, **IGDB**, and **Libretro Thumbnails** in **Settings → Artwork Scrapers**.
- Switch between **OdinDeck Dark**, **OdinDeck OLED Black**, **OdinDeck Light**, **Dynamic Console**, and all 4 bundled WebP icon packs in **Settings → Appearance & Audio**.

---

## Documentation & Architecture

See `ARCHITECTURE.md` for full technical invariants, plugin contracts, multi-display architecture, database schema, and banned anti-patterns.

## License

MIT License — Copyright (c) 2026 Tortugas12. See `LICENSE` for details.
