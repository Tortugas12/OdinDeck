# OdinDeck

**OdinDeck** is a flagship, visuals-first, gamepad-native **Android 15 Home Launcher** engineered for the **AYN Odin 3 Pro** (16:9 landscape, 120Hz, Android 15) and modern Android handhelds.

---

## Highlights (`v0.7.0`)

- **7-Tab Console Navigation & Gamepad-First UX:**
  - Persistent top HUD bar with pinned `L1`/`R1` shoulder indicators across **`Home` | `All Games` | `Systems` | `Streaming` | `Apps` | `BIOS` | `Downloads`**, live **Battery % + Charging**, **Wi-Fi**, emerald **`TS` (Tailscale)** indicator, **Clock**, and sync/download status.
  - Strict **Back-button priority** and tab-isolated backstacks with `FocusMemoryStore` cursor & scroll restoration on every tab.
  - **10-Page Settings** (`RomM Server`, `Storage & Library`, `PC Streaming`, `Streaming Services`, `Tailscale VPN`, `Emulators`, `Artwork Scrapers`, `RetroAchievements`, `Appearance & Audio`, `System & Device`) with smooth D-pad traversal, hoisted form state, and a 3-level Back hierarchy.
- **Unified Scrollable `Streaming` Tab & Easy PC Streaming Setup:**
  - Single vertically scrollable `LazyVerticalGrid` combining **Streaming Services** (**PXPlay**, **XBXPlay**, **Xbox Cloud**, **Steam Link**) at the top with your **PC Streaming (Apollo + Playnite)** library below.
  - **1-Click Playnite Bridge `.pext` Installer**, **UDP LAN Auto-Discovery** (port `47996`), **6-Digit Pairing Code** (`POST /api/v1/pair`) that automatically populates LAN IP, Tailscale IP, MAC address, and Bearer Token, plus a **1-Click Windows Firewall (`-Profile Any`)** button for Home Wi-Fi + Tailscale.
  - **Apollo Auto-Detection & Fallback:** Automatically detects `hostUuid`, `hostName`, Steam Big Picture UUID, and Playnite Fullscreen UUID from Apollo, and falls back to Apollo's own app catalog if Playnite Bridge is unreachable.
- **Tailscale VPN & Dual-Endpoint Auto-Fallback:**
  - Automatically switches between Home LAN and Tailscale (`100.64.0.0/10` / `*.ts.net`) for RomM, Apollo, and Playnite Bridge with configurable routing modes (`Auto`, `Prefer LAN`, `Force Tailscale`).
- **4-Source Artwork Scraper Pipeline, Live Key Verification & Full-Library Scrape:**
  - Layered sources: **SteamGridDB API v2**, **ScreenScraper API v2** (volatile credentialed URLs downloaded straight to local cache), **IGDB API v4** (Twitch OAuth2), and **Libretro Thumbnails** (zero-key fallback across all 28 canonical systems).
  - Automatic live API key verification on Save + **`Test Connections`** for SteamGridDB, ScreenScraper, IGDB, and RetroAchievements.
  - Cancellable **`Scrape Missing Artwork`** and **`Re-Scrape Entire Library`** jobs with live progress bar in **Settings → Artwork Scrapers**, plus per-game and per-system scraping.
- **28 Canonical Systems, Unique Controller Icons & Dynamic Console Theme:**
  - `PlatformCanonicalizer` unifies RomM, local ROMs, and PC shortcuts into 28 canonical platforms with unique 1:1 controller vector icons, optional tile system mini-badges, custom icon overrides, and the built-in **OdinDeck Dynamic Console** theme that crossfades accents per console.
- **Least-Privilege SAF Storage, Native RomM Client, BIOS Browser & Save Sync:**
  - Zero `MANAGE_EXTERNAL_STORAGE` — uses Android SAF (`OpenDocumentTree`) for Base ROM, Base BIOS, and Themes folders.
  - Native RomM 8-digit pairing + API token auth, Android 15 resumable ROM downloads, manual RomM BIOS browser, 21+ pre-configured emulators with per-game overrides, and bidirectional save sync with optional Root (`libsu`) / Shizuku support.

---

## Downloads (Prebuilt Releases)

| Component | Latest (`v0.7.0`) | Location |
|---|---|---|
| **OdinDeck Android Launcher (Debug APK)** | `OdinDeck-v0.7.0-debug.apk` | [`releases/debug/OdinDeck-v0.7.0-debug.apk`](releases/debug/OdinDeck-v0.7.0-debug.apk) |
| **OdinDeck Playnite Bridge (Playnite 10 `.pext`)** | `OdinDeckPlayniteBridge-v0.7.0.pext` | [`releases/OdinDeckPlayniteBridge-v0.7.0.pext`](releases/OdinDeckPlayniteBridge-v0.7.0.pext) |
| **OdinDeck Playnite Bridge (Raw DLL + YAML)** | `v0.7.0` | [`releases/playnite-bridge/`](releases/playnite-bridge/) |

*(Previous known-good fallback APK: [`releases/debug/OdinDeck-v0.6.2-debug.apk`](releases/debug/OdinDeck-v0.6.2-debug.apk).)*

---

## Installation & Setup Guide

### 1. Install OdinDeck on Your Android Handheld

#### Option A — Install Prebuilt APK (Recommended)
1. Download [`releases/debug/OdinDeck-v0.7.0-debug.apk`](releases/debug/OdinDeck-v0.7.0-debug.apk) onto your Odin 3 Pro (or sideload via ADB):
   ```bash
   adb install -r releases/debug/OdinDeck-v0.7.0-debug.apk
   ```
   *(The debug build installs side-by-side as `OdinDeck Debug` / `dev.odindeck.launcher.debug`.)*

#### Option B — Build from Source
Requirements: JDK 21, Android SDK (Platform 37.1 / Build-Tools 37.0.0).
```bash
./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
For signed release builds, copy `keystore.properties.example` to `keystore.properties` (gitignored) and run `./gradlew assembleRelease`.

#### First Launch
Follow the **Onboarding Wizard** to:
1. Set OdinDeck as your **Default Home App** (`ROLE_HOME`).
2. Grant your **Base ROM Folder** via Android SAF (no "All Files Access" needed).
3. *(Optional)* Grant a **Base BIOS Folder** and **Themes Folder** in **Settings → Storage & Library**.

---

### 2. Install `OdinDeckPlayniteBridge` on Windows (Playnite 10) & Pair PC Streaming

See [`playnite-bridge/README.md`](playnite-bridge/README.md) for full plugin details.

#### Quick Install (`.pext` — Recommended)
1. Download [`releases/OdinDeckPlayniteBridge-v0.7.0.pext`](releases/OdinDeckPlayniteBridge-v0.7.0.pext) on your Windows gaming PC.
2. **Double-click** the `.pext` file (or drag-and-drop it into Playnite) and restart Playnite 10 when prompted.
   - *Manual alternative:* Copy `OdinDeckPlayniteBridge.dll` and `extension.yaml` from [`releases/playnite-bridge/`](releases/playnite-bridge/) into `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\` and restart Playnite.

#### Configure Firewall & Pair with OdinDeck (6-Digit Code)
1. In Playnite 10, open **Add-ons → Extension Settings → Generic → OdinDeck Playnite Bridge**.
2. Click **Add Windows Firewall Rule** (opens inbound TCP `47995` and UDP `47996` on **`-Profile Any`** so both Home Wi-Fi and Tailscale work without manual rules).
   - *Manual PowerShell alternative (Run as Administrator):*
     ```powershell
     New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge (TCP)" -Direction Inbound -Protocol TCP -LocalPort 47995 -Action Allow -Profile Any
     New-NetFirewallRule -DisplayName "OdinDeck Playnite Bridge Discovery (UDP)" -Direction Inbound -Protocol UDP -LocalPort 47996 -Action Allow -Profile Any
     ```
3. Note the **6-Digit Quick Pairing Code** shown at the top of the Playnite Bridge settings panel (valid for 10 minutes).
4. On your handheld, open OdinDeck **Settings → PC Streaming**:
   - Tap **Discover PC on LAN** to auto-fill your PC's LAN IP and Tailscale IP.
   - Enter the **6-Digit Playnite Pairing Code** and tap **Pair PC** — OdinDeck automatically imports your Bearer Token, LAN IP, Tailscale IP, and Wake-on-LAN MAC address, then syncs your Playnite library.
5. Enter your **Apollo Web Admin** username & password (port `47990`) and tap **Save PC Streaming Settings**, then **Test PC Connection**.
   - OdinDeck automatically detects your Apollo `hostUuid`, **Steam Big Picture**, and **Playnite Fullscreen** App UUIDs — no manual UUID hunting required.
6. Install **Artemis** (`com.limelight.noir` or `com.limelight.root.noir`) on your handheld.

---

### 3. Connect RomM, BIOS Browser & Cloud Save Sync

1. Open **Settings → RomM Server**.
2. Enter your RomM LAN IP/URL (and optional **Tailscale Address** for remote play).
3. Pair with an **8-Digit Pairing Code** (RomM 4.8+) or paste a `rmm_` **Client API Token** and tap **Save & Connect**.
4. Open the **BIOS** tab (`L1`/`R1`) to browse and download firmware files directly into your SAF Base BIOS Folder.
5. For emulators storing saves inside locked `Android/data/<pkg>/files/` directories (DuckStation, NetherSX2, Dolphin, Eden), enable **Root (`libsu`)** or **Shizuku** in **Settings → Storage & Library**.

---

### 4. Configure Artwork Scrapers & RetroAchievements

1. Open **Settings → Artwork Scrapers**:
   - **Libretro Thumbnails** is enabled by default and requires **no API key**.
   - Optionally add **SteamGridDB**, **ScreenScraper**, and/or **IGDB (Twitch)** credentials and tap **Save & Verify Keys** (or **Test Connections**) to confirm live authentication.
   - Use **Scrape Missing Artwork** or **Re-Scrape Entire Library** to populate covers and hero banners with a live cancellable progress bar.
2. Open **Settings → RetroAchievements** to enter your RA username and Web API Key, tap **Save & Verify Keys**, and optionally enable **Hardcore Save Guard**.

---

### 5. Tailscale VPN & Streaming Services

- **Tailscale VPN (`Settings → Tailscale VPN`)**: Install the official Tailscale Android app (`com.tailscale.ipn`), connect directly from Settings, and pick your routing mode (`Auto`, `Prefer LAN`, or `Force Tailscale`).
- **Streaming Services (`Settings → Streaming Services`)**: Enable or disable **PXPlay**, **XBXPlay**, **Xbox Cloud**, and **Steam Link** on the **Streaming** tab.

---

### 6. Custom Theme Packs & Rebranding

- Grant a **Themes Folder** in **Settings → Storage & Library** containing `<packId>/theme.json` matching the `ThemePack` schema (see `android/app/src/main/assets/themes/default/dark.json`).
- All app branding is centralized in [`gradle.properties`](gradle.properties) and exposed via `BrandConfig.kt`:
  ```properties
  APP_NAME=OdinDeck
  APP_ID=dev.odindeck.launcher
  BRIDGE_NAME=OdinDeckPlayniteBridge
  GITHUB_OWNER=Tortugas12
  ```

---

## Documentation & Architecture

- [`ARCHITECTURE.md`](ARCHITECTURE.md) — Full architectural invariants, navigation/focus state machines, Tailscale routing, PC streaming, and scraper pipeline contracts.
- [`playnite-bridge/README.md`](playnite-bridge/README.md) — Playnite Bridge installation, 6-digit pairing, firewall setup, and `.NET` build instructions.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).
