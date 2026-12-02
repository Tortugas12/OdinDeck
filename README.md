# OdinDeck

**OdinDeck** is a flagship, visuals-first, gamepad-native **Android 15 Home Launcher** engineered for the **AYN Odin 3 Pro** (16:9 landscape, 120Hz, Android 15) and modern Android handhelds.

---

## Highlights (`v1.0.0`)

- **True Fullscreen Immersive Mode, 6-Tab HUD & Anchored Touchscreen Bottom Bar:**
  - Runs edge-to-edge in full immersive mode (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`), hiding both the Android status bar and bottom gesture pill so the HUD sits flush at the top edge; swipe from the top or bottom edge anytime to transiently peek at system bars.
  - Streamlined **6-tab** top HUD (`Home` | `All Games` | `Systems` | `Streaming` | `BIOS` | `Downloads`) with pinned `L1`/`R1` touch chips, live **Battery % + Charging**, **Wi-Fi**, emerald **`TS` (Tailscale)** badge, **Clock**, and unified activity pill (`DL` / `Scraping X/Y` / `Syncing`).
  - **Anchored 3-Zone Bottom Hint Bar:** Pins `L1 / R1` (Tabs) on the far-left and `Select` (Apps) · `Start` (Quick Menu) · `Home` on the far-right with comfortable touch targets so navigation controls never shift horizontally while stepping through tabs, while contextual hints (`A`, `B`, `X`, `Y`) sit cleanly in the center.
- **Unified Game & System Folder Favorites + Wider Landscape Popups:**
  - Favorite both **games** and **system folders** (including **PC Streaming**) from **Quick Actions** (`X` / long-press), **Game Details**, **System Options**, or the 1-tap header heart inside any **System Catalog**.
  - Favorited buttons turn the heart icon **red** and switch text from **Favorite** → **Favorited**; favorited game tiles and system folders display a crisp dark-backed red heart badge on their square cover art matching the system mini-badge style.
  - Favorited system folders automatically pin to the top of the **Systems** tab, appear in **Home → Favorites**, and count toward your Home Favorites overview stat; filter any library down to favorites in one tap via the **Favorites** chip in the Unified Filter Bar.
  - Wide, non-wrapping landscape action popups fit cleanly on 16:9 screens without mid-word button wrapping (with vertical scroll retained as a landscape safety net).
- **Console Hardware Controls & Simultaneous Floating Side Drawers:**
  - **Top-Left (`Select`)** → Slides out the floating **Left App Drawer** (`56%` width, `16.dp` top/bottom margins) with category filters, native Android squircle app icons, and `X` / long-press options (**Pin to Home**, Move Category, Hide/Unhide).
  - **Top-Right (`Start`)** → Slides out the floating **Right Quick Console Drawer** (`316.dp` width, matching `16.dp` top/bottom margins) with 1-tap **Tailscale VPN**, **Wake Gaming PC**, optional **USBAnywhere** shortcut, live scrape cancel, active downloads, free storage readout, **Stats & Achievements**, **OdinDeck Settings**, and **Android Device Settings**.
  - Both side drawers can stay open **simultaneously with zero overlap**, toggle independently on their respective buttons, and close cleanly via `B` (most recently opened first).
  - **Bottom-Left (`Home`)** → Closes any open drawer, modal, or settings screen and jumps straight to the **Home** tab from anywhere.
  - **10-Page Settings** with zone-locked two-pane D-pad navigation, hoisted form state, and a 3-level Back hierarchy (`keyboard/field → category rail → previous tab`).
- **4 Bundled High-Res Icon Packs (`144` WebP Assets) & OLED True Black Theme:**
  - Switch live in **Settings → Appearance & Audio** between **Hardware Silhouettes**, **Modern Console Emblems**, **Technical Blueprint**, and **OLED Pure Neon** — all bundled as crisp `256×256` WebP assets covering all **29 canonical systems** plus all **6 streaming services**, alongside **OdinDeck OLED Black** (`#000000` AMOLED) and **OdinDeck Dynamic Console** themes.
- **Home 2-Column Hero, Backlog, Custom Collections & Stats Dashboard:**
  - Compact 2-column Hero Row (**Quick Resume** spotlight + **Library Overview** stats & Sync), **Favorites** (games, systems & pinned apps), **Continue Playing**, and **Collections** shelves.
  - 6-state **Backlog & Completion Tracker** (`Playing`, `Backlog`, `Beaten`, `100%`, `Dropped`), 5 dynamic **Smart Collections**, custom collections, and a unified **Playtime & RetroAchievements Dashboard**.
  - Configurable **Grid (`4–8` columns, default `6`)** and **Single-Row** carousel layouts across game libraries and Systems.
- **PC Streaming (Artemis / Apollo / Playnite) + Optional USBAnywhere USB/IP Companion:**
  - Synced PC games live in **Systems → PC Streaming** and launch cleanly via **Artemis / Moonlight** (`ShortcutTrampoline`), while the **Streaming** tab is a dedicated launcher hub for **Artemis**, **PXPlay**, **XBXPlay**, **Xbox Cloud**, **Steam Link**, and optional **USBAnywhere**.
  - **Optional USBAnywhere Integration (LAN + Tailscale):** Pairs with the sideloaded [USBAnywhere Android](https://www.google.com/search?q=https%3A%2F%2Fgithub.com%2Foscarlosu-lab%2FUSBAnywhere-Android%2Freleases) companion app (USB-C OTG / wireless dongle passthrough for native Steam Input / DualSense haptics), exposing live LAN + Tailscale USB/IP endpoints (port `3240`) and optional non-blocking local auto-handoff (port `3242` `/do` & `/undo`) on Artemis launch/return.
  - **1-Click Playnite Bridge `.pext` Installer**, **UDP LAN Auto-Discovery** (port `47996`), **6-Digit Pairing Code**, and **1-Click Windows Firewall (`-Profile Any`)** for Home Wi-Fi + Tailscale.
- **Tailscale VPN, Dual-Endpoint Failover, SAF Storage & 1-Tap ROM Offload:**
  - Automatic Home LAN ↔ Tailscale (`100.64.0.0/10` / `*.ts.net`) failover across RomM, Apollo, Playnite Bridge, and USBAnywhere (`Auto`, `Prefer LAN`, `Force Tailscale`).
  - Zero `MANAGE_EXTERNAL_STORAGE` — uses least-privilege Android SAF (`OpenDocumentTree`), VPN-compatible Android 15 UIDT downloads, real SD/SAF volume free-space tracking, **Smart Storage Manager** with **1-Tap ROM Offload** (frees storage while keeping saves, playtime, and RetroAchievements), manual BIOS browser, 4-source artwork scraper (**SteamGridDB**, **ScreenScraper**, **IGDB**, **Libretro**), and bidirectional save sync (optional Root / Shizuku).

---

## Downloads (Prebuilt Releases)

| Component | Latest (`v1.0.0`) | Location |
|---|---|---|
| **OdinDeck Android Launcher (Release APK)** | `OdinDeck-v1.0.0-release.apk` | [releases/OdinDeck-v1.0.0-release.apk](https://www.google.com/search?q=releases%2FOdinDeck-v1.0.0-release.apk) |
| **OdinDeck Playnite Bridge (Playnite 10 `.pext`)** | `OdinDeckPlayniteBridge-v0.7.0.pext` | [releases/OdinDeckPlayniteBridge-v0.7.0.pext](https://www.google.com/search?q=releases%2FOdinDeckPlayniteBridge-v0.7.0.pext) |
| **OdinDeck Playnite Bridge (Raw DLL + YAML)** | `v0.7.0` | [releases/playnite-bridge/](https://www.google.com/search?q=releases%2Fplaynite-bridge%2F) |

---

## Installation & Setup Guide

### 1. Install OdinDeck on Your Android Handheld

#### Option A — Install Prebuilt Release APK (Recommended)
1. Download [releases/OdinDeck-v1.0.0-release.apk](https://www.google.com/search?q=releases%2FOdinDeck-v1.0.0-release.apk) onto your Odin 3 Pro (or sideload via ADB):
   ```bash
   adb install -r releases/OdinDeck-v1.0.0-release.apk
   ```

#### Option B — Build from Source
Requirements: JDK 21, Android SDK (Platform 37.1 / Build-Tools 37.0.0).
```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest :app:assembleRelease
adb install -r android/app/build/outputs/apk/release/app-release.apk
```
For signed release builds, copy `keystore.properties.example` to `keystore.properties` (gitignored) with your keystore credentials before running `:app:assembleRelease`. For side-by-side debug installs (`OdinDeck Debug` / `dev.odindeck.launcher.debug`), run `./gradlew :app:assembleDebug`.

#### First Launch
Follow the **Onboarding Wizard** to:
1. Set OdinDeck as your **Default Home App** (`ROLE_HOME`) so the physical **Home** button jumps straight to OdinDeck's Home tab.
2. Grant your **Base ROM Folder** via Android SAF (no "All Files Access" needed).
3. *(Optional)* Grant a **Base BIOS Folder** and **Themes Folder** in **Settings → Storage & Library**.

---

### 2. Gamepad Controls Quick Reference (AYN Odin 3 Pro)

| Button | Action |
|---|---|
| **`A` / `B`** *(swappable in Appearance)* | Confirm / Back (closes inner dialogs & drawers cleanly; 3-level Back inside Settings) |
| **`L1` / `R1`** | Cycle the 6 top HUD tabs (`Home` → `Downloads`) or Settings categories |
| **`X`** | Context Quick Actions (Game actions & Favorite, System options & Favorite, or Pin/Move/Hide inside App Drawer) |
| **`Y` / `L2`** | Toggle Unified Search, Favorites, Backlog & Collections Filter Bar (`All Games` & System Catalogs) |
| **`Select` (Top-Left)** | Toggle floating **Left App Drawer** (can stay open alongside Quick Console) |
| **`Start` (Top-Right)** | Toggle floating **Right Quick Console Drawer** (Tailscale, Wake PC, Downloads, Settings) |
| **`Home` (Bottom-Left)** | Close any open drawer/modal/settings and jump straight to **Home** |

---

### 3. Install `OdinDeckPlayniteBridge` on Windows (Playnite 10) & Pair PC Streaming

See [playnite-bridge/README.md](https://www.google.com/search?q=playnite-bridge%2FREADME.md) for full plugin details.

#### Quick Install (`.pext` — Recommended)
1. Download [releases/OdinDeckPlayniteBridge-v0.7.0.pext](https://www.google.com/search?q=releases%2FOdinDeckPlayniteBridge-v0.7.0.pext) on your Windows gaming PC.
2. **Double-click** the `.pext` file (or drag-and-drop it into Playnite) and restart Playnite 10 when prompted.
   - *Manual alternative:* Copy `OdinDeckPlayniteBridge.dll` and `extension.yaml` from [releases/playnite-bridge/](https://www.google.com/search?q=releases%2Fplaynite-bridge%2F) into `%APPDATA%\Playnite\Extensions\OdinDeckPlayniteBridge\` and restart Playnite.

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
   - OdinDeck automatically detects your Apollo `hostUuid`, **Steam Big Picture**, and **Playnite Fullscreen** App UUIDs.
6. Install **Artemis** (`com.limelight.noir` or `com.limelight.root.noir`) on your handheld.

---

### 4. Optional: USBAnywhere USB/IP Companion (LAN + Tailscale Steam Input)

If you use a USB-C wired controller, Steam Controller wireless dongle, or USB dock/hub and want native PC **Steam Input** / DualSense haptics alongside **Artemis**:

1. Install the standalone [USBAnywhere Android APK](https://www.google.com/search?q=https%3A%2F%2Fgithub.com%2Foscarlosu-lab%2FUSBAnywhere-Android%2Freleases) on your Odin 3 Pro and the [USBAnywhere Windows Client](https://www.google.com/search?q=https%3A%2F%2Fgithub.com%2Foscarlosu-lab%2FUSBAnywhere%2Freleases) on your gaming PC.
2. In OdinDeck, open **Settings → PC Streaming** and enable **USBAnywhere USB/IP Companion**.
   - OdinDeck displays your handheld's live **LAN IP (`:3240`)** and **Tailscale IP (`100.x.x.x:3240`)** so you can connect from Windows both at home on Wi-Fi and remotely over Tailscale.
   - Optionally enable **Auto-Handoff on Artemis Launch** so OdinDeck triggers USBAnywhere's local port `3242` `/do` webhook before launching Artemis and `/undo` when you return to OdinDeck (non-blocking — Artemis still launches normally if USBAnywhere isn't running).
3. When enabled, a **USBAnywhere** tile also appears in the **Streaming** tab and a quick shortcut appears in the **Right Quick Console Drawer** (`Start`).

---

### 5. Connect RomM, BIOS Browser, Scrapers & Cloud Save Sync

1. **RomM Server (`Settings → RomM Server`)**: Enter your RomM LAN URL + optional **Tailscale Address**, pair with an 8-digit code or `rmm_` Client API Token, and tap **Save & Connect**.
2. **BIOS & Smart Storage (`Settings → Storage & Library`)**: Browse/download firmware in the **BIOS** tab and manage per-console ROM footprints with **1-Tap ROM Offload** in **Storage & Library**. For locked `Android/data/<pkg>/files/` emulator saves, enable **Root (`libsu`)** or **Shizuku**.
3. **Artwork Scrapers & RetroAchievements**: **Libretro Thumbnails** works out of the box with no key; optionally add **SteamGridDB**, **ScreenScraper**, **IGDB**, and **RetroAchievements** credentials and tap **Save & Verify Keys**.
4. **Tailscale VPN (`Settings → Tailscale VPN`)**: Install the official Tailscale Android app (`com.tailscale.ipn`), toggle VPN directly from the **Quick Console Drawer** (`Start`) or Settings, and pick `Auto`, `Prefer LAN`, or `Force Tailscale`.

---

### 6. Themes, Icon Packs & Rebranding

- **Built-In Themes & 4 Icon Packs (`Settings → Appearance & Audio`)**: Choose **OdinDeck Dark**, **OdinDeck OLED Black**, **OdinDeck Light**, or **OdinDeck Dynamic Console**, and switch live between **Hardware Silhouettes**, **Modern Console Emblems**, **Technical Blueprint**, and **OLED Pure Neon**.
- **Custom Theme Packs**: Grant a **Themes Folder** in **Settings → Storage & Library** containing `<packId>/theme.json`.
- **Centralized Rebranding**: Edit [gradle.properties](https://www.google.com/search?q=gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`), exposed via `BrandConfig.kt`.

---

## Documentation & Architecture

- [ARCHITECTURE.md](ARCHITECTURE.md) — Architectural invariants, navigation/focus state machines, anchored bottom bar, unified favorites, immersive mode, side drawers, Tailscale/LAN dual-endpoint routing, PC streaming, and scraper pipeline contracts.
- [playnite-bridge/README.md](https://www.google.com/search?q=playnite-bridge%2FREADME.md) — Playnite Bridge installation, 6-digit pairing, firewall setup, and `.NET` build instructions.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](https://www.google.com/search?q=LICENSE).
