# OdinDeck Architecture & Invariants (`rev_52` / `v1.8.1+` on `feat/UI-overhaul`)

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular, gamepad-native Android Home Launcher targeting the **AYN Odin 3 Pro**, **AYN Thor Pro**, **VITURE Beast XR glasses**, modern Android handhelds, and **Android phones in portrait or landscape**. The workspace is organized into three Gradle modules—`:app` (main launcher), `:plugin-api` (MIT AIDL/JSON IPC contract), and `:viture-beast-plugin` (MIT-clean companion plugin APK)—plus the Windows **Playnite Bridge (`net462`)** companion plugin, backed by Room `version = 3` (`MIGRATION_1_2`, `MIGRATION_2_3`, zero destructive fallback), Preferences DataStore, `EncryptedSharedPreferences` (fail-closed, zero plaintext fallback), least-privilege SAF storage, Shizuku `UserService` AIDL (`uid=2000`), Coil 3 (`48 MB` capped cache), `WorkManager` (`HiltWorkerFactory`), full R8 shrinking, Google Maven Central mirror in `settings.gradle.kts`, and standardized GitHub Actions CI (`main`, `feat/**`, `fix/**`, `audit/**`, `chore/**`).

---

## 1. Navigation, Gamepad, Touch Ergonomics & Multi-Display Invariants

- **Display 0 Always-Focusable & Hot-Plug Cleanup (`MainActivity.kt`, `ExternalMainActivity.kt`, `DisplayOrchestrator.kt`, `ExternalMainPresentation.kt`, `SecondaryDisplayActivity.kt`):**
  - `MainActivity` never sets `FLAG_NOT_FOCUSABLE` on Display 0; `Presentation.onStop()` fires only `ON_PAUSE` + `ON_STOP` (`ON_DESTROY` runs once in `dismiss()` / `onDetachedFromWindow()`).
  - `FLAG_KEEP_SCREEN_ON` on `ExternalMainActivity` and `SecondaryDisplayActivity` is applied strictly during active `IN_GAME` sessions (never idling in `BROWSING`/`BLACKOUT`).
- **Unified Companion Deck & Isolated Focus Stream (`CompanionSessionBus.kt`, `HandheldExternalScreenOverlay.kt`, `CompanionBrowsingXrPager.kt`, `CompanionBrowsingInspector.kt`):**
  - `CompanionSessionBus.focusedGame` is an independent `StateFlow<GameItem?>` (decoupled from `CompanionDisplayState`); `HandheldExternalScreenOverlay` forwards `mediaController`; `CompanionBrowsingInspector` uses `showStandaloneChrome = false` inside `CompanionBrowsingXrDeck`; `HomeScreen` gates Frame-1 empty state behind `hasLoadedInitialLibrary`.
- **XR Spatial 3D Focus, Zero-Alloc Stereo & Physical 3D Exit Sync (`XrSpatialCarouselStage.kt`, `XrSpatialXmbStage.kt`, `SbsDepthPlanes.kt`, `SbsStereoViewport.kt`, `XrSessionController.kt`):**
  - `Modifier.sbsDepthPlane` uses `ModifierNodeElement` + `DrawModifierNode` with reusable fixed-size plane buckets (zero `ArrayList` allocations/frame) and `Box` + `fillMaxWidth(0.5f)` (zero `BoxWithConstraints` subcomposition).
  - `XrSessionController` reconciles `isSession3dSbsActive` against `isExternalDisplaySbsWide` and sends `SET_3D_SBS(false)` on physical 3D->2D exits.
- **Gamepad Completeness, Layout & 48dp Touch Floor (`UX-04` – `UX-12`):**
  - Hardware keyboard typing auto-activates `ConsoleTextField` in `GlobalSearchOverlay`; all modals (`GpuDriverDialogs`, `SelectEmulatorDialog`) bind `.consoleDialogKeys`; `ConsoleNavState.returnToSettingsSection` preserves Settings back-stack; `SystemIconBadge` anchors at `Alignment.TopEnd` on `SquareGameTile`; compact HUD/Quick Console/Companion controls enforce `Modifier.minimumInteractiveComponentSize()` (`48dp`); Portrait `StreamingScreen` uses `FlowRow` and `ConsoleStatsBar` switches to a 2×2 grid.

---

## 2. 120 Hz Frame Pacing, Battery & Main-Thread Offload Invariants (`PERF-01` – `PERF-06`, `BAT-01` – `BAT-04`)

- **Compose Recomposition & Draw-Phase Discipline:** `SquareGameTile` reads `animateFloatAsState`/`animateDpAsState` strictly inside `Modifier.graphicsLayer { ... }` and uses `Modifier.onFocusChanged`; Lazy lists specify `contentType` (and `key` on `BiosBrowserScreen`); `XrSpatialXmbState` omits `@Immutable`.
- **Zero Main-Thread Blocking I/O:** EGL PBuffer detection (`GpuDriverViewModel`), `EmulatorRegistry` PackageManager queries (`SettingsViewModel`), `DeviceQuickControlHelper.readState()` (`QuickConsoleDrawer`), `UsbAnywhereClient` probes, and `AdaptiveIconDrawable` rasterization (`AppIconBadge`) run off `Dispatchers.Main`; `GlobalSearchEngine.search` is 100 ms debounced on `Dispatchers.Default`; `PlatformCanonicalizer` uses static pre-compiled regexes.
- **Battery, IMU & Memory Discipline:**
  - Companion `DeviceTelemetryReader` polls only in `RESUMED` + `IN_GAME` (`0 Hz` in `BROWSING`); `SettingsScreen` uses `LifecycleResumeEffect`; `NativeVitureSdkAdapter` pauses 50 ms IMU polling when `0DoF` + telemetry gate are off (`shouldPollImu == false`).
  - `PlayniteBridgeClient` caches the resolved `PlayniteBridgeApi` + Bearer header with HTTP keep-alive for 42 Hz trackpad drags; Coil memory cache is capped at `48 MB`; `HeroBackdrop` downsamples to `480×270` before blur; `ConsoleFeedbackManager` reuses `MODE_STATIC` `AudioTrack` buffers.

---

## 3. Security, Persistence, R8 & CI Invariants (`SEC-01` – `SEC-06`, `R8-01` – `R8-02`)

- **Security:** Signature-level `dev.odindeck.permission.BIND_PLUGIN_HOST` + runtime `checkSignatures` on plugin IPC; strict TLS by default + system-CA-only public APIs; fail-closed `EncryptedSharedPreferences` (zero plaintext fallback); `roms/`-scoped `FileProvider`; GPU driver filename sanitization & 150 MB zip-bomb cap; Windows Playnite Bridge Private LAN/Tailscale firewall, CSRF/DNS-rebinding guards, manual single-use 6-digit pairing, `AllowRemoteInput = false`, and DPAPI token encryption.
- **Persistence & R8:** Room `version = 3` (`MIGRATION_1_2`, `MIGRATION_2_3`, 6 composite indices, zero destructive fallback); Shizuku `UserService` AIDL (`uid=2000`) with `ParcelFileDescriptor` streaming + SAF fallback; zero blanket `data.**` ProGuard rule; `@Serializable` on `GpuFamily`; `VitureNativeBridge` & `VitureNativeWearBridge` kept; hardened `viture_beast_jni` CMake flags (`-fstack-protector-strong`, `-Wl,-z,relro`, `-Wl,-z,now`).
- **Gradle Mirror & CI:** Google official Maven Central mirror (`https://maven-central.storage-download.googleapis.com/maven2/`) precedes `mavenCentral()` in `settings.gradle.kts` (never pass `--refresh-dependencies` on HTTP 429); standardized branches (`main`, `feat/**`, `fix/**`, `audit/**`, `chore/**`); CI verifies `assembleRelease` on every push/PR with `if: always()` keystore cleanup; `detekt maxIssues: 0` with zero new methods on `LauncherViewModel`, `SettingsViewModel`, `NativeVitureSdkAdapter`, or `PlayniteBridgeClient`.

## 4. Unified 4-Edge Overlay, Media Wake & Gesture Invariants (`rev_51`)
- **Single-Drawer Mutual Exclusion (`HostModalState.activeDrawer`):** Exactly one primary edge drawer (`MEDIA`, `APPS`, `QUICK_CONSOLE`, `SETTINGS`) may be open at a time. Opening a new drawer replaces the active drawer and resets nested sub-overlays (`showEditMediaSources`, `settingsSubmenuCategory`). `BACK` peels nested sub-overlays before dismissing the primary drawer.
- **XR `Plane 5` Overlay Parity:** All 4 edge drawers and `EditMediaSourcesPopup` are hosted inside `ShellOverlays` under `Modifier.sbsDepthPlane(SbsDepthPlane.OVERLAY)` so XR stereo rendering stays unified with handheld mode.
- **Background Media Wake (`MediaBackgroundWaker`):** Switching to a sleeping media source pauses active playback and runs a bounded (`1_500ms`) 3-stage background wake (`MediaBrowser` -> `MediaSessionService` bind -> package-scoped `ACTION_MEDIA_BUTTON` `KEYCODE_MEDIA_PLAY`), never invoking `startActivity()` from background context. Per-source skip intervals (`MediaSourceSkipDefaults`) live outside `CompanionMediaController` to respect `detekt`'s `TooManyFunctions: 25` cap.
- **4-Way Edge Swipe Conflict Guard (`EdgeSwipeGestureModifier`):** Edge swipes initiate only within edge bands or explicit scrim dismiss gestures and yield to horizontal sliders, carousels, scrollable lists, and blocking dialogs.
- **Audit 04 Hardening (`rev_52`):** `EdgeSwipeGestureModifier` always respects `change.isConsumed` during dismiss tracking and intercepts bottom-edge upward opens in `PointerEventPass.Initial`; `SbsStereoLayerController` uses dirty-flagged plane buckets and guards `notifyDirty()` during outer compositing to keep XR overlay animations within the 120 Hz budget; `SettingsDrawerOverlay` stays mounted inside `AnimatedVisibility` with automatic submenu focus handoff; `BIND_PLUGIN_HOST` uses `${applicationId}` for side-by-side Debug/Release installs; internal Media3 Jellyfin streams authenticate strictly via `Authorization` header without `api_key` query parameters.
