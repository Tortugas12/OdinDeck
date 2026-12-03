# OdinDeck

**OdinDeck** is a gamepad-first Android home launcher built for the **AYN Odin 3 Pro**, **AYN Thor Pro**, and modern landscape Android handhelds.

It replaces your stock Android home screen with a fullscreen console interface that brings together your local ROMs, self-hosted **RomM** library, **PC game streaming** (Apollo, Artemis, and Playnite), cloud/console streaming apps, **AYN Thor Pro dual-screen OLED companion**, and Android apps—with a **modular plugin system** so you can turn off any integration you do not use.

---

## Highlights (`v1.2.0`)

- **Fullscreen Console Interface:** True immersive landscape mode with a clean top HUD (battery, Wi-Fi, Tailscale `TS` badge, clock, and live activity pill), `L1`/`R1` tab switching, gamepad-trapped simultaneous floating **App Drawer** (`Select`) and **Quick Console** (`Start`), and a touch-friendly 3-zone bottom hint bar.
- **AYN Thor Pro Dual-Screen Companion (`v1.2.0`):** Turns the bottom OLED into a live **Browsing Inspector** and a 4-card swipeable **In-Game Deck** (**Artwork** with OLED pixel-shift, **Telemetry**, **RetroAchievements**, and **RetroArch UDP / PC Controls**), with automatic bottom-screen yield for DS/3DS/Wii U emulators and 1-tap OLED blackout from the Quick Console.
- **Modular Plugins (`Settings → Plugins`):** Toggle optional integrations on or off anytime without deleting your data. Disabled source plugins hide their games non-destructively, and unused tabs (**Streaming**, **BIOS**) automatically disappear from the top bar.
- **Unified Library, Favorites & Collections:** Favorite both games and entire system folders, track your backlog (`Playing`, `Backlog`, `Beaten`, `100%`, `Dropped`), organize smart and custom collections, and view playtime and achievements in the **Stats** dashboard.
- **4-Source Artwork Scraping & Custom Themes:** Always-on artwork scraping via SteamGridDB, ScreenScraper, IGDB, and built-in zero-key Libretro Thumbnails—paired with 4 themes (including **OLED Black**) and 4 bundled `256×256` WebP console icon packs.
- **Scoped Storage & Smart Offload:** Uses standard Android folder permissions (SAF—no "All Files Access" needed) with per-console storage tracking and 1-tap ROM offloading that keeps your saves, playtime, and metadata intact.

---

## Installation

### Download the Prebuilt APK
Download the latest release APK from the [`releases/`](releases/) folder (or from GitHub Actions artifacts / GitHub Releases) and install it on your handheld.

To sideload from a computer with ADB:

```bash
adb install -r OdinDeck-v1.2.0-release.apk
```

### First-Launch Setup
1. **Set as Default Home App:** When prompted (or under **Settings → System & Device**), set **OdinDeck** as your default Home app (`ROLE_HOME`) so your physical **Home** button always returns to the **Home** tab.
2. **Pick Your ROM Folder:** Choose your base ROMs folder using Android's standard folder picker (SAF).
3. **Choose Your Plugins:** Open **Settings → Plugins** to enable or disable optional integrations. Everything you turn off stays out of your way until you want it.

---

## Gamepad Controls

| Button | Action |
|---|---|
| **`A` / `B`** *(swappable in Settings)* | Confirm / Back |
| **`L1` / `R1`** | Switch top HUD tabs or Settings categories |
| **`X`** *(or long-press)* | Quick Actions (Favorite, Game/System options, Pin/Hide app) |
| **`Y` / `L2`** | Open Search, Favorites, Backlog & Collections filter bar |
| **`Select`** | Toggle the floating Left **App Drawer** |
| **`Start`** | Toggle the floating Right **Quick Console** (Tailscale, Wake PC, Bottom Screen Blackout, Downloads, Stats, Settings) |
| **`Home`** | Close any open drawer/modal and jump straight to **Home** |

---

## Integrations & Setup Manuals

Every integration in OdinDeck has a dedicated step-by-step setup and testing guide below. Optional plugins can be turned on or off anytime under **Settings → Plugins**.

| Integration | Default | What It Does | Setup & Testing Manual |
|---|---|---|---|
| **Dual-Screen Companion** | On | Live Browsing Inspector, 4-card OLED In-Game Deck, RetroArch UDP controls, and DS/3DS/Wii U auto-yield | [AYN Thor Dual-Screen Guide](docs/integrations/thor-dual-screen.md) |
| **RomM Server** | On | Sync remote ROMs, download games, manage BIOS firmware, and sync cloud saves (LAN + Tailscale) | [RomM Setup Guide](docs/integrations/romm.md) |
| **PC Streaming** | On | Stream your PC library via Apollo/Sunshine, Artemis/Moonlight, Playnite Bridge, and Wake-on-LAN | [PC Streaming Setup Guide](docs/integrations/pc-streaming.md) |
| **Streaming Services Hub** | On | Dedicated **Streaming** tab for Artemis, PXPlay, XBXPlay, Xbox Cloud, and Steam Link | [Streaming Services Guide](docs/integrations/streaming-services.md) |
| **Tailscale VPN** | On | Automatic Home LAN ↔ Tailscale failover, routing modes, Quick Console toggle, and `TS` HUD badge | [Tailscale VPN Setup Guide](docs/integrations/tailscale.md) |
| **USBAnywhere** | Off | Optional USB-over-IP bridge for wired controllers and native Steam Input over LAN or Tailscale | [USBAnywhere Setup Guide](docs/integrations/usbanywhere.md) |
| **RetroAchievements** | On | Track earned achievements, progress counters, and Hardcore Save Guard protection | [RetroAchievements Setup Guide](docs/integrations/retroachievements.md) |
| **Artwork Scrapers** | Always On | Fetch covers and hero art from SteamGridDB, ScreenScraper, IGDB, and zero-key Libretro Thumbnails | [Artwork Scrapers Guide](docs/integrations/artwork-scrapers.md) |
| **Root & Shizuku (AYN Odin 3 / Thor)** | Optional | Unlock protected `/Android/data/` emulator save sync and Artemis Root on AYN Odin 3 & AYN Thor | [Root & Shizuku Guide](docs/integrations/root-and-shizuku.md) |

> **Looking for the Windows Playnite plugin source?** See [`playnite-bridge/README.md`](playnite-bridge/README.md) for `.pext` build details and HTTP API endpoints.

---

## Building from Source

### Android App
Requires **JDK 21** and the Android SDK configured in `local.properties`:

```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest :app:assembleDebug
```

For signed release builds locally, copy `keystore.properties.example` to `keystore.properties` (gitignored) and run:

```bash
./gradlew :app:assembleRelease
```

Automated signed release builds run via [`.github/workflows/build-release-apk.yml`](.github/workflows/build-release-apk.yml) using GitHub Actions Secrets (`RELEASE_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

### Playnite Bridge (Windows)
Requires the `.NET SDK`:

```bash
dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release
```

### Rebranding & Architecture
- **Rebrand:** Edit [`gradle.properties`](gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`).
- **Architecture:** See [`ARCHITECTURE.md`](ARCHITECTURE.md) for module boundaries, navigation invariants, and state contracts.

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [`LICENSE`](LICENSE).
