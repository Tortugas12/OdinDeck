# OdinDeck

Turn your Android handheld into a real console.

**OdinDeck** replaces the stock Android home screen with a fast, quiet, gamepad-first interface built from the ground up for the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, and modern landscape handhelds. Pick up your device, hit a direction on the D-pad, and everything you actually play—local ROMs, your self-hosted RomM vault, your Windows PC library, PlayStation and Xbox remote play, and even your favorite Android apps—sits right under your thumbs.

No desktop widgets. No tiny touch targets. No fighting Android just to start a game.

---

## What OdinDeck Does Today (`v1.4.2+`)

- **One Shelf for Everything You Play:** Browse your local ROMs, your self-hosted **RomM** collection, and your **Playnite** PC games side by side across **Home**, **All Games**, **Systems**, **Streaming**, **BIOS**, and **Downloads**.
- **Global Quick Search (`R2` / `Search` / `Ctrl+K`):** Tap the Search icon in the top bar or press **`R2`** anywhere in OdinDeck to search across all games (ROMs + PC), installed Android apps, streaming services, and Settings pages in one instant command palette—even in 3D SBS stereo.
- **SteamOS-Style Hybrid Quick Console (`Start`):** Slide out a single-screen Quick Console with a left icon rail (**Device**, **PC / Network**, **XR & Displays**, **System**), compact **Brightness** & **Media Volume** sliders, quick OS/network tiles (**Wi-Fi**, **BT**, **DND**, **Tailscale VPN**), auto-detected **AYN Handheld Hardware Controls** (**Performance Mode**, **Fan Mode** with thermal safety guard, and **Charging Separation / Bypass Charging** via zero-root `PServerBinder`), conditional **XR Quick** tiles (**0DoF / Anchor / Follow**, **Transparent**, **Ultrawide**), and a sleek 4-icon footer dock (**Downloads**, **Stats**, **Settings**, **Android**).
- **Resolution-Independent Zero-Root PC Trackpad & Hotkeys:** Pair **OdinDeck Playnite Bridge `v0.8.0`** on Windows to send true Win32 `SendInput` relative mouse movement, left/right clicks, and PC hotkeys (`Esc`, `Alt+Tab`, `Win`, `Enter`, `F11`) from your companion screen over LAN or Tailscale—zero root required and completely independent of your monitor resolution.
- **Built for Thumbs & Touch Parity:** Every screen, drawer, dialog, and grouped Settings rail is driven by D-pad, left stick, and shoulder buttons—while touch-only HUD buttons let you open the **App Drawer**, **Global Search**, and **Quick Console** with a single tap. Prefer Nintendo's A/B layout over Xbox? Flip one switch in **Settings → System & Device**.
- **Touch-Only Companion App Launcher:** Tap the persistent **Apps** pill in the Companion Deck top bar (accessible across every card, even when VITURE Beast XR controls sit on page 0) to slide up a touch-only app drawer with **Recent** companion apps, **Pinned-first** sorting, and category filters. Launch **Spotify**, **Chrome**, or **Discord** right on your companion screen while keeping gamepad focus locked on your main screen or game.
- **AYN Thor Pro Dual-Screen & VITURE Beast XR Ready:** Supports AYN Thor Pro's built-in bottom OLED Companion Deck, USB-C monitors/TVs (10-foot Couch Mode), and the standalone **VITURE Beast XR Plugin** (Anchor-mode Glance-Down Auto-Transparency, Instant Clear/Tint, 2D-default + 3D SBS launch chooser, 32:9 UltraWide, Single-Tree 3D SBS Launcher UI, and Wear Detection Auto-Flip).
- **Modular by Design & Zero-Root Friendly:** Toggle any built-in integration on or off from its grouped Settings page without losing saved settings, and manage external APK plugins at the bottom under **Settings → External Plugins**.

---

## Getting Started in 3 Minutes

1. **Install OdinDeck:** Grab the latest APK from [`releases/`](releases/) (or GitHub Releases / Actions artifacts) and install it on your handheld.
   ```bash
   adb install -r OdinDeck-v1.4.2-release.apk
   ```
2. **Make It Your Home Screen:** Press **`Start`** → **Settings** icon → **System & Device** → **Set OdinDeck as Default Home**. Now your physical **Home** button always brings you straight back to your games.
3. **Point It at Your Games:** Head to **Settings → Storage & Library**, pick your **ROM Folder** (and **BIOS Folder** if you have one), and tap **Scan Local ROMs**.
4. **Turn On Only What You Use:** Settings are organized into five clear groups (**Library**, **Streaming & Cloud**, **Displays & XR**, **Appearance & System**, and **Advanced**). Flip each integration's **Enable** switch to match your setup.

---

## Controls at a Glance

| Button | What It Does |
|---|---|
| **D-Pad / Left Stick** | Move through games, systems, drawers, and grouped Settings |
| **`A` / `B`** *(swappable)* | Confirm / Go Back |
| **`L1` / `R1`** | Hop between top tabs (**Home → All Games → Systems → Streaming → BIOS → Downloads**) or Settings pages |
| **`X`** *(or long-press)* | Open **Quick Actions** on any game (Launch/Download, Details, Favorite, Backlog Status, Collections, Sync Saves, **3D SBS Capable**, Offload/Delete) |
| **`Y` / `L2`** | Open the **Search, Favorites, Backlog & Collections** library filter bar |
| **`R2`** *(or `Search` / `Ctrl+K`)* | Open **Global Quick Search** across all games, Android apps, streaming services, and Settings |
| **`Select`** *(or top-left HUD Apps icon)* | Slide out the Left **App Drawer** on the primary screen |
| **`Start`** *(or top-right HUD Quick icon)* | Slide out the Right **Quick Console** (SteamOS icon rail: **Device**, **PC / Network**, **XR & Displays**, **System**) |
| **`Home`** | Close any open drawer or popup and jump straight back to **Home** |
| **Bottom-Right Button** *(Odin 3 Pro, under right stick)* | Dedicated **VITURE Beast Anchor Recenter** (updates Auto-Transparency pitch baseline) |
| **Companion `Apps` Pill** *(touch-only, persistent top bar)* | Slide up the touch-only **Companion App Drawer** from any in-game card |

---

## Handy Tips & Tricks

- **Instant Jump Anywhere with `R2`:** Press **`R2`** (or tap the magnifying glass in the HUD) to jump straight to any ROM, PC game, Android app, streaming service, or Settings page—even by keyword like `"vpn"`, `"viture"`, or `"playnite"`.
- **AYN Hardware Controls Without Swiping Android's Shade:** On AYN Odin 3, Odin 2, and AYN Thor, open Quick Console (**`Start`**) to cycle **Performance Mode**, **Fan Mode** (with automatic thermal protection so High Performance never runs fanless), and **Charging Separation (Bypass Charging)** right inside OdinDeck—zero root needed.
- **Zero-Root PC Trackpad & Hotkeys:** Install **OdinDeck Playnite Bridge `v0.8.0`** (`.pext`) on your gaming PC to unlock the companion touch trackpad, left/right click, and `Esc` / `Alt+Tab` / `Win` / `Enter` / `F11` hotkeys at any monitor resolution.
- **Spotify or Chrome While Playing:** Tap the persistent **Apps** pill in the Companion Deck top bar (visible on every card, including VITURE Beast page 0) to launch any Android app on your companion screen, then use the draggable **Deck / Game** floating pill to snap focus back.
- **Settings Navigation Trick:** On the grouped left rail, D-pad Up/Down glides smoothly across section headers; press **`A`** or **`D-Pad Right`** to enter a page, **`D-Pad Left`** or **`B`** to return to the rail, and **`L1`/`R1`** to cycle pages from anywhere.
- **Tap-to-Wake OLED Blackout:** When playing on VITURE Beast glasses or a docked monitor with **Pure OLED Black** active, tap your handheld screen anytime to wake the **Companion Deck** for 30 seconds.

---

## Setup, Testing & Troubleshooting Guides

| Feature / Integration | Type | What You'll Set Up | Engineering Guide |
|---|---|---|---|
| **Companion App Launcher & Return Pill** | Core (Dual-Screen / XR) | Persistent `Apps` drawer pill, Recent/Pinned apps, draggable Floating Return Pill & notification fallback | [Companion App Launcher Guide](docs/integrations/companion-app-launcher.md) |
| **VITURE Beast XR & External Monitors** | External APK + Core | `viture-beast-plugin` APK, AIDL binding, 2D/3D SBS popup, 32:9 UltraWide, Glance-Down dimming, Couch Mode & OLED blackout | [VITURE Beast XR & External Display Guide](docs/integrations/viture-beast-xr.md) |
| **Playnite Bridge (`v0.8.0`)** | Windows Companion Plugin | `.pext` install, 6-digit pairing, Win32 `SendInput` trackpad/hotkeys, LAN & Tailscale HTTP/UDP server | [Playnite Bridge Guide](playnite-bridge/README.md) |

> **Looking for developer docs?** Check out [`ARCHITECTURE.md`](ARCHITECTURE.md) for module boundaries, AIDL plugin contracts, focus invariants, and display routing.

---

## Building from Source

OdinDeck builds with **JDK 21** and the Android SDK (`local.properties`):

```bash
./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest \
  :plugin-api:ktlintCheck :plugin-api:detekt :plugin-api:testDebugUnitTest \
  :viture-beast-plugin:ktlintCheck :viture-beast-plugin:detekt :viture-beast-plugin:testDebugUnitTest \
  :app:assembleDebug :viture-beast-plugin:assembleDebug
```

- **Playnite Bridge (Windows):** `dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`
- **Rebranding:** Edit [`gradle.properties`](gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`).

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).
