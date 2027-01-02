# Changelog

All notable changes to **OdinDeck** will be documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added
- Emulator tests are skipped on pull requests that do not touch the app.
- Pull down to refresh on **All Games**, system catalogs, **Discover → Movies/TV**, and **Discover → ROMs**.
- Swipe an open drawer back toward its edge to close it.
- OdinDeck asks for a ROM folder before the first game download. Games that older versions kept in private storage move there too.
- A save conflict can be left for later with **Decide Later**.
- **Settings → System & Device** can export the settings to a file and import them again. Passwords, tokens, and folders are left out.
- **Downloads → Trash** lists ROMs deleted from the Redump Importer server. Restore them, or empty the Trash, if your account may.

### Changed
- A RomM sync that fails partway now says so and changes nothing. **Settings → RomM Server** keeps showing the reason until a sync works.
- Error messages stay on screen longer, and connection problems are explained in plain words.
- Passwords, tokens, and API keys are hidden in Settings. A button shows them while you type.
- Touch buttons that were too small are now easier to hit.
- The accent colors of the **Light** and **Famicom Classic** themes are easier to read.
- The certificate switches in Settings apply at once to a server that is already connected.
- The result of an export, import, or update check scrolls into view.
- Most labels can now be translated.
- PC games start through the client chosen in **Settings → Remote Play**: Artemis, Artemis-Dual-Screen, Artemide, Nightjar, DELOS, Starwire, or Moonlight. **Auto** picks an installed one.

### Fixed
- The floating dock now appears on the companion screen while browsing with OdinDeck on an external display, and no longer covers the in-game companion controls.
- Turning off **Remote Play** now also turns off **PC Streaming**: its games, system folder, sync, and Menu drawer controls.
- Swiping left or right inside a console folder now switches tabs.
- Pressing the D-pad or stick right after **L1** or **R1** no longer jumps back to the previous tab. The press now counts for the new one.
- A RomM server error during a sync no longer empties the library.
- A ROM folder that can't be read (SD card removed, access revoked) no longer counts as an empty one, so its games stay in the library.
- Playnite games stay when only Apollo can be reached.
- Server saves are backed up before they are replaced, and a save conflict no longer disappears before it is resolved.
- Titles and summaries edited by hand, scraped details, playtime, and favorites set during a sync now survive the sync.
- Pressing **Play** on a game downloaded without a ROM folder no longer crashes the app.
- Downloads cut off by a force stop or a crash continue the next time OdinDeck opens.
- A download that lost its connection tries again within a minute or two while OdinDeck is open, instead of waiting until Android allows it.
- Android no longer closes OdinDeck when a download picks up again after the app was killed.
- A PC game that cannot be streamed now says why, and no longer starts or installs anything on the PC first.
- Servers with a self-signed certificate work again on networks that give the PC a name of its own, such as `gaming-pc.fritz.box`.
- Buttons pressed while a pop-up is still opening no longer act on the screen behind it, which could freeze the app for a few seconds.
- Letters no longer go missing when you type quickly into a search or filter field.
- A local film saved as `Film Name (2018)/movie.mp4` is listed under the name of its folder.
- If a choice in a save conflict fails, the question itself now says why.
- OdinDeck now explains that storage is full instead of crashing at launch.
- Memory use no longer climbs during long sessions until the app closes, and an idle list no longer keeps the processor busy.
- Unplugging an external display now frees the memory its screen used.
- A save that the RomM server could not accept because it was busy or failing is uploaded at the next sync instead of being dropped.
- A ROM folder that can't be read during **Sync** is now reported.
- The setup guide names the right buttons for filtering (**Y**) and Global Search (**L1 + R1**).
- Opening **Settings → Jellyfin Media** or **System & Device** on some external displays no longer crashes the app.
- OdinDeck no longer crashes on external displays that don't let apps start their own screens.
- Messages at the bottom of the screen are no longer hidden behind the dock.
- A list pulled past its end no longer keeps the processor busy afterwards.
- Screen readers now announce switches as switches, and whether they are on.
- Screen readers now read the name and contents of text fields.
- Home, **Downloads**, and the dock on a phone now fit large text.
- Home no longer says "Ready to play" about a game that still has to be downloaded.
- **Recenter Anchor** now works from the companion screen.
- The Audio card shows its hints in full.
- The highlight of a selected or pressed item follows its rounded corners.
- Screen readers no longer read the screen behind an open panel.
- A wrong Jellyfin password is now reported as one.
- The Jellyfin Quick Connect code now appears next to its button instead of out of sight at the top of the page.
- Typing on a physical keyboard now works while the on-screen keyboard is open, and no longer loses letters. **Enter** then finishes the text.
- Opening a text field that already has text now puts the cursor behind it instead of in front, and letters typed while the field opens keep their order.
- **Enter** on a physical keyboard no longer adds a `q` when you typed into a field before the on-screen keyboard was open, or only deleted text.
- Exported diagnostics leave out server addresses, tokens, and file paths.
- A download that Android stopped before it began no longer stays stuck until OdinDeck is restarted.
- An unfinished list item can no longer hold on to memory after another app covers OdinDeck.
- Play time from games played offline now reaches RomM at the next sync.
- Fetched game details no longer replace a developer, publisher, year, genre, or logo you entered by hand.
- Movies that sit in their own folder inside the Movies folder are found.
- Search results stay visible above the on-screen keyboard on a phone held sideways.
- TalkBack reads the − and + buttons as what they change.

## [2.1.0] - 2026-12-29

`:app` **`v2.1.0`** / `versionCode 31`. `:viture-beast-plugin` (**`v1.5.0`** / `versionCode 5`) and `playnite-bridge` (**`v1.0.0`**) are unchanged since `v2.0.0`.

### Changed
- **License:** Relicensed `OdinDeck` going forward under the **GNU General Public License v3.0 (`GPL-3.0-only`)**; replaced `LICENSE` with the official GPLv3 text and updated `README.md` / `ARCHITECTURE.md`.
- **Docs & CI hygiene:** Aligned remaining `OdinDeckPlayniteBridge` references to `v1.0.0` across `README.md`, `ARCHITECTURE.md`, and `CHANGELOG.md`; added weekly Dependabot updates (Gradle + GitHub Actions); added `concurrency` cancellation to `build-release-apk.yml`.

### Added
- **Console setup & library (PR #50):**
  - Rebuilt first-run onboarding as a 6-step wizard: controller layout, theme & density, default Home, ROM & BIOS storage, connected services, and a controls tour.
  - Added a gamepad on-screen keyboard that slides up from the bottom of the screen.
  - Added **List / Detail** and **Coverflow** library layouts.
  - Added game metadata editing, richer game details (logo, screenshots, developer, publisher, genres, rating), and achievement badges.
  - Added a per-game emulator override dialog with RetroArch core suggestions.
  - Added weekly activity and recent sessions to the stats dashboard, backed by recorded play sessions.
  - Added offline BIOS checksum verification and background music playback for custom theme packs that include a track, and extended artwork scraping to fetch game metadata.
  - Added a performance HUD, audio output switcher, and refresh-rate control to **Quick Console**.
  - Added settings export (secrets excluded), diagnostics export, and a manual **Check for Updates** action that reads GitHub Releases.
- **Jellyfin player & offline storage (PR #50):** Added skip-segment prompts, an **Up Next** card, playback speed and aspect controls, external subtitle support, full-catalog paging, an offline storage cap, and optional deletion of watched episodes.
- **Seerr & downloads (PR #50):** Added request-status notifications, 4K requests, and a Wi-Fi-only option for ROM downloads.
- **Redump Importer (PR #25):** Added the optional `redump-importer` downloads hub.
- **Jellyfin LAN / Tailscale routing:** Added separate LAN and Tailscale server URLs with automatic failover.
- **Media & emulator controls (PR #27):** Added full-page media details with a live Companion Screen, unified `A` = Play / `X` = Details, **Delete Local File**, **Start Over**, and a default emulator selector per system.
- **UI & Navigation Overhaul (`UI/Nav-Update`):**
  - Added unified floating **`DockedSubBar`** beneath `ConsoleHudBar` for sub-tabs (`L2`/`R2`, automatically hiding trigger keycaps when only a single sub-tab is visible) and simplified system catalog breadcrumbs (showing the selected system directly).
  - Added adaptive **`FilterPopupOverlay`** for Library, Media, and Discover: pressing `Y` focuses the inline filter bar when at the top of a screen or opens a focused popup overlay when scrolled (including XR 3D SBS stages).
  - Added local-media-aware **Media** visibility: turning off Jellyfin hides the **Media** tab unless detected local videos exist, in which case only populated local sub-tabs (**Movies** and/or **TV Shows**) are shown.
  - Added parent-gated **Discover** & **Downloads** visibility: `Discover → Movies/TV` requires both **Jellyfin + Seerr**, `Discover → ROMs` requires both **RomM + Redump Importer**, `Discover` hides when neither is active, `Downloads` hides when RomM + Jellyfin (+ add-ons) are all off, and `Device Downloads` hides or filters rows by enabled service.
  - Added **Discover** as a selectable **Default Startup Tab** option in **Settings → System & Device** when active.
- **Seerr (Jellyseerr / Overseerr) & Media Discovery (`Discover` Tab):**
  - Added full Seerr API v1 integration (`data/seerr/`, `ui/discover/`, `PluginId.SEERR`) with LAN + Tailscale URLs, `Auto / LAN / Tailscale` routing mode, `X-Api-Key` authentication in encrypted `SecretStore`, LAN-scoped self-signed TLS option, and 403 non-wipe credential guard.
  - Consolidated discovery settings under their parent service pages (**Seerr** inside **Settings → Jellyfin Media**, **Redump Importer** inside **Settings → RomM Server**; removed standalone **Media Discovery** category) with non-destructive enable toggles that preserve saved credentials and URLs when switched off.
  - Added conditional top-level **Discover** tab (`Home → All Games → Systems → Streaming → Media → Discover → Downloads`, hidden when neither service is enabled and configured) with a single-tier sub-tab bar: **Movies/TV** (curated browse shelves + `Y` search/filter grid + item detail sheet + season picker including `PARTIALLY_AVAILABLE` seasons missing episodes), **ROMs** (migrated from `Downloads → Browse`), and unified **Requests** combining live-polling Redump Importer ROM downloads/queue with Seerr movie & TV requests (defaulting to `Active` filter + admin `Approve / Decline / Cancel`).
  - Added **Jellyfin Library Cross-Linking** (`ProviderIds` / `tmdbId` matching) so titles already in Jellyfin offer direct **Open in Media** from `SeerrDetailSheet`.
  - Added **Unified `Downloads → qBittorrent`** merging active Seerr downloads (including missing-episode partial TV downloads) alongside Redump Importer qBittorrent transfers and seeding.
  - Added dedicated **XR Spatial 3D SBS XMB Stage (`SpatialDiscoverStage`)** for the **Discover** tab (`3840×1080`), matching **All Games**, **Systems**, and **Media (Jellyfin)** with floating 3D poster & list ribbons, `HUD_ANCHOR` pills, and `SbsDepthPlane.OVERLAY` filter bars and detail sheets.
  - Added [docs/integrations/seerr.md](docs/integrations/seerr.md) and updated `README.md`, `ARCHITECTURE.md`, and integration guides (`redump-importer.md`, `jellyfin.md`, `viture-beast-xr.md`).
- **Jellyfin offline downloads & Device Downloads hub** (`rev_75`–`rev_89`, merged in PR #26): background UIDT `JobService`, HTTP Range pause/resume, per-item speed/ETA telemetry, anchored stats banner, local media detail delete action, and dual-screen `ExternalMainActivity` fallback D-pad/trigger support.

### Fixed
- **SD card & large downloads (PR #27):** Paced SD card writes, removed partial files after a cancelled or failed transfer, limited RomM and Jellyfin to one active download each, and kept transfers running through device sleep.
- **Displays, focus & idle redraws (PR #27):** Fixed Companion Screen rendering and launch handling, 3-display and XR detection, dialog and drawer focus, and a continuous redraw on **All Games** while idle.
- **UI/Nav Audit Fixes:** Fixed compact portrait `RedumpBrowseTabContent` layout crash, unlocked all JUnit 4 test suites via `junit-vintage-engine`, unified poster card sizing across `Media` (`Discover` / `Movies` / `TV Shows`), cleared library search text on `All Games` ↔ `Systems` / system-catalog navigation while preserving sort and quick filters, prevented empty `Media` filter bars from clipping beneath `DockedSubBar`, fixed `FilterPopupOverlay` scrim opacity and focus clamping, widened the HUD `TabStrip` so `Streaming` renders unclipped, and fixed `scripts/xr-sim.ps1 -Mode off`.
- **Auto-clearing toast/snackbar banners:** All host toast notifications (Launcher, Settings, Redump Importer, Seerr) now auto-clear cleanly after 4 seconds and dismiss across all banner sources when **Dismiss** is pressed.
- **Settings drawer bottom padding:** Added generous bottom padding to both the Settings category rail and submenu scroll containers so the last setting item never sits flush against the bottom edge.
- **TLS host scoping (`rev_90`):** Replaced blind trust-all `LanPermissiveTrustManager` with `LanScopedTrustManager` scoped to verified LAN/local/Tailscale hosts, delegating public hosts to the platform default `X509TrustManager` and blocking cross-host HTTPS redirects from LAN to non-LAN hosts.
- **Jellyfin HTTP `416` handling (`rev_90`):** Reused `RomDownloadEngine` `Content-Range` helpers to finalize only when `existingBytes == serverTotalBytes > 0`, otherwise deleting stale `.part` data and retrying once from byte `0`.
- **Transient download retries (`rev_90`):** Marked transient network/HTTP errors (`408`, `429`, `5xx`, `IOException`) as `QUEUED` with bounded `JobService` retries (`MAX_JELLYFIN_TRANSIENT_RETRIES = 3`).
- **Storage cleanup & SAF warnings (`rev_90`):** Verified internal fallback copy size before deleting `.part` files (`copyPartFileAndCleanup`), logged non-silent warnings when SAF export falls back to internal storage, and replaced hardcoded `"2.0.0"` auth header versions with `BuildConfig.VERSION_NAME`.
- **`SecretStore` safety (`rev_90`):** Removed destructive `deletePrefs` wipe on first Keystore init failure so initialization retries once without deleting credentials.
- **Archive extraction bounds (`rev_90`):** Enforced entry-count, cumulative uncompressed byte, and compression ratio ceilings for `.zip` and `.7z` extraction, deleting partial output on breach.
- **Player client reuse & docs alignment (`rev_90`):** Reused a shared lazy `OkHttpClient` in `JellyfinPlayerOverlay`, aligned `OdinDeckPlayniteBridge-v1.0.0.pext` and `dev.odindeck.launcher.permission.BIND_PLUGIN_HOST` references, and updated `ARCHITECTURE.md`.

## [2.0.0] - 2026-12-17

First public release (`:app` **`v2.0.0`** / `versionCode 30`, `:viture-beast-plugin` **`v1.5.0`** / `versionCode 5`, `playnite-bridge` **`v1.0.0`**), prepared from `main` @ `2bb0a68`.

### Added
- Unified gamepad-first Android home launcher for AYN Odin 3 Pro, AYN Thor Pro, VITURE Beast XR glasses, external USB-C/HDMI displays, and Android phones (portrait and landscape).
- Local ROM (SAF), **RomM**, and **Playnite Bridge** (`v1.0.0`) library browsing, plus **RomM BIOS Manager** and **Global Quick Search (`R2` / `Ctrl+K`)**.
- 7-plane floating **XR Spatial 3D SBS** interface for `3840×1080` / `3840×1200` displays, with automatic 2D switching during Jellyfin playback and pre-launch mode restore.
- Standalone SDK-free `:viture-beast-plugin` (`v1.5.0`, `versionCode 5`) behind signature-protected `:plugin-api` (`dev.odindeck.PLUGIN`), with optional local `vitureSdkDir` JNI hardware control.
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
- Removed previously committed APKs from `releases/` and standardized Playnite Bridge release packaging for `v1.0.0` (`playnite-bridge/extension.yaml` and `releases/playnite-bridge/`).
