# OdinDeck Architecture & Invariants (`rev_31` / `v1.4.1+` on `feature/companion-app-launcher`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, and modern Android handhelds. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—backed by Room `version = 2` (`MIGRATION_1_2`), Preferences DataStore, least-privilege SAF storage, Coil 3 caching, and GitHub Actions CI release signing.

---

## 1. Navigation, Immersive Fullscreen, Focus Invariants & Side Drawers

- **True Fullscreen Immersive Mode (`MainActivity` + `OdinDeckAppHost`):** Configures `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` and hides system bars via `WindowInsetsControllerCompat` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`.
- **Android 15 Hardware `KEYCODE_BACK` Routing (`AndroidManifest.xml` + `MainActivity.kt` + `OdinDeckAppHost.kt`):** Sets `android:enableOnBackInvokedCallback="false"` so Android 15's `WindowOnBackInvokedDispatcher` never intercepts the AYN Odin 3 Pro's dedicated bottom-right `KEYCODE_BACK` hardware button before `MainActivity.dispatchKeyEvent()`. As defense-in-depth, `OdinDeckAppHost`'s `BackHandler` routes to `onRecenterXrAnchor()` rather than `onBack()`, while gamepad `B` (swapped `A`) and keyboard `Escape` handle `GamepadAction.BACK` everywhere.
- **Cold-Start Preferences Gate (`SettingsViewModel` + `OdinDeckAppHost`):** Renders only a themed background `Surface` until `preferencesLoaded == true`, eliminating cold-start Onboarding flashes.
- **Cold-Start Touch-Mode Exit, Self-Healing Focus Recovery & Touch-Only Companion Invariants (`InitialFocusHelper.kt`, `MainActivity.kt`, `SecondaryDisplayActivity.kt`, `CompanionAppDrawerSheet.kt`):**
  - `RequestInitialFocus` (and shared `acquireFocusWithRetry`) waits for `LocalWindowInfo.current.isWindowFocused`, requests `InputMode.Keyboard` to exit Android cold-start Touch Mode, and checks `requestFocus()`'s `Boolean` return value across up to 6 frames. `MainActivity` emits `focusRecoveryEvents` on window focus, directional D-pad presses (`dispatchKeyEvent`), and left analog stick / hat deflections (`dispatchGenericMotionEvent`), which is a strict NO-OP whenever `mainStageHasFocus == true`.
  - **Zero-Leak Container Focus Rule (`OdinDeckAppHost.kt`, `SettingsScreen.kt`, `ConsoleHudBar.kt`, `GamepadHintBar`, `ConsoleSnackbarOverlay`, `QuickConsoleDrawer.kt`):** NEVER place `.focusProperties { canFocus = <expr> }` on a container without `.focusGroup()`, and NEVER override a `focusGroup()` container to `canFocus = true` (parent `focusProperties` evaluates child → parent and leaks down to override descendant `canFocus = false`). Always write `.onFocusChanged { ... }.focusProperties { canFocus = false; onEnter/onExit = ... }.focusGroup()`. Touch-only header icon buttons (`ConsoleHeaderIconButton`), `ConsoleSnackbarOverlay` dismiss pills, and inner `Switch(onCheckedChange = null)` inside `ConsoleToggleRow` carry zero `FocusTargetNode`s.
  - All secondary/companion surfaces (`SecondaryDisplayActivity`, `SecondaryDisplayPresentation`, `CompanionRootScreen`, `CompanionAppDrawerSheet`, and `MainActivity` while `isInGameOnExternalDisplay == true`) enforce `FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM` and `.focusProperties { canFocus = false }` so secondary screens stay strictly touch-only and never steal gamepad focus from the main screen or running game.
- **Epoch-Aware One-Shot Focus & Overlay Restoration Invariant (`InitialFocusHelper.kt` & `FocusMemoryStore`):**
  - `OdinDeckAppHost` provides `LocalStageFocusRestoreEpoch` via `rememberStageFocusRestoreEpoch(effectiveModalState.hasAnyOpen)` (including `SaveConflictDialog`), incrementing whenever any slide-out drawer or blocking dialog closes so mounted main-stage screens cleanly reclaim focus on the last-focused item from `FocusMemoryStore`.
  - `RequestInitialFocus` tracks `acquiredForEpoch` (`shouldRequestFocusForEpoch`), retries up to 3 frames for lazy items, and only marks acquired when `requestFocus()` succeeds. Overlays (`ConsoleDialog`, `AppDrawerOverlay`) pass `restoreWithStageEpoch = false`.
  - **Home Screen Rule (`HomeScreen.kt`):** `RequestInitialFocus` keys strictly on `HOME_SCREEN_KEY to hasSpotlight` (2-state empty→loaded transition) and NEVER on `activeSpotlight?.id`.
  - **Sibling Screen Rule:** Library, Systems, Streaming, Apps, BIOS, and Downloads screens key `RequestInitialFocus` on stable screen keys (never `list.size`).
- **Dynamic Pinned `L1`/`R1` HUD & Gamepad-Trapped Drawers (`ConsoleHudBar`, `QuickConsoleDrawer`, `AppDrawerOverlay`):**
  - `Select` toggles Left App Drawer on the primary display, `Start` toggles Right Quick Console Drawer, `Home` jumps to Home tab, `L3`/`R3` remain `PassThrough`.
  - While `modalState.hasAnyOpen`, main stage blocks focus entry via `.focusProperties { canFocus = false; onEnter = { if (hasAnyOpen) cancelFocusChange() } }.focusGroup()`. Scrims and outer drawer containers use `.pointerInput(Unit) { detectTapGestures { ... } }.focusProperties { canFocus = false }` (never `.clickable(indication = null)`).
- **Tab-Isolated Backstacks (`ConsoleNavReducer`) & Settings Two-Zone Focus (`SettingsFocusReducer`):** Each tab maintains its own backstack; Settings clamps rail Up/Down/Left edges, enters submenus deterministically via `A` or `D-pad Right`, returns to the active rail category via `D-pad Left` (via rail `focusGroup` `onEnter`) or `B` (`EDITING_FIELD` → `DETAIL_PANE` → `CATEGORY_RAIL` → close), and re-focuses the new page's first control when cycling `L1`/`R1` inside `DETAIL_PANE`.

---

## 2. Tier 1 Built-In & Tier 2 External APK Plugin Engine (`:plugin-api` + `core/plugin/`)

- **Tier 1 Built-In Plugins (`PluginRegistry.kt`):** `romm`, `pc_streaming`, `streaming_hub`, `tailscale`, `usbanywhere`, `retroachievements`, and `dual_screen_companion`—non-destructive toggles controlling dynamic tabs, settings sections, quick actions, and library visibility.
- **Tier 2 External APK Bridge (`dev.odindeck.PLUGIN`):**
  - Shared `:plugin-api` module defines `IOdinDeckPlugin.aidl`, `IOdinDeckPluginCallback.aidl` (including `onImuAxesUpdated`), and versioned `@Serializable` DTOs (`ExternalPluginManifestDto`, `XrDeviceStateDto`, `XrCommandDto`, `PluginLifecycleEventDto`, `XrLiveImuSample`, `protocolVersion = 1`), bundled with `consumer-rules.pro` (`consumerProguardFiles`) so R8 release builds preserve all `dev.odindeck.plugin.**` serializers and AIDL interfaces.
  - `ExternalPluginBridge` discovers installed plugin services via `PackageManager.queryIntentServices(Intent("dev.odindeck.PLUGIN"))`, refreshes on host resume and Settings action, binds/unbinds cleanly with `BIND_AUTO_CREATE`, forwards launch/exit hooks and XR commands on `Dispatchers.IO`, and streams live XR state + IMU pitch and raw `(X, Y, Z)` axes (`liveImuSample`, setting `imuSampleReceived = true`) back to `DisplayOrchestrator` / `SettingsXrDisplaySection`.
  - Discovered Tier 2 plugins appear in **Settings → Plugins** with version/connection status and enable/disable toggles persisted via `disabledExternalPluginIds` in DataStore. **Settings → Dual-Screen & XR** (`SECTION_DUAL_SCREEN`) stays permanently visible regardless of whether the built-in companion toggle is enabled.
- **MIT Hygiene Rule:** Proprietary vendor SDK `.aar`/`.jar`/`.so` binaries are `.gitignore`d (`plugins/*/libs/*`) and never committed. `:viture-beast-plugin` compiles against `VitureHardwareAdapter` with `NativeVitureSdkAdapter` (CMake/JNI bridge enabled when `vitureSdkDir` points to a local VITURE XR Glasses SDK) and a safe `UsbStateFallbackAdapter`.

---

## 3. Unified Multi-Display, Companion App Launcher & VITURE Beast XR (`core/display/`)

- **Display & USB Classification (`DisplayClassifier.kt` + `UsbDisplayDetector.kt`):**
  - Classifies displays into `MAIN`, `BUILTIN_COMPANION` (AYN Thor Pro bottom OLED), `EXTERNAL_DISPLAY`, and `VIRTUAL_OVERLAY`, plus `ExternalDisplayKind` (`NONE`, `MONITOR`, `TV_COUCH`, `VITURE_BEAST` via USB VID `0x35CA` / PIDs `0x1201`, `0x1211`, `0x1221` or display name).
  - Preserves AYN Thor Pro's built-in dual-screen path untouched whenever no external display is connected.
- **Touch-Only Companion App Launcher & Return Overlay (`CompanionAppLauncher.kt` + `CompanionReturnOverlayController.kt` + `CompanionAppDrawerSheet.kt`):**
  - A compact bottom-right **Apps** pill sits on `OledMutedArtCard` (`logicalPage == 0`, keeping `VITURE Beast` page 0 untouched) and on `CompanionBrowsingInspector` (both empty and populated states).
  - Tapping **Apps** slides up a strictly touch-only `CompanionAppDrawerSheet` from the bottom with **Recent Companion Apps** (last 4), **Pinned-first** sorting, category pills, and a prominent Close (`X`) button; touches reset the 30-second Pure OLED wake timer, and blackout auto-closes the drawer.
  - Launching an app routes it onto the active companion display (`Display.DEFAULT_DISPLAY` when external display/Beast is active, or `activeCompanionDisplayId` on AYN Thor Pro) via `ActivityOptions.setLaunchDisplayId()`, temporarily hides Thor Pro's browsing `Presentation`, schedules a 350 ms external-game refocus when playing on an external display, and displays a compact, draggable `WRAP_CONTENT` **Floating Edge Pill** (`TYPE_APPLICATION_OVERLAY`, `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL`, attached to the target `Display` via `createWindowContext` on API 31+) with **Deck** and **Game** buttons—falling back automatically to a trampoline-free `PendingIntent.getActivity()` ongoing notification when overlay permission is not granted.
  - **Smart Home-Gesture Safeguard (`MainActivity.onNewIntent`):** When `isInGameOnExternalDisplay && activeCompanionAppPackage != null`, a Home intent on `Display #0` clears `activeCompanionAppPackage` and returns to the Companion Deck without ending the external game session.
- **External Routing, Couch Mode & Handheld Screen Reuse (`DisplayOrchestrator.kt` + `MainActivity.kt`):**
  - `MainActivity.launchExternalIntentSafely(intent, targetDisplayId)` routes launched emulators and Artemis onto `activeExternalDisplayId` via `ActivityOptions.makeBasic().setLaunchDisplayId(id)` (guarded by `ActivityManager.isActivityStartAllowedOnDisplay()`).
  - **10-Foot Couch Mode:** Scales typography (`1.18×`) and reduces grid density (`-1` column, min `4`, propagated via `effectiveGridColumns`) on 4K/TV displays when `couchModeTvScaling` is enabled.
  - **External Main Presentation & Handheld Screen Mode (`ExternalMainPresentation.kt` + `HandheldExternalMode`):** Whenever an external display is connected with `externalDisplayAutoRoute` enabled, `DisplayOrchestrator` hosts `OdinDeckAppHost` on the external display via `ExternalMainPresentation` while the handheld's built-in screen (`displayId == 0`) immediately renders **Pure OLED Black (`OLED_BLACKOUT`)** or **Companion Deck Mode (`COMPANION_DECK`)**.
- **2D-Default + 3D SBS Launch Popup (`XrLaunchPolicy.kt` + `Launch3dModeDialog.kt`):**
  - All games default to 2D. For 3D-capable games (`3ds`, `n3ds`, `vb` or per-game `sbs3dGameIds` flag) launched while XR glasses are connected, OdinDeck displays a gamepad-native popup (**Launch in 2D (Default)** pre-focused vs. **Launch in 3D SBS (3840×1080)**, with an optional **Remember choice for this game** toggle). Returning to OdinDeck automatically reverts 3D SBS back to 2D 1200p.
- **UltraWide 32:9 ↔ Standard Mode (`ArtemisLauncher.kt` + `QuickConsoleXrSection.kt`):**
  - Toggleable in **Settings → Dual-Screen & XR Display** and **Quick Console (`Start`)**. Routes Artemis launches to `apolloUltraWideAppUuid` (or auto-matched Apollo app containing `"32:9"` / `"UltraWide"` / `"VITURE"`) and sends `SET_ASPECT_MODE` to the plugin.
- **Anchor-Only Auto-Transparency, Direct RAW Sagittal Pitch & Hardware State Sync (`GlanceDownTintController.kt` + `viture_beast_jni.cpp`):**
  - Opens `VITURE_IMU_MODE_RAW` directly on native-DOF devices, EMA-filters `(ax, ay, az)` before computing roll-immune sagittal `(Y, Z)` pitch (`-atan2(fz, fy)`), and evaluates wrapped shortest-arc delta (`shortestAngleDeltaDeg`) relative to `anchorBaselinePitchDeg`.
  - Active **only** in `Xr3DofMode.ANCHOR` and updated whenever Anchor mode is entered or `RECENTER_DOF` is triggered. Live 20 Hz IMU pitch + raw `(X, Y, Z)` axes stream through a dedicated `liveImuSample` flow collected **only** in Settings to avoid root-UI recomposition.

---

- **Single-Tree Full-SBS Stereo Viewport (`SbsStereoViewport.kt` + `ExternalMainActivity.kt` + `ExternalMainPresentation.kt`):**
  - Activates strictly when `isSession3dSbsActive && isExternalDisplaySbsWide` (`widthPx >= 3200 && widthPx >= heightPx * 2.5f`, tracked across `DisplayManager.onDisplayChanged` resolution switches). Records one half-width interactive subtree via `rememberGraphicsLayer()` and draws left/right eyes with stepped horizontal parallax (`0 / 4 / 8 / 14 dp`), preserving a single Compose focus tree.
- **2D ↔ SBS Game-Lifecycle Snapshot (`VitureBeastPluginService.kt`):**
  - `VitureGameSessionSbsPolicy` snapshots `sbsStateBeforeGame` on `GAME_LAUNCHED`, forces 2D (`0x34`) for 2D games even when launcher SBS is active, and restores the saved SBS state on `GAME_EXITED`. Companion screen taps mid-game never fire `GAME_EXITED`.
- **Firmware-Guarded Wear Detection Auto-Flip (`viture_beast_jni.cpp` + `VitureNativeWearBridge` + `XrSessionController.kt`):**
  - Resolves `xr_device_provider_get_wear_status` dynamically via `dlsym` and handles `VITURE_CALLBACK_ID_WEAR_STATUS (5)` so builds compile cleanly against pre-Oct-2026 SDKs (`wearStatusSupported = false, isWorn = true`). When supported and enabled, `XrSessionController` debounces wear-off (`1,500 ms`) and wear-on (`400 ms`) strictly while `activeGame == null`, flipping `ExternalMainActivity` back to Display #0 when unworn and leaving running games untouched.

---

## 4. Storage, Networking, Scraping, Room v2 & DataStore Preferences

- **Room `version = 2` (`MIGRATION_1_2`):** Platforms, games, collections, downloads, save sync state, server configs, and `RetroAchievementEntity`. All `rev_13`–`rev_31` plugin, dual-screen, companion app launcher, and XR preferences live in Preferences DataStore with zero Room schema churn.
- **Networking & Streaming:** `EndpointResolver` supports `TailscaleRoutingMode` (`AUTO`, `PREFER_LAN`, `FORCE_TAILSCALE`) across RomM, Playnite Bridge, Apollo, and USBAnywhere. Artemis `ShortcutTrampoline` enforces `AppId` strictly as `String` and verified Host UUID.
- **Artwork & Themes:** 4-source scraper pipeline (SteamGridDB, ScreenScraper, IGDB, Libretro Thumbnails), Coil 3 RAM/disk cache, 4 bundled WebP icon packs (144 assets), and 4 built-in themes (`Dark`, `OLED Black`, `Light`, `Dynamic Console`).
- **Telemetry & RetroArch UDP:** Zero-root `DeviceTelemetryReader` + `RetroArchUdpClient` (`127.0.0.1:55355`) with optional Shizuku/Root hooks.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero `gradle/gradle-daemon-jvm.properties` committed to Git; zero `FocusRequester` / `RequestInitialFocus` / `consoleClickable` inside companion surfaces (`CompanionAppDrawerSheet`); zero `MATCH_PARENT` or `FLAG_NOT_TOUCHABLE` `TYPE_APPLICATION_OVERLAY` windows; zero `BroadcastReceiver` notification trampolines calling `startActivity()`; zero `android:enableOnBackInvokedCallback="true"`; zero leaked `.focusProperties { canFocus = <expr> }` on containers without `.focusGroup()`; zero `.clickable(indication = null)` on scrims/drawers; zero bare suspend `runCatching` swallowing `CancellationException`; zero `MANAGE_EXTERNAL_STORAGE` or wallpaper mutation before emulator launches; zero committed proprietary `.aar`/`.so` binaries; zero `detekt`/`ktlint` suppressions masking violations (`maxIssues: 0`).
- **CI (`.github/workflows/build-release-apk.yml`):** Runs `ktlintCheck`, `detekt`, and `testDebugUnitTest` across `:app`, `:plugin-api`, and `:viture-beast-plugin`, and assembles/uploads both `:app` and `:viture-beast-plugin` APKs.
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
