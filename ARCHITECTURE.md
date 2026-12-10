# OdinDeck Architecture & Invariants (`rev_41` / `v1.6.0` on `feat/companion-media-gpu-drivers`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern Android handhelds, and **Android phones in portrait or landscape**. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`v0.8.0`, `net462`)** companion plugin, backed by Room `version = 2` (`MIGRATION_1_2`), Preferences DataStore, least-privilege SAF storage, Coil 3 caching, `WorkManager` (`HiltWorkerFactory`), and GitHub Actions CI release signing.

---

## 1. Navigation, Adaptive Phone Portrait, Global Quick Search & Focus Invariants

- **System-Driven Orientation & Quick Console Rotation (`AndroidManifest.xml`, `DeviceQuickControlHelper.kt`, `DeviceQuickControlIntents.kt`):**
  - `MainActivity` uses `android:screenOrientation="user"` (with `configChanges` covering `orientation|screenSize|screenLayout|smallestScreenSize` for zero-recreation rotation); `ExternalMainActivity` stays locked to `sensorLandscape` for external monitors, TVs, and XR glasses.
  - `DeviceQuickControlHelper` exposes a zero-root 3-way **System Rotation** toggle (`Auto` / `Landscape` / `Portrait`) writing `Settings.System.ACCELEROMETER_ROTATION` and `USER_ROTATION` with natural-orientation detection (`isNaturalLandscape`).
- **Adaptive Compact Portrait Breakpoint (`ConsoleScreenChrome.kt`):**
  - `isCompactPortraitWidth(screenWidthDp, screenHeightDp)` (`width < 600 && height > width`) drives portrait adaptations across `ConsoleHudBar`, `HomeScreen`, `LibraryFilterBar`, `GameDetailScreen`, `SettingsScreen`, and `resolveEffectiveGridColumns`.
- **Guided Live-Status Onboarding (`OnboardingWizard.kt`, `OdinDeckSecondaryStages.kt`):**
  - Renders live checkmarks for Default Home Role (`RoleManager.isRoleHeld`, refreshed on `ON_RESUME`), Base ROM Folder (SAF), and RomM / PC Pairing, plus an inline `Scan Local ROMs Now` action.
- **Utility Sub-Screens (`ConsoleNavState.kt`, `BiosBrowserScreen.kt`, `GpuDriverManagerScreen.kt`):**
  - `TabDestination.BiosBrowser` (launched from **Settings → Storage & Library**) and `TabDestination.GpuDriverManager` (launched from **Settings → Emulators**) both hide the top HUD, support clean `Back` pop to Settings, and wrap inside `XrSpatialGlassWindow` when XR Spatial 3D SBS is active (`SpatialGlassIfActive` in `OdinDeckStageRouting.kt`).
- **Modular Host & Root Recomposition Diet (`OdinDeckAppHost.kt`, `HostNavCoordinator.kt`, `OdinDeckSideEffects.kt`, `OdinDeckShellOverlays.kt`):**
  - Never collect high-frequency or full-library flows (`heroUrl`, `liveDownloadProgress`, `libraryScrapeProgress`, `allGames`, `focusedGame`) at `OdinDeckLoadedHost` or `collectShellUiState`.
  - `GlobalSearchOverlay` (`ui/search/GlobalSearchOverlay.kt`) mounts ONLY while `modalState.showGlobalSearch == true` on `SbsDepthPlane.OVERLAY` (Plane 5).
- **Single-Pane Quick Console Drawer & Single-Screen Media Strip (`QuickConsoleDrawer.kt`, `QuickConsoleDevicePane.kt`, `QuickConsoleSecondaryPanes.kt`, `QuickConsoleMediaStrip.kt`):**
  - Deterministic vertical order: conditional `Active Scrape` banner → **Quick Toggles** uniform 48dp grid (`2×3` standard; `3×3` on AYN devices adding `Perf`, `Fan`, `Bypass`) → conditional slim 1-row **Media Now Playing** strip (~56dp, gamepad-focusable, headless `KEYCODE_MEDIA_PLAY` background resume + 1.5s 1-tap app launch fallback) → conditional **PC Streaming** → conditional **Displays** → collapsible **Display & Audio** dropdown → 4-icon footer (`Downloads`, `Stats`, **OdinDeck Settings**, **Android Device Settings**).
  - Mounted inside `ShellOverlays` on `SbsDepthPlane.OVERLAY` (Plane 5) for clean 3D SBS stereo mirroring. A subtle `♪` Now Playing pill in `ConsoleHudBar` and `XrSpatialHudPill` opens Quick Console directly to media controls.
- **Grouped Settings Rail (`SettingsSectionGroup.kt`, `SettingsScreen.kt`, `SettingsFocusState.kt`):**
  - Organizes all 14 permanently visible `SettingsCategory` entries under 5 non-focusable section headers (`Library`, `Streaming & Cloud`, `Displays & XR`, `Appearance & System`, `Advanced`).
- **Zero-Leak Container Focus & Android 15 `KEYCODE_BACK` / Phone Back Fallback (`GamepadPresenceHelper.kt`):**
  - Always pair container `.focusProperties { canFocus = false; ... }` with `.focusGroup()`; never use `.clickable(indication = null)` on scrims/drawers; keep `android:enableOnBackInvokedCallback="false"` and `KeyDispatchHelper` routing `KEYCODE_BACK -> RECENTER_XR_ANCHOR`.

---

## 2. Companion & Single-Screen Media Controls (`core/media/`, `ui/companion/CompanionMediaTab.kt`, `ui/companion/CompanionMiniPlayerStrip.kt`)

- **Session Discovery & Focus Protection (`OdinDeckMediaNotificationListener.kt`, `CompanionMediaController.kt`):**
  - Powered by Android `NotificationListenerService` + `MediaSessionManager` so it controls Spotify and any Android media app without OdinDeck requesting Android AudioFocus.
  - Automatically excludes the currently active game/emulator package from session selection and provides a 1-tap source switcher when 2+ non-game media sessions are active.
  - Routes local volume to `AudioManager.STREAM_MUSIC` (with 1-tap mute) and remote/Cast sessions (`PLAYBACK_TYPE_REMOTE`) to `MediaController.setVolumeTo`.
  - When idle with no active `MediaSession`, `playOrResumeHeadless()` dispatches `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_PLAY)` to start playback in the background without launching an activity, exposing a 1-tap pinned-app fallback if no session activates within 1.5s.
- **Touch-Only Companion Surfaces (`CompanionMediaTab.kt`, `CompanionMiniPlayerStrip.kt`):**
  - `cardLabelsFor(hasXrBeast)` orders `IN_GAME` tabs as `[VITURE Beast?, Artwork, Media, Telemetry, RA, Controls]`, keeping **VITURE Beast Controls** at Page 0 whenever XR glasses are connected; `CompanionSessionBus.updateActiveCardIndex` derives its ceiling dynamically from `cardLabelsFor(hasXrBeast).lastIndex`.
  - Persistent mini-player strip renders across all non-Media tabs in `IN_GAME` and `BROWSING`, collapses via 1-tap chevron to a slim floating pill, and opens the `Media` tab (`IN_GAME`) or an inline quick sheet (`BROWSING`).
  - Zero `FocusRequester`s, custom `pointerInput` drag scrubber (no Material 3 `Slider` focus traps), and `.focusProperties { canFocus = false }` on every node.
  - Notification Access prompt includes a secondary **App Info (Restricted Settings)** helper for sideloaded Android 13–15 APKs while keeping pinned music app launchers (`CompanionAppLauncher`) functional.

---

## 3. GPU Driver Manager (`data/drivers/`, `ui/GpuDriverViewModel.kt`, `ui/drivers/`)

- **Hardware Detection & Manifest Matching (`GpuHardwareDetector.kt`, `GpuDriverManifestMatcher.kt`):**
  - Inspects runtime Vulkan/EGL renderer strings to classify `adreno_8xx` (Odin 3 Pro), `adreno_7xx` (AYN Thor Pro), `adreno_6xx`, `mali`, or `unknown`.
  - Evaluates GitHub releases against bundled `assets/gpu_driver_manifest.json` plus an ETag-cached remote manifest (`docs/gpu_driver_manifest.json` on `Tortugas12/OdinDeck` `main`, with optional custom URL override), tagging matches `RECOMMENDED`, `COMPATIBLE`, `UNTAGGED`, or `INCOMPATIBLE` (opt-in toggle for untagged/experimental).
- **ETag Release Feeds & WorkManager (`GpuDriverFeedRepository.kt`, `GpuDriverUpdateWorker.kt`):**
  - Pre-configured with 4 feeds (`K11MCH1/AdrenoToolsDrivers`, `MrPurple666/purple-turnip`, `Weab-chan/freedreno_turnip-CI`, `StevenMXZ/freedreno_turnip-CI`) plus custom `owner/repo` feeds; sends `If-None-Match` ETags so `304 Not Modified` responses consume zero GitHub rate-limit quota.
  - `@HiltWorker` `GpuDriverUpdateWorker` runs on configurable cadence (`Off` / `Daily` [default] / `Weekly`) over Wi-Fi, posting a grouped notification only for new `RECOMMENDED`/`COMPATIBLE` releases deep-linking to `TabDestination.GpuDriverManager`.
- **Elevated Auto-Install & Rootless SAF Fallback (`GpuDriverInstaller.kt`):**
  - Uses existing `ShizukuAdapter` / `libsu` `Shell.cmd` for multi-target auto-install into detected Switch (`Eden`, `Sudachi`, `Citron`, `Yuzu`), `Dolphin`, `Azahar/Lime3DS`, `Vita3K`, and `Cemu`, while preserving a rollback copy in SAF `Drivers/`.
  - On unrooted devices without Shizuku, automatically saves `.zip` packages to SAF `Drivers/` and presents a 1-tap emulator handoff `ConsoleAlertDialog` (Plane 5). Supports local history tracking, 1-tap rollback/re-install, per-emulator uninstall / SAF delete, and 1-tap **Prune Old** (keep latest 3 per feed).

---

## 4. Resolution-Independent PC Input, Plugins & 6-Plane XR Spatial 3D SBS

- **Playnite Bridge (`v0.8.0`):** `NativeInputInjector.cs` (Win32 `SendInput`) + `LanHttpServer.cs` (`SemaphoreSlim(16)`, 5s timeout) + `PcInputDispatcher.kt` (24ms trackpad coalesce).
- **Tier 1 Built-In & Tier 2 External APK Plugins (`:plugin-api`, `:viture-beast-plugin`):** AIDL `dev.odindeck.PLUGIN`, IMU telemetry gated to `SettingsCategory.XR_DISPLAY`, MIT-clean builds without proprietary binaries.
- **6-Plane Single-Tree Full-SBS Compositor (`SbsDepthPlanes.kt`, `SbsStereoViewport.kt`, `ui/xr/`):** Single focus tree compositing 6 `GraphicsLayer` depth planes (`BACKDROP` → `HUD_ANCHOR` → `BACKGROUND_ROWS` → `FOCUSED_ROW` → `FOCUSED_GAME` → `OVERLAY`). `XrSpatialGlassWindow` hosts utility screens (`GameDetail`, `Settings`, `Streaming`, `Downloads`, `StatsDashboard`, `BiosBrowser`, `GpuDriverManager`) over `#000000` OLED black.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero root-level collection of `allGames`/`heroUrl`/`libraryScrapeProgress`/`focusedGame` in `OdinDeckAppHost.kt`; zero duplicated focus trees for stereo left/right eyes; zero hardcoded `sensorLandscape` on `MainActivity`; zero hardcoded 1080p root `input swipe` PC trackpad shells; zero raw Material 3 `AlertDialog` outside `ConsoleDialog.kt`; zero `FocusRequester` or focusable `Slider` inside companion touch-only surfaces; zero leaked `.focusProperties` without `.focusGroup()`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`); zero new methods added to `LauncherViewModel.kt` (at detekt's 25-function ceiling—use dedicated ViewModels).
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.

## `rev_42` (`v1.6.1`) Invariants & Additions
- **Single-Screen Quick Console Media:** `shouldShowQuickConsoleMediaStrip(snapshot, enabled)` always renders when `prefs.showQuickConsoleMediaStrip` is `true` (showing `Grant Access` + `App Info` when ungranted, `Resume` + pinned app when idle, and transport controls when active). `MainActivity.onResume()` calls `companionRuntime.mediaController.refreshSessions()`.
- **GPU Driver Download-Only, Validation & Worker:** `GpuDriverInstaller` validates `.zip` archives (`meta.json` or `.so`, rejecting zip-slip entries), extracts direct-inject targets into `<driverSlug>/` (respecting `useExternalStorageRoot` for Azahar/Vita3K), supports explicit `downloadToDriversFolder()` to SAF `gpuDriverSafTreeUri` on both rooted and unrooted devices, records SAF exports in `gpuDriverHistoryJson`, and uses Root/Shizuku for `/Android/data/` uninstalls. `GpuDriverUpdateWorker` uses `CHANNEL_GPU_DRIVERS`, deduplicates via `gpuDriverNotifiedReleaseIdsJson`, schedules on app start and cadence change, and deep-links via `MainActivity.EXTRA_OPEN_GPU_DRIVERS`.
- **Collapsible Emulator Categories (`EmulatorConsoleGroups.kt`):** `Settings → Emulators` groups all 33 `emulators.json` entries into collapsible console categories (collapsed by default, showing `X / Y installed`). `SettingsViewModel` (28 functions) and `ThemePack.kt` (21 functions) add zero new functions.
