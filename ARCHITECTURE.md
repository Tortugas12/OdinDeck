# OdinDeck Architecture & Invariants (`rev_45` / `v1.6.1+` on `audit/release-audit-1`)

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
  - `MainActivity` forwards `companionRuntime.mediaController` into `HandheldExternalScreenOverlay` so `CompanionMiniPlayerStrip` works identically on XR/external overlays and Thor D5.
  - `CompanionBrowsingInspector` accepts `showStandaloneChrome = false` inside `CompanionBrowsingXrDeck` so `[Apps][Dim][Off]` controls appear once in `InGameDeckTopBar`.
  - `HomeScreen` never wipes `CompanionSessionBus.focusedGame` after setting it, and publishes `activeSpotlight` on initial load; `HomeScreen` gates empty-state UI behind `LauncherViewModel.hasLoadedInitialLibrary` to prevent Frame-1 `0 Total Library` flashes.
  - `ExternalMainActivity` registers `pickDriversFolderLauncher` and wires `onPickDriversFolder` into `OdinDeckAppHost`.
- **XR Spatial 3D Focus, Plane 5 Modals & Physical 3D Exit Sync (`XrSpatialCarouselStage.kt`, `XrSpatialXmbStage.kt`, `OdinDeckShellOverlays.kt`, `QuickConsoleDrawer.kt`, `XrSessionController.kt`):**
  - Both `XrSpatialCarouselStage` and `XrSpatialXmbStage` observe `LocalStageFocusRestoreEpoch.current` so dismissing any modal or drawer restores gamepad focus immediately.
  - `SystemIconActionDialog` is hoisted inside `HostDialogOverlays` (Plane 5) alongside `QuickActionsModal` so pressing `X` on `Systems` renders identically in 2D and Spatial 3D.
  - `QuickConsoleSection.XR_CONTROLS` mounts `QuickConsoleXrSection` inside `QuickConsoleDrawer` whenever XR glasses are connected.
  - `XrSessionController` reconciles `isSession3dSbsActive` against `isExternalDisplaySbsWide` via `reconcileSession3dSbsActive(...)` and sends `SET_3D_SBS(false)` when a physical glasses button exits wide 3D back to 2D.
- **Companion Battery & Telemetry Gate (`SecondaryDisplayActivity.kt`):**
  - `DeviceTelemetryReader` polling is strictly gated on `repeatOnLifecycle(Lifecycle.State.RESUMED)` and `mode == CompanionMode.IN_GAME` (`1_000 ms` on `Telemetry` tab, `5_000 ms` on `Artwork` tab, `0 Hz` in `BROWSING`/`BLACKOUT`/`YIELDED`/`DISCONNECTED`).

---

## 2. Security Invariants (`SEC-01` – `SEC-06`)

- **Signature-Verified External Plugins (`VitureBeastPluginService.kt`, `ViturePluginSecurity.kt`, `ExternalPluginBridge.kt`, `ExternalPluginSecurity.kt`, `SettingsPluginsSection.kt`):**
  - Both `:app` and `:viture-beast-plugin` declare `signature`-level `dev.odindeck.permission.BIND_PLUGIN_HOST`.
  - Every `VitureBeastPluginService` AIDL `Stub` method enforces `requireSameSignatureCaller()` (`PackageManager.checkSignatures(Process.myUid(), Binder.getCallingUid()) == SIGNATURE_MATCH`).
  - `ExternalPluginBridge.discover()` rejects untrusted packages failing `SIGNATURE_MATCH`, and plugin UI cards are keyed by `ComponentName` (`packageName/serviceClassName`).
- **TLS & Network Security (`RomDownloadEngine.kt`, `network_security_config.xml`):**
  - `RomDownloadEngine` defaults to `standardHttpClient` and uses `@Named("lan") lanHttpClient` **only** when `trustSelfSignedCerts == true` on the RomM `ServerConfig`.
  - `network_security_config.xml` locks all public internet APIs (GitHub, RetroAchievements, SteamGridDB, ScreenScraper, IGDB/Twitch) to `cleartextTrafficPermitted="false"` with `<certificates src="system" />` only, and omits global `<certificates src="user" />`.
- **Fail-Closed Secret Storage & Scoped `FileProvider` (`SecretStore.kt`, `file_paths.xml`):**
  - `EncryptedSecretStore` **never** falls back to plaintext SharedPreferences (`odindeck_secure_fallback` is permanently deleted). On Keystore corruption, it deletes and recreates `odindeck_secure_prefs`.
  - `file_paths.xml` scopes `FileProvider` strictly to `roms/` and `share/` subdirectories (zero root `path="."`).
- **GPU Driver Path & Zip-Bomb Guards (`GpuDriverSecurity.kt`, `GpuDriverInstaller.kt`, `GpuDriverViewModel.kt`):**
  - All downloaded driver filenames are sanitized (`[A-Za-z0-9._-]`) and canonical-path verified; zip extraction streams with a hard `150 MB` uncompressed ceiling (`extractZipBounded`); privileged delete paths are validated with `isSafeDriverTargetPath`.
- **Windows Playnite Bridge Hardening (`playnite-bridge/`):**
  - Firewall rules are restricted to `-Profile Private -RemoteAddress LocalSubnet,100.64.0.0/10`.
  - `LanHttpServer` enforces RFC1918/Tailscale client IP filtering and rejects `Origin` headers and non-IP/non-`localhost` `Host` headers (blocking CSRF & DNS rebinding).
  - 6-digit pairing is closed by default, opened only via manual user action, and invalidated immediately after single use. `AllowRemoteInput` defaults to `false`, and `SharedLanToken` is DPAPI-encrypted at rest (`DataProtectionScope.CurrentUser`).

---

## 3. Data Persistence, Shizuku `UserService`, R8 & Companion Media

- **Room `version = 3` (`OdinDeckDatabase.kt`, `DatabaseModule.kt`, `Entities.kt`):** Explicit migrations (`MIGRATION_1_2`, `MIGRATION_2_3`), zero `fallbackToDestructiveMigration`, 6 composite/missing `games` indices.
- **Shizuku `UserService` AIDL (`IShizukuFileService.aidl`, `ShizukuFileUserService.kt`, `ShizukuFileServiceClient.kt`, `SaveStorageAdapter.kt`):** Remote `uid=2000` worker with `ParcelFileDescriptor` streaming (bypasses Binder's 1 MB limit) and automatic SAF `Drivers/` fallback on direct write failure.
- **R8 Full-Mode Shrinking & Native JNI Hardening (`proguard-rules.pro`, `GpuDriverModels.kt`, `CMakeLists.txt`):** Zero blanket `-keep class dev.odindeck.launcher.data.**` rules; `@Serializable` on `GpuFamily`; explicit `ListSerializer` / `MapSerializer` calls; `VitureNativeBridge` & `VitureNativeWearBridge` kept in plugin ProGuard rules; `-fstack-protector-strong`, `-Wl,-z,relro`, `-Wl,-z,now` enabled in `viture_beast_jni`.
- **Companion Media (`CompanionMediaTab.kt`, `CompanionMiniPlayerStrip.kt`):** Touch-only surfaces (`canFocus = false`), `rememberUpdatedState` inside `TouchDragProgressBar`, zero AudioFocus theft.

---

## 4. Banned Anti-Patterns, Gradle Mirror & CI Release Policy

- **Banned Anti-Patterns:** Zero `.fallbackToDestructiveMigration(...)`; zero `FLAG_NOT_FOCUSABLE` on `MainActivity` Display 0; zero `ON_DESTROY` in `Presentation.onStop()`; zero raw `java.io.File` on `/Android/data/` inside `ShizukuAdapter` or raw `byte[]` over Shizuku AIDL; zero plaintext `SecretStore` fallback; zero `FileProvider` `path="."`; zero unbounded `zis.readBytes()`; zero unguarded exported plugin services; zero 1 Hz Companion telemetry polling in `BROWSING` mode; zero blanket `-keep class dev.odindeck.launcher.data.**` ProGuard rules; zero `--refresh-dependencies` on Maven `HTTP 429`; zero `detekt`/`ktlint` suppressions (`maxIssues: 0`); zero new methods added to `LauncherViewModel.kt`, `GpuDriverInstaller.kt`, `SaveStorageAdapter.kt`, or `VitureBeastPluginService.kt`.
- **Gradle Maven Central Mirror (`settings.gradle.kts`):** Keep `maven(url = "https://maven-central.storage-download.googleapis.com/maven2/")` directly before `mavenCentral()` in both `pluginManagement` and `dependencyResolutionManagement` to prevent Cloud VM `HTTP 429` rate limits.
- **Standardized Branches & CI (`.github/workflows/build-release-apk.yml`):** Use only `main`, `feat/<slug>`, `fix/<slug>`, `audit/<slug>`, or `chore/<slug>`; CI triggers on `['main', 'feat/**', 'fix/**', 'audit/**', 'chore/**']`, runs `:app:assembleRelease` & `:viture-beast-plugin:assembleRelease` on every push/PR (verifying R8 even when signing secrets are absent), and cleans up temporary keystores in an `if: always()` step.
- **Playnite Bridge Rule:** Whenever `playnite-bridge/` is modified, rebuild in Release mode (`dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`) and update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`.
