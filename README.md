# OdinDeck

Turn your Android handheld into a real console.

**OdinDeck** replaces the stock Android home screen with a fast, quiet, gamepad-first interface built from the ground up for the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, and modern landscape handhelds. Pick up your device, hit a direction on the D-pad, and everything you actually play—local ROMs, your self-hosted RomM vault, your Windows PC library, PlayStation and Xbox remote play, and even your favorite Android apps—sits right under your thumbs.

No desktop widgets. No tiny touch targets. No fighting Android just to start a game.

---

## What OdinDeck Does Today (`v1.4.1+`)

- **One Shelf for Everything You Play:** Browse your local ROMs, your self-hosted **RomM** collection, and your **Playnite** PC games side by side across **Home**, **All Games**, **Systems**, **Streaming**, **BIOS**, and **Downloads**.
- **Built for Thumbs First:** Every screen, drawer, dialog, and settings menu is driven by D-pad, left stick, and shoulder buttons. Prefer Nintendo's A/B layout over Xbox? Flip one switch in **Settings → System & Device**.
- **Touch-Only Companion App Launcher:** Tap the bottom-right **Apps** pill on your companion screen (while browsing or in-game) to slide up a touch-only app drawer with **Recent** companion apps, **Pinned-first** sorting, and category filters. Launch **Spotify**, **Chrome**, or **Discord** right on the bottom/handheld screen while keeping gamepad focus locked on your main screen or game—then tap the draggable **Floating Return Pill** (or automatic notification fallback) to snap back to your Companion Deck or refocus your game.
- **AYN Thor Pro Dual-Screen Companion:** Your bottom OLED becomes a live **Browsing Inspector** while you pick a game, then shifts into a 4-card swipeable **In-Game Deck** (**Artwork** with anti-burn-in pixel shift, **Telemetry**, **RetroAchievements**, and **RetroArch / PC Controls**). Launch a DS, 3DS, or Wii U game and OdinDeck steps out of the way automatically.
- **Big-Screen, Docked & VITURE Beast XR Ready:** Plug in a USB-C monitor, a living-room TV, or **VITURE Beast XR glasses** and OdinDeck automatically displays the main launcher and launched games on the external screen while immediately turning your handheld's built-in display into either **Pure OLED Black** or a touch **Companion Deck** (switchable live anytime). Pair it with the standalone **VITURE Beast XR Plugin** for **Anchor-mode Glance-Down Auto-Transparency** (with live pitch & raw `X / Y / Z` sensor diagnostics in **Settings → External & XR**), **Instant Clear / Tint**, a **2D-default + 3D SBS (`3840×1080`)** pre-launch chooser (rendered in crisp stereo 3D when browsing in SBS), **32:9 UltraWide** Apollo PC streaming, a streamlined **3DoF Mode (`0DoF | Anchor | Smooth Follow`)** selector, **Single-Tree 3D SBS Launcher UI** with controller-stepped depth (**Off / Low / Med / High**), settled **2D ↔ SBS** game handoff & physical-button hardware sync on exit, **Wear Detection Auto-Flip** to your handheld when browsing, and grouped XR controls right inside the Quick Console.
- **Modular by Design:** Don't use RomM? Don't stream from a PC? Open that integration's own page in **Settings** and flip its **Enable** switch off—its submenu collapses cleanly and its tabs, shortcuts, and sources hide without deleting a single saved setting. External APK add-ons (like the **VITURE Beast XR Plugin**) live neatly at the bottom under **Settings → External Plugins**.
- **Zero-Root Friendly (With Optional Power-User Superpowers):** Everything works completely stock out of the box using Android's standard folder picker. If you ever want cloud save sync for emulators that lock saves inside `/Android/data/`, **Shizuku** or **Magisk/KernelSU/APatch root** unlocks it cleanly.

---

## Getting Started in 3 Minutes

1. **Install OdinDeck:** Grab the latest APK from [`releases/`](releases/) (or GitHub Releases / Actions artifacts) and install it on your handheld.
   ```bash
   adb install -r OdinDeck-v1.4.0-release.apk
   ```
2. **Make It Your Home Screen:** Press **`Start`** → **OdinDeck Settings** → **System & Device** → **Set OdinDeck as Default Home**. Now your physical **Home** button always brings you straight back to your games.
3. **Point It at Your Games:** Head to **Settings → Storage & Library**, pick your **ROM Folder** (and **BIOS Folder** if you have one), and tap **Scan Local ROMs**.
4. **Turn On Only What You Use:** Every integration (**RomM Server**, **PC Streaming**, **Streaming Services**, **Tailscale VPN**, **RetroAchievements**, **Dual-Screen**) has its own **Enable** switch at the top of its Settings page. Manage companion APKs like the **VITURE Beast XR Plugin** at the bottom under **Settings → External Plugins**.

---

## Controls at a Glance

| Button | What It Does |
|---|---|
| **D-Pad / Left Stick** | Move through games, systems, drawers, and Settings |
| **`A` / `B`** *(swappable)* | Confirm / Go Back |
| **`L1` / `R1`** | Hop between top tabs (**Home → All Games → Systems → Streaming → BIOS → Downloads**) or Settings pages |
| **`X`** *(or long-press)* | Open **Quick Actions** on any game (Launch/Download, Details, Favorite, Backlog Status, Collections, Sync Saves, **3D SBS Capable**, Offload/Delete) |
| **`Y` / `L2`** | Open the **Search, Favorites, Backlog & Collections** filter bar |
| **`Select`** | Slide out the Left **App Drawer** on the primary screen (all your Android apps, pin favorites, hide clutter) |
| **`Start`** | Slide out the Right **Quick Console** (grouped cards for Connectivity & PC, live **VITURE Beast XR** controls when plugged in, Displays, Downloads, Stats, and Settings) |
| **`Home`** | Close any open drawer or popup and jump straight back to **Home** |
| **Bottom-Right Button** *(Odin 3 Pro, under right stick)* | Dedicated **VITURE Beast Anchor Recenter** (updates Auto-Transparency pitch baseline; Back behavior disabled everywhere in OdinDeck, including Android 15) |
| **Companion `Apps` Pill** *(touch-only, bottom-right)* | Slide up the touch-only **Companion App Drawer** to launch Spotify, Chrome, or other apps directly on the companion screen |

---

## Handy Tips & Tricks

- **Spotify or Chrome While Playing:** Tap the bottom-right **Apps** pill on the **Artwork** companion card (or Browsing Inspector) to launch any Android app right on your companion screen. Drag the translucent **Deck / Game** edge pill wherever it's comfortable—tap **Game** after typing in Chrome to snap controller focus straight back to your game, or tap **Deck** to return to your Companion Deck.
- **Settings Navigation Trick:** On the left category rail, press **`A`** or **`D-Pad Right`** to jump into that page's controls, and press **`D-Pad Left`** or **`B`** to hop right back to the rail. **`L1`/`R1`** jumps between all 14 pages from anywhere.
- **Tap-to-Wake OLED Blackout:** When playing on VITURE Beast glasses or a docked monitor with **Pure OLED Black** active, your handheld screen goes completely black to save battery and prevent burn-in—just tap the screen once anytime to wake the **Companion Deck** for 30 seconds of touch activity.
- **Check Live Beast IMU Readout:** Open **Settings → External & XR** while wearing your glasses to see live **Pitch**, **Center**, and raw **`X / Y / Z`** accelerometer values updating in real time under **Auto-Transparency (Glance-Down)** (20 Hz diagnostic streaming activates only while this settings page is open to save battery and IPC overhead).
- **Reclaim Space Without Losing Progress:** Running low on storage? Open **Settings → Storage & Library → Smart Storage Manager** and hit **Offload ROM** on any RomM-synced console (or press **`X`** on a single game → **Delete Local ROM**). Your saves, playtime, artwork, and favorites stay right where they are.
- **Keep Your Top Bar Minimal:** Flip **Enable** off at the top of **Settings → Streaming Services** to hide the **Streaming** tab, or at the top of **Settings → RomM Server** to hide the **BIOS** tab.
- **Zero-Key Artwork Out of the Box:** Even before you set up SteamGridDB or ScreenScraper, **Libretro Thumbnails** works immediately with no account required—just hit **Scrape Missing Artwork** under **Settings → Artwork Scrapers**.
- **3DoF Modes & Stereo SBS Launcher:** Pick **0DoF**, **Anchor**, or **Smooth Follow** directly in Quick Console (`Start`) on your VITURE Beast glasses, or toggle **3D SBS** to browse OdinDeck (and all launcher popups) in stereo 3D with controller-friendly depth steps (**Off / Low / Med / High**). Launching a game that needs a 2D ↔ 3D switch waits for the glasses' display mode to settle before starting the emulator, and closing a game automatically restores your prior mode—even if you toggled 3D manually on the glasses mid-game.
- **Take Glasses Off to Flip Back to Handheld:** With Beast firmware + SDK v2.4.2+ wear detection active, taking your glasses off while browsing smoothly brings OdinDeck back onto your handheld screen after 1.5s, and putting them back on flips it right back into the glasses (running games stay untouched).
- **Mark Any Game for 3D SBS:** Nintendo 3DS and Virtual Boy games automatically ask whether you want **2D (Default)** or **3D SBS (`3840×1080`)** when your VITURE Beast glasses are plugged in. Want that prompt for a PC game or another emulator too? Highlight the game, press **`X`**, and flip **3D SBS Capable** on.

---

## Setup, Testing & Troubleshooting Guides

Every feature in OdinDeck has its own step-by-step engineering manual covering setup, live verification tests, and troubleshooting:

| Feature / Integration | Type | What You'll Set Up | Engineering Guide |
|---|---|---|---|
| **Companion App Launcher & Return Pill** | Core (Dual-Screen / XR) | Touch-only slide-up companion drawer, Recent/Pinned apps, draggable Floating Return Pill & notification fallback | [Companion App Launcher Guide](docs/integrations/companion-app-launcher.md) |
| **Local ROMs, Emulators & Storage** | Core (Always On) | SAF ROM/BIOS folders, 21 auto-detected emulators, overrides, PC shortcuts, and 1-tap Smart Offload | [Local ROMs & Emulators Guide](docs/integrations/local-roms-and-emulators.md) |
| **VITURE Beast XR & External Monitors** | External APK + Core | `viture-beast-plugin` APK, AIDL binding, 2D/3D SBS popup, 32:9 UltraWide, Glance-Down dimming, Couch Mode & OLED blackout | [VITURE Beast XR & External Display Guide](docs/integrations/viture-beast-xr.md) |
| **AYN Thor Dual-Screen Companion** | Built-in / On | Bottom OLED Browsing Inspector, 4-card In-Game Deck, RetroArch UDP controls, and DS/3DS/Wii U auto-yield | [AYN Thor Dual-Screen Guide](docs/integrations/thor-dual-screen.md) |
| **RomM Server** | Built-in / On | Self-hosted ROM library sync, downloads, BIOS tab, and cloud save sync over LAN or Tailscale | [RomM Server Setup Guide](docs/integrations/romm.md) |
| **PC Streaming (Apollo / Artemis / Playnite)** | Built-in / On | Playnite Bridge `.pext`, 6-digit pairing, Apollo/Sunshine, Artemis, Wake-on-LAN, and 32:9 UltraWide | [PC Streaming Setup Guide](docs/integrations/pc-streaming.md) |
| **Streaming Services Hub** | Built-in / On | Dedicated **Streaming** tab for Artemis, PXPlay, XBXPlay, Xbox Cloud, and Steam Link | [Streaming Services Hub Guide](docs/integrations/streaming-services.md) |
| **Tailscale VPN** | Built-in / On | Automatic Home LAN ↔ Tailscale failover, routing modes, Quick Console toggle, and `TS` HUD badge | [Tailscale VPN Setup Guide](docs/integrations/tailscale.md) |
| **USBAnywhere (USB/IP)** | Built-in / Off | Forward wired USB-C controllers or 2.4 GHz dongles to your PC over LAN or Tailscale for native Steam Input | [USBAnywhere Setup Guide](docs/integrations/usbanywhere.md) |
| **RetroAchievements** | Built-in / On | Live achievement progress, Stats dashboard, Thor RA card, and Hardcore Save Guard | [RetroAchievements Setup Guide](docs/integrations/retroachievements.md) |
| **Artwork Scrapers** | Core (Always On) | 4-source cover & hero scraping via Libretro Thumbnails, SteamGridDB, ScreenScraper, and IGDB | [Artwork Scrapers Guide](docs/integrations/artwork-scrapers.md) |
| **Root & Shizuku** | Optional | Unlock locked `/Android/data/` emulator saves and Artemis Root on AYN Odin 3 & AYN Thor | [Root & Shizuku Guide](docs/integrations/root-and-shizuku.md) |

> **Looking for developer docs?** Check out [`ARCHITECTURE.md`](ARCHITECTURE.md) for module boundaries, AIDL plugin contracts, and display routing, or [`playnite-bridge/README.md`](playnite-bridge/README.md) for the Windows Playnite plugin source and HTTP API.

---

## Building from Source

OdinDeck builds with **JDK 21** and the Android SDK (`local.properties`):

```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest \
  :plugin-api:ktlintCheck :plugin-api:detekt :plugin-api:testDebugUnitTest \
  :viture-beast-plugin:ktlintCheck :viture-beast-plugin:detekt :viture-beast-plugin:testDebugUnitTest \
  :app:assembleDebug :viture-beast-plugin:assembleDebug
```

- **Signed Release APKs:** Automated builds run via [`.github/workflows/build-release-apk.yml`](.github/workflows/build-release-apk.yml). For local signed builds, copy `keystore.properties.example` to `keystore.properties` (gitignored) and run `./gradlew :app:assembleRelease :viture-beast-plugin:assembleRelease`.
- **VITURE Beast SDK (Optional):** The repository stays 100% MIT open source—see the [VITURE Beast XR Guide](docs/integrations/viture-beast-xr.md) for instructions on pointing `vitureSdkDir` at a local VITURE XR Glasses C SDK (`libglasses.so` + headers) for `:viture-beast-plugin`.
- **Playnite Bridge (Windows):** `dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`
- **Rebranding:** Edit [`gradle.properties`](gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`).

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).
