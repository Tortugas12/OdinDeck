# OdinDeck

Turn your Android handheld or phone into a real console.

**OdinDeck** replaces the stock Android home screen with a fast, quiet, gamepad-first interface built from the ground up for the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern landscape handhelds, and **Android phones in portrait or landscape**. Pick up your device, hit a direction on the D-pad or swipe with your thumb, and everything you actually play—local ROMs, your self-hosted RomM vault, your Windows PC library, PlayStation and Xbox remote play, and your favorite Android apps—sits right where you expect it.

No desktop widgets. No tiny touch targets. No fighting Android just to start a game.

---

## What OdinDeck Does Today (`v1.6.1+`)

- **Companion & Single-Screen Media Controls (Spotify & Any Android Media App):** Control music and podcasts right from your handheld without ever leaving your game or stealing gamepad focus:
  - **Companion Screen:** A dedicated **Media** tab right after **Artwork** (keeping **VITURE Beast Controls** at Page 0 when XR glasses are connected) with OLED-safe dimmed album art, play/pause/skip, touch-only scrub bar, `STREAM_MUSIC` + remote Cast volume, multi-session source switching (automatically excluding the active game/emulator), and customizable 1-tap pinned music app launchers—plus a **collapsible persistent mini-player strip** visible across tabs in both `IN_GAME` and `BROWSING` modes.
  - **Single-Screen & XR Spatial 3D SBS:** A slim 1-row **Now Playing** strip inside **Quick Console (`Start`)** (rendering cleanly on stereo Plane 5 in XR 3D SBS) and a subtle **`♪` pill** in the top HUD / `XrSpatialHudPill`. Hit **▶** while idle to resume Spotify in the background without opening its window (with a 1-tap app launch fallback if needed).
- **GPU Driver Manager (`Settings → Emulators`):** Auto-detects your device's Vulkan/EGL GPU (e.g., **Adreno 830** on Odin 3 Pro vs. **Adreno 740** on Thor Pro) and checks 4 pre-configured GitHub Release feeds (**Kimchi AdrenoTools**, **MrPurple Turnip**, **Weab-chan Turnip CI**, **StevenMXZ Turnip CI**) plus custom `owner/repo` feeds using rate-limit-free `ETag` conditional checks. Matches releases against an updatable compatibility manifest (**Recommended** / **Compatible** badges + opt-in **Experimental / Untagged** toggle), auto-installs to selected emulators (**Eden**, **Sudachi**, **Citron**, **Yuzu**, **Dolphin**, **Azahar**, **Vita3K**, **Cemu**) via a real Shizuku `uid=2000` `UserService` or Root, and automatically falls back to saving `.zip` packages into a shared SAF `Drivers/` folder with 1-tap emulator handoff on unrooted devices—floating inside `XrSpatialGlassWindow` when XR 3D SBS is active.
- **XR Spatial Floating 3D SBS Layout (VITURE Beast):** Flip into 3D SBS mode on VITURE Beast glasses and OdinDeck automatically transforms into a **6-plane spatial floating interface** over pure `#000000` OLED black—featuring a detached floating glass HUD pill, a fluid spring-animated 3D cover carousel on **Home** and **Systems**, and a **left-anchored XMB-style continuous scrolling grid**.
- **One Shelf for Everything You Play:** Browse local ROMs, **RomM**, and **Playnite** PC games side by side across **Home**, **All Games**, **Systems**, **Streaming**, and **Downloads** (with **RomM BIOS Manager** under **Settings → Storage & Library**).
- **Adaptive Phone Portrait & System-Driven Rotation:** Respects Android's system rotation (`Auto` / `Landscape` / `Portrait`) out of the box with compact portrait layouts while keeping external monitors, TVs, and XR glasses locked to landscape.
- **Guided First-Run Onboarding:** Live onboarding checklist tracking **Default Home Role**, **Base ROM Folder (SAF)**, and **RomM / PC Pairing** with a 1-tap **Scan Local ROMs Now** button.
- **Global Quick Search (`R2` / `Search` / `Ctrl+K`):** Search across all games, installed Android apps, streaming services, and Settings pages in one instant command palette—floating closest to you in 3D SBS stereo.
- **Single-Pane Quick Console (`Start`):** Uniform **2×3** (or **3×3** on AYN handhelds with zero-root `PServerBinder` **Perf**, **Fan**, and **Bypass Charging**) Quick Toggles grid, slim **Now Playing** media strip, conditional **PC Streaming** and **Displays**, collapsible **Display & Audio**, and a 4-icon footer dock (**Downloads**, **Stats**, **OdinDeck Settings**, **Android Settings**).
- **Resolution-Independent Zero-Root PC Trackpad & Hotkeys:** Pair **OdinDeck Playnite Bridge `v0.8.0`** on Windows for Win32 `SendInput` relative trackpad movement, left/right click, and PC hotkeys over LAN or Tailscale.
- **AYN Thor Pro Dual-Screen & VITURE Beast XR Ready:** Supports AYN Thor Pro's built-in bottom OLED Companion Deck, USB-C monitors/TVs (10-foot Couch Mode), and the standalone **VITURE Beast XR Plugin**.

---

## Getting Started in 3 Minutes

1. **Install OdinDeck:** Grab the latest APK from [`releases/`](releases/) (or GitHub Releases / Actions artifacts) and install it on your handheld or phone.
   ```bash
   adb install -r OdinDeck-v1.6.1-release.apk
   ```
2. **Walk Through the Guided Checklist:** Use the live onboarding checklist to (1) **Set Default Home**, (2) **Pick Base ROM Folder** via Android SAF, and (3) optionally **Pair RomM / PC**, then tap **Scan Local ROMs Now**.
3. **Unlock Live Media Controls & GPU Drivers:** Open the Companion **Media** tab (or Quick Console) to grant Notification Access (use the built-in **App Info** helper button on sideloaded Android 13+ builds if restricted), and visit **Settings → Emulators → GPU Driver Manager** to grab recommended Vulkan drivers for your handheld.

---

## Controls at a Glance

| Button | What It Does |
|---|---|
| **D-Pad / Left Stick** | Spin the 3D carousel (`←`/`→`), switch Home categories or scroll the XMB grid (`↑`/`↓`), and navigate drawers & Settings |
| **`A` / `B`** *(swappable)* | Confirm / Slide console left into XMB / Go Back |
| **`L1` / `R1`** | Hop between top tabs (**Home → All Games → Systems → Streaming → Downloads**) or Settings pages |
| **`X`** *(or long-press)* | Open **Quick Actions** on any game (Launch/Download, Details, Favorite, Backlog Status, Collections, Sync Saves, **3D SBS Capable**, Offload/Delete) |
| **`Y` / `L2`** | Open the **Search, Favorites, Backlog & Collections** library filter bar |
| **`R2`** *(or `Search` / `Ctrl+K`)* | Open **Global Quick Search** across all games, Android apps, streaming services, and Settings |
| **`Select`** *(or top-left HUD Apps icon)* | Slide out the Left **App Drawer** on the primary screen |
| **`Start`** *(or top-right HUD Tune / `♪` pill)* | Slide out the Right **Quick Console** (Quick Toggles, slim Now Playing media strip, PC Streaming, collapsible Display & Audio) |
| **`Home`** | Close any open drawer or popup and jump straight back to **Home** |
| **Bottom-Right Button** *(Odin 3 Pro, under right stick)* | Dedicated **VITURE Beast Anchor Recenter** |
| **Companion `Apps` Pill & `Media` Tab** *(touch-only)* | Launch companion apps or control Spotify/podcasts while keeping gamepad focus locked on your main screen |

---

## Handy Tips & Tricks

- **Background Music Without Leaving Your Game:** On single-screen handhelds or in XR 3D SBS mode, press **`Start`** (or tap the subtle **`♪` pill** in the HUD) and hit **`▶`** to resume Spotify in the background without opening its app window.
- **Collapse the Companion Mini-Player Anytime:** Tap the **▾** chevron on the Companion mini-player strip to tuck it into a slim floating corner pill; tap the track title to jump straight to the full **Media** tab.
- **Keep Driver Storage Tidy:** Use **Installed / Saved** in **GPU Driver Manager** to roll back to a previous driver in 1 tap, or hit **Prune Old** to keep only the latest 3 `.zip` archives per feed.
- **True 6-Plane 3D Depth on VITURE Beast:** Dial in your preferred stereo separation with **3D SBS Launcher Depth** (`Off` / `Low` / `Med` / `High`) from **Settings → External & XR** or the handheld **VITURE Beast Controls** card.
- **Instant Jump Anywhere with `R2`:** Press **`R2`** to jump straight to any ROM, PC game, Android app, streaming service, or Settings page.
- **AYN Hardware Controls Without Swiping Android's Shade:** Open Quick Console (**`Start`**) on AYN Odin 3, Odin 2, and AYN Thor to cycle **Performance Mode**, **Fan Mode**, and **Bypass Charging** in Row 3—zero root needed.

---

## Setup, Testing & Troubleshooting Guides

| Feature / Integration | Type | What You'll Set Up | Engineering Guide |
|---|---|---|---|
| **Companion/Single-Screen Media & GPU Driver Manager** | Core (`v1.6.1+`) | Notification Access (incl. Android 13+ sideloaded Restricted Settings), headless play, GitHub ETag feeds, Shizuku `UserService` / Root auto-install, SAF fallback & ADB focus audit | [Media & GPU Drivers Guide](docs/integrations/companion-media-and-gpu-drivers.md) |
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

- **Hardware ADB Audit & Gamepad Focus Check:** `./scripts/adb_audit_rev41.sh` (Linux/macOS) or `.\scripts\adb_audit_rev41.ps1` (Windows PowerShell)
- **Playnite Bridge (Windows):** `dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`
- **Rebranding:** Edit [`gradle.properties`](gradle.properties) (`APP_NAME`, `APP_ID`, `BRIDGE_NAME`, `GITHUB_OWNER`).

---

## License

MIT License — Copyright (c) 2026 Tortugas12. See [LICENSE](LICENSE).

### What's New in `rev_43` (Wave 0 Stability & Data-Safety Hardening)
- **Zero-ANR Dual-Screen & XR Input Routing:** Kept Display 0 focusable during external-display browsing and gaming while forwarding stray Display 0 gamepad input directly to the external display (or refocusing the external emulator), eliminating the Display 0 `no focused window` ANR.
- **Hot-Plug Leak & Presentation Lifecycle Hardening:** Cleared presentation factories, external activity weak references, and `ExternalPluginBridge` callback stubs on disconnect/destroy, separated Presentation `onStop()` from final `ON_DESTROY`, and fixed stale track-change seek closures in Companion Media's scrubber.
- **Safe Room `v3` Migration & Composite Indices:** Removed destructive Room fallback migration and added explicit `MIGRATION_2_3` with 6 composite/missing `games` indices for fast library, favorites, and RetroAchievements queries.
- **True Shizuku `UserService` (`uid=2000`) & Automatic SAF Fallback:** Added AIDL `ShizukuFileUserService` with `ParcelFileDescriptor` streaming for unrooted `/Android/data/` save sync and GPU driver installs/uninstalls (bypassing Binder's 1 MB limit), with automatic SAF `Drivers/` fallback if direct Shizuku write fails.

### What's New in `v1.6.1` (`rev_42`)
- **Single-Screen Quick Console Media Setup & Toggle:** Always-accessible Media strip in Quick Console (`Grant Access` + `App Info` when ungranted, headless `Resume` + pinned app launch when idle), `MainActivity.onResume()` session refresh, and a hide/show toggle in **Settings → Appearance & Audio**.
- **GPU Driver Download-to-Folder & Fixes:** Dedicated **Download** button beside **Install** on every driver card, **Drivers Folder** SAF picker in the header, zip validation (`meta.json`/`.so`) and `<driverSlug>/` extraction, Root/Shizuku-aware uninstall, **Update Cadence (`Off` / `Daily` / `Weekly`)** inside **GitHub Feeds**, seen-release deduplication, and notification tap deep link.
- **Expanded Emulator Support & Collapsible Settings Categories:** Added **WatermelonDS / melonDualDS**, **SeedlessDS**, **DraStic**, **AzaharPlus**, **Citra / Citra MMJ**, **Citron**, **Kenji-NX**, **Yuzu**, **aPS3e**, **RPCSX**, **Winlator**, and **GameHub** (with Dual-Screen Auto-Yield & GPU driver targets synced), plus collapsible console categories (collapsed by default with `X / Y installed` counts) in **Settings → Emulators**.
