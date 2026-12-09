# OdinDeck

Turn your Android handheld or phone into a real console.

**OdinDeck** replaces the stock Android home screen with a fast, quiet, gamepad-first interface built from the ground up for the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern landscape handhelds, and **Android phones in portrait or landscape**. Pick up your device, hit a direction on the D-pad or swipe with your thumb, and everything you actually play—local ROMs, your self-hosted RomM vault, your Windows PC library, PlayStation and Xbox remote play, and your favorite Android apps—sits right where you expect it.

No desktop widgets. No tiny touch targets. No fighting Android just to start a game.

---

## What OdinDeck Does Today (`v1.4.2+`)

- **One Shelf for Everything You Play:** Browse your local ROMs, your self-hosted **RomM** collection, and your **Playnite** PC games side by side across **Home**, **All Games**, **Systems**, **Streaming**, and **Downloads** (with the **RomM BIOS Manager** tucked cleanly under **Settings → Storage & Library**).
- **Adaptive Phone Portrait & System-Driven Rotation:** OdinDeck respects Android's system rotation setting (`Auto` / `Landscape` / `Portrait`) out of the box—automatically adapting narrow portrait phone screens with a streamlined HUD, stacked Home hero/overview, 2–3 column grids, wrapped filter pills, stacked Game Detail, single-pane Settings with Back navigation, and Android swipe-Back fallback when no gamepad is attached—while keeping external monitors, TVs, and XR glasses locked to landscape.
- **Guided First-Run Onboarding:** A live onboarding checklist tracks your **Default Home Role**, **Base ROM Folder (SAF)**, and **RomM / PC Pairing** with real-time completion checkmarks plus a one-tap **Scan Local ROMs Now** action right on the setup card.
- **Global Quick Search (`R2` / `Search` / `Ctrl+K`):** Tap the Search icon in the top bar or press **`R2`** anywhere in OdinDeck to search across all games (ROMs + PC), installed Android apps, streaming services, and Settings pages in one instant command palette—even in 3D SBS stereo.
- **SteamOS-Style Hybrid Quick Console (`Start`):** Slide out a single-screen Quick Console with a left icon rail (**Device**, **PC / Network**, **XR & Displays**, **System**), compact **Brightness** & **Media Volume** sliders, quick OS/network tiles (**Wi-Fi**, **BT**, **DND**, **3-Way System Rotation (`Auto` / `Land` / `Port`)**, **Tailscale VPN**), auto-detected **AYN Handheld Hardware Controls** (**Performance Mode**, **Fan Mode** with thermal safety guard, and **Charging Separation / Bypass Charging** via zero-root `PServerBinder`), conditional **XR Quick** tiles (**0DoF / Anchor / Follow**, **Transparent**, **Ultrawide**), and a sleek 4-icon footer dock (**Downloads**, **Stats**, **Settings**, **Android**).
- **Resolution-Independent Zero-Root PC Trackpad & Hotkeys:** Pair **OdinDeck Playnite Bridge `v0.8.0`** on Windows to send true Win32 `SendInput` relative mouse movement, left/right clicks, and PC hotkeys (`Esc`, `Alt+Tab`, `Win`, `Enter`, `F11`) from your companion screen over LAN or Tailscale—zero root required and completely independent of your monitor resolution.
- **Built for Thumbs & Touch Parity:** Every screen, drawer, dialog, and grouped Settings rail is driven by D-pad, left stick, and shoulder buttons—while touch-only HUD buttons let you open the **App Drawer**, **Global Search**, and **Quick Console** with a single tap. Prefer Nintendo's A/B layout over Xbox? Flip one switch in **Settings → System & Device**.
- **Touch-Only Companion App Launcher:** Tap the persistent **Apps** pill in the Companion Deck top bar (accessible across every card, even when VITURE Beast XR controls sit on page 0) to slide up a touch-only app drawer with **Recent** companion apps, **Pinned-first** sorting, and category filters. Launch **Spotify**, **Chrome**, or **Discord** right on your companion screen while keeping gamepad focus locked on your main screen or game.
- **AYN Thor Pro Dual-Screen & VITURE Beast XR Ready:** Supports AYN Thor Pro's built-in bottom OLED Companion Deck, USB-C monitors/TVs (10-foot Couch Mode), and the standalone **VITURE Beast XR Plugin** (Anchor-mode Glance-Down Auto-Transparency, Instant Clear/Tint, 2D-default + 3D SBS launch chooser, 32:9 UltraWide, Single-Tree 3D SBS Launcher UI, and Wear Detection Auto-Flip).
- **Modular by Design & Zero-Root Friendly:** Toggle any built-in integration on or off from its grouped Settings page without losing saved settings, and manage external APK plugins at the bottom under **Settings → External Plugins**.

---

## Getting Started in 3 Minutes

1. **Install OdinDeck:** Grab the latest APK from [`releases/`](releases/) (or GitHub Releases / Actions artifacts) and install it on your handheld or phone.
   ```bash
   adb install -r OdinDeck-v1.4.2-release.apk
   ```
2. **Walk Through the Guided Checklist:** On first launch, use the live onboarding checklist to (1) **Set Default Home**, (2) **Pick Base ROM Folder** via Android SAF, and (3) optionally **Pair RomM / PC**, then tap **Scan Local ROMs Now** to populate your library immediately.
3. **Turn On Only What You Use:** Settings are organized into five clear groups (**Library**, **Streaming & Cloud**, **Displays & XR**, **Appearance & System**, and **Advanced**). Flip each integration's **Enable** switch to match your setup, and open **Browse RomM BIOS** anytime from **Settings → Storage & Library**.

---

## Controls at a Glance

| Button | What It Does |
|---|---|
| **D-Pad / Left Stick** | Move through games, systems, drawers, and grouped Settings |
| **`A` / `B`** *(swappable)* | Confirm / Go Back |
| **`L1` / `R1`** | Hop between top tabs (**Home → All Games → Systems → Streaming → Downloads**) or Settings pages |
| **`X`** *(or long-press)* | Open **Quick Actions** on any game (Launch/Download, Details, Favorite, Backlog Status, Collections, Sync Saves, **3D SBS Capable**, Offload/Delete) |
| **`Y` / `L2`** | Open the **Search, Favorites, Backlog & Collections** library filter bar |
| **`R2`** *(or `Search` / `Ctrl+K`)* | Open **Global Quick Search** across all games, Android apps, streaming services, and Settings |
| **`Select`** *(or top-left HUD Apps icon)* | Slide out the Left **App Drawer** on the primary screen |
| **`Start`** *(or top-right HUD Quick icon)* | Slide out the Right **Quick Console** (SteamOS icon rail: **Device**, **PC / Network**, **XR & Displays**, **System**) |
| **`Home`** | Close any open drawer or popup and jump straight back to **Home** |
| **Bottom-Right Button** *(Odin 3 Pro, under right stick)* | Dedicated **VITURE Beast Anchor Recenter** (updates Auto-Transparency pitch baseline) |
| **Android Swipe-Back** *(phone without gamepad)* | Navigates back cleanly through Settings detail, Game Detail, System Library, and drawers when XR Anchor is inactive |
| **Companion `Apps` Pill** *(touch-only, persistent top bar)* | Slide up the touch-only **Companion App Drawer** from any in-game card |

---

## Handy Tips & Tricks

- **Flip Orientation Anytime from Quick Console:** Open Quick Console (**`Start`** or top-right tune icon) and tap **`Rot: Auto / Land / Port`** to change Android's system rotation setting directly (uses Android's zero-root *Modify system settings* permission, with one-tap permission prompt and Android Display Settings fallback).
- **Instant Jump Anywhere with `R2`:** Press **`R2`** (or tap the magnifying glass in the HUD) to jump straight to any ROM, PC game, Android app, streaming service, or Settings page—even by keyword like `"vpn"`, `"viture"`, or `"playnite"`.
- **AYN Hardware Controls Without Swiping Android's Shade:** On AYN Odin 3, Odin 2, and AYN Thor, open Quick Console (**`Start`**) to cycle **Performance Mode**, **Fan Mode** (with automatic thermal protection so High Performance never runs fanless), and **Charging Separation (Bypass Charging)** right inside OdinDeck—zero root needed.
- **Zero-Root PC Trackpad & Hotkeys:** Install **OdinDeck Playnite Bridge `v0.8.0`** (`.pext`) on your gaming PC to unlock the companion touch trackpad, left/right click, and `Esc` / `Alt+Tab` / `Win` / `Enter` / `F11` hotkeys at any monitor resolution.
- **Spotify or Chrome While Playing:** Tap the persistent **Apps** pill in the Companion Deck top bar (visible on every card, including VITURE Beast page 0) to launch any Android app on your companion screen, then use the draggable **Deck / Game** floating pill to snap focus back.
- **Settings Navigation Trick:** In landscape, D-pad Up/Down glides smoothly across section headers (`A`/`Right` enters a page, `Left`/`B` returns to the rail, `L1`/`R1` cycles pages). In phone portrait, Settings automatically becomes a clean single-pane category list → detail view with Back navigation.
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
