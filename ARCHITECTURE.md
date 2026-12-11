# OdinDeck Architecture & Invariants (`rev_46` / `v1.6.1+` on `audit/release-audit-1`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern Android handhelds, and **Android phones in portrait or landscape**. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`net462`)** companion plugin, backed by Room `version = 3` (`MIGRATION_1_2`, `MIGRATION_2_3`, zero destructive fallback), Preferences DataStore, `EncryptedSharedPreferences` (fail-closed, zero plaintext fallback), least-privilege SAF storage, Shizuku `UserService` AIDL (`uid=2000`), Coil 3 caching, `WorkManager` (`HiltWorkerFactory`), full R8 shrinking, Google Maven Central mirror in `settings.gradle.kts`, and standardized GitHub Actions CI (`main`, `feat/**`, `fix/**`, `audit/**`, `chore/**`).

---

## 1. Navigation, XR Spatial 3D Focus & Multi-Display Invariants

- **System-Driven Orientation & Quick Console Rotation (`AndroidManifest.xml`, `DeviceQuickControlHelper.kt`):**
  - `MainActivity` uses `android:screenOrientation="user"` (with `configChanges` covering `orientation|screenSize|screenLayout|smallestScreenSize` for zero-recreation rotation); `ExternalMainActivity` stays locked to `sensorLandscape`.
- **Display 0 Always-Focusable & External Input Forwarding (`MainActivity.kt`, `ExternalMainActivity.kt`, `DisplayOrchestrator.kt`):**
  - `MainActivity` **never** sets `FLAG_NOT_FOCUSABLE` or `decorView.isFocusable = false` on Display 0. Stray Display 0 gamepad events during `isInGameOnExternalDisplay` refocus the external game and consume the event; events during external browsing forward directly to `ExternalMainActivity` (via `WeakReference`) or `ExternalMainPresentation`.
- **Presentation Lifecycle & Hot-Plug Cleanup (`ExternalMainPresentation.kt`, `SecondaryDisplayActivity.kt`, `DisplayOrchestrator.kt`, `ExternalPluginBridge.kt`):**
  - `Presentation.onStop()` dispatches only `ON_PAUSE` + `ON_STOP`; `ON_DESTROY` and `composeView = null` execute once inside `dismiss()` / `onDetachedFromWindow()`.
  - `DisplayOrchestrator.detachHostActivity()` clears both presentation factories and `ExternalMainHost`'s `WeakReference<Activity>`; `ExternalPluginBridge.unbind(pkg)` removes `callbacks[pkg]` before unregistering.
- **Unified Companion Deck, Live Inspector Sync & SAF Drivers Picker (`HandheldExternalScreenOverlay.kt`, `CompanionBrowsingXrPager.kt`, `CompanionBrowsingInspector.kt`, `ExternalMainActivity.kt`, `HomeScreen.kt`):**
  - `MainActivity` forwards `companionRuntime.mediaController` into `HandheldExternalScreenOverlay`; `CompanionBrowsingInspector` accepts `showStandaloneChrome = false` inside `CompanionBrowsingXrDeck`.
  - `CompanionSessionBus.focusedGame` is an independent `StateFlow<GameItem?>` (decoupled from `CompanionDisplayState`) so D-pad focus changes never recompose hidden overlays or root display hosts.
  - `HomeScreen` publishes `activeSpotlight` without wiping `focusedGame` and gates empty-state UI behind `LauncherViewModel.hasLoadedInitialLibrary`; `ExternalMainActivity` wires `pickDriversFolderLauncher`.
- **XR Spatial 3D Focus, Plane 5 Modals & Physical 3D Exit Sync (`XrSpatialCarouselStage.kt`, `XrSpatialXmbStage.kt`, `OdinDeckShellOverlays.kt`, `QuickConsoleDrawer.kt`, `XrSessionController.kt`):**
  - Both spatial stages observe `LocalStageFocusRestoreEpoch.current`; `SystemIconActionDialog` is hoisted to Plane 5; `QuickConsoleSection.XR_CONTROLS` mounts when XR is connected; `XrSessionController` reconciles `isSession3dSbsActive` against `isExternalDisplaySbsWide` and sends `SET_3D_SBS(false)` on physical 3D->2D exits.
- **Companion Battery & Telemetry Gate (`SecondaryDisplayActivity.kt`):**
  - `DeviceTelemetryReader` polling is strictly gated on `repeatOnLifecycle(Lifecycle.State.RESUMED)` and `mode == CompanionMode.IN_GAME` (`1_000 ms` on `Telemetry` tab, `5_000 ms` on `Artwork` tab, `0 Hz` in `BROWSING`/`BLACKOUT`/`YIELDED`/`DISCONNECTED`).

---

## 2. 120 Hz Frame Pacing & Main-Thread Offload Invariants (`PERF-01` – `PERF-05`)

- **Isolated Focus Stream & Narrow Overlay Slices (`CompanionSessionBus.kt`, `OdinDeckShellOverlays.kt`, `HandheldExternalScreenOverlay.kt`, `ExternalMainActivity.kt`):** `focusedGame` lives in its own `StateFlow<GameItem?>`, and overlay hosts collect narrowed `.map { ... }.distinctUntilChanged()` slices (skipping collection while hidden).
- **Draw-Phase Tile Animations (`OdinDeckComponents.kt`):** `SquareGameTile` reads `animateFloatAsState` / `animateDpAsState` strictly inside `Modifier.graphicsLayer { ... }` (zero Composition-phase elevation reads) and uses `Modifier.onFocusChanged` instead of per-tile `LaunchedEffect(isFocused)`.
- **Lazy Slot Reuse & XMB Equality (`HomeScreen.kt`, `SystemLibraryScreen.kt`, `BiosBrowserScreen.kt`, `GameDetailScreen.kt`, `GlobalSearchOverlay.kt`, `StatsDashboardScreen.kt`, `XrSpatialModels.kt`):** Every mixed Lazy layout specifies `contentType` (and `key` on `BiosBrowserScreen` platform chips); `XrSpatialXmbState` omits `@Immutable` to avoid $O(N)$ 1,000-game structural `equals()` checks.
- **Zero Main-Thread Blocking I/O (`GpuDriverViewModel.kt`, `SettingsViewModel.kt`, `UsbAnywhereClient.kt`, `QuickConsoleDrawer.kt`, `GlobalSearchOverlay.kt`, `AndroidAppsScreen.kt`):** EGL PBuffer detection, `EmulatorRegistry` PackageManager lookups, `DeviceQuickControlHelper.readState()`, and `UsbAnywhereClient` probes run off `Dispatchers.Main`; `GlobalSearchEngine.search` is 100 ms debounced on `Dispatchers.Default`; `AppIconBadge` rasterizes `AdaptiveIconDrawable` asynchronously on `Dispatchers.Default`.

---

## 3. Security Invariants (`SEC-01` – `SEC-06`)

- **Signature-Verified External Plugins (`VitureBeastPluginService.kt`, `ViturePluginSecurity.kt`, `ExternalPluginBridge.kt`, `ExternalPluginSecurity.kt`, `SettingsPluginsSection.kt`):** Signature-level `dev.odindeck.permission.BIND_PLUGIN_HOST`, runtime `checkSignatures` on every AIDL method and host bind, and `ComponentName`-keyed plugin cards.
- **TLS, SecretStore, Scoped `FileProvider` & GPU Driver Guards (`RomDownloadEngine.kt`, `network_security_config.xml`, `SecretStore.kt`, `file_paths.xml`, `GpuDriverSecurity.kt`):** Strict TLS by default, system-CA-only public APIs, fail-closed `EncryptedSharedPreferences` (zero plaintext fallback), `roms/`-scoped `FileProvider`, filename sanitization, and 150 MB streaming zip-bomb caps.
- **Windows Playnite Bridge Hardening (`playnite-bridge/`):** Private LAN/Tailscale firewall scope, RFC1918/Tailscale IP filtering, CSRF/DNS-rebinding guards, manual single-use 6-digit pairing, `AllowRemoteInput = false` default, and Windows DPAPI token encryption.

---

## 4. Data Persistence, Shizuku `UserService`, R8 & CI Policy

- **Room `version = 3` (`OdinDeckDatabase.kt`, `DatabaseModule.kt`, `Entities.kt`):** Explicit migrations (`MIGRATION_1_2`, `MIGRATION_2_3`), zero destructive fallback, 6 composite/missing `games` indices.
- **Shizuku `UserService` AIDL (`IShizukuFileService.aidl`, `ShizukuFileUserService.kt`, `ShizukuFileServiceClient.kt`):** Remote `uid=2000` worker with `ParcelFileDescriptor` streaming and automatic SAF `Drivers/` fallback.
- **R8 Full-Mode Shrinking & Native JNI Hardening (`proguard-rules.pro`, `GpuDriverModels.kt`, `CMakeLists.txt`):** Zero blanket `data.**` keep rules; `@Serializable` on `GpuFamily`; explicit `ListSerializer` / `MapSerializer` calls; `VitureNativeBridge` & `VitureNativeWearBridge` kept; `-fstack-protector-strong`, `-Wl,-z,relro`, `-Wl,-z,now` in `viture_beast_jni`.
- **Banned Anti-Patterns & Gradle Mirror:** Zero `focusedGame` inside `CompanionDisplayState`; zero `animateDpAsState` Composition reads in `SquareGameTile`; zero synchronous EGL/PM/search/icon rasterization on `Dispatchers.Main`; zero `--refresh-dependencies` on Maven `HTTP 429`; keep Google's official Maven Central mirror (`https://maven-central.storage-download.googleapis.com/maven2/`) before `mavenCentral()` in `settings.gradle.kts`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`); zero new methods on `LauncherViewModel.kt`, `SettingsViewModel.kt`, `GpuDriverInstaller.kt`, `SaveStorageAdapter.kt`, or `VitureBeastPluginService.kt`.
- **Standardized Branches & CI (`.github/workflows/build-release-apk.yml`):** Use only `main`, `feat/<slug>`, `fix/<slug>`, `audit/<slug>`, or `chore/<slug>`; CI verifies `assembleRelease` on every push/PR with `if: always()` keystore cleanup.
