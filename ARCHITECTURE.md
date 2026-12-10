# OdinDeck Architecture & Invariants (`rev_43` / `v1.6.1+` on `audit/release_audit_1`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern Android handhelds, and **Android phones in portrait or landscape**. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`v0.8.0`, `net462`)** companion plugin, backed by Room `version = 3` (`MIGRATION_1_2`, `MIGRATION_2_3`, zero destructive fallback), Preferences DataStore, least-privilege SAF storage, Shizuku `UserService` AIDL (`uid=2000`), Coil 3 caching, `WorkManager` (`HiltWorkerFactory`), and GitHub Actions CI release signing.

---

## 1. Navigation, Adaptive Phone Portrait, Global Quick Search & Focus Invariants

- **System-Driven Orientation & Quick Console Rotation (`AndroidManifest.xml`, `DeviceQuickControlHelper.kt`, `DeviceQuickControlIntents.kt`):**
  - `MainActivity` uses `android:screenOrientation="user"` (with `configChanges` covering `orientation|screenSize|screenLayout|smallestScreenSize` for zero-recreation rotation); `ExternalMainActivity` stays locked to `sensorLandscape` for external monitors, TVs, and XR glasses.
  - `DeviceQuickControlHelper` exposes a zero-root 3-way **System Rotation** toggle (`Auto` / `Landscape` / `Portrait`) writing `Settings.System.ACCELEROMETER_ROTATION` and `USER_ROTATION` with natural-orientation detection (`isNaturalLandscape`).
- **Display 0 Always-Focusable & External Input Forwarding (`MainActivity.kt`, `ExternalMainActivity.kt`, `DisplayOrchestrator.kt`):**
  - `MainActivity` **never** sets `FLAG_NOT_FOCUSABLE` or `decorView.isFocusable = false` on Display 0 (preventing 5-second `InputDispatcher` ANRs on dual-screen/XR touch). Instead, stray Display 0 gamepad events during `isInGameOnExternalDisplay` refocus the external game and consume the event, while events during external browsing forward directly to `ExternalMainActivity` (via `WeakReference`) or `ExternalMainPresentation`.
- **Presentation Lifecycle & Hot-Plug Cleanup (`ExternalMainPresentation.kt`, `SecondaryDisplayActivity.kt`, `DisplayOrchestrator.kt`, `ExternalPluginBridge.kt`):**
  - `Presentation.onStop()` dispatches only `ON_PAUSE` + `ON_STOP`; `ON_DESTROY` and `composeView = null` execute once inside `dismiss()` / `onDetachedFromWindow()`.
  - `DisplayOrchestrator.detachHostActivity()` clears both presentation factories and `ExternalMainHost`'s `WeakReference<Activity>`; `ExternalPluginBridge.unbind(pkg)` removes `callbacks[pkg]` before unregistering.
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
  - Zero `FocusRequester`s, custom `pointerInput` drag scrubber wrapped in `rememberUpdatedState` (no Material 3 `Slider` focus traps or stale track closures), and `.focusProperties { canFocus = false }` on every node.
  - Notification Access prompt includes a secondary **App Info (Restricted Settings)** helper for sideloaded Android 13–15 APKs while keeping pinned music app launchers (`CompanionAppLauncher`) functional.

---

## 3. Data Persistence, Shizuku `UserService` & GPU Driver Manager (`data/db/`, `core/storage/`, `data/drivers/`)

- **Room `version = 3` Data Safety & Composite Indices (`OdinDeckDatabase.kt`, `DatabaseModule.kt`, `Entities.kt`):**
  - `DatabaseModule` uses explicit migrations (`MIGRATION_1_2`, `MIGRATION_2_3`) with **zero** `fallbackToDestructiveMigration`. Every schema change must ship an explicit `Migration` and exported KSP schema JSON (`schemas/.../N.json`).
  - `GameEntity` maintains composite indices for `(isHidden, sortTitle)`, `(platformId, sortTitle)`, `(platformId, isInstalled)`, `(isHidden, isFavorite, sortTitle)`, `(isHidden, lastPlayedAt)`, and `(raGameId)` alongside single-column indices.
- **Shizuku `UserService` AIDL (`IShizukuFileService.aidl`, `ShizukuFileUserService.kt`, `ShizukuFileServiceClient.kt`, `SaveStorageAdapter.kt`):**
  - `ShizukuAdapter` delegates `/Android/data/` I/O (`exists`, `lastModified`, `readBytes`, `writeBytesAtomically`, `deleteRecursively`) to `@Keep` `ShizukuFileUserService` bound in Shizuku's `uid=2000` process via `Shizuku.bindUserService`.
  - Uses `ParcelFileDescriptor` streaming across Binder (never raw `byte[]`) so multi-megabyte GPU driver `.so` files and emulator saves never hit Binder's 1 MB `TransactionTooLargeException` limit.
- **GPU Driver Manager (`GpuHardwareDetector.kt`, `GpuDriverManifestMatcher.kt`, `GpuDriverFeedRepository.kt`, `GpuDriverUpdateWorker.kt`, `GpuDriverInstaller.kt`):**
  - Inspects runtime Vulkan/EGL renderer strings to classify `adreno_8xx` (Odin 3 Pro), `adreno_7xx` (AYN Thor Pro), `adreno_6xx`, `mali`, or `unknown`.
  - Pre-configured with 4 ETag GitHub Release feeds plus custom `owner/repo` feeds; `@HiltWorker` `GpuDriverUpdateWorker` runs on configurable cadence (`Off` / `Daily` / `Weekly`).
  - Auto-installs via Root (`libsu`) or Shizuku `UserService`, and **automatically falls back to SAF `Drivers/`** (`DriverInstallResult.SafFallbackRequired`) whenever neither privilege is active **or** a direct Shizuku write fails.

---

## 4. Resolution-Independent PC Input, Plugins & 6-Plane XR Spatial 3D SBS

- **Playnite Bridge (`v0.8.0`):** `NativeInputInjector.cs` (Win32 `SendInput`) + `LanHttpServer.cs` (`SemaphoreSlim(16)`, 5s timeout) + `PcInputDispatcher.kt` (24ms trackpad coalesce).
- **Tier 1 Built-In & Tier 2 External APK Plugins (`:plugin-api`, `:viture-beast-plugin`):** AIDL `dev.odindeck.PLUGIN`, IMU telemetry gated to `SettingsCategory.XR_DISPLAY`, MIT-clean builds without proprietary binaries.
- **6-Plane Single-Tree Full-SBS Compositor (`SbsDepthPlanes.kt`, `SbsStereoViewport.kt`, `ui/xr/`):** Single focus tree compositing 6 `GraphicsLayer` depth planes (`BACKDROP` → `HUD_ANCHOR` → `BACKGROUND_ROWS` → `FOCUSED_ROW` → `FOCUSED_GAME` → `OVERLAY`). `XrSpatialGlassWindow` hosts utility screens (`GameDetail`, `Settings`, `Streaming`, `Downloads`, `StatsDashboard`, `BiosBrowser`, `GpuDriverManager`) over `#000000` OLED black.

---

## 5. Banned Anti-Patterns & CI Release Policy

- **Banned Anti-Patterns:** Zero `.fallbackToDestructiveMigration(...)` in `DatabaseModule.kt`; zero `FLAG_NOT_FOCUSABLE` on `MainActivity` Display 0; zero `Lifecycle.Event.ON_DESTROY` inside `Presentation.onStop()`; zero raw `java.io.File` I/O on `/Android/data/` inside `ShizukuAdapter` or raw `byte[]` over Shizuku AIDL Binder; zero root-level collection of `allGames`/`heroUrl`/`libraryScrapeProgress`/`focusedGame` in `OdinDeckAppHost.kt`; zero duplicated focus trees for stereo left/right eyes; zero hardcoded `sensorLandscape` on `MainActivity`; zero raw Material 3 `AlertDialog` outside `ConsoleDialog.kt`; zero `FocusRequester` or focusable `Slider` inside companion touch-only surfaces; zero leaked `.focusProperties` without `.focusGroup()`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`); zero new methods added to `LauncherViewModel.kt`, `GpuDriverInstaller.kt`, or `SaveStorageAdapter.kt` (at detekt's 25-function ceiling).
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
