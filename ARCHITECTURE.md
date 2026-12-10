# OdinDeck Architecture & Invariants (`rev_40` / `v1.5.0` on `ux/xr-spatial-3d-layout`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern Android handhelds, and **Android phones in portrait or landscape**. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`v0.8.0`, `net462`)** companion plugin, backed by Room `version = 2` (`MIGRATION_1_2`), Preferences DataStore, least-privilege SAF storage, Coil 3 caching, and GitHub Actions CI release signing.

---

## 1. Navigation, Adaptive Phone Portrait, Global Quick Search & Focus Invariants

- **System-Driven Orientation & Quick Console Rotation (`AndroidManifest.xml`, `DeviceQuickControlHelper.kt`, `DeviceQuickControlIntents.kt`):**
  - `MainActivity` uses `android:screenOrientation="user"` (with `configChanges` covering `orientation|screenSize|screenLayout|smallestScreenSize` for zero-recreation rotation) so OdinDeck respects Android's system rotation setting on phones and handhelds; `ExternalMainActivity` stays locked to `sensorLandscape` for external monitors, TVs, and XR glasses.
  - `DeviceQuickControlHelper` exposes a zero-root 3-way **System Rotation** toggle (`Auto` / `Landscape` / `Portrait`) writing `Settings.System.ACCELEROMETER_ROTATION` and `USER_ROTATION` with natural-orientation detection (`isNaturalLandscape`). `DeviceQuickControlIntents.kt` keeps Android intent helpers (`openCastSettings`, `openVpnSettings`, `isTailscaleAppInstalled`, `isAnyVpnActive`) out of `DeviceQuickControlHelper` to stay below detekt's 20-function object ceiling.
- **Adaptive Compact Portrait Breakpoint (`ConsoleScreenChrome.kt`):**
  - `isCompactPortraitWidth(screenWidthDp, screenHeightDp)` (`width < 600 && height > width`) drives portrait adaptations across `ConsoleHudBar`, `HomeScreen`, `LibraryFilterBar`, `GameDetailScreen`, `SettingsScreen`, and `resolveEffectiveGridColumns` (clamping grids to 2–3 columns in portrait while keeping 4–8 landscape columns untouched).
- **Guided Live-Status Onboarding (`OnboardingWizard.kt`, `OdinDeckSecondaryStages.kt`):**
  - Renders live checkmarks for Default Home Role (`RoleManager.isRoleHeld`, refreshed on `ON_RESUME`), Base ROM Folder (SAF), and RomM / PC Pairing, plus an inline `Scan Local ROMs Now` action that runs `syncAllLibraries(localOnly = true)` without dismissing the wizard.
- **BIOS Manager Relocation (`PluginRegistry.kt`, `ConsoleNavState.kt`, `BiosBrowserScreen.kt`):**
  - `ConsoleTab.BIOS` is excluded from `PluginRegistry.visibleTabs` (and sanitized out of legacy `defaultStartupTab` preferences). `Browse RomM BIOS` in **Settings → Storage & Library** (and **RomM Server**) pushes `TabDestination.BiosBrowser` with a dedicated Back button.
- **Modular Host & Root Recomposition Diet (`OdinDeckAppHost.kt`, `HostNavCoordinator.kt`, `OdinDeckSideEffects.kt`, `OdinDeckShellOverlays.kt`):**
  - Never collect high-frequency or full-library flows (`heroUrl`, `liveDownloadProgress`, `libraryScrapeProgress`, `allGames`, `focusedGame`) at `OdinDeckLoadedHost` or `collectShellUiState`.
  - `GlobalSearchOverlay` (`ui/search/GlobalSearchOverlay.kt`) mounts ONLY while `modalState.showGlobalSearch == true` and collects `allGames`, `installedApps`, and `streamingServices` locally inside its own subtree, preserving zero root-recomposition overhead when closed.
- **Global Quick Search / Command Palette (`GamepadAction.GLOBAL_SEARCH`, `GlobalSearchEngine.kt`, `GlobalSearchOverlay.kt`):**
  - Triggered via gamepad **`R2`** (`KEYCODE_BUTTON_R2`), hardware `KEYCODE_SEARCH`, keyboard `Ctrl+K`, or the touch-only Search button in `ConsoleHudBar`.
  - Renders in-tree inside `ShellOverlays` (`SbsDepthPlane.OVERLAY`, Plane 5) so `SbsStereoViewport` mirrors it cleanly to both eyes on the closest stereo plane, traps focus with `.focusProperties { canFocus = false; onExit = { cancelFocusChange() } }.focusGroup()`, and restores main-stage focus cleanly via `LocalStageFocusRestoreEpoch`.
- **Single-Pane Quick Console Drawer (`QuickConsoleDrawer.kt`, `QuickConsoleDevicePane.kt`, `QuickConsoleSecondaryPanes.kt`):**
  - Deterministic vertical order: conditional `Active Scrape` banner → **Quick Toggles** uniform 48dp grid (`2×3` standard; `3×3` on AYN devices adding `Perf`, `Fan`, `Bypass` via zero-root `PServerBinder` with thermal fan safety guard) → conditional **PC Streaming** → conditional **Displays** → collapsible **Display & Audio** dropdown → 4-icon footer (`Downloads`, `Stats`, **OdinDeck Settings**, **Android Device Settings**).
- **Grouped Settings Rail (`SettingsSectionGroup.kt`, `SettingsScreen.kt`, `SettingsFocusState.kt`):**
  - Organizes all 14 permanently visible `SettingsCategory` entries under 5 non-focusable section headers (`Library`, `Streaming & Cloud`, `Displays & XR`, `Appearance & System`, `Advanced`).
- **Zero-Leak Container Focus & Android 15 `KEYCODE_BACK` / Phone Back Fallback (`GamepadPresenceHelper.kt`):**
  - Always pair container `.focusProperties { canFocus = false; ... }` with `.focusGroup()`; never use `.clickable(indication = null)` on scrims/drawers; keep `android:enableOnBackInvokedCallback="false"` and `KeyDispatchHelper` routing `KEYCODE_BACK -> RECENTER_XR_ANCHOR`.

---

## 2. Resolution-Independent PC Input & Playnite Bridge (`v0.8.0`)

- **Windows Playnite Bridge (`playnite-bridge/`):**
  - `NativeInputInjector.cs` dispatches relative mouse moves, left/right/middle clicks, and PC hotkeys (`ESC`, `ALT_TAB`, `WIN`, `ENTER`, `F11`, `ALT_F4`) via Win32 `SendInput` (100% resolution-independent, zero Android root required), gated by `BridgeSettings.AllowRemoteInput` (default `true`).
  - `LanHttpServer.cs` exposes authenticated `POST /api/v1/input/mouse/move`, `/mouse/click`, and `/hotkey`, enforces 5s timeouts, and caps concurrent handlers via `SemaphoreSlim(16)`.
- **Android PC Input (`PlayniteBridgeClient.kt` + `PcInputDispatcher.kt`):**
  - `PcInputDispatcher` coalesces trackpad drag deltas (24 ms flush window) and routes commands with a 5-second rate-limited offline banner.

---

## 3. Tier 1 Built-In & Tier 2 External APK Plugin Engine (`:plugin-api` + `core/plugin/`)

- Tier 1 toggles (`romm`, `pc_streaming`, `streaming_hub`, `tailscale`, `usbanywhere`, `retroachievements`, `dual_screen_companion`) live at the top of their own always-visible Settings pages.
- Tier 2 AIDL bridge (`dev.odindeck.PLUGIN`, `protocolVersion = 1`) binds external APKs like `:viture-beast-plugin`, gates 20 Hz `onImuAxesUpdated` telemetry strictly to `SettingsCategory.XR_DISPLAY`, and enforces MIT hygiene (proprietary `.aar`/`.so` binaries stay `.gitignore`d).

---

## 4. Multi-Display, 6-Plane XR Spatial 3D SBS & Companion Screen (`core/display/`, `ui/companion/`, `ui/xr/`)

- Unified display classification (`MAIN`, `BUILTIN_COMPANION`, `EXTERNAL_DISPLAY`, `VIRTUAL_OVERLAY`), Couch Mode scaling, `ExternalMainActivity` (`sensorLandscape`) / `HandheldExternalMode` (`OLED_BLACKOUT` / `COMPANION_DECK`), 2D-default + 3D SBS pre-launch settle (`XrSessionController.prepareSbsBeforeLaunch`), Anchor-only Glance-Down Auto-Transparency, and firmware-guarded Wear Detection Auto-Flip.
- **6-Plane Single-Tree Full-SBS Compositor (`SbsDepthPlanes.kt`, `SbsStereoViewport.kt`):**
  - `SbsStereoViewport` preserves OdinDeck's single interactive focus tree while compositing 6 ordered `GraphicsLayer` stereo planes (`BACKDROP`, `HUD_ANCHOR`, `BACKGROUND_ROWS`, `FOCUSED_ROW`, `FOCUSED_GAME`, `OVERLAY`) exposed via `LocalSbsLayerController` and `Modifier.sbsDepthPlane(...)` (zero-cost no-op in 2D mode).
- **Spatial Floating 3D SBS Layout (`ui/xr/`):**
  - Auto-activates when `LocalSbsStereoActive.current && prefs.xrSpatial3dLayoutEnabled` (opt-out toggle in **Settings → External & XR**); pure `#000000` OLED void with no bottom pill chrome on Carousel/XMB screens.
  - `XrSpatialHudPill` floats above the stage (`Plane 3` in Carousel; recedes to `Plane 1` at 42% alpha during XMB scrolling).
  - `XrSpatialCarouselStage` renders fluid spring-animated square-ish cover cards (`Home` with switchable `Recent`/`Favorites`/`Platforms`/`Collections` pill + `Systems` with `SystemIconBadge`).
  - `XrSpatialXmbStage` slides the selected console/library card to anchor on the left (`Plane 1`) and fades in a right-shifted, compact `3–4` column continuous-scrolling vertical XMB grid (`Plane 2` background rows → `Plane 3` focused row gliding in front of the receded HUD → `Plane 4` popped-out focused game).
  - `XrSpatialGlassWindow` hosts dense utility screens (`GameDetail`, `Settings`, `Streaming`, `Downloads`, `StatsDashboard`, `BiosBrowser`) as detached translucent floating windows over pure OLED black; `ShellOverlays` render on `Plane 5`.
- **XR-First Companion Screen (`CompanionBrowsingXrPager.kt`, `CompanionInGameDeck.kt`, `SecondaryDisplayActivity.kt`):** Whenever VITURE Beast XR glasses are connected, **VITURE Beast Controls** is always Page 0 (default) in both `CompanionMode.BROWSING` and `CompanionMode.IN_GAME`.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero root-level collection of `allGames`/`heroUrl`/`libraryScrapeProgress`/`focusedGame` in `OdinDeckAppHost.kt`; zero duplicated focus trees for stereo left/right eyes; zero hardcoded `sensorLandscape` on `MainActivity`; zero hardcoded 1080p root `input swipe 960 540` PC trackpad shells; zero raw Material 3 `AlertDialog` outside `ConsoleDialog.kt`; zero `FocusRequester` inside companion touch-only surfaces; zero leaked `.focusProperties` without `.focusGroup()`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`).
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
