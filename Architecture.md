# OdinDeck Architecture & Invariants (`rev_14` / `v1.2.0` on `feature/thor-dual-screen`)

`OdinDeck` (`dev.odindeck.launcher`, debug app ID `dev.odindeck.launcher.debug` labeled `"OdinDeck Debug"`) is a modular, visuals-first, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro** (Android 15, 16:9 120Hz), **AYN Thor Pro** (Android 13, dual-OLED clamshell: 6" 1080p 120Hz top + 3.92" 1240×1080 60Hz bottom), and modern Android handhelds. It combines a Tier 1 baked-in **Plugin Engine** (`Settings → Plugins`), a **Unified Multi-Display & AYN Thor Pro Dual-Screen Companion** (`DisplayOrchestrator` + `SecondaryDisplayActivity` + zero-root telemetry & RetroArch UDP), true fullscreen immersive mode, gamepad-trapped simultaneous side drawers, least-privilege SAF storage, RomM + Local ROM + Artemis/Apollo/Playnite PC streaming, Tailscale dual-endpoint failover, a 6-service Streaming Hub, 4 bundled WebP icon packs (144 assets), 4-source artwork scraping, Coil 3 RAM/disk caching, Room `version = 2` (`MIGRATION_1_2`), and automated GitHub Actions CI release signing.

---

## 1. Navigation, Immersive Fullscreen, Side Drawers & Back Hierarchy

### True Fullscreen Immersive Mode (`MainActivity` + `OdinDeckAppHost`)
- `MainActivity.applyImmersiveFullscreen()` configures `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (Android 11+, `SHORT_EDGES` on P/Q) and hides `WindowInsetsCompat.Type.systemBars()` via `WindowInsetsControllerCompat` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` in both `onCreate()` and `onWindowFocusChanged(hasFocus = true)`.
- `OdinDeckShell` omits `.statusBarsPadding().navigationBarsPadding()` so `ConsoleHudBar` sits flush at the top edge and `GamepadHintBar` sits flush at the bottom edge.

### Cold-Start Preferences Readiness Gate (`SettingsViewModel` + `OdinDeckAppHost`)
- `SettingsViewModel` exposes `preferencesLoaded: StateFlow<Boolean>` backed by a nullable `StateFlow<LauncherPreferences?>` (`initialValue = null`). `OdinDeckAppHost` renders only a clean themed background `Surface` until `preferencesLoaded == true`, eliminating cold-start Onboarding flashes.
- Zero-data-loss upgrade: legacy `default_startup_tab = "APPS"` is sanitized transparently to `"HOME"` in `ThemePackRepository.observePreferences()` and `ConsoleNavReducer.resolveTab()`.

### `AnimatedContent` Target Capture (`OdinDeckAppHost`)
- `OdinDeckShell` passes `targetState = navState` with `contentKey = { it.screenKey }` into `AnimatedContent`, rendering `ConsoleScreenStage(state = state.copy(navState = stageNavState), ...)` from the lambda parameter so exiting and entering screens never double-mount or race focus.

### Dynamic Pinned `L1` / `R1` HUD (`ConsoleHudBar`) & Gamepad-Trapped Floating Drawers (`Select` / `Start`)
- `ConsoleHudBar` renders `visibleTabs` from `PluginRegistry.visibleTabs(prefs.enabledPluginIds)` (hiding `Streaming` when `STREAMING_HUB` is disabled and `BIOS` when `ROMM` is disabled), pinning non-focusable `HudShoulderChip("L1")` and `HudShoulderChip("R1")` outside the tab strip.
- `SystemStatusCluster` renders one unified activity pill via `resolveHudActivityLabel(...)` in strict priority order: active downloads (`"$activeDownloadCount DL"`) > active artwork scrape (`"Scraping X/Y"`) > active sync (`"Syncing"`).
- **Hardware Control Remap (`GamepadInput.kt` + `KeyDispatchHelper.kt` + `MainActivity.kt`)**:
  - `KEYCODE_BUTTON_SELECT` → `GamepadAction.APP_DRAWER` (toggles Left App Drawer).
  - `KEYCODE_BUTTON_START` → `GamepadAction.QUICK_MENU` (toggles Right Quick Console Drawer).
  - `KEYCODE_BUTTON_MODE` and `MainActivity.onNewIntent()` (`ACTION_MAIN` + `CATEGORY_HOME`) → `GamepadAction.GO_HOME`.
  - `KEYCODE_BUTTON_THUMBL` / `KEYCODE_BUTTON_THUMBR` (`L3`/`R3`) remain unmapped (`PassThrough`).
- **Drawer Gamepad Focus Trapping & Handoff (`rev_14` Invariant):**
  - While `state.modalState.hasAnyOpen` is `true`, `OdinDeckShell`'s main content `Column` sets `.focusProperties { canFocus = false }` so D-pad input cannot escape behind open drawers or dialogs.
  - Non-interactive backdrop scrims (`OdinDeckAppHost.kt`) and outer drawer `Surface` click-blockers (`QuickConsoleDrawer.kt`, `AppDrawerOverlay.kt`) MUST use `Modifier.pointerInput(Unit) { detectTapGestures { ... } }.focusProperties { canFocus = false }` — NEVER `.clickable(indication = null)`.
  - Both drawers wrap their contents in `.focusGroup()` and resolve active focus ownership deterministically via `resolveActiveDrawerFocusTarget(showAppDrawer, showQuickDrawer, lastOpenedDrawer)`, handing focus cleanly between simultaneous drawers and restoring focus to the main stage on dismissal.

### Tab-Isolated Navigation (`ConsoleNavReducer`) & Multi-Page Settings (`SettingsFocusReducer`)
- Each `ConsoleTab` maintains its own isolated backstack in `ConsoleNavState.tabStacks`; switching tabs never stacks one tab onto another.
- `SettingsScreen` renders only plugin-enabled sections via `PluginRegistry.visibleSettingsSections(prefs.enabledPluginIds)` (including `Plugins` and `Dual-Screen`) with zone-locked `CATEGORY_RAIL` / `DETAIL_PANE` focus and 3-level Back hierarchy (`EDITING_FIELD` → `DETAIL_PANE` → `CATEGORY_RAIL` → close Settings).

---

## 2. Universal Focus Outline, Anchored Bottom Bar, Action Popups & Banned Anti-Patterns

- **Shared Controls (`ConsoleControls.kt`):** All buttons, toggles, segmented chips, and text fields share `consoleFocusRing` / `consoleClickable` with consistent focus rings and haptics/SFX.
- **Anchored 3-Zone Bottom Hint Bar (`GamepadHintBar`):** Pins `L1 / R1` on far-left, contextual actions (`A`, `B`, `X`, `Y`) in center, and `Select` · `Start` · `Home` on far-right.
- **Banned Anti-Patterns (Enforced by CI / Static Audit):**
  - Zero `.clickable(indication = null)` on backdrop scrims or outer drawer containers (causes invisible focus traps).
  - Zero `MANAGE_EXTERNAL_STORAGE` or wallpaper mutation before emulator launches.
  - Zero `NET_CAPABILITY_NOT_VPN` on UIDT download jobs (breaks Tailscale VPN downloads).
  - Zero raw `Int` `AppId` extras on Artemis `ShortcutTrampoline` intents (must strictly be `String`).
  - Zero `detekt` or `ktlint` suppressions masking real complexity or line-length violations (`maxIssues: 0`).

---

## 3. Focus & Scroll Restoration (`FocusMemoryStore`)

- `FocusMemoryStore` persists focused item keys and scroll offsets per screen/drawer key (`tab:*`, `system:*`, `drawer:APPS`), restoring focus cleanly across tab switches, Game Detail returns, and dialog dismissals.

---

## 4. Tailscale Integration, Dual-Endpoint Failover, Room v2, DataStore Favorites & SAF Offload

- `EndpointResolver.resolveOrderedEndpoints(...)` supports `TailscaleRoutingMode` (`AUTO`, `PREFER_LAN`, `FORCE_TAILSCALE`) across RomM, Playnite Bridge, Apollo, and USBAnywhere.
- `OdinDeckDatabase` (`version = 2`, `MIGRATION_1_2`) stores platforms, games, collections, downloads, save sync state, server configs, and RetroAchievements (`RetroAchievementEntity`).
- System folder favorites (`favoritePlatformSlugs`), plugin states (`enabledPluginIds`), and dual-screen settings live in Preferences DataStore with idempotent upgrade flags (`plugins_v1_migrated`, `plugins_v2_dual_screen_migrated`), requiring zero Room migrations.
- `DiskSpaceGuard.availableBytesForSafTree()` tracks real SAF volume free space; **Smart Storage Manager** 1-tap ROM Offload deletes local payloads while preserving saves, playtime, RetroAchievements, and backlog status.

---

## 5. Systems vs. Streaming, USBAnywhere, Apollo Exact-JSON & Playnite Bridge

- Synced PC games (`SourceType.PLAYNITE_PC`, `id = "pc_artemis"`) appear in **Systems** as **`"PC Streaming"`** (`abbreviation = "STR"`, canonical slug `"pc_streaming"`, distinct from `"pc"` / `"Local PC"`).
- **Streaming Tab (`StreamingScreen.kt`)**: Built-in `LazyVerticalGrid` of `Artemis`, `PXPlay`, `XBXPlay`, `Xbox Cloud`, `Steam Link`, and optional `USBAnywhere`, dynamically gated by `PluginId.STREAMING_HUB`.
- **Apollo (`ApolloAdminClient.kt`) & Playnite Bridge (`playnite-bridge/`):** Exact UTF-8 JSON payloads, Sunshine Basic Auth fallback, `:47989/serverinfo` host UUID capture, UDP LAN discovery (`47996`), and 6-digit pairing (`POST /api/v1/pair`).

---

## 6. 4-Source Artwork Scraper Pipeline, Unified Scrape Pill & Coil 3 Cache

- `ArtworkScraperRepository.kt` + `ScraperProviders.kt` orchestrate **SteamGridDB v2**, **ScreenScraper v2**, **IGDB v4**, and **Libretro Thumbnails (29 Canonical Systems)**, gated per-source by `enabledScraperIds` and backed by Coil 3 (`25%` RAM cache + `150MB` disk cache).

---

## 7. Canonical Platform Unification (`PlatformCanonicalizer`) & Stats Dashboard

- `PlatformCanonicalizer.kt` is the single source of truth for all 29 canonical console/platform slugs, aliases, and formal display names.
- `StatsDashboardScreen.kt` summarizes playtime, completion status, and RetroAchievements progress.

---

## 8. 4 Bundled WebP Icon Packs (144 Assets), Vector Fallbacks & Built-In Themes

- Bundled `256×256` WebP icon packs (`silhouette`, `emblems`, `blueprint`, `oled_neon`) under `android/app/src/main/assets/icon_packs/` with procedural `Canvas` fallback.
- Built-in themes: `OdinDeck Dark`, `OdinDeck OLED Black` (`#000000`), `OdinDeck Light`, and `OdinDeck Dynamic Console`.

---

## 9. Tier 1 Plugin Engine & GitHub Actions CI Release Signing (`rev_13` / `v1.1.0`)

- **Contracts (`core/plugin/PluginContracts.kt` & `PluginRegistry.kt`):**
  - Built-in Tier 1 plugins: `romm`, `pc_streaming`, `streaming_hub`, `tailscale`, `usbanywhere`, `retroachievements`, and `dual_screen_companion`.
  - Declares `PluginTier` (`BUILTIN`, `EXTERNAL_APK`), `PluginCapability` (`LIBRARY_SOURCE`, `HUD_TAB`, `HUD_BADGE`, `QUICK_CONSOLE_ACTION`, `SETTINGS_PAGE`, `LAUNCH_HOOK`, `SESSION_HOOK`, `COMPANION_CARD`), and `CompanionCardSpec` (pre-wired for `rev_15` Tier 2 external APK plugins).
  - Non-destructive disabling: toggling off a plugin hides its tabs, settings section, quick actions, and library sources without deleting Room rows or credentials.
- **Automated CI (`.github/workflows/build-release-apk.yml`):**
  - Runs on `push` to `main` and `feature/**`, `pull_request` to `main`, and `workflow_dispatch`.
  - Executes `./gradlew :app:ktlintCheck :app:detekt :app:testDebugUnitTest`, decodes `RELEASE_KEYSTORE_BASE64` when configured, signs `:app:assembleRelease` (or falls back to `:app:assembleDebug`), and uploads the APK artifact.

---

## 10. Unified Multi-Display & AYN Thor Pro Dual-Screen Companion (`rev_14` / `v1.2.0`)

- **Display Classification & Future XR Readiness (`core/display/DisplayClassifier.kt`):**
  - Classifies every connected Android display into `MAIN`, `BUILTIN_COMPANION` (AYN Thor Pro 3.92" `1240×1080` bottom OLED), `EXTERNAL_DISPLAY` (USB-C monitors / VITURE Beast XR for `rev_15`), or `VIRTUAL_OVERLAY` using `Display.deviceProductInfo?.connectionToSinkType` (API 31+), `Display.flags`, and aspect/model heuristics + manual display override in `Settings → Dual-Screen`.
  - Single-screen devices incur zero overhead (no companion activity launch, no telemetry polling, no UDP sockets).
- **Reactive Cross-Display State (`core/display/CompanionSessionBus.kt` & `DisplayOrchestrator.kt`):**
  - `DisplayOrchestrator` listens to `DisplayManager.DisplayListener`, launches `SecondaryDisplayActivity` onto the companion display via `ActivityOptions.makeBasic().setLaunchDisplayId(displayId)` (guarded by `ActivityManager.isActivityStartAllowedOnDisplay()`), and falls back to `SecondaryDisplayPresentation` (`android.app.Presentation`) on presentation-only panels.
  - `SecondaryDisplayActivity` sets `WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE` so bottom-screen taps and swipes never steal top-screen gamepad focus from OdinDeck, emulators, or Artemis.
- **Modes & OLED Hardware Safety (`ui/companion/`):**
  - **Browsing Mode (`CompanionBrowsingInspector.kt`):** Live Game Inspector showing focused game cover/hero art, synopsis, playtime, RA progress, and 1-tap touch controls (`Launch / Download`, `Favorite`, `Backlog Status`).
  - **In-Game Mode (`CompanionInGameDeck.kt`):** Swipeable 4-card `HorizontalPager` deck: (1) OLED-Safe Muted Cover Art (`#000000` vignette + 3dp orbital anti-burn-in pixel shift every 60s + compact telemetry strip), (2) Full Hardware & Emulation Telemetry Dashboard, (3) Live Unearned RetroAchievements Checklist (`RetroAchievementDao.observeForGame`), and (4) Quick Touch Controls (RetroArch UDP 1-tap hotkeys + Artemis PC Trackpad & hotkeys).
  - **Auto-Yield (`DualScreenAutoYieldPolicy`):** Automatically blanks/yields the bottom screen when launching dual-screen systems (`nds`, `ds`, `3ds`, `n3ds`, `wiiu`) or dual-screen emulator packages (`Azahar`, `Citra`, `melonDS`, `DraStic`, `Cemu`, plus user-editable exclusions in `Settings → Dual-Screen`). Includes a 1-tap **Dim / Blackout** toggle on both the companion edge pill and `QuickConsoleDrawer`.
- **Zero-Root Telemetry & Optional Shizuku/Root Hooks (`data/telemetry/`):**
  - `DeviceTelemetryReader.kt` reads zero-root `BatteryManager` live wattage (auto-normalizing µA vs mA fuel gauges) & temp, RAM (`ActivityManager.MemoryInfo`), and Snapdragon CPU cluster clocks (`/sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq`), with optional Shizuku/Root hooks for SurfaceFlinger FPS and Adreno GPU load/clock.
  - `RetroArchUdpClient.kt` communicates over `127.0.0.1:55355` (configurable) for live `GET_STATUS` and 1-tap hotkeys (`SAVE_STATE`, `LOAD_STATE`, `STATE_SLOT_MINUS`, `STATE_SLOT_PLUS`, `FAST_FORWARD`, `SCREENSHOT`, `PAUSE_TOGGLE`, `MENU_TOGGLE`).

---

## 11. Release Artifact Retention Policy

- Signed release APKs live under `releases/` (`releases/OdinDeck-v<version>-release.apk`) or GitHub Actions CI artifacts, pruning superseded release APKs on each version bump.
- `releases/debug/` retains at most the 2 newest debug APKs when iterating locally.
- Whenever any file under `playnite-bridge/` is modified, rebuild in Release mode (`dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`) and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
