# OdinDeck

A gamepad-first Android home launcher built for the **AYN Odin 3 Pro** and modern landscape Android handhelds.

OdinDeck replaces your stock Android home screen with a fullscreen console interface for local ROMs, RomM libraries, PC game streaming (Artemis / Apollo / Playnite), and Android apps—with a **modular plugin system** so you can turn off anything you don't use.

## What's Inside (`v1.1.0`)

- **Console-First Fullscreen UI:** True immersive landscape mode with a clean top HUD, pinned `L1`/`R1` tab navigation, simultaneous floating **App Drawer** (`Select`) and **Quick Console** (`Start`), and a 3-zone touch-friendly bottom hint bar.
- **Modular Plugins (`Settings → Plugins`):** Toggle optional features on or off anytime without losing data—including **RomM Server**, **PC Streaming**, **Streaming Services**, **Tailscale VPN**, **USBAnywhere**, and **RetroAchievements**. Disabled source plugins hide their games non-destructively, and unused tabs (**Streaming**, **BIOS**) automatically disappear from the top bar.
- **Libraries, Favorites & Collections:** Unified favorites for both games and system folders, 6-state backlog tracking, smart & custom collections, playtime tracking, and a built-in **Stats** dashboard.
- **Built-In Artwork Scrapers & Themes:** Always-on 4-source artwork scraping (SteamGridDB, ScreenScraper, IGDB, and zero-key Libretro Thumbnails), 4 built-in themes (including **OLED Black**), and 4 bundled 256×256 WebP console icon packs.
- **Scoped Storage & Smart Offload:** Uses Android SAF (no "All Files Access" required) with per-console storage tracking and 1-tap ROM offloading that keeps your saves, playtime, and metadata intact.

## Install

Grab the latest APK from [GitHub Actions / Releases](https://www.google.com/search?q=releases%2F) (or sideload via ADB):

```bash
adb install -r OdinDeck-v1.1.0-release.apk
```

### First Launch
1. Set **OdinDeck** as your default Home app (`ROLE_HOME`) so your physical **Home** button always returns to the Home tab.
2. Pick your **Base ROM Folder** via Android's folder picker (SAF).
3. Open **Settings → Plugins** to turn off any integrations you don't plan to use.

## Gamepad Controls

| Button | Action |
|---|---|
| **`A` / `B`** *(swappable)* | Confirm / Back |
| **`L1` / `R1`** | Switch top HUD tabs or Settings pages |
| **`X`** | Quick Actions (Favorite, Game/System options, Pin/Hide app) |
| **`Y` / `L2`** | Open Search, Favorites, Backlog & Collections filter bar |
| **`Select`** | Toggle Left **App Drawer** |
| **`Start`** | Toggle Right **Quick Console** (Tailscale, Wake PC, Downloads, Stats, Settings) |
| **`Home`** | Close overlays and jump straight to **Home** |

## Optional Plugins & Setup

Enable or configure these anytime under **Settings → Plugins**:

- **RomM Server:** Enter your RomM LAN URL (and optional Tailscale URL), pair with an 8-digit code or API token, and browse firmware in the **BIOS** tab. Cloud save sync supports optional Root or Shizuku for locked `Android/data/` folders.
- **PC Streaming (Apollo / Artemis / Playnite):** Install `releases/OdinDeckPlayniteBridge-v0.7.0.pext` in Playnite 10 on your Windows PC, open **Settings → PC Streaming** in OdinDeck, discover your PC on LAN, and pair with the 6-digit code. See [playnite-bridge/README.md](https://www.google.com/search?q=playnite-bridge%2FREADME.md) for full Windows setup & firewall details.
- **Streaming Services Hub:** Adds the **Streaming** tab for Artemis, PXPlay, XBXPlay, Xbox Cloud, and Steam Link.
- **Tailscale VPN:** Pair with the official Tailscale Android app for automatic Home LAN ↔ Tailscale failover and a 1-tap VPN toggle in the Quick Console.
- **USBAnywhere Companion:** Optional USB/IP bridge for wired controllers and native Steam Input over LAN or Tailscale using the standalone [USBAnywhere Android](https://www.google.com/search?q=https%3A%2F%2Fgithub.com%2Foscarlosu-lab%2FUSBAnywhere-Android%2Freleases) app.
- **RetroAchievements:** Add your RA username and Web API key to track achievements and hardcore progress on game tiles and details.

## Building from Source

Requires **JDK 21** and **Android SDK Platform 37.1 / Build-Tools 37.0.0**:

```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest :app:assembleDebug
```

For signed release builds locally, copy `keystore.properties.example` to `keystore.properties` (gitignored) and run `./gradlew :app:assembleRelease`. Signed CI builds run automatically via `.github/workflows/build-release-apk.yml` using GitHub Actions Secrets (`RELEASE_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

To rebrand the app, edit [gradle.properties](https://www.google.com/search?q=gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`). For architectural details and coding invariants, see [ARCHITECTURE.md](ARCHITECTURE.md).

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](https://www.google.com/search?q=LICENSE).
