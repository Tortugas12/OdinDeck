# OdinDeck Architecture & Invariants (`rev_39` / `v1.4.2` on `ux/phase5-portrait-onboarding`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern Android handhelds, and **Android phones in portrait or landscape**. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`v0.8.0`, `net462`)** companion plugin, backed by Room `version = 2` (`MIGRATION_1_2`), Preferences DataStore, least-privilege SAF storage, Coil 3 caching, and GitHub Actions CI release signing.

---

## 1. Navigation, Adaptive Phone Portrait, Global Quick Search & Focus Invariants

- **System-Driven Orientation & Quick Console Rotation (`AndroidManifest.xml`, `DeviceQuickControlHelper.kt`, `DeviceQuickControlIntents.kt`):**
  - `MainActivity` uses `android:screenOrientation="user"` (with `configChanges` covering `orientation|screenSize|screenLayout|smallestScreenSize` for zero-recreation rotation) so OdinDeck respects Android's system rotation setting on phones and handhelds; `ExternalMainActivity` stays locked to `sensorLandscape` for external monitors, TVs, and XR glasses.
  - `DeviceQuickControlHelper` exposes a zero-root 3-way **System Rotation** toggle (`Auto` / `Landscape` / `Portrait`) writing `Settings.System.ACCELEROMETER_ROTATION` and `USER_ROTATION` with natural-orientation detection (`isNaturalLandscape`). `DeviceQuickControlIntents.kt` keeps Android intent helpers (`openCastSettings`, `openVpnSettings`, `isTailscaleAppInstalled`, `isAnyVpnActive`) out of `DeviceQuickControlHelper` to stay below detekt's 20-function object ceiling.
- **Adaptive Compact Portrait Breakpoint (`ConsoleScreenChrome.kt`):**
  - `isCompactPortraitWidth(screenWidthDp, screenHeightDp)` (`width < 600 && height > width`) drives portrait adaptations across `ConsoleHudBar` (hiding `L1`/`R1`, Wi-Fi, battery, and clock), `HomeScreen` (vertical spotlight + overview stack), `LibraryFilterBar` (wrapped `FlowRow` quick pills), `GameDetailScreen` (stacked cover above metadata/actions), `SettingsScreen` (single-pane `CATEGORY_RAIL` <-> `DETAIL_PANE` with Back arrow), and `resolveEffectiveGridColumns` (clamping grids to 2–3 columns in portrait while keeping 4–8 landscape columns untouched).
- **Guided Live-Status Onboarding (`OnboardingWizard.kt`, `OdinDeckSecondaryStages.kt`):**
  - Renders live checkmarks for Default Home Role (`RoleManager.isRoleHeld`, refreshed on `ON_RESUME`), Base ROM Folder (SAF), and RomM / PC Pairing, plus an inline `Scan Local ROMs Now` action that runs `syncAllLibraries(localOnly = true)` without dismissing the wizard.
- **BIOS Manager Relocation (`PluginRegistry.kt`, `ConsoleNavState.kt`, `BiosBrowserScreen.kt`):**
  - `ConsoleTab.BIOS` is excluded from `PluginRegistry.visibleTabs` (and sanitized out of legacy `defaultStartupTab` preferences) so it never occupies top HUD space. `Browse RomM BIOS` in **Settings → Storage & Library** (and **RomM Server**) pushes `TabDestination.BiosBrowser` with a dedicated Back button.
- **Modular Host & Root Recomposition Diet (`OdinDeckAppHost.kt`, `HostNavCoordinator.kt`, `OdinDeckSideEffects.kt`, `OdinDeckShellOverlays.kt`):**
  - Never collect high-frequency or full-library flows (`heroUrl`, `liveDownloadProgress`, `libraryScrapeProgress`, `allGames`, `focusedGame`) at `OdinDeckLoadedHost` or `collectShellUiState`.
  - `GlobalSearchOverlay` (`ui/search/GlobalSearchOverlay.kt`) mounts ONLY while `modalState.showGlobalSearch == true` and collects `allGames`, `installedApps`, and `streamingServices` locally inside its own subtree, preserving zero root-recomposition overhead when closed.
- **Global Quick Search / Command Palette (`GamepadAction.GLOBAL_SEARCH`, `GlobalSearchEngine.kt`, `GlobalSearchOverlay.kt`):**
  - Triggered via gamepad **`R2`** (`KEYCODE_BUTTON_R2`), hardware `KEYCODE_SEARCH`, keyboard `Ctrl+K`, or the touch-only Search button in `ConsoleHudBar`.
  - Renders in-tree inside the root `Box` so `SbsStereoViewport` mirrors it cleanly to both eyes, traps focus with `.focusProperties { canFocus = false; onExit = { cancelFocusChange() } }.focusGroup()`, and restores main-stage focus cleanly via `LocalStageFocusRestoreEpoch`.
- **Single-Pane Quick Console Drawer (`QuickConsoleDrawer.kt`, `QuickConsoleDevicePane.kt`, `QuickConsoleSecondaryPanes.kt`):**
  - No left icon rail; deterministic vertical order (`resolveQuickConsoleSections`): conditional `Active Scrape` banner → **Quick Toggles** uniform 48dp grid (`2×3` standard: `Wi-Fi`, `Bluetooth`, `Tailscale`/`VPN` / `Rotation`, `Cast`, `DND`; `3×3` on AYN devices adding `Perf`, `Fan`, `Bypass` via zero-root `PServerBinder` with thermal fan safety guard) → conditional **PC Streaming** (`Wake Gaming PC`, `USBAnywhere`) → conditional **Displays** (`Handheld Screen`, `Blackout Bottom`) → collapsible **Display & Audio** dropdown (collapsed by default with live brightness/volume header summary).
  - Footer icon parity with `ConsoleHudBar`: `CloudDownload` (Downloads), `BarChart` (Stats), `Settings` gear (**OdinDeck Settings**), `Android` robot (**Android Device Settings**).
- **Grouped Settings Rail (`SettingsSectionGroup.kt`, `SettingsScreen.kt`, `SettingsFocusState.kt`):**
  - Organizes all 14 permanently visible `SettingsCategory` entries under 5 non-focusable section headers (`Library`, `Streaming & Cloud`, `Displays & XR`, `Appearance & System`, `Advanced`) while preserving deterministic D-pad rail clamping, `L1`/`R1` cycling, and `SettingsFocusReducer`'s 3-level Back hierarchy (which also drives single-pane portrait navigation).
- **Zero-Leak Container Focus & Android 15 `KEYCODE_BACK` / Phone Back Fallback (`GamepadPresenceHelper.kt`):**
  - Always pair container `.focusProperties { canFocus = false; ... }` with `.focusGroup()`; never use `.clickable(indication = null)` on scrims/drawers; keep `android:enableOnBackInvokedCallback="false"` and `KeyDispatchHelper` routing `KEYCODE_BACK -> RECENTER_XR_ANCHOR`.
  - In `OdinDeckSideEffects.kt`'s `BackHandler`, `resolveSystemBackAction(isXrAnchorActive, hasPhysicalGamepad)` recenters XR Anchor when active, falls back to normal app Back (`performBack()`) when no physical gamepad is connected, and stays ignored when a handheld gamepad is attached.

---

## 2. Resolution-Independent PC Input & Playnite Bridge (`v0.8.0`)

- **Windows Playnite Bridge (`playnite-bridge/`):**
  - `NativeInputInjector.cs` dispatches relative mouse moves, left/right/middle clicks, and PC hotkeys (`ESC`, `ALT_TAB`, `WIN`, `ENTER`, `F11`, `ALT_F4`) via Win32 `SendInput` (100% resolution-independent, zero Android root required), gated by `BridgeSettings.AllowRemoteInput` (default `true`).
  - `LanHttpServer.cs` exposes authenticated `POST /api/v1/input/mouse/move`, `/mouse/click`, and `/hotkey`, reads HTTP headers + `Content-Length` as exact UTF-8 bytes, enforces `ReceiveTimeout = 5000` and `SendTimeout = 5000`, and caps concurrent handlers via `SemaphoreSlim(16)`.
- **Android PC Input (`PlayniteBridgeClient.kt` + `PcInputDispatcher.kt`):**
  - `PcInputDispatcher` coalesces trackpad drag deltas (24 ms flush window) and routes trackpad, click, and hotkey commands to `PlayniteBridgeClient` with a 5-second rate-limited offline banner—keeping `LauncherViewModel` under detekt's 25-function ceiling.

---

## 3. Tier 1 Built-In & Tier 2 External APK Plugin Engine (`:plugin-api` + `core/plugin/`)

- Tier 1 toggles (`romm`, `pc_streaming`, `streaming_hub`, `tailscale`, `usbanywhere`, `retroachievements`, `dual_screen_companion`) live at the top of their own always-visible Settings pages.
- Tier 2 AIDL bridge (`dev.odindeck.PLUGIN`, `protocolVersion = 1`) binds external APKs like `:viture-beast-plugin`, gates 20 Hz `onImuAxesUpdated` telemetry strictly to `SettingsCategory.XR_DISPLAY`, and enforces MIT hygiene (proprietary `.aar`/`.so` binaries stay `.gitignore`d).

---

## 4. Multi-Display, Companion App Launcher & VITURE Beast XR (`core/display/`, `ui/companion/`)

- Unified display classification (`MAIN`, `BUILTIN_COMPANION`, `EXTERNAL_DISPLAY`, `VIRTUAL_OVERLAY`), Couch Mode scaling, `ExternalMainActivity` (locked to `sensorLandscape`) / `HandheldExternalMode` (`OLED_BLACKOUT` / `COMPANION_DECK`), 2D-default + 3D SBS pre-launch settle (`XrSessionController.prepareSbsBeforeLaunch`), Single-Tree Full-SBS `SbsStereoViewport` + `LocalSbsStereoActive` in-tree dialogs, Anchor-only Glance-Down Auto-Transparency, and firmware-guarded Wear Detection Auto-Flip.
- **XR-First Companion Screen (`CompanionBrowsingXrPager.kt`, `CompanionInGameDeck.kt`, `SecondaryDisplayActivity.kt`):** Whenever VITURE Beast XR glasses are connected, **VITURE Beast Controls** is always Page 0 (default) in both `CompanionMode.BROWSING` (`["VITURE Beast", "Inspector"]`) and `CompanionMode.IN_GAME` (`["VITURE Beast", "Artwork", "Telemetry", "RA", "Controls"]`), keeping XR controls out of the Quick Console drawer while preserving non-XR dual-screen browsing unchanged.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero root-level collection of `allGames`/`heroUrl`/`libraryScrapeProgress`/`focusedGame` in `OdinDeckAppHost.kt`; zero hardcoded `sensorLandscape` on `MainActivity` (keep `user` on `MainActivity`, `sensorLandscape` on `ExternalMainActivity`); zero hardcoded 1080p root `input swipe 960 540` PC trackpad shells; zero raw Material 3 `AlertDialog` outside `ConsoleDialog.kt`; zero `FocusRequester` inside companion touch-only surfaces; zero leaked `.focusProperties` without `.focusGroup()`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`).
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
