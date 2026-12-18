# OdinDeck

Turn your Android handheld or phone into a real console.

**OdinDeck** replaces the stock Android home screen with a fast, quiet, gamepad-first interface built from the ground up for the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern landscape handhelds, and **Android phones in portrait or landscape**. Pick up your device, hit a direction on the D-pad or swipe with your thumb, and everything you actually play—local ROMs, your self-hosted RomM vault, your Windows PC library, PlayStation and Xbox remote play, and your favorite Android apps—sits right where you expect it.

No desktop widgets. No tiny touch targets. No fighting Android just to start a game.

---

## What OdinDeck Does Today (`v1.8.4+`)

- **Companion & Single-Screen Media Controls (Spotify & Any Android Media App):** Control music and podcasts right from your handheld without ever leaving your game or stealing gamepad focus:
  - **Companion Screen:** A dedicated **Media** tab right after **Artwork** (keeping **VITURE Beast Controls** at Page 0 when XR glasses are connected) with theme-aware surfaces, OLED-safe dimmed album art, play/pause/skip, touch-only scrub bar, `STREAM_MUSIC` + remote Cast volume, multi-session source switching (automatically excluding the active game/emulator), and customizable 1-tap pinned music app launchers—plus a **collapsible persistent mini-player strip** visible across tabs in both `IN_GAME` and `BROWSING` modes.
  - **Single-Screen & XR Spatial 3D SBS:** A slim 1-row **Now Playing** strip inside **Quick Console (`Start`)** (rendering cleanly on stereo `OVERLAY` in XR 3D SBS) and a subtle **`♪` pill** in the top HUD / `XrSpatialHudPill`. Hit **▶** while idle to resume Spotify in the background without opening its window (with a 1-tap app launch fallback if needed).
- **GPU Driver Manager (`Settings → Emulators`):** Auto-detects your device's Vulkan/EGL GPU (e.g., **Adreno 830** on Odin 3 Pro vs. **Adreno 740** on Thor Pro) and checks 4 pre-configured GitHub Release feeds (**Kimchi AdrenoTools**, **MrPurple Turnip**, **Weab-chan Turnip CI**, **StevenMXZ Turnip CI**) plus custom `owner/repo` feeds using rate-limit-free `ETag` conditional checks. Matches releases against an updatable compatibility manifest (**Recommended** / **Compatible** badges + opt-in **Experimental / Untagged** toggle), auto-installs to selected emulators (**Eden**, **Sudachi**, **Citron**, **Yuzu**, **Dolphin**, **Azahar**, **Vita3K**, **Cemu**) via a real Shizuku `uid=2000` `UserService` or Root, and automatically falls back to saving `.zip` packages into a shared SAF `Drivers/` folder with 1-tap emulator handoff on unrooted devices—floating inside `XrSpatialGlassWindow` when XR 3D SBS is active.
- **XR Spatial Floating 3D SBS Layout (VITURE Beast & Full-SBS Glasses):** Flip into 3D SBS mode (`3840×1080` / `3840×1200`) and OdinDeck automatically transforms into a **7-plane spatial floating interface** (with dedicated `OVERLAY_SCRIM` dimming) over pure `#000000` OLED black—featuring a detached floating glass HUD pill, a fluid spring-animated 3D cover carousel on **Home** and **Systems** with `FOCUSED_GAME` stereo pop, a **left-anchored XMB-style continuous scrolling grid**, seamless 2D auto-switch during Jellyfin video playback, and live **XR Controls** right inside Quick Console (`Start`).
- **One Shelf for Everything You Play:** Browse local ROMs, **RomM**, and **Playnite** PC games side by side across **Home**, **All Games**, **Systems**, **Streaming**, and **Downloads** (with **RomM BIOS Manager** under **Settings → Storage & Library**).
- **Adaptive Phone Portrait & System-Driven Rotation:** Respects Android's system rotation (`Auto` / `Landscape` / `Portrait`) out of the box with compact portrait layouts while keeping external monitors, TVs, and XR glasses locked to landscape.
- **Guided First-Run Onboarding:** Plain-English live checklist with controller-shortcut hints tracking **Default Home Screen**, **Game Folder**, and optional **Server or PC Connection** (jumping straight to **RomM Server** setup), plus a 1-tap **Scan for Local Games** button.
- **Global Quick Search (`R2` / `Search` / `Ctrl+K`):** Search across all games, installed Android apps, streaming services, and Settings pages in one instant command palette—floating closest to you in 3D SBS stereo.
- **Single-Pane Quick Console (`Start`):** Uniform **2×3** (or **3×3** on AYN handhelds with zero-root `PServerBinder` **Perf**, **Fan**, and **Bypass Charging**) Quick Toggles grid, contextual **XR Glasses Controls** when connected, conditional **PC Streaming** and **Displays**, collapsible **Display & Audio**, and a 4-icon footer dock (**Downloads**, **Stats**, **OdinDeck Settings**, **Android Settings**).
- **Hardened Zero-Root PC Trackpad & Hotkeys:** Pair **OdinDeck Playnite Bridge** on Windows using manual single-use 6-digit pairing over Private LAN / Tailscale networks with DPAPI token storage and opt-in Win32 `SendInput` remote control.
- **AYN Thor Pro Dual-Screen & VITURE Beast XR Ready:** Supports AYN Thor Pro's built-in bottom OLED Companion Deck, USB-C monitors/TVs (10-foot Couch Mode), and the signature-verified standalone **VITURE Beast XR Plugin**.

---

## Getting Started in 3 Minutes

1. **Install OdinDeck:** Grab the latest APK from [`releases/`](releases/) (or GitHub Releases / Actions artifacts) and install it on your handheld or phone.
   ```bash
   adb install -r OdinDeck-v1.8.4-release.apk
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
| **`L3`** *(or top-left HUD Apps icon / Swipe Up)* | Open the **Apps Drawer** on the primary screen |
| **`Select`** *(or Swipe Right)* | Open the Left **Settings Drawer** with slide-out submenus |
| **`Start`** *(or top-right HUD Tune / `♪` pill)* | Slide out the Right **Quick Console** (Quick Toggles, XR Controls when connected, PC Streaming, collapsible Display & Audio) |
| **`Home`** | Close any open drawer or popup and jump straight back to **Home** |
| **Bottom-Right Button** *(Odin 3 Pro, under right stick)* | Dedicated **VITURE Beast Anchor Recenter** |
| **Companion `Apps` Pill & `Media` Tab** *(touch-only)* | Launch companion apps or control Spotify/podcasts while keeping gamepad focus locked on your main screen |

---

## Handy Tips & Tricks

- **Background Music Without Leaving Your Game:** On single-screen handhelds or in XR 3D SBS mode, press **`R3`** (or tap the subtle **`♪` pill** in the HUD) and hit **`▶`** to resume Spotify in the background without opening its app window.
- **Collapse the Companion Mini-Player Anytime:** Tap the **▾** chevron on the Companion mini-player strip to tuck it into a slim floating corner pill; tap the track title to jump straight to the full **Media** tab.
- **Keep Driver Storage Tidy:** Use **Installed / Saved** in **GPU Driver Manager** to roll back to a previous driver in 1 tap, or hit **Prune Old** to keep only the latest 3 `.zip` archives per feed.
- **True 3D Depth on VITURE Beast & Full-SBS Glasses:** Dial in your preferred stereo separation with **3D SBS Launcher Depth** (`Off` / `Low` / `Med` / `High`) from **Settings → External & XR** or Quick Console (`Start`).
- **Instant Jump Anywhere with `R2`:** Press **`R2`** to jump straight to any ROM, PC game, Android app, streaming service, or Settings page.
- **AYN Hardware Controls Without Swiping Android's Shade:** Open Quick Console (**`Start`**) on AYN Odin 3, Odin 2, and AYN Thor to cycle **Performance Mode**, **Fan Mode**, and **Bypass Charging** in Row 3—zero root needed.

---

## Setup, Testing & Troubleshooting Guides

| Feature / Integration | Type | What You'll Set Up | Engineering Guide |
|---|---|---|---|
| **Companion/Single-Screen Media & GPU Driver Manager** | Core (`v1.6.1+`) | Notification Access (incl. Android 13+ sideloaded Restricted Settings), headless play, GitHub ETag feeds, Shizuku `UserService` / Root auto-install, SAF fallback & ADB focus audit | [Media & GPU Drivers Guide](docs/integrations/companion-media-and-gpu-drivers.md) |
| **Companion App Launcher & Return Pill** | Core (Dual-Screen / XR) | Persistent `Apps` drawer pill, Recent/Pinned apps, draggable Floating Return Pill & notification fallback | [Companion App Launcher Guide](docs/integrations/companion-app-launcher.md) |
| **VITURE Beast XR & External Monitors** | External APK + Core | `viture-beast-plugin` APK, signature-verified AIDL binding, 2D/3D SBS popup, 32:9 UltraWide, Glance-Down dimming, Couch Mode & OLED blackout | [VITURE Beast XR & External Display Guide](docs/integrations/viture-beast-xr.md) |
| **Playnite Bridge** | Windows Companion Plugin | `.pext` install, manual single-use 6-digit pairing, DPAPI token storage, opt-in Win32 `SendInput` trackpad/hotkeys, Private LAN & Tailscale HTTP/UDP server | [Playnite Bridge Guide](playnite-bridge/README.md) |

> **Looking for developer docs?** Check out [`ARCHITECTURE.md`](ARCHITECTURE.md) for module boundaries, AIDL plugin contracts, security invariants, focus invariants, and display routing.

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

### What's New in `rev_70` (Deterministic `GpuDriverViewModel` CI Test Fix)
- **Injectable `ioDispatcher` in `GpuDriverViewModel` (`GpuDriverViewModel.kt`, `Rev42QuickConsoleAndSettingsUiTest.kt`):** Replaced hardcoded `withContext(Dispatchers.IO)` in `GpuDriverViewModel.refresh()` with an injectable `CoroutineDispatcher` primary constructor and `@Inject` secondary constructor delegating to `Dispatchers.IO` (matching `JellyfinViewModel`), eliminating the `StandardTestDispatcher` / `Dispatchers.IO` race that caused intermittent `Rev42QuickConsoleAndSettingsUiTest` CI failures.

### What's New in `rev_69` (Thor Companion Zero-ANR Fix)
- **Zero-ANR Secondary Companion Activity (`SecondaryDisplayActivity.kt`, `DisplayOrchestrator.kt`):** Cleared `FLAG_NOT_FOCUSABLE` / `FLAG_ALT_FOCUSABLE_IM` on `SecondaryDisplayActivity` (keeping `SecondaryDisplayPresentation` unchanged) to eliminate Android 13's 5-second `InputDispatcher` `"Application does not have a focused window"` ANR on AYN Thor Pro Display `#4`, and removed the `250 ms` `enterInGameMode()` companion attach delay so `#4` attaches immediately alongside explicit Display `#0` game launches.
- **Safe Standalone `IN_GAME` Touch-Up Refocus (`SecondaryDisplayActivity.kt`, `CompanionAppLauncher.kt`):** Broadened `touchUpEpoch` refocus to cover standalone `IN_GAME` mode (refocusing `#0` cleanly when Shizuku/Root input dispatch is available) while returning `null` in `refocusMainDisplayViaActivityFallback` for `DEFAULT_DISPLAY` + `IN_GAME` so unrooted devices never launch `MainActivity` or an emulator trampoline over a running game.

### What's New in `rev_68` (Android 13 USB Permission Attach Debounce & Live Media Progress Ticker)
- **Android 13 USB Permission Attach Debounce (`:viture-beast-plugin`):** Deferred programmatic fallback `UsbManager.requestPermission()` by `2,500 ms` on newly attached VITURE USB devices (`VitureLifecyclePolicy.kt`, `NativeVitureSdkAdapter.kt`) so Android 13's `USB_DEVICE_ATTACHED` Activity trampoline (`UsbAttachTrampolineActivity`) presents the system dialog with the persistent "Always open" checkbox first (cancelled immediately upon trampoline ping or permission grant).
- **Live Media Menu Progress Bar & Elapsed Time (`MediaOverlayCard.kt`, `CompanionMediaTab.kt`, `CompanionMediaModels.kt`):** Captures `PlaybackState.playbackSpeed` and `PlaybackState.lastPositionUpdateTime` to extrapolate live playback position via `resolveLiveMediaPositionMs(...)` on a `500 ms` ticker while playing, keeping both the top Media Menu and bottom Companion Media tab progress bars, elapsed timestamps, and `skipBySeconds(...)` offsets continuously up to date without pausing/resuming.

### What's New in `rev_67` (AYN Thor Pro Dual-Screen & 3-Display Routing, Dynamic `DP Screen` Classification & Physical Resolution)
- **Dynamic Built-In vs. External Display Classification (`DisplayClassifier.kt`):** Added word-boundary external display tokens (`dp`, `tv`, `monitor`, `dock`) ahead of built-in checks and removed the broad `isInternalSink && isThorDevice` rule that misclassified Qualcomm USB-C DisplayPort (`DP Screen`) and external monitors/TVs as `BUILTIN_COMPANION`. Zero hardcoded non-zero display IDs—monotonic display ID changes across hotplugs and 2D ↔ 3D SBS EDID bounces resolve dynamically.
- **Explicit Display `#0` vs. External Display Targeting (`ExternalAppSessionCoordinator.kt`, `DisplayOrchestrator.kt`, `MainActivity.kt`, `OdinDeckShellOverlays.kt`):** Every game and top-screen App Drawer (`L3`), Media Drawer, Streaming, Search, and Home app launch now explicitly sets `ActivityOptions.setLaunchDisplayId(targetDisplayId ?: Display.DEFAULT_DISPLAY)` (preferring an alive `MainActivity` context for Display `#0`), defers standalone `SecondaryDisplayActivity` attachment by `250ms`, and closes the App Drawer on launch—fixing games opening on the Thor bottom screen and top-screen App Drawer launches not surfacing.
- **3-Display AYN Thor Pro Mode (`DisplayOrchestrator.kt`, `HandheldExternalScreenOverlay.kt`, `CompanionAppLauncher.kt`):** When the Thor is plugged into a TV, monitor, or VITURE Beast XR glasses (3 displays active), the external display hosts OdinDeck (`ExternalMainActivity` / XR 3D SBS) and games, the top screen (`#0`) stays pure OLED Black, and the bottom OLED runs the Companion Deck (with Companion apps launching on the bottom screen). Single-screen handhelds (Odin 3 Pro) keep their exact existing behavior.
- **Rotation-Adjusted Physical Display Dimensions (`DisplayOrchestrator.kt`):** Switched `toDescriptor()` to read `display.mode.physicalWidth`/`physicalHeight` (swapped on `ROTATION_90`/`ROTATION_270` with `getRealMetrics` fallback) so Display `#0` never gets poisoned to `1240×1080` after gameplay.

### What's New in `rev_62` (XR Display-ID Handoff Hardening, Jellyfin Direct Seek & Scrub Bar, Fast App-Exit Restore)
- **Rock-Solid XR Display-ID Handoff & Anti-Mirroring Watchdog (`ExternalMainLifecyclePolicy.kt`, `DisplayOrchestrator.kt`, `ExternalMainActivity.kt`):** Eliminated the `singleTask` display-pinning collision when VITURE Beast 3D SBS switches or physical hotplugs increment Android's `displayId` (`#1 → #12`), evicted dead-display `ExternalMainActivity` instances cleanly with `finishAndRemoveTask()`, guarded `onCreate()` against Display #0 reparenting, and added a 700 ms attach-verification watchdog with automatic retry + `ExternalMainPresentation` fallback so Display #0 never mirrors 2D onto SBS glasses.
- **Jellyfin Direct Left/Right Seek & Scrubbable Progress Bar (`JellyfinPlayerSeekBar.kt`, `JellyfinPlayerHud.kt`, `JellyfinPlayerOverlay.kt`):** Fixed the `LocalOverlayFocusRecoveryEpoch` focus-yank bug that trapped D-pad focus on Play/Pause, kept hidden-HUD Left/Right skipping (`-10s` / `+30s`) with a compact floating seek pill without waking the full button bar, and made the progress bar focusable + grabbable (`A` to grab, `◄/►` to scrub with hold acceleration, `A` to jump or `B` to cancel).
- **Near-Instant App-Exit Restore (`DisplayOrchestrator.kt`):** Lowered external-app exit watcher polling from `1,000 ms` to `350 ms` and added an immediate OdinDeck launcher-resume short-circuit to eliminate the ~2-second Companion mirroring flash when exiting emulators or Android apps.

### What's New in `rev_61` (XR 3D SBS Disconnect Grace Window, Singleton Launch/Restore & Jellyfin Player Focus)
- **Zero-Flicker External Display Disconnect Grace Window (`ExternalDisplayGracePolicy.kt`, `DisplayOrchestrator.kt`):** Added a 3.0s universal external-display disconnect grace delay (extended to 5.0s during OdinDeck-triggered `3D SBS` or `UltraWide 32:9` mode switches and cancelled immediately on reconnect) so USB-C DisplayPort EDID renegotiation never flips Display 0 back to primary or tears down `ExternalMainActivity` mid-transition.
- **One-Click Singleton Launch Pipeline & Unified Mode Restore (`ExternalAppSessionCoordinator.kt`, `XrDisplayModeSnapshot.kt`):** Moved game, App Drawer, Media Drawer, and Streaming tab launches into an application-scoped `@Singleton` coordinator that snapshots the exact pre-launch display state (`3D SBS` / `2D` / `UltraWide 32:9` + `3DoF` mode), switches to 2D cleanly, and auto-launches onto the fresh `1920×1200` display in one click. Glasses connect now defaults to **3D SBS + Anchored (`Xr3DofMode.ANCHOR`)**.
- **Eliminated Companion Mirroring on Emulator/App Exit (`IShizukuFileService.aidl`, `DisplayOrchestrator.kt`):** Upgraded the external-app exit watcher to support both **Root** and **Shizuku** (`queryResumedActivities()` read-only AIDL query) using strict resumed-activity matching plus non-root recovery, ensuring closing any emulator or Android app immediately relaunches `ExternalMainActivity` on the glasses and restores your exact pre-launch display mode.
- **Jellyfin 2D Playback Survival & Gamepad Focus Lock (`JellyfinPlaybackSessionStore.kt`, `JellyfinPlayerOverlay.kt`, `JellyfinPlayerHud.kt`):** Hoisted Jellyfin playback state into a `@Singleton` store observed directly by `XrSessionController` (eliminating the SBS off/on teardown loop when launching movies from 3D SBS), blocked background overlay focus while playing, and wired `topmostFocusClamp` + `LocalOverlayFocusRecoveryEpoch` + `InputMode.Keyboard` focus recovery so `A` (Play/Pause) and D-pad controls work reliably.

### What's New in `rev_60` (Audit 04 Final Tier 2 Polish: XR HUD Width, OLED Companion Light-Theme Contrast & Tile Badge Layout)
- **Unclipped XR Spatial HUD Carousel (`XR-14`):** Widened `XrSpatialHudPill` tab track from fixed `340.dp` to `widthIn(min = 340.dp, max = 440.dp)` so longer 4th tab labels (`All Games`, `Downloads`) never clip in live `3840×1080` 3D SBS.
- **High-Contrast OLED Companion Under Light Theme (`CMP-06`):** Locked `HandheldExternalScreenOverlay`'s pure `#000000` OLED canvas to a dark theme fallback whenever the primary screen uses Light Theme so `Off`, `Favorite`, `Blackout Screen`, and PC hotkey buttons stay razor-sharp.
- **Unclipped RetroAchievements Tile Badges (`STY-06`):** Let compact playtime badges wrap their natural width in `SquareGameTile` so 2-digit RetroAchievements counters (`★ 10/25`, `★ 11/25`) display cleanly without mid-number ellipses.

### What's New in `rev_59` (Audit 03 Remediation, Full-SBS Unblock, `OVERLAY_SCRIM` Stereo Dimming & Flagship UI/Typography Polish)
- **Plugin-Free `3840×1080` Full-SBS Stereo & `OVERLAY_SCRIM` Plane (`XR-12`, `XR-13`, `XR-05`, `XR-07`, `XR-08`, `XR-11`):** Enabled `SbsStereoViewport` automatically on `3840×1080` Full-SBS external displays when no XR plugin is connected (unlocking live emulator SBS testing and third-party SBS glasses while preserving VITURE plugin control), inserted `SbsDepthPlane.OVERLAY_SCRIM` (`0dp` disparity) between `FOCUSED_GAME` and `OVERLAY` so modal/drawer scrims dim the stage cleanly in 3D SBS, hoisted `AppOptionsDialog` above drawer bounds, promoted focused XR carousel cards to `FOCUSED_GAME`, cleared stale `SbsDepthPlaneNode` offsets, and wired in-glasses `QuickConsoleSection.XR_CONTROLS` plus a live 3D SBS toggle in Settings.
- **Companion Contrast, Cross-Display Nav Persistence & Display-Swap Guard (`CMP-03`, `CMP-04`, `CMP-05`):** Fixed `CompanionMiniPlayerStrip` contrast with theme-driven `surfaceContainerHigh`/`onSurface`, hoisted `ConsoleNavState` into a singleton store so `Single ↔ Dual ↔ XR SBS` transitions preserve the active tab, and guarded `onExternalMainActivityDetached` by `hostedDisplayId` so rapid display swaps keep `HandheldExternalScreenOverlay` active on Display 0.
- **Complete Focus Hygiene (`FOC-05`–`FOC-12`):** Added tap-blocking `OVERLAY_SCRIM` backdrops to XR filter bars, wired `LocalOverlayFocusRecoveryEpoch` into `InTreeSbsAlertDialog`, fixed `AssignGameCollectionsDialog` initial focus, added `RequestInitialFocus` to `GpuDriverManagerScreen`, added off-screen grid focus fallback, and tightened drawer/player focus recovery.
- **Flagship UI, Typography & Theme Cohesion (`STY-01`, `HUD-01`, `STY-04`–`STY-12`, `IDEA-02`–`IDEA-07`):** Added compact right-pinned hint budgeting in `GamepadHintBar` + `ConsoleHudBar` `1.25×` tab protection (zero truncation), decluttered `GameDetailSheet` into a hero-first action row with an `Artwork…` menu and outlined status pills, upgraded 2D `ConsoleAlertDialog` to frosted `ConsoleGlassOverlayCard`, introduced `OdinDeckTypography` with tabular numerals (`tnum`), fixed `Home` Favorites clipping & `Apps` double ring, added smart compact `SquareGameTile` badges, unified `ThemeSwatchCard` height/focus states, replaced remaining hardcoded navy hexes in Companion/XR surfaces + wired `cardCornerRadiusDp`, fixed `AppDrawerOverlay` `"L3 / B Close"` hint, and paired circular skip-forward icons in `MediaOverlayCard`.

### What's New in `rev_58` (Audit 02 Tier 0 & Tier 1 Remediation: Light Theme WCAG Contrast, XR 3D Stereo Integrity, Gamepad Focus, Companion & Emulator Multi-Display)
- **Light Theme Contrast & Hint Bar Budget (`STY-01`, `STY-02`, `STY-03`):** Added `LocalOdinSemanticColors` in `OdinDeckTheme.kt` for WCAG AA-compliant trophy/status colors on Light theme (`StatsDashboardScreen`), replaced hardcoded `Color.White` borders/dividers/tints across glass pills, HUD, Settings, and Media cards, and added width/font-scale priority budgeting to `GamepadHintBar` so `Y Filter` and `L3 Apps` never collide.
- **Zero-Unmount 2D ↔ 3D Toggles & Jellyfin 2D Auto-Switch (`XR-01`, `XR-02`, `XR-10`):** Wrapped `SbsStereoViewport` content in `movableContentOf` so toggling 2D ↔ 3D SBS preserves navigation, modals, and playback; auto-switched VITURE Beast glasses to 2D during `JellyfinPlayerOverlay` playback (restoring 3D SBS on exit, with `OVERLAY`/`BACKDROP` defense-in-depth); and hardened `XrSessionController` with a `4_500L` switch timeout, `stateJob` grace guard, and `SET_ASPECT_MODE(STANDARD)` restore on game exit.
- **True 3D Spatial Windows, Dialog Planes & Stereo Seam Safety (`XR-03`, `XR-04`, `XR-05`, `XR-06`):** Upgraded `XrSpatialGlassWindow` (and XR `OnboardingStage`) with `BACKDROP` aura and `FOCUSED_ROW` glass chrome, moved `InTreeSbsAlertDialog` onto `OVERLAY` with `BACKDROP` scrims and root-level dialog hosting, and enforced `>= 24.dp` stereo-seam padding on `QuickConsoleDrawer` and `SettingsDrawerOverlay` in 3D SBS mode.
- **Gamepad Focus & Companion / Emulator Resilience (`FOC-01`–`FOC-04`, `CMP-01`–`CMP-03`, `ENV-01`):** Fixed `MainActivity.dispatchKeyEvent` so `KeyDispatchHelper` remapping runs before external forwarding, tracked `MediaItemDetailSheet` in `HostModalState.hasAnyOpen`, gated `UnifiedFilterBar`/`MediaFilterBar` recovery on `isActiveLayer`, added `acquireFocusWithRetry` to `XrSpatialCarouselStage` and touch-only isolation to `XrSpatialHudPill`, gated hidden `RenderMainAppHost()` behind opaque black Companion overlays with debounced `refocusActiveMainDisplay()`, added `density` to `configChanges` + `ConsoleNavState` persistence, and enabled debug-only simulated `"Overlay #N"` external display classification (`DisplayClassifier.kt`) plus `scripts/xr-sim.ps1 -Mode off` fallback.

### What's New in `rev_57` (3D SBS Default on Glasses Connect, XR Spatial Game Filters, Centered Jellyfin XR Tabs & Focus Ring Alignment)
- **3D SBS Default on XR Glasses Connect (`XrSessionController.kt`, `SettingsXrDisplaySection.kt`):** Added **Default to 3D SBS on Glasses Connect** (enabled by default under **Settings → External & XR**) that automatically switches VITURE Beast XR glasses into 3D SBS on plug-in (skipping if UltraWide 32:9 is active), guards `displaySyncJob` during the `1920×1200 → 3840×1080` switch window, and preserves per-session 2D overrides in Quick Console.
- **XR SBS Jellyfin Filter Focus & Centered Sub-Tabs (`XrSpatialMediaStage.kt`):** Moved `MediaFilterBar` and `MediaItemDetailSheet` into a sibling overlay layer outside the stage's `onPreviewKeyEvent` wrapper so gamepad navigation works seamlessly inside the Jellyfin filter bar, and centered the `Discover | Movies | TV Shows` tabs with `Filter` and `Refresh` anchored on the right.
- **XR Spatial Game Catalog Filter (`XrSpatialXmbStage.kt`, `OdinDeckStageRouting.kt`):** Added a gamepad-reachable top-right `Filter` pill (`DPAD_UP` from the top row or `Y` shortcut) and floating `UnifiedFilterBar` overlay to both XR Spatial **All Games** and per-system game catalogs, complete with active-filter indicators and filtered empty-state reset.
- **Pixel-Matched Focus Outlines (`ConsoleGlassOverlayCard.kt`, `ConsoleControls.kt`, `AndroidAppsScreen.kt`):** Moved pill, button, and icon focus borders onto the inner visual `Surface` / native Material 3 `border` parameter (inside `minimumInteractiveComponentSize()`) so focus outlines hug the exact shape of every control with zero floating outer halo.

### What's New in `rev_56` (XR SBS 3D Spatial Media Stage, External-Display Gamepad Reachability & Media/Music Focus Fixes)
- **XR SBS 3D Spatial Media Stage (`XrSpatialMediaStage.kt`):** Routed `ConsoleTab.MEDIA` in XR SBS 3D mode to a dedicated 6-plane stereo depth stage matching the Games catalog (`BACKDROP`, `HUD_ANCHOR`, `BACKGROUND_ROWS`, `FOCUSED_ROW`, `FOCUSED_GAME`, `OVERLAY`) so movie/TV posters pop in 3D on VITURE Beast XR glasses with full gamepad navigation to `Discover`, `Movies`, `TV Shows`, `Filter`, and `Refresh`.
- **Fixed `blockFocusEntry` / `mainStageFocusBarrier` No-Op Behavior:** Stopped attaching Compose `focusGroup()` + `onEnter` interception when unblocked, resolving Media tab DPAD_UP focus loss, filter-close focus restoration, and VITURE external-display focus acquisition.
- **Reliable Media Filter Close & 100% Gamepad Reachability:** Removed the `AnimatedVisibility` teardown race around `MediaFilterBar` and added explicit vertical focus links between the Media catalog top row and every header button (`Discover`, `Movies`, `TV Shows`, `Filter`, `Refresh`) so zero touch controls are needed on external displays.
- **Full Music Player Transport Focus When Idle:** Kept all 5 transport controls (`Prev`, `-30`, `Play/Pause`, `+30`, `Next`) focusable with explicit horizontal `FocusRequester` links and dimmed idle icons that wake the selected media app when clicked.

### What's New in `rev_55` (7 Standout Built-In Themes, Theme-Driven Glass HUD, Visual Swatch Picker & Zero-Warning Cleanup)
- **7 Standout Built-In Themes:** Added **Synthwave Neon**, **Crimson Samurai**, **Emerald Deck**, **Solar Forge**, **Nord Aurora**, **Famicom Classic**, and **Obsidian Stealth (OLED)** alongside the existing Dark, OLED Black, Dynamic Console, and Light packs (11 built-ins total).
- **100% Theme-Driven Glass & HUD Derivation:** Eliminated hardcoded navy containers and static Cyan/Violet accents in `OdinDeckTheme.kt` and `ConsoleGlassTokens`, so every frosted-glass overlay, HUD bar, pill, media control, and gradient focus ring adapts dynamically to the active theme.
- **Visual Theme Swatch Picker:** Replaced plain text theme buttons in `Settings -> Appearance & Audio` with compact, gamepad-focusable preview swatch cards (`ThemeSwatchPicker.kt`) showing each theme's canvas, gradient accent bar, surface glass, and OLED badge.
- **Zero-Warning Deprecation & CI Cleanup:** Migrated all `Icons.AutoMirrored.Rounded.*` and Material 3 `Slider(state = ...)` call sites, removed unnecessary safe calls, guarded platform API deprecations, fixed the flaky `Rev49JellyfinViewModelAndPluginTest` timing race with `coVerify(timeout = 5_000)`, and bumped `actions/setup-java` to `v5`.

### What's New in `rev_54` (Cohesive Gradient Pills, Topmost Focus Clamping, Touch Recovery & Unified Filter/Media Controls)
- **Cohesive Theme-Gradient Pill Highlighting:** Standardized pill, tab, and transport focus outlines on the active theme's `primary -> secondary` gradient throughout All Games, Jellyfin Media, Settings, and the Media Overlay Card, while removing outer pill boxes from top/bottom controller hints.
- **Topmost Overlay Focus Clamping & Touch Recovery:** Clamped gamepad D-pad focus strictly inside whichever overlay or submenu is topmost (Settings submenus, Media Overlay Card, Filter Bars) and restored smooth gamepad handoff after touch interaction.
- **Unified Filter & Media Controls:** Aligned the Games and Jellyfin filter bars into matching single-row layouts, made playback progress sliders non-focusable (`canFocus = false`), and unified Play/Pause/Prev/Next transport button highlight styling.

### What's New in `rev_52` (Audit 04 Remediation, XR 120 Hz Pacing & HUD/App-Drawer Polish)
- **XR 120 Hz & Spatial HUD Parity:** Eliminated redundant stereo draw-pass re-recording in `SbsStereoViewport`, ported `rev_50`'s single-line centered carousel (`48.dp`) to `XrSpatialHudPill`, wired the XR Now Playing pill directly to `MediaOverlayCard`, and made `Launch3dModeDialog` scrollable in 1080p landscape.
- **Touch & Gamepad Polish:** Fixed `EdgeSwipeGestureModifier` child-consumption guards (Quick Console sliders and App Drawer scrolling never accidentally dismiss), enabled reliable bottom-edge swipe up from Home, restored smooth Left Settings Drawer slide animations + automatic submenu gamepad focus, and allowed Android edge-back to peel open drawers.
- **Refined Frosted-Glass Pills & Taller App Drawer:** Pulled `L1`/`R1` snug beside the centered top carousel, upgraded top HUD and bottom hint controls to sleek frosted-glass pills with rounded-rectangle cyan keycap badges (zero truncation), expanded `AppDrawerOverlay` to `82%` height with a clean single-row compact header, fixed `MediaOverlayCard` clipping & dynamic skip icons, elevated `SnackbarHost` above overlays, and enabled side-by-side Debug + Release APK installs.

### What's New in `rev_51` (Unified 4-Edge Frosted-Glass UI Overhaul, Media Card, Settings Drawer & Edge Gestures)
- **Whole-App Frosted-Glass OLED Styling:** Shared `ConsoleGlassOverlayCard` surface with subtle cyan-to-violet gradient borders across the top HUD (`Apps` pill, centered glowing carousel tab, clickable `♪` Now Playing pill), bottom controller pills, and all 4 overlays (including XR `Plane 5`).
- **4-Edge Mutually Exclusive Overlay System + 4-Way Edge Swipe Gestures:** Only one edge drawer can be open at a time (opening a new one closes the active one; swipe back toward its edge to dismiss):
  - **Top-Center → Media Card (`R3` / `♪` pill / Swipe Down):** Customizable source selector pills, `Edit` frosted popup centered over the Media Card (toggle, reorder, per-source skip intervals: Spotify/Audible `30s`, Libby/Pocket Casts/YouTube Music/Jellyfin `15s`), background app wake + pause-on-switch (`MediaBackgroundWaker`), live seek bar, 5-button transport row, and `Open [Source]`.
  - **Bottom-Center → Apps Drawer (`L3` / top-left `Apps` pill / Swipe Up):** Animated slide-up from bottom-center with filters, live search, and pin badges.
  - **Right Edge → Quick Console (`Start` / Swipe Left):** Streamlined with XR controls and the old media strip removed; 2×3 toggles, Brightness/Volume sliders, and `Settings` pill handoff.
  - **Left Edge → Settings Drawer (`Select` / Swipe Right):** Hosts all 5 Settings groups and all 15 categories with an animated frosted-glass **slide-out submenu pane** (`B` collapses the submenu first before closing the rail) plus a toggle for Edge Swipe Gestures.

### What's New in `rev_47` (Waves 4–5 UI/UX Polish, Gamepad Completeness, Battery/IMU & Zero-Alloc Stereo)
- **Layout, Portrait & 1.25× Font-Scale Polish (`UX-05`–`UX-08`):** Anchored `SystemIconBadge` at `TopEnd` on `SquareGameTile` to eliminate playtime/RA badge collisions, fixed 1080p clipping in `GpuDriverFeedsDialog`, `OnboardingWizard` (with deferred notification permission), and `QuickConsoleMediaStrip`, switched Portrait `StreamingScreen` to `FlowRow` and `ConsoleStatsBar` to a 2×2 grid, fixed 1.25× font-scale overlaps in `GamepadHintBar`/`GpuDriverManagerScreen`, and made 3D SBS resolution strings dynamic (`3840×1200` vs. `3840×1080`).
- **Keyboard, Gamepad Completeness & 48dp Touch Floor (`UX-04`, `UX-09`–`UX-12`):** Enabled instant hardware typing after `Ctrl+K` in `GlobalSearchOverlay`, added `48dp` minimum touch targets across HUD/Quick Console/Companion controls, removed gamepad dead-ends in `AppDrawer`/`BiosBrowser`/`StatsDashboard`/`Settings`, wired gamepad `B` dismissal + Settings back-stack retention on GPU Driver & Emulator dialogs, and added `.focusGroup()`, 1-tap `"Launch in 3D SBS"`, and Spatial Home Smart Collections.
- **Battery, IMU/WakeLock, 42 Hz Trackpad & Zero-Alloc Stereo (`BAT-02`–`BAT-04`, `PERF-03`, `P3-2`):** Switched `SettingsScreen` telemetry to `LifecycleResumeEffect`, paused idle `0DoF` 20 Hz IMU polling in `NativeVitureSdkAdapter`, restricted `FLAG_KEEP_SCREEN_ON` to active `IN_GAME` sessions, cached `PlayniteBridgeApi` + HTTP keep-alive for 42 Hz trackpad drags, capped Coil memory cache at `48 MB` with `480×270` `HeroBackdrop` downsampling and reusable `MODE_STATIC` `AudioTrack` SFX, migrated `SbsStereoViewport` to zero-allocation `DrawModifierNode` plane buckets, and pre-compiled `PlatformCanonicalizer` regexes.

### What's New in `rev_46` (Wave 3 120 Hz Frame Pacing & Main-Thread Offload)
- **Zero Recomposition Fan-Out on D-Pad Focus (`PERF-01`):** Decoupled `CompanionSessionBus.focusedGame` into its own `StateFlow<GameItem?>` and narrowed `HandheldExternalScreenOverlay`, `ExternalMainActivity`, `HostDialogOverlays`, and `HostQuickDrawerOverlay` subscriptions so hidden overlays never recompose during grid scrolling.
- **Draw-Phase Tile Animations & Lazy Slot Reuse (`PERF-02`, `PERF-04`):** Shifted `SquareGameTile` elevation/scale transitions into `Modifier.graphicsLayer`, replaced per-tile `LaunchedEffect(isFocused)` with `onFocusChanged`, added `contentType` across Lazy screens (plus missing `key` in `BiosBrowserScreen`), and removed `@Immutable` from `XrSpatialXmbState` to eliminate $O(N)$ equality scans.
- **Main-Thread I/O Offload (`PERF-05`):** Moved EGL PBuffer detection, `EmulatorRegistry` PackageManager lookups, `DeviceQuickControlHelper.readState()`, `UsbAnywhereClient` probes, and `AdaptiveIconDrawable` rasterization off `Dispatchers.Main`, and added 100 ms debounced `Dispatchers.Default` execution to `GlobalSearchOverlay`.

### What's New in `rev_45` (Wave 2 Companion/XR Unification, R8 Shrinking & Maven Mirror)
- **Unified Companion Deck & Live Inspector Sync (`BUG-05`, `BUG-06`):** Wired `mediaController` into `HandheldExternalScreenOverlay` so the media mini-player works on XR/external overlays, removed duplicate `[Apps][Dim][Off]` bars inside `CompanionBrowsingXrDeck`, fixed `HomeScreen` wiping `CompanionSessionBus.focusedGame` on focus, added `pickDriversFolderLauncher` to `ExternalMainActivity`, and gated Frame-1 Home empty state behind `hasLoadedInitialLibrary`.
- **Physical 3D Exit Sync & Simulator Hardening (`BUG-08`):** Reconciled `XrSessionController` 3D SBS state against `isExternalDisplaySbsWide` (sending `SET_3D_SBS(false)` when hardware exits 3D to 2D) and updated `scripts/xr-sim.ps1` to fail explicitly on `KO:` emulator output.
- **R8 Full-Mode Shrinking, JNI Hardening & Maven Central Mirror (`R8-01`, `R8-02`):** Added `@Serializable` on `GpuFamily`, switched reified JSON calls to explicit serializers, removed the blanket `data.**` ProGuard keep rule, protected `VitureNativeWearBridge` + hardened `viture_beast_jni` CMake flags, verified `assembleRelease` on every CI push/PR with `if: always()` keystore cleanup, and added Google's official Maven Central mirror to `settings.gradle.kts`.

### What's New in `rev_44` (Wave 1 Security, XR 3D Focus & Companion Battery Hardening)
- **Signature-Locked External Plugins:** Added `signature`-level `dev.odindeck.permission.BIND_PLUGIN_HOST` and runtime `checkSignatures` verification on both `VitureBeastPluginService` and `ExternalPluginBridge`, plus `ComponentName`-keyed plugin cards.
- **Android Network, SecretStore, FileProvider & GPU Driver Hardening:** Enforced TLS validation by default in `RomDownloadEngine`, locked public API domains to HTTPS + system CAs in `network_security_config.xml`, removed plaintext `SecretStore` fallback, scoped `FileProvider` to `roms/`, and added filename sanitization + 150 MB streaming zip-bomb caps to GPU driver installs.
- **XR Spatial 3D Usability & Companion Battery:** Restored gamepad focus after modal dismissal in XR Spatial 3D, hoisted `SystemIconActionDialog` to Plane 5, mounted **XR Controls** in Quick Console (`Start`), and stopped Companion's 1 Hz telemetry loop from polling in `BROWSING` mode.
- **Hardened Windows Playnite Bridge & Standardized CI:** Locked Playnite Bridge firewall rules to Private LAN/Tailscale subnets, added CSRF/DNS-rebinding guards, made 6-digit pairing manual & single-use, defaulted `AllowRemoteInput = false`, encrypted `SharedLanToken` with Windows DPAPI, and standardized GitHub Actions APK triggers to `main`, `feat/**`, `fix/**`, `audit/**`, and `chore/**`.

### What's New in `rev_43` (Wave 0 Stability & Data-Safety Hardening)
- **Zero-ANR Dual-Screen & XR Input Routing:** Kept Display 0 focusable during external-display browsing and gaming while forwarding stray Display 0 gamepad input directly to the external display (or refocusing the external emulator), eliminating the Display 0 `no focused window` ANR.
- **Hot-Plug Leak & Presentation Lifecycle Hardening:** Cleared presentation factories, external activity weak references, and `ExternalPluginBridge` callback stubs on disconnect/destroy, separated Presentation `onStop()` from final `ON_DESTROY`, and fixed stale track-change seek closures in Companion Media's scrubber.
- **Safe Room `v3` Migration & Composite Indices:** Removed destructive Room fallback migration and added explicit `MIGRATION_2_3` with 6 composite/missing `games` indices.
- **True Shizuku `UserService` (`uid=2000`) & Automatic SAF Fallback:** Added AIDL `ShizukuFileUserService` with `ParcelFileDescriptor` streaming for unrooted `/Android/data/` save sync and GPU driver installs/uninstalls, with automatic SAF `Drivers/` fallback if direct Shizuku write fails.
