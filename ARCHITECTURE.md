# OdinDeck Architecture & Invariants (`rev_20` / `v1.3.4` on `feature/viture-beast-xr`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, and modern Android handhelds. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—backed by Room `version = 2` (`MIGRATION_1_2`), Preferences DataStore, least-privilege SAF storage, Coil 3 caching, and GitHub Actions CI release signing.

---

## 1. Navigation, Immersive Fullscreen, Focus Invariants & Side Drawers

- **True Fullscreen Immersive Mode (`MainActivity` + `OdinDeckAppHost`):** Configures `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` and hides system bars via `WindowInsetsControllerCompat` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`.
- **Cold-Start Preferences Gate (`SettingsViewModel` + `OdinDeckAppHost`):** Renders only a themed background `Surface` until `preferencesLoaded == true`, eliminating cold-start Onboarding flashes.
- **Cold-Start Touch-Mode Exit, Self-Healing Focus Recovery & Touch-Only Companion Invariants (`InitialFocusHelper.kt`, `MainActivity.kt`, `SecondaryDisplayActivity.kt`):**
  - `RequestInitialFocus` (and shared `acquireFocusWithRetry`) waits for `LocalWindowInfo.current.isWindowFocused`, requests `InputMode.Keyboard` to exit Android cold-start Touch Mode, and checks `requestFocus()`'s `Boolean` return value across up to 6 frames. `MainActivity` emits `focusRecoveryEvents` on window focus, directional D-pad presses (`dispatchKeyEvent`), and left analog stick / hat deflections (`dispatchGenericMotionEvent`), which is a strict NO-OP whenever `mainStageHasFocus == true`.
  - **Zero-Leak Container Focus Rule (`OdinDeckAppHost.kt`, `SettingsScreen.kt`, `ConsoleHudBar.kt`, `GamepadHintBar`, `ConsoleSnackbarOverlay`, `QuickConsoleDrawer.kt`):** NEVER place `.focusProperties { canFocus = <expr> }` on a container without `.focusGroup()`, and NEVER override a `focusGroup()` container to `canFocus = true` (parent `focusProperties` evaluates child → parent and leaks down to override descendant `canFocus = false`). Always write `.onFocusChanged { ... }.focusProperties { canFocus = false; onEnter/onExit = ... }.focusGroup()`. Touch-only header icon buttons (`ConsoleHeaderIconButton`), `ConsoleSnackbarOverlay` dismiss pills, and inner `Switch(onCheckedChange = null)` inside `ConsoleToggleRow` carry zero `FocusTargetNode`s.
  - All secondary/companion surfaces (`SecondaryDisplayActivity`, `SecondaryDisplayPresentation`, `CompanionRootScreen`, and `MainActivity` while `isInGameOnExternalDisplay == true`) enforce `FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM` and `.focusProperties { canFocus = false }` so secondary screens stay strictly touch-only and never steal gamepad focus from the main screen or running game.
- **Epoch-Aware One-Shot Focus & Overlay Restoration Invariant (`InitialFocusHelper.kt` & `FocusMemoryStore`):**
  - `OdinDeckAppHost` provides `LocalStageFocusRestoreEpoch` via `rememberStageFocusRestoreEpoch(effectiveModalState.hasAnyOpen)` (including `SaveConflictDialog`), incrementing whenever any slide-out drawer or blocking dialog closes so mounted main-stage screens cleanly reclaim focus on the last-focused item from `FocusMemoryStore`.
  - `RequestInitialFocus` tracks `acquiredForEpoch` (`shouldRequestFocusForEpoch`), retries up to 3 frames for lazy items, and only marks acquired when `requestFocus()` succeeds. Overlays (`ConsoleDialog`, `AppDrawerOverlay`) pass `restoreWithStageEpoch = false`.
  - **Home Screen Rule (`HomeScreen.kt`):** `RequestInitialFocus` keys strictly on `HOME_SCREEN_KEY to hasSpotlight` (2-state empty→loaded transition) and NEVER on `activeSpotlight?.id` (preventing analog-stick/D-pad snap-back when focusing game tiles updates the spotlight banner).
  - **Sibling Screen Rule:** Library, Systems, Streaming, Apps, BIOS, and Downloads screens key `RequestInitialFocus` on stable screen keys (never `list.size`), preventing background syncs from yanking focus.
- **Dynamic Pinned `L1`/`R1` HUD & Gamepad-Trapped Drawers (`ConsoleHudBar`, `QuickConsoleDrawer`, `AppDrawerOverlay`):**
  - `Select` toggles Left App Drawer, `Start` toggles Right Quick Console Drawer, `Home` jumps to Home tab, `L3`/`R3` remain `PassThrough`.
  - While `modalState.hasAnyOpen`, main stage blocks focus entry via `.focusProperties { canFocus = false; onEnter = { if (hasAnyOpen) cancelFocusChange() } }.focusGroup()`. Scrims and outer drawer containers use `.pointerInput(Unit) { detectTapGestures { ... } }.focusProperties { canFocus = false }` (never `.clickable(indication = null)`).
- **Tab-Isolated Backstacks (`ConsoleNavReducer`) & Settings Two-Zone Focus (`SettingsFocusReducer`):** Each tab maintains its own backstack; Settings clamps rail Up/Down/Left edges, enters submenus deterministically via `A` or `D-pad Right`, returns to the active rail category via `D-pad Left` (via rail `focusGroup` `onEnter`) or `B` (`EDITING_FIELD` → `DETAIL_PANE` → `CATEGORY_RAIL` → close), and re-focuses the new page's first control when cycling `L1`/`R1` inside `DETAIL_PANE`.

---

## 2. Tier 1 Built-In & Tier 2 External APK Plugin Engine (`:plugin-api` + `core/plugin/`)

- **Tier 1 Built-In Plugins (`PluginRegistry.kt`):** `romm`, `pc_streaming`, `streaming_hub`, `tailscale`, `usbanywhere`, `retroachievements`, and `dual_screen_companion`—non-destructive toggles controlling dynamic tabs, settings sections, quick actions, and library visibility.
- **Tier 2 External APK Bridge (`dev.odindeck.PLUGIN`):**
  - Shared `:plugin-api` module defines `IOdinDeckPlugin.aidl`, `IOdinDeckPluginCallback.aidl`, and versioned `@Serializable` DTOs (`ExternalPluginManifestDto`, `XrDeviceStateDto`, `XrCommandDto`, `PluginLifecycleEventDto`, `protocolVersion = 1`), bundled with `consumer-rules.pro` (`consumerProguardFiles`) so R8 release builds preserve all `dev.odindeck.plugin.**` serializers and AIDL interfaces.
  - `ExternalPluginBridge` discovers installed plugin services via `PackageManager.queryIntentServices(Intent("dev.odindeck.PLUGIN"))`, refreshes on host resume and Settings action, binds/unbinds cleanly with `BIND_AUTO_CREATE`, forwards launch/exit hooks and XR commands on `Dispatchers.IO`, and streams live XR state + IMU pitch back to `DisplayOrchestrator`.
  - Discovered Tier 2 plugins appear in **Settings → Plugins** with version/connection status and enable/disable toggles persisted via `disabledExternalPluginIds` in DataStore. **Settings → Dual-Screen & XR** (`SECTION_DUAL_SCREEN`) stays permanently visible regardless of whether the built-in companion toggle is enabled.
- **MIT Hygiene Rule:** Proprietary vendor SDK `.aar`/`.jar`/`.so` binaries are `.gitignore`d (`plugins/*/libs/*`) and never committed. `:viture-beast-plugin` compiles against `VitureHardwareAdapter` with `ReflectiveVitureSdkAdapter` (loads user-supplied SDK at runtime when present) and a safe `UsbStateFallbackAdapter`.

---

## 3. Unified Multi-Display, External Monitor / Couch Mode & VITURE Beast XR (`core/display/`)

- **Display & USB Classification (`DisplayClassifier.kt` + `UsbDisplayDetector.kt`):**
  - Classifies displays into `MAIN`, `BUILTIN_COMPANION` (AYN Thor Pro bottom OLED), `EXTERNAL_DISPLAY`, and `VIRTUAL_OVERLAY`, plus `ExternalDisplayKind` (`NONE`, `MONITOR`, `TV_COUCH`, `VITURE_BEAST` via USB VID `0x35CA` / PIDs `0x1201`, `0x1211`, `0x1221` or display name).
  - Preserves AYN Thor Pro's built-in dual-screen path untouched whenever no external display is connected.
- **External Routing, Couch Mode & Handheld Screen Reuse (`DisplayOrchestrator.kt` + `MainActivity.kt`):**
  - `MainActivity.launchExternalIntentSafely(intent, targetDisplayId)` routes launched emulators and Artemis onto `activeExternalDisplayId` via `ActivityOptions.makeBasic().setLaunchDisplayId(id)` (guarded by `ActivityManager.isActivityStartAllowedOnDisplay()`).
  - **External-Display Session Lifecycle Guard:** While `isInGameOnExternalDisplay` is active, `MainActivity.onResume()` and `DisplayOrchestrator.returnToBrowsingMode()` preserve the active game session (preventing taps on the handheld Companion Deck from tearing down XR 3D SBS or `PlaySessionTracker`); sessions end explicitly via Companion `ReturnToLauncher`, `Home` (`onNewIntent`), or external display disconnect.
  - **10-Foot Couch Mode:** Scales typography (`1.18×`) and reduces grid density (`-1` column, min `4`, propagated via `effectiveGridColumns`) on 4K/TV displays when `couchModeTvScaling` is enabled.
  - **External Main Presentation & Handheld Screen Mode (`ExternalMainPresentation.kt` + `HandheldExternalMode`):** Whenever an external display (VITURE Beast or USB-C/HDMI monitor/TV) is connected with `externalDisplayAutoRoute` enabled, `DisplayOrchestrator` hosts `OdinDeckAppHost` on the external display via `ExternalMainPresentation` (with `LocalExternalPresentationHost` + forwarded gamepad input from `MainActivity`) while the handheld's built-in screen (`displayId == 0`) immediately renders **Pure OLED Black (`OLED_BLACKOUT`)** or **Companion Deck Mode (`COMPANION_DECK`)** both while browsing and in-game, reusing `CompanionRootScreen` with zero duplicated UI. `DisplayClassifier` defaults any non-primary, non-virtual, non-Thor display to `EXTERNAL_DISPLAY`.
- **2D-Default + 3D SBS Launch Popup (`XrLaunchPolicy.kt` + `Launch3dModeDialog.kt`):**
  - All games default to 2D. For 3D-capable games (`3ds`, `n3ds`, `vb` or per-game `sbs3dGameIds` flag) launched while XR glasses are connected, OdinDeck displays a gamepad-native popup (**Launch in 2D (Default)** pre-focused vs. **Launch in 3D SBS (3840×1080)**, with an optional **Remember choice for this game** toggle). Returning to OdinDeck automatically reverts 3D SBS back to 2D 1200p.
- **UltraWide 32:9 ↔ Standard Mode (`ArtemisLauncher.kt` + `QuickConsoleXrSection.kt`):**
  - Toggleable in **Settings → Dual-Screen & XR Display** and **Quick Console (`Start`)**. When enabled with Beast connected, routes Artemis launches to `apolloUltraWideAppUuid` (or auto-matched Apollo app containing `"32:9"` / `"UltraWide"` / `"VITURE"`) and sends `SET_ASPECT_MODE` to the plugin.
- **Glance-Down Auto-Transparency (`GlanceDownTintController.kt` + `viture_beast_jni.cpp`):**
  - Uses Beast `VITURE_IMU_MODE_RAW` (`60 Hz`) accelerometer NWU gravity-vector pitch with EMA filtering and hysteresis/debounce (`triggerPitchDeg = -22°`, `releaseHysteresisDeg = 8°`, `debounceMs = 250ms`), active anytime glasses are connected (browsing or in-game) and toggleable in both **Quick Console (`Start`)** and **Settings**.
- **Contextual Quick Console XR & External Display Controls (`QuickConsoleXrUiState.kt` + `QuickConsoleDrawer.kt`):** **VITURE Beast Controls** render when `xrState?.isConnected == true`: 3DoF mode cycles strictly `0DoF → Anchor → Smooth Follow` (always in Beast Native Mode so Size `Small..Ultra`, Distance `1..10`, 3D SBS, and UltraWide 32:9 all work), plus an **Auto-Transparency (Glance-Down)** toggle and Dimming (`0..8`). The **Handheld Screen: Pure OLED Black / Companion Deck** toggle renders whenever any external display (Beast, monitor, or TV) is connected.

---

## 4. Storage, Networking, Scraping, Room v2 & DataStore Preferences

- **Room `version = 2` (`MIGRATION_1_2`):** Platforms, games, collections, downloads, save sync state, server configs, and `RetroAchievementEntity`. All `rev_13`–`rev_15` plugin, dual-screen, and XR preferences live in Preferences DataStore with zero Room schema churn. Every sync path (`RommSyncRepository`, `LocalRomScanner`, `PlayniteBridgeClient`) preserves user-owned `completionStatus`, metadata, and non-decreasing playtime, and clears stale rows via `deleteBySourceType()` when a source empties.
- **Networking & Streaming:** `EndpointResolver` supports `TailscaleRoutingMode` (`AUTO`, `PREFER_LAN`, `FORCE_TAILSCALE`) across RomM, Playnite Bridge, Apollo, and USBAnywhere. Artemis `ShortcutTrampoline` enforces `AppId` strictly as `String` and verified Host UUID.
- **Artwork & Themes:** 4-source scraper pipeline (SteamGridDB, ScreenScraper, IGDB, Libretro Thumbnails), Coil 3 RAM/disk cache, 4 bundled WebP icon packs (144 assets), and 4 built-in themes (`Dark`, `OLED Black`, `Light`, `Dynamic Console`).
- **Telemetry & RetroArch UDP:** Zero-root `DeviceTelemetryReader` + `RetroArchUdpClient` (`127.0.0.1:55355`) with optional Shizuku/Root hooks.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero leaked `.focusProperties { canFocus = <expr> }` on containers without `.focusGroup()` or overriding `.focusGroup()` to `canFocus = true`; zero reversed `.focusGroup().focusProperties` / `.focusGroup().onFocusChanged` chains; zero focusable `FilledTonalIconButton` headers, `Switch(onCheckedChange = nonNull)` inside `ConsoleToggleRow`, or focusable `Snackbar` actions; zero `.clickable(indication = null)` on scrims/drawers; zero `activeSpotlight?.id` or `list.size` keys in `RequestInitialFocus`; zero `remember { ConsoleFeedbackManager() }` or blocking `Thread.sleep()` in UI feedback; zero bare suspend `runCatching` swallowing `CancellationException` (use `runCatchingCancellable`); zero `MANAGE_EXTERNAL_STORAGE` or wallpaper mutation before emulator launches; zero `NET_CAPABILITY_NOT_VPN` on UIDT downloads; zero raw `Int` `AppId` extras on Artemis intents; zero committed proprietary `.aar`/`.so` binaries; zero `detekt`/`ktlint` suppressions masking violations (`maxIssues: 0`).
- **CI (`.github/workflows/build-release-apk.yml`):** Uses `paths-ignore` on `push`/`pull_request` for doc-only/README/`playnite-bridge`/`releases` changes, runs `ktlintCheck`, `detekt`, and `testDebugUnitTest`, and assembles/uploads **both** `:app` and `:viture-beast-plugin` APKs (signed release when keystore secrets are present, Debug fallback otherwise).
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
