# Changelog

All notable changes to **OdinDeck** will be documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [2.0.0] - 2026-12-17

First public release (`:app` **`v2.0.0`** / `versionCode 30`, `:viture-beast-plugin` **`v1.5.0`** / `versionCode 5`, `playnite-bridge` **`v1.0.0`**), prepared from `main` @ `2bb0a68`.

### Added
- Unified gamepad-first Android home launcher for AYN Odin 3 Pro, AYN Thor Pro, VITURE Beast XR glasses, external USB-C/HDMI displays, and Android phones (portrait and landscape).
- Local ROM (SAF), **RomM**, and **Playnite Bridge** (`v1.0.0`) library browsing, plus **RomM BIOS Manager** and **Global Quick Search (`R2` / `Ctrl+K`)**.
- 7-plane floating **XR Spatial 3D SBS** interface for `3840×1080` / `3840×1200` displays, with automatic 2D switching during Jellyfin playback and pre-launch mode restore.
- Standalone MIT-clean `:viture-beast-plugin` (`v1.5.0`, `versionCode 5`) behind signature-protected `:plugin-api` (`dev.odindeck.PLUGIN`), with optional local `vitureSdkDir` JNI hardware control.
- Companion **Media** tab, persistent mini-player strip, Quick Console **Now Playing** controls, and live playback progress ticker.
- **GPU Driver Manager** with GitHub Release ETag polling, compatibility manifest matching, Shizuku `UserService` (`uid=2000`) / Root install, and automatic SAF `Drivers/` fallback.
- 4-edge frosted-glass overlay system (**Media Card**, **Apps Drawer**, **Quick Console**, **Settings Drawer**), 4-way edge swipe gestures, and 11 built-in theme packs with visual swatch picker.
- `strings.xml` localization foundation for onboarding copy and Settings category titles, plus 6-topology display contract tests.
- Observable `EncryptedSecretStore.isUsingEphemeralFallback` flag and warning/error logging for Keystore initialization failures.

### Changed
- Decomposed `DisplayOrchestrator.kt` into focused sibling files under `core/display/` (`DisplayOrchestrator.kt`, `DisplayOrchestratorPolicies.kt`, `ExternalGameExitWatcher.kt`, `CompanionSurfaceHost.kt`, `ExternalMainHost.kt`).
- Tightened `network_security_config.xml` to pin 16 public internet API/CDN domains to HTTPS-only while retaining `<base-config cleartextTrafficPermitted="true">` (system CAs only) for user-configured LAN and Tailscale HTTP servers.
- Hardened `DisplayClassifier` for AYN Thor Pro dual-screen and 3-display routing without relying on Qualcomm `CONNECTION_TO_SINK_BUILT_IN` (`isInternalSink`) flags or hardcoded non-zero display IDs.
- Migrated `core/display/` exception handling to `runCatchingCancellable` and injected `CoroutineDispatcher` defaults into `GpuDriverViewModel`, `LauncherViewModel`, and `SettingsViewModel`.
- Refactored `XrSessionController.isLaunchPreparationInProgress` to a lock-free `AtomicInteger` reference count for overlapping launch preparations.

### Fixed
- Prevented Android 13 5-second `InputDispatcher` ANRs on AYN Thor Pro by keeping `SecondaryDisplayActivity` focusable (while `SecondaryDisplayPresentation` keeps `FLAG_NOT_FOCUSABLE`).
- Fixed `MainActivity.onDestroy()` tearing down active external-display browser sessions across config changes or background reclaim.
- Scoped `expectSbsSwitch` exit resurface logic strictly to XR-connected or SBS-wide displays so 2D monitor/TV exits do not schedule redundant Display `#0` resurface jobs.
- Restored `Ctrl+K` Global Search forwarding on `ExternalMainActivity` and Back-button dismissal (`KEYCODE_BACK`) in `consoleDialogKeys`.
- Added `2,500 ms` USB permission attach debounce in `:viture-beast-plugin` for Android 13's `USB_DEVICE_ATTACHED` trampoline dialog.

### Removed
- Removed unreachable `CompanionYieldedSurface`, `CompanionCommand.WakeFromYield`, and `wakeFromYield()`.
- Removed previously committed APKs from `releases/` and renamed Playnite Bridge release package to `releases/OdinDeckPlayniteBridge-v1.0.0.pext` (keeping `releases/playnite-bridge/`).
