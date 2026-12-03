# OdinDeck

**OdinDeck** is a gamepad-first Android home launcher built for the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, and modern landscape Android handhelds.

It replaces your stock Android home screen with a fullscreen console interface uniting your local ROMs, self-hosted **RomM** library, **PC game streaming** (Apollo, Artemis, and Playnite), cloud/console streaming apps, **AYN Thor Pro dual-screen OLED companion**, **External Monitor / Docked Couch Mode**, and **Tier 2 External APK plugins** (including the MIT-clean **VITURE Beast XR** companion plugin).

---

## Highlights (`v1.3.0`)

- **Fullscreen Console Interface:** True immersive landscape mode with a clean top HUD (battery, Wi-Fi, Tailscale `TS` badge, clock, and live activity pill), `L1`/`R1` tab switching, smooth one-shot analog-stick/D-pad focus restoration, gamepad-trapped floating **App Drawer** (`Select`) and **Quick Console** (`Start`), and a touch-friendly 3-zone bottom hint bar.
- **External Monitor, Docked Couch Mode & Handheld Screen Toggle (`v1.3.0`):** Auto-detects USB-C monitors, TVs, and VITURE Beast XR glasses (`DisplayManager` + USB VID `0x35CA`), routes emulators and Artemis to the external display with 10-foot Couch Mode TV scaling, and lets you toggle the handheld's built-in display between **Pure OLED Black (Screen-Off)** and **Companion Deck Mode**.
- **Tier 2 External APK Plugin Bridge (`dev.odindeck.PLUGIN`, `v1.3.0`):** Discovers and binds external plugin APKs over AIDL IPC so proprietary hardware SDKs stay cleanly outside OdinDeck's MIT repository. Manage both built-in and external plugins under **Settings → Plugins**.
- **VITURE Beast XR Companion Plugin (`v1.3.0`):** Adds **Glance-Down Auto-Transparency** (IMU pitch angle with hysteresis & debounce), **2D-Default + 3D SBS (`3840×1080`) Pre-Launch Popup** (with auto-revert to 2D 1200p on exit), **UltraWide 32:9 ↔ Standard** Apollo PC streaming toggle, and contextual **Quick Console (`Start`) XR Controls** (3DoF mode, 2D/3D, UltraWide, display size/distance, electrochromic dimming, and handheld blackout) shown only when glasses are connected.
- **AYN Thor Pro Dual-Screen Companion:** Turns the bottom OLED into a live **Browsing Inspector** and a 4-card swipeable **In-Game Deck** (**Artwork** with OLED pixel-shift, **Telemetry**, **RetroAchievements**, and **RetroArch UDP / PC Controls**), with automatic bottom-screen yield for DS/3DS/Wii U emulators.
- **Unified Library, 4-Source Scraping & Scoped Storage:** Favorite games and system folders, track backlog status and collections, scrape artwork from SteamGridDB, ScreenScraper, IGDB, and zero-key Libretro Thumbnails, and manage ROMs via least-privilege Android SAF with 1-tap Smart Offload.

---

## Installation

### Download the Prebuilt APK
Download the latest release APK from the [releases/](https://www.google.com/search?q=releases%2F) folder (or from GitHub Actions artifacts / GitHub Releases) and install it on your handheld.

```bash
adb install -r OdinDeck-v1.3.0-release.apk
```

### First-Launch Setup
1. **Set as Default Home App:** Set **OdinDeck** as your default Home app (`ROLE_HOME`) under **Settings → System & Device** so your physical **Home** button always returns to the **Home** tab.
2. **Pick Your ROM Folder:** Choose your base ROMs folder using Android's standard folder picker (SAF).
3. **Choose Your Plugins:** Open **Settings → Plugins** to toggle built-in integrations or manage installed external APK plugins (such as `OdinDeck VITURE Beast Plugin`).

---

## Gamepad Controls

| Button | Action |
|---|---|
| **`A` / `B`** *(swappable in Settings)* | Confirm / Back |
| **`L1` / `R1`** | Switch top HUD tabs or Settings categories |
| **`X`** *(or long-press)* | Quick Actions (Favorite, 3D SBS flag, Game/System options, Pin/Hide app) |
| **`Y` / `L2`** | Open Search, Favorites, Backlog & Collections filter bar |
| **`Select`** | Toggle the floating Left **App Drawer** |
| **`Start`** | Toggle the floating Right **Quick Console** (Tailscale, Wake PC, Contextual XR Controls, Companion Blackout, Downloads, Stats, Settings) |
| **`Home`** | Close any open drawer/modal and jump straight to **Home** |

---

## Integrations & Setup Manuals

Optional plugins can be toggled anytime under **Settings → Plugins**.

| Integration | Tier / Default | What It Does | Setup & Testing Manual |
|---|---|---|---|
| **Dual-Screen & XR Display** | Built-in / On | AYN Thor bottom OLED companion, USB-C external monitor routing, Couch Mode TV scaling, and handheld OLED blackout vs. Companion Deck | [AYN Thor Dual-Screen Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fthor-dual-screen.md) |
| **VITURE Beast XR Plugin** | External APK | Glance-Down Auto-Transparency, 2D/3D SBS pre-launch popup, 32:9 UltraWide Apollo toggle, and Quick Console XR controls | [plugins/viture-beast-plugin/](https://www.google.com/search?q=plugins%2Fviture-beast-plugin%2F) |
| **RomM Server** | Built-in / On | Sync remote ROMs, download games, manage BIOS firmware, and sync cloud saves (LAN + Tailscale) | [RomM Setup Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fromm.md) |
| **PC Streaming** | Built-in / On | Stream your PC library via Apollo/Sunshine, Artemis/Moonlight, Playnite Bridge, UltraWide 32:9 profile, and Wake-on-LAN | [PC Streaming Setup Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fpc-streaming.md) |
| **Streaming Services Hub** | Built-in / On | Dedicated **Streaming** tab for Artemis, PXPlay, XBXPlay, Xbox Cloud, and Steam Link | [Streaming Services Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fstreaming-services.md) |
| **Tailscale VPN** | Built-in / On | Automatic Home LAN ↔ Tailscale failover, routing modes, Quick Console toggle, and `TS` HUD badge | [Tailscale VPN Setup Guide](https://www.google.com/search?q=docs%2Fintegrations%2Ftailscale.md) |
| **USBAnywhere** | Built-in / Off | Optional USB-over-IP bridge for wired controllers and native Steam Input over LAN or Tailscale | [USBAnywhere Setup Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fusbanywhere.md) |
| **RetroAchievements** | Built-in / On | Track earned achievements, progress counters, and Hardcore Save Guard protection | [RetroAchievements Setup Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fretroachievements.md) |
| **Artwork Scrapers** | Always On | Fetch covers and hero art from SteamGridDB, ScreenScraper, IGDB, and zero-key Libretro Thumbnails | [Artwork Scrapers Guide](https://www.google.com/search?q=docs%2Fintegrations%2Fartwork-scrapers.md) |
| **Root & Shizuku** | Optional | Unlock protected `/Android/data/` emulator save sync and Artemis Root on AYN Odin 3 & AYN Thor | [Root \& Shizuku Guide](https://www.google.com/search?q=docs%2Fintegrations%2Froot-and-shizuku.md) |

> **Windows Playnite plugin source:** See [playnite-bridge/README.md](https://www.google.com/search?q=playnite-bridge%2FREADME.md) for `.pext` build instructions and HTTP API endpoints.

---

## Building from Source

### Android App & Plugins
Requires **JDK 21** and the Android SDK configured in `local.properties`:

```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest \
  :plugin-api:testDebugUnitTest :viture-beast-plugin:testDebugUnitTest \
  :app:assembleDebug :viture-beast-plugin:assembleDebug
```

To enable full hardware control in `OdinDeck VITURE Beast Plugin` locally, place the official VITURE Android SDK `.aar` inside `plugins/viture-beast-plugin/libs/` (gitignored to keep this repository 100% MIT open source) before assembling `:viture-beast-plugin`.

For signed release builds locally, copy `keystore.properties.example` to `keystore.properties` (gitignored) and run:

```bash
./gradlew :app:assembleRelease
```

Automated signed release builds run via [.github/workflows/build-release-apk.yml](https://www.google.com/search?q=.github%2Fworkflows%2Fbuild-release-apk.yml) using GitHub Actions Secrets (`RELEASE_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

### Playnite Bridge (Windows)
```bash
dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release
```

### Rebranding & Architecture
- **Rebrand:** Edit [gradle.properties](https://www.google.com/search?q=gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`).
- **Architecture:** See [`ARCHITECTURE.md`](ARCHITECTURE.md) for module boundaries, AIDL plugin contracts, display routing, and invariants.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](https://www.google.com/search?q=LICENSE).
