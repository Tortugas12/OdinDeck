# OdinDeck Architecture & Invariants

Release baseline: `v2.0.0` (from `main` @ `2bb0a68` — `app` `v2.0.0` / `versionCode 30`, `viture-beast-plugin` `v1.5.0` / `versionCode 5`, `playnite-bridge` `v0.8.0`). Current `main` @ `a6b3f5b` includes PR #26 (Jellyfin offline downloads and player focus parity).

## 1. Repository & Module Layout

`OdinDeck` (`dev.odindeck.launcher`, debug ID `dev.odindeck.launcher.debug`) is a modular Android Home Launcher organized into three Gradle modules plus a Windows companion plugin:

| Module / Path | Purpose |
|---|---|
| `:app` (`android/app`) | Main launcher UI, Room database, DataStore, display/XR orchestration, media controls, GPU driver manager, Jellyfin player, optional Redump Importer Downloads hub, and streaming integrations (`minSdk 29`, `targetSdk 35`, `compileSdk 37.1`, `buildToolsVersion 37.0.0`). |
| `:plugin-api` (`android/plugin-api`) | MIT-licensed AIDL/JSON IPC contract (`dev.odindeck.PLUGIN`) between `:app` and external hardware plugin APKs. |
| `:viture-beast-plugin` (`plugins/viture-beast-plugin`) | Companion plugin APK for VITURE Beast XR glasses. Compiles in `ADAPTER_FALLBACK` mode without proprietary SDK binaries; enables JNI CMake build when `vitureSdkDir` is set in `local.properties`. |
| `playnite-bridge/` | Windows Playnite extension (`net462`, `OdinDeckPlayniteBridge.csproj`) providing LAN/Tailscale library sync, pairing, and opt-in Win32 `SendInput` remote control. |

## 2. Display Orchestration & Multi-Screen Architecture

The display layer lives under `dev.odindeck.launcher.core.display` and is split into focused sibling files:

- **`DisplayOrchestrator.kt`:** Owns `CompanionRuntime`, `DisplayOrchestrator`, and the `DisplayManager.DisplayListener`. Coordinates display refresh, `enterInGameMode`, `returnToBrowsingMode`, `endExternalDisplaySession`, blackout/dim toggles, and companion resume/suspend.
- **`DisplayOrchestratorPolicies.kt`:** Pure policy helpers for companion surface selection (`CompanionSurfaceKind`), `shouldAttachCompanionSurface`, `resolveUnblackedMode`, `toDescriptor`, `isDoubleWideSbsDisplay`, `shouldShowExternalMainActivity` / `shouldShowExternalMainPresentation`, `shouldExpectSbsSwitchOnExit`, and `shouldStopCompanionRuntimeOnHostDestroy`.
- **`DisplayClassifier.kt`:** Dynamic classification with no hardcoded non-zero display IDs:
  - Evaluates virtual/overlay flags and tokens (`virtual`, `overlay`, `scrcpy`, `mirror`, `cast`) first (`VIRTUAL_OVERLAY`), allowing debug-only simulated `"Overlay #N"` external displays when `BuildConfig.DEBUG` is true.
  - Checks `isDirectExternalSink == true`, substring tokens (`hdmi`, `displayport`, `viture`, `beast`, `external`), and word-boundary tokens (`dp`, `tv`, `monitor`, `dock`) to classify `EXTERNAL_DISPLAY`.
  - **Qualcomm `isInternalSink` constraint:** `DisplayDescriptor.isInternalSink` is retained as metadata only and is **not** trusted to classify `BUILTIN_COMPANION`, because Qualcomm HALs report `CONNECTION_TO_SINK_BUILT_IN` on USB-C DisplayPort/HDMI outputs. `BUILTIN_COMPANION` is restricted strictly to Thor built-in bottom panel candidates (`1000..1400 × 900..1400` or built-in secondary names `< 1920px` wide).
  - Supports Thor 3-display mode (`shouldAllowBuiltInCompanion`, `shouldForceHandheldOledBlack`, `resolveCompanionTargetDisplayId`), keeping `#0` pure OLED black when both an external display and built-in companion are active.
- **`ExternalMainHost.kt` & `ExternalMainActivity.kt`:** Uses `launchMode="standard"` + `FLAG_ACTIVITY_MULTIPLE_TASK` (never `singleTask`) to handle monotonic display-ID increments across hotplugs and 2D ↔ 3D SBS EDID bounces. Evicts stale instances, verifies `onActivityAttached(actualDisplayId)`, and runs a `700 ms` attach watchdog with `ExternalMainPresentation` fallback.
- **`CompanionSurfaceHost.kt` & `SecondaryDisplayActivity.kt`:** Hosts the bottom Companion Deck via `SecondaryDisplayActivity` (clearing `FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM` so Android 13 does not trigger 5-second `InputDispatcher` ANRs) or `SecondaryDisplayPresentation` fallback (retaining `FLAG_NOT_FOCUSABLE`).
- **`ExternalGameExitWatcher.kt`:** Polls active external apps/emulators after a `3,000 ms` grace period every `350 ms` (ending after `2` consecutive misses). Queries resumed activities via `queryVisibleWindowDump(...)` using Root (`Shell.cmd`) when available or Shizuku's read-only `queryResumedActivities()` AIDL fallback, matched with `isPackageResumedInActivityDump(...)`.
- **`ExternalAppSessionCoordinator.kt`:** Application-scoped `@Singleton` coordinator that snapshots pre-launch XR state (`XrDisplayModeSnapshot`), routes launches with explicit `ActivityOptions.setLaunchDisplayId(...)`, survives Activity recreation across EDID bounces, and restores the pre-launch display mode on exit.
- **`XrSessionController.kt` & `ExternalDisplayGracePolicy.kt`:** Debounces external display disconnects (`3,000 ms` standard, `5,000 ms` during OdinDeck-triggered `3D SBS` / `UltraWide` switches). Uses a lock-free `AtomicInteger` (`launchPreparationCount`) for `isLaunchPreparationInProgress` (clamped `>= 0`, reset in `stop()`) so overlapping launch preparations never clear the guard prematurely.
- **Host Teardown Guard (`MainActivity.kt`):** `MainActivity.onDestroy()` calls `shouldStopCompanionRuntimeOnHostDestroy(isChangingConfigurations, isExternalMainActivityShowing)` before stopping process-wide `orchestrator` / `externalPluginBridge` state, and `detachHostActivity(...)` skips stopping `externalMainHost` while `isExternalMainActivityShowing` is true.
- **XR-Only `expectSbsSwitch`:** `shouldExpectSbsSwitchOnExit(snapshot)` only treats `!isSession3dSbsActive` as a pending SBS switch when XR hardware is connected (or the external display is SBS-wide), preventing clean 2D monitor/TV exits from scheduling redundant Display `#0` resurface jobs.

## 3. XR Stereo Compositor & Navigation / Focus Invariants

- **7-Plane Stereo Compositor (`SbsStereoViewport.kt`, `SbsDepthPlanes.kt`):** Renders double-wide SBS displays (`3840×1080` / `3840×1200`) using `ModifierNodeElement` + `DrawModifierNode` plane buckets with zero per-frame `ArrayList` allocations. Places `SbsDepthPlane.OVERLAY_SCRIM` between `FOCUSED_GAME` and `OVERLAY` so full-width scrims dim underlying planes without stereo edge gaps, and wraps content in `movableContentOf` to preserve state across 2D ↔ 3D toggles.
- **Single-Drawer Mutual Exclusion (`HostModalState.activeDrawer`):** Only one primary edge drawer (`MEDIA`, `APPS`, `QUICK_CONSOLE`, `SETTINGS`) can be open at a time. `BACK` peels nested sub-overlays before dismissing the drawer.
- **No-Op Unblocked Focus Barriers:** `Modifier.blockFocusEntry(false)` and `Modifier.mainStageFocusBarrier(hasModalOpen = false, ...)` attach no focus group or `onEnter` interceptor when unblocked so DPAD_UP tab navigation and external `Presentation` focus requests behave normally.
- **Sibling Overlay Isolation:** Spatial stages (`XrSpatialMediaStage`, `XrSpatialXmbStage`) mount interactive overlays (`MediaFilterBar`, `MediaItemDetailSheet`, `UnifiedFilterBar`) as siblings outside `.onPreviewKeyEvent(...)` boxes so parent-first interception never blocks overlay focus.
- **External Display & Dialog Input Parity:** `ExternalMainActivity.dispatchKeyEvent()` forwards `isCtrlPressed` to `KeyDispatchHelper.decide(...)` so `Ctrl+K` Global Search works on external displays, and `consoleDialogKeys` maps `GamepadAction.RECENTER_XR_ANCHOR` (`KEYCODE_BACK`) to `onDismiss()`. All confirmation dialogs and pickers (including the 4-column Redump Importer system picker) use `ConsoleAlertDialog` + `.consoleDialogKeys(...)` + `rememberDialogInitialFocusRequester` so they render on true 3D planes (`InTreeSbsAlertDialog`) in SBS mode.
- **Display `#0` Always Focusable:** `MainActivity` never sets `FLAG_NOT_FOCUSABLE` on Display `#0`. `FLAG_KEEP_SCREEN_ON` is applied strictly during active `IN_GAME` sessions.
- **Cross-Display Navigation State:** `ConsoleNavStateStore` preserves active tabs/destinations across `MainActivity ↔ ExternalMainActivity` swaps, and `CompanionSessionBus.focusedGame` is isolated as its own `StateFlow<GameItem?>` to avoid recomposition fan-out.

## 4. Downloads Hub & Optional Redump Importer Integration

- **Config-Driven `DownloadsSubTab` Hub (`ui/downloads/DownloadsHubScreen.kt`):** Lives inside `ConsoleTab.DOWNLOADS` (wrapped by `SpatialGlassIfActive`). When Redump Importer's server URL is blank, the sub-tab bar is hidden completely and `DownloadQueueScreen` (`RomM → Handheld Downloads`) renders identically to stock behavior. When configured, the hub exposes `RomM`, `qBittorrent`, `Browse`, and permission-gated `Trash` sub-tabs, with explicit Up/Down focus links and empty-state fallback to `headerFirstFocus`. Jellyfin offline downloads (`JellyfinDownloadEngine`, `JellyfinDownloadJobService`, and the `Device Downloads` sub-tab) are now integrated alongside `RomM`, `qBittorrent`, `Browse`, and `Trash`.
- **Networking & Auth (`data/redump/`):** Uses **OkHttp 5.5.1 + Retrofit 3.0.0 + `kotlinx.serialization` 1.13.0** (`dev.odindeck.launcher.data.redump.*` so R8 keeps `**$$serializer`), reusing `TlsHelper`, `EndpointResolver`, and `ErrorUnwrapper`. Authenticates via `Authorization: Bearer <token>` against `redump-importer` v1.4.1+ (`GET /api/auth/me` for RBAC permissions). Enforces the **strict 403 non-wipe guard**: credentials are never cleared on `403`, and tokens are only removed after a confirmed `401` on `/api/auth/me`.
- **Storage (Zero Schema Migration):** Stores the Bearer token in `SecretStore.KEY_REDUMP_IMPORTER_TOKEN` and connection settings in Room `server_configs` (`key = "redump_importer"`, optional Tailscale URL in `extraJson`, `trustSelfSignedCerts`), keeping `OdinDeckDatabase` at `version = 3`.
- **Lifecycle-Scoped Polling (`RedumpImporterViewModel`):** Separate `@HiltViewModel` with injectable `ioDispatcher` and `runCatchingCancellable`. Live `qBittorrent` polling runs strictly inside `repeatOnLifecycle(Lifecycle.State.RESUMED)` while the user is on `ConsoleTab.DOWNLOADS`.

## 5. Performance, Battery & Threading Invariants

- **Main-Thread Offload:** EGL PBuffer detection, `EmulatorRegistry` package lookups, `DeviceQuickControlHelper.readState()`, `UsbAnywhereClient` probes, and `AdaptiveIconDrawable` rasterization run off `Dispatchers.Main`. Global search runs debounced (`100 ms`) on `Dispatchers.Default`.
- **ViewModel Dispatcher Injection & Cancellation Safety:** `core/display/` and `data/redump/` use `runCatchingCancellable` rather than raw `runCatching`. `GpuDriverViewModel`, `LauncherViewModel`, `SettingsViewModel`, `JellyfinViewModel`, and `RedumpImporterViewModel` accept injectable `CoroutineDispatcher` defaults for deterministic unit tests.
- **Draw-Phase & Memory Discipline:** `SquareGameTile` applies focus elevation/scale inside `Modifier.graphicsLayer`, Coil memory cache is capped at `48 MB`, `HeroBackdrop` downsamples to `480×270` before blur, and `ConsoleFeedbackManager` reuses `MODE_STATIC` `AudioTrack` buffers.
- **Battery & Sensor Gating:** Companion `DeviceTelemetryReader` polls only in `RESUMED` + `IN_GAME`, and `NativeVitureSdkAdapter` pauses IMU polling when `0DoF` and the diagnostic gate are inactive.

## 6. Security, Storage & Network Constraints

- **Plugin IPC Security:** `dev.odindeck.launcher.permission.BIND_PLUGIN_HOST` uses `signature` protection (scoped with `${applicationId}` for side-by-side Debug/Release installs) alongside runtime `checkSignatures` checks on both host and plugin.
- **Network Security Config (`android/app/src/main/res/xml/network_security_config.xml`):**
  - `<base-config cleartextTrafficPermitted="true">` with `<certificates src="system" />` only is intentionally retained because Android's XML network security config does not support CIDR ranges or IP wildcards for user-configured self-hosted LAN and Tailscale HTTP servers (RomM, Redump Importer, Playnite Bridge, Jellyfin, Apollo, USB Anywhere).
  - **16** public internet API and CDN domains (`api.github.com`, `github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `raw.githubusercontent.com`, `retroachievements.org`, `media.retroachievements.org`, `www.steamgriddb.com`, `cdn2.steamgriddb.com`, `api.screenscraper.fr`, `neoclone.screenscraper.fr`, `api.igdb.com`, `images.igdb.com`, `id.twitch.tv`, `thumbnails.libretro.com`, `www.xbox.com`) are pinned to HTTPS-only (`cleartextTrafficPermitted="false"`) with system CAs only.
- **Secret Storage (`SecretStore.kt`):** `EncryptedSecretStore` uses `EncryptedSharedPreferences` with retry-twice initialization and an observable ephemeral in-memory fallback (`isUsingEphemeralFallback: Boolean`, logged via `OdinDeckSecretStore`) if the Android Keystore is corrupted.
- **Persistence:** Room database `OdinDeckDatabase` is at `version = 3` with explicit migrations (`MIGRATION_1_2`, `MIGRATION_2_3`), composite indices, and zero destructive fallback.
- **Storage & Elevated Access:** Uses Android SAF by default, `roms/`-scoped `FileProvider`, filename sanitization + `150 MB` streaming zip-bomb caps for GPU drivers, and Shizuku `UserService` AIDL (`uid=2000`) with `ParcelFileDescriptor` streaming and automatic SAF fallback.
- **Playnite Bridge (`playnite-bridge/`):** Private LAN/Tailscale firewall scope, CSRF/DNS-rebinding guards, manual single-use 6-digit pairing, `AllowRemoteInput = false` by default, and Windows DPAPI token encryption.

## 7. Theming, Localization & Onboarding

- **Theme Registry (`ThemePack.kt`):** `ThemeRepository.builtinThemePacks` is the single source of truth for the 11 built-in theme packs (Dark, OLED Black, Dynamic Console, Synthwave Neon, Crimson Samurai, Emerald Deck, Solar Forge, Nord Aurora, Famicom Classic, Obsidian Stealth OLED, and Light). Glass chrome derives colors dynamically from `MaterialTheme.colorScheme` and `LocalThemePack.current.surfaceOpacity`.
- **Localization Foundation:** Core onboarding copy and `SettingsCategory` labels (`titleRes` alongside `title`) are backed by `strings.xml`.
- **Onboarding:** `OnboardingWizard` uses `LocalOdinSemanticColors.current.statusCompleted` and deep-links Step 3 directly to `ConsoleNavState.SECTION_ROMM`.

## 8. Build, R8 & CI

- **Gradle Mirror (`settings.gradle.kts`):** Google's Maven Central mirror (`https://maven-central.storage-download.googleapis.com/maven2/`) precedes `mavenCentral()` to mitigate HTTP 429 rate limits.
- **Static Analysis & Tests:** `ktlint` (`ignoreFailures = false`) and `detekt` (`config/detekt/detekt.yml`) run across `:app`, `:plugin-api`, and `:viture-beast-plugin`. Unit tests run on JUnit 5 (`useJUnitPlatform()`).
- **Release Shrinking:** R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) runs with explicit Kotlinx serializers and targeted JNI keep rules (`VitureNativeBridge`, `VitureNativeWearBridge`) rather than blanket `data.**` keeps. Native `viture_beast_jni` CMake builds apply `-fstack-protector-strong`, `-Wl,-z,relro`, and `-Wl,-z,now`.
- **CI Workflow (`.github/workflows/build-release-apk.yml`):** Triggers on `main`, `feat/**`, `fix/**`, `audit/**`, and `chore/**`, building and verifying release outputs with keystore cleanup in `if: always()`.
