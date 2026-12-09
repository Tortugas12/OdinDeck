# OdinDeck Architecture & Invariants (`rev_36` / `v1.4.2` on `main`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, and modern Android handhelds. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`v0.8.0`, `net462`)** companion plugin, backed by Room `version = 2` (`MIGRATION_1_2`), Preferences DataStore, least-privilege SAF storage, Coil 3 caching, and GitHub Actions CI release signing.

---

## 1. Navigation, Global Quick Search, Hybrid Quick Console & Focus Invariants

- **Modular Host & Root Recomposition Diet (`OdinDeckAppHost.kt`, `HostNavCoordinator.kt`, `OdinDeckSideEffects.kt`, `OdinDeckShellOverlays.kt`):**
  - Never collect high-frequency or full-library flows (`heroUrl`, `liveDownloadProgress`, `libraryScrapeProgress`, `allGames`, `focusedGame`) at `OdinDeckLoadedHost` or `collectShellUiState`.
  - `GlobalSearchOverlay` (`ui/search/GlobalSearchOverlay.kt`) mounts ONLY while `modalState.showGlobalSearch == true` and collects `allGames`, `installedApps`, and `streamingServices` locally inside its own subtree, preserving zero root-recomposition overhead when closed.
- **Global Quick Search / Command Palette (`GamepadAction.GLOBAL_SEARCH`, `GlobalSearchEngine.kt`, `GlobalSearchOverlay.kt`):**
  - Triggered via gamepad **`R2`** (`KEYCODE_BUTTON_R2`), hardware `KEYCODE_SEARCH`, keyboard `Ctrl+K`, or the touch-only Search button in `ConsoleHudBar`.
  - Pure JVM `GlobalSearchEngine.search(...)` ranks prefix/word-boundary/substring matches across all Games (ROMs + PC), Installed Android Apps, Streaming Services, and Settings categories.
  - Renders in-tree inside the root `Box` (never a separate `Dialog` window) so `SbsStereoViewport` (`LocalSbsStereoActive`) mirrors it cleanly to both eyes, traps focus with `.focusProperties { canFocus = false; onExit = { cancelFocusChange() } }.focusGroup()`, and restores main-stage focus cleanly via `LocalStageFocusRestoreEpoch` on dismiss.
- **Hybrid SteamOS Quick Console Drawer (`QuickConsoleDrawer.kt`, `QuickConsoleDevicePane.kt`, `QuickConsoleSecondaryPanes.kt`):**
  - Split into focused `<=240`-line files with a `48.dp` left vertical icon rail (`Device`, `PC / Network`, `XR & Displays`, `System`), live telemetry header bar, and a sleek 4-icon-only footer bar (`Downloads` with active count badge, `Stats`, `Settings`, `Android`).
  - Default **Device** pane pairs compact **Brightness** (system `WRITE_SETTINGS` when granted, immediate window-brightness fallback otherwise) and **Media Volume** (`AudioManager.STREAM_MUSIC`) sliders with **AYN Hardware Quick Tiles** (`Perf`, `Fan`, `Bypass`), **OS/Network Quick Tiles** (`Wi-Fi`, `BT`, `DND`, `VPN`), and conditional **XR Quick Tiles** (`Mode: 0DoF/Anchor/Follow`, `Transparent`, `Ultrawide`).
- **AYN Hardware Controls (`core/device/AynHardwareController.kt` + `DeviceQuickControlHelper.kt`):**
  - Uses stock AYN firmware's zero-root `PServerBinder` (`ServiceManager.getService("PServerBinder")`, transaction `0`) with optional `RootLibsuAdapter` fallback, auto-hiding cleanly on non-AYN devices (e.g., HP Googlebook 14).
  - Controls `Settings.System["performance_mode"]` (`0/1/2`), `Settings.System["fan_mode"]` (`0/1/4/5`), and `Settings.System["is_charging_separation"]` (`0/1`) with **read-back verification** and AYN's **thermal fan safety guard** (preventing `Off` in `Performance` and `Off`/`Quiet` in `High Perf`).
- **Touch Parity (`ConsoleHudBar.kt` & `CompanionInGameDeck.kt`):**
  - `ConsoleHudBar` exposes touch-only (`canFocus = false`, `detectTapGestures`) buttons for Left App Drawer, Global Search, and Right Quick Console Drawer.
  - `CompanionInGameDeck` places the touch-only `Apps` pill in the persistent `InGameDeckTopBar` alongside `Dim`/`Blackout` so it remains accessible across every card (including `VITURE Beast` page 0).
- **Grouped Settings Rail (`SettingsSectionGroup.kt`, `SettingsScreen.kt`, `SettingsFocusState.kt`):**
  - Organizes all 14 permanently visible `SettingsCategory` entries under 5 non-focusable section headers (`Library`, `Streaming & Cloud`, `Displays & XR`, `Appearance & System`, `Advanced`) while preserving deterministic D-pad rail clamping, `L1`/`R1` cycling, and `SettingsFocusReducer`'s 3-level Back hierarchy.
- **Zero-Leak Container Focus & Android 15 `KEYCODE_BACK` Invariants:**
  - Always pair container `.focusProperties { canFocus = false; ... }` with `.focusGroup()`; never use `.clickable(indication = null)` on scrims/drawers; keep `android:enableOnBackInvokedCallback="false"` so Odin 3 Pro's bottom-right `KEYCODE_BACK` routes exclusively to `RECENTER_XR_ANCHOR`.

---

## 2. Resolution-Independent PC Input & Playnite Bridge (`v0.8.0`)

- **Windows Playnite Bridge (`playnite-bridge/`):**
  - `NativeInputInjector.cs` dispatches relative mouse moves, left/right/middle clicks, and PC hotkeys (`ESC`, `ALT_TAB`, `WIN`, `ENTER`, `F11`, `ALT_F4`) via Win32 `SendInput` (100% resolution-independent, zero Android root required), gated by `BridgeSettings.AllowRemoteInput` (default `true`).
  - `LanHttpServer.cs` exposes authenticated `POST /api/v1/input/mouse/move`, `/mouse/click`, and `/hotkey`, reads HTTP headers + `Content-Length` as **exact UTF-8 bytes** (no `StreamReader` `char[]` mismatch), enforces `ReceiveTimeout = 5000` and `SendTimeout = 5000`, and caps concurrent handlers via `SemaphoreSlim(16)`.
- **Android PC Input (`PlayniteBridgeClient.kt` + `PcInputDispatcher.kt`):**
  - `PcInputDispatcher` coalesces trackpad drag deltas (24 ms flush window) and routes trackpad, click, and hotkey commands to `PlayniteBridgeClient` with a 5-second rate-limited offline banner—keeping `LauncherViewModel` under detekt's 25-function ceiling and removing all hardcoded 1080p root `input swipe 960 540` shells (while keeping `DisplayOrchestrator.dispatchPcInputCommand` intact for `CompanionAppLauncher` root display-focus flips).
  - `CompanionInGameDeck` unlocks PC trackpad and hotkey controls whenever `CompanionDisplayState.playniteBridgeConfigured` is true (zero root required).

---

## 3. Tier 1 Built-In & Tier 2 External APK Plugin Engine (`:plugin-api` + `core/plugin/`)

- Tier 1 toggles (`romm`, `pc_streaming`, `streaming_hub`, `tailscale`, `usbanywhere`, `retroachievements`, `dual_screen_companion`) live at the top of their own always-visible Settings pages.
- Tier 2 AIDL bridge (`dev.odindeck.PLUGIN`, `protocolVersion = 1`) binds external APKs like `:viture-beast-plugin`, gates 20 Hz `onImuAxesUpdated` telemetry strictly to `SettingsCategory.XR_DISPLAY`, and enforces MIT hygiene (proprietary `.aar`/`.so` binaries stay `.gitignore`d).

---

## 4. Multi-Display, Companion App Launcher & VITURE Beast XR (`core/display/`)

- Unified display classification (`MAIN`, `BUILTIN_COMPANION`, `EXTERNAL_DISPLAY`, `VIRTUAL_OVERLAY`), Couch Mode scaling, `ExternalMainActivity` / `HandheldExternalMode` (`OLED_BLACKOUT` / `COMPANION_DECK`), 2D-default + 3D SBS pre-launch settle (`XrSessionController.prepareSbsBeforeLaunch`), Single-Tree Full-SBS `SbsStereoViewport` + `LocalSbsStereoActive` in-tree dialogs, Anchor-only Glance-Down Auto-Transparency, and firmware-guarded Wear Detection Auto-Flip.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero root-level collection of `allGames`/`heroUrl`/`libraryScrapeProgress`/`focusedGame` in `OdinDeckAppHost.kt`; zero hardcoded 1080p root `input swipe 960 540` PC trackpad shells; zero `StreamReader` `char[]` `Content-Length` reads in `LanHttpServer.cs`; zero raw Material 3 `AlertDialog` outside `ConsoleDialog.kt`; zero `FocusRequester` inside companion touch-only surfaces; zero leaked `.focusProperties` without `.focusGroup()`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`).
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
