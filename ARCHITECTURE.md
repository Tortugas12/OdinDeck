# OdinDeck Architecture & Invariants (`rev_06` / v0.7.0)

`OdinDeck` (`dev.odindeck.launcher`, debug app ID `dev.odindeck.launcher.debug` labeled `"OdinDeck Debug"`) is an Android 15 handheld gaming launcher designed for the AYN Odin 3 Pro (16:9 landscape, 120Hz) with gamepad-first navigation, least-privilege SAF storage, RomM + Local ROM + Playnite/Apollo PC streaming libraries, Tailscale dual-endpoint routing, built-in streaming service launchers, a 4-source artwork scraper pipeline, and deterministic UI state machines.

---

## 1. Navigation, Cold-Start Readiness & Back Hierarchy

### Cold-Start Preferences Readiness Gate (`SettingsViewModel` + `OdinDeckAppHost`)
- `SettingsViewModel` exposes `preferencesLoaded: StateFlow<Boolean>` backed by a nullable `StateFlow<LauncherPreferences?>` (`initialValue = null`).
- `OdinDeckAppHost` renders only a clean themed background `Surface` until `preferencesLoaded == true`, then initializes `navState` directly from the persisted `onboardingCompleted` and `defaultStartupTab` values — eliminating any cold-start Onboarding flash.

### `AnimatedContent` Target Capture (`OdinDeckAppHost`)
- `OdinDeckShell` passes `targetState = navState` with `contentKey = { it.screenKey }` into `AnimatedContent`, and renders `ConsoleScreenStage(state = state.copy(navState = stageNavState), ...)` from the lambda's `stageNavState` parameter (never ignoring `targetState` with `_ ->`), preventing exiting and entering screens from double-mounting or racing focus.

### Pinned `L1` / `R1` Top HUD Bar (`ConsoleHudBar`)
- Located in `ui/components/ConsoleHudBar.kt`.
- `HudShoulderChip("L1")` and `HudShoulderChip("R1")` are pinned *outside* the horizontally scrollable tab strip (`Modifier.weight(1f, fill = false).horizontalScroll(...)`) with tightened outer horizontal padding (`14.dp`), an explicit `8.dp` spacer before `SystemStatusCluster`, and `7.dp` status spacing so all 7 tabs, `L1`/`R1`, the emerald `TS` badge, and system status icons never overlap on 16:9 landscape.

### Tab-Isolated Navigation (`ConsoleNavReducer`)
- Located in `ui/ConsoleNavState.kt`.
- Every top-level `ConsoleTab` (`HOME`, `ALL_GAMES`, `SYSTEMS`, `STREAMING`, `APPS`, `BIOS`, `DOWNLOADS`) owns an isolated backstack inside `ConsoleNavState.tabStacks`.
- Switching tabs via `L1` / `R1` or HUD pills **never** stacks one tab onto another.
- Pressing `B` / Back at any tab root is a strict no-op (`BackEffect.CONSUMED_AT_TAB_ROOT`) and never jumps back to Home.
- `OdinDeckSideEffects` wraps `shellState`, `focusState`, `prefs`, and `onBack` in `rememberUpdatedState` so `LaunchedEffect(gamepadActions)` always evaluates live `settingsFocusState` and `filterEditingFieldKey`.

### 10-Page Settings, Multi-Item `LazyColumn` & 3-Level Back Hierarchy (`SettingsFocusReducer`)
- Located in `ui/settings/SettingsFocusState.kt`, `ui/settings/SettingsScreen.kt`, `ui/settings/SettingsIntegrationSections.kt`, and `ui/settings/SettingsSystemSections.kt`.
- Settings is organized into **10 dedicated pages** (`ConsoleNavState.SETTINGS_SECTIONS`):
  `ROMM` (`RomM Server`), `STORAGE` (`Storage & Library`), `PC_STREAMING` (`PC Streaming`), `STREAMING_SERVICES` (`Streaming Services`), `TAILSCALE` (`Tailscale VPN`), `EMULATORS` (`Emulators`), `SCRAPERS` (`Artwork Scrapers`), `RETROACHIEVEMENTS` (`RetroAchievements`), `APPEARANCE` (`Appearance & Audio`), and `SYSTEM` (`System & Device`, including **Open Android Device Settings** via `Settings.ACTION_SETTINGS` and `BuildConfig.VERSION_NAME`).
- `SettingsFocusState.DEFAULT_CATEGORY = "ROMM"`, with legacy aliases `"ROMM_BIOS"` → `"ROMM"` and `"SCRAPERS_RA"` → `"SCRAPERS"` normalized in both `SettingsFocusReducer` and `ConsoleNavReducer`.
- Settings is split into two explicit `focusGroup()` zones:
  - `SettingsFocusZone.CATEGORY_RAIL` — left navigation rail with per-category `FocusRequester` map, `railListState`, and live emerald/muted status dots for `ROMM`, `PC_STREAMING`, `TAILSCALE`, `SCRAPERS`, and `RETROACHIEVEMENTS`. Before requesting focus on `selected`, `SettingsCategoryRail` calls `railListState.scrollToItem(selectedIndex)` so off-screen categories are always composed and visible.
  - `SettingsFocusZone.DETAIL_PANE` — right **multi-item `LazyColumn`** (`detailListState` + `ConsoleScreenChrome.ListContentPadding` + `focusGroup()`) where each header, text field, toggle row, stepper, button row, and service/emulator item is an individual `LazyListScope.item(key = ...)` so Compose `BeyondBoundsLayout` scrolls smoothly with D-pad Up/Down from top to bottom of every page.
- **Hoisted Form State Invariant**: All mutable Settings form holders (`RommFormState`, `PcStreamingFormState`, `ScraperFormState`, `RaFormState`) are held in `rememberSettingsFormStates(data)` *above* the `LazyColumn` inside `SettingsDetailScrollPane`, guaranteeing that scrolling inputs off-screen and recycling them never clears unsaved text.
- **Zone-Locked Rail Focus & Non-Hijacking Right-Pane Taps**: `SettingsCategoryRail` and every rail item apply `Modifier.focusProperties { canFocus = isRailZoneActive }`, and `onPreviewFocus` is guarded by `focused && isRailZoneActive`. `SettingsFocusState.focusFirstDetailControl` is set `true` only by `onCategoryActivated` (and consumed after `detailListState.scrollToItem(0)` + `detailFirstFocus.requestFocus()`).
- Both `GamepadAction.BACK` (`B`) and Android `BackHandler` route through `SettingsFocusReducer.onBack`:
  1. **Level 1 (`editingFieldKey != null`)** → closes the IME, deselects the field (`CLOSED_KEYBOARD_AND_DESELECTED_FIELD`), and restores the focus ring to that field's outer container.
  2. **Level 2 (`zone == DETAIL_PANE`)** → returns focus to the active category in `CATEGORY_RAIL` (`RETURNED_TO_CATEGORY_RAIL`).
  3. **Level 3 (`zone == CATEGORY_RAIL`)** → exits Settings (`EXIT_SETTINGS`) and restores the exact prior tab, focused item/control, and scroll offset.
- `UnifiedFilterBar` follows the same gated IME contract: pressing `B` while editing the search `ConsoleTextField` closes the keyboard & deselects the search field first; a second `B` closes the filter bar.

---

## 2. Universal Focus Outline, Focus-Safe Padding & Banned Anti-Patterns

### Shared Controls (`ConsoleControls.kt`)
- Located in `ui/components/ConsoleControls.kt`.
- Every focusable interactive control across every screen, modal, and onboarding view MUST render the identical `consoleFocusRing` gradient outline (`2.5.dp`, `Brush.linearGradient(primary, secondary)`) used by game and system tiles.
- Standard primitives:
  - `ConsoleButton`, `ConsoleTonalButton`, `ConsoleOutlinedButton`, `ConsoleTextButton`
  - `ConsoleSelectableButton(selected: Boolean, ...)` — single stable `Button` composable that only swaps `ButtonDefaults.buttonColors` on selection changes so Compose never unmounts/remounts the focused node when toggling Themes, Startup Tab, or Tailscale Routing Mode.
  - `ConsoleFilterChip`
  - `ConsoleToggleRow` (outer `Box.consoleClickable` wrapping a purely visual `Surface`; inner `Switch` uses `focusProperties { canFocus = false }`)
  - `ConsoleStepperRow` (gamepad `-` / `+` buttons with focus rings)
  - `ConsoleTextField` — symmetric two-phase focus handoff (`overlayMounted` + `textFieldCanFocus`): entering edit mode enables `OutlinedTextField` focus and requests IME before releasing the browse overlay; exiting edit mode re-mounts the browse overlay and transfers focus back before disabling the text field, preventing dropped focus or prematurely dismissed keyboards.

### Bounded-Height Scroll Guard & Focus-Safe Viewport Padding (`ConsoleScreenChrome.kt`)
- Located in `ui/components/ConsoleScreenChrome.kt`.
- **Bounded-Height Scroll Guard**: Never attach unconditional `Modifier.verticalScroll` inside reusable cards. `ConsoleEmptyStateCard` uses `BoxWithConstraints` and enables `Modifier.verticalScroll(rememberScrollState())` **only** when `shouldEnableEmptyStateScroll(constraints.hasBoundedHeight, scrollable)` is `true` (and `HomeScreen`'s `LazyColumn` explicitly passes `scrollable = false, fillViewport = false`), mathematically preventing Compose `Constraints.Infinity` crash loops.
- Focus-scaled tiles (`1.045f`–`1.06f` + `2.5.dp` ring) require viewport breathing room inside `LazyVerticalGrid`, `LazyColumn`, and `LazyRow`:
  - `GridContentPadding = PaddingValues(top = 8.dp, bottom = 24.dp, start = 6.dp, end = 6.dp)` — used by all `LazyVerticalGrid` screens (`AndroidAppsScreen`, `SystemLibraryScreen`, `SystemsScreen`, `StreamingScreen`).
  - `ListContentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp)` — used by `LazyColumn` screens (`BiosBrowserScreen`, `DownloadQueueScreen`, `GameDetailSheet`, `SettingsCategoryRail`, `SettingsDetailScrollPane`).
  - `RowContentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)` — used by horizontal focusable `LazyRow` carousels and chip rows (`HomeScreen`, `AndroidAppsScreen`, `BiosBrowserScreen`, `GameDetailSheet`, `StreamingScreen`).
- `HomeScreen` invokes `listState.animateScrollToItem(0, 0)` whenever either Spotlight button gains focus so scrolling up to Spotlight always reveals the full banner (title, badges, buttons).

### Banned Anti-Patterns (Enforced by CI / Static Audit)
- **Banned**: Attaching `.consoleClickable(...)` directly to Material3's non-clickable `Surface(...)` overload (breaks D-pad directional focus traversal because non-clickable `Surface` sets `isContainer = true` + `pointerInput`). Every focusable card, tile, or row MUST use an outer `Box` or `Column` carrying `.consoleClickable(...)` (and `.graphicsLayer` if scaled) wrapping a purely visual `Surface`.
- **Banned**: Wrapping `SettingsDetailScrollPane` in a single-item `LazyColumn` or a plain `Column(verticalScroll)` (traps D-pad traversal) or keeping form `remember` state inside recycled `LazyColumn` items.
- **Banned**: Unconditional `Modifier.verticalScroll` inside reusable cards or any component that may be placed inside a `LazyColumn` (causes fatal infinite-height measurement crash).
- **Banned**: Ignoring `AnimatedContent`'s `targetState` lambda parameter (`{ _ -> ... }`).
- **Banned**: Raw focusable Material3 `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`, `FilterChip`, `Switch`, or `OutlinedTextField` outside `ConsoleControls.kt` (only touch-only header/row badges explicitly marked `Modifier.focusProperties { canFocus = false }` are exempt).
- **Banned**: Swapping composable types (`if (selected) ConsoleButton else ConsoleTonalButton`) for stateful toggle buttons — always use `ConsoleSelectableButton`.
- **Banned**: Using zero-top/zero-side `ListBottomPadding` on any focusable `LazyVerticalGrid` or `LazyColumn`.
- **Banned**: Clearing `focusedGame` / `focusedPlatform` / `focusedApp` when closing Settings (breaks cursor/context restoration and dynamic console theming).
- **Banned**: Logging or persisting raw credentialed ScreenScraper URLs.
- **Banned**: Requesting `MANAGE_EXTERNAL_STORAGE` or mutating system/lock-screen wallpaper before launching emulators.

---

## 3. Focus & Scroll Restoration (`FocusMemoryStore`)

- Located in `ui/input/InitialFocusHelper.kt` and provided via `LocalFocusMemoryStore`.
- Every tab persists both `lastFocusedItemId` and `(firstVisibleItemIndex, firstVisibleItemScrollOffset)`:
  - `HomeScreen` (`"tab:HOME"`) — restores spotlight buttons, Sync button, favorite/recent game tiles, or pinned apps plus `LazyColumn` scroll offset.
  - `SystemLibraryScreen` (`"tab:ALL_GAMES"` and `"system:<platformId>"`) — restores exact game tile and grid scroll offset.
  - `SystemsScreen` (`"tab:SYSTEMS"`) — restores exact canonical system tile and grid scroll offset.
  - `StreamingScreen` (`"tab:STREAMING"`) — restores focus across both streaming service tiles (`"svc:<id>"`) and PC game tiles (`game.id`) plus grid scroll offset.
  - `AndroidAppsScreen` (`"tab:APPS"`) — restores exact app tile and grid scroll offset.
  - `BiosBrowserScreen` (`"tab:BIOS"`) — restores exact BIOS row and `LazyColumn` scroll offset.
  - `DownloadQueueScreen` (`"tab:DOWNLOADS"`) — restores exact download task card and `LazyColumn` scroll offset.

---

## 4. Tailscale Integration & Dual-Endpoint Auto-Fallback

- **`core/network/TailscaleManager.kt`**:
  - Detects the official Tailscale Android app (`com.tailscale.ipn`), tracks active `TRANSPORT_VPN` interfaces with IPv4 addresses in Tailscale's CGNAT range (`100.64.0.0/10`) via `ConnectivityManager.NetworkCallback`, exposes `observeStatus(): Flow<TailscaleStatus>`, and explicitly targets `com.tailscale.ipn.IPNReceiver` via `setClassName(...)` on `CONNECT_VPN` / `DISCONNECT_VPN` broadcasts (with `buildOpenAppIntent()` available as an Android 15 background-kill fallback).
- **`core/network/EndpointResolver.kt`**:
  - Pure deterministic `resolveOrderedEndpoints(lanEndpoint, tailscaleEndpoint, isTailscaleConnected, mode, isOnWifi)` supporting `TailscaleRoutingMode` (`AUTO`, `PREFER_LAN`, `FORCE_TAILSCALE`), persisted in `LauncherPreferences.tailscaleRoutingMode`.
  - Validates CGNAT `100.64.0.0/10` IPs and MagicDNS `*.ts.net` hostnames; `TlsHelper.buildProbeUrls` probes `http://` first for `100.64.0.0/10` IPs and `https://` first for `*.ts.net`.
- **Zero-Migration Persistence**:
  - Optional Tailscale URLs/hosts for `romm`, `apollo`, and `playnite` are stored inside existing `ServerConfigEntity.extraJson` payloads, keeping Room DB cleanly at `version = 1` with zero schema migration risk.
  - `RommAuthManager`, `RommSyncRepository`, `ApolloAdminClient`, and `PlayniteBridgeClient` automatically fall back across ordered LAN/Tailscale candidate endpoints on network failure.
- **Settings & HUD**:
  - Dedicated **Settings → Tailscale VPN** page with live status, Connect/Disconnect/Open controls, and Endpoint Routing Mode selector.
  - `ConsoleHudBar` renders a compact emerald `TS` indicator badge whenever Tailscale is connected; `StreamingScreen` surfaces `Tailscale Active` / `LAN` in its subtitle.

---

## 5. Unified Scrollable Streaming Tab, PC Easy Setup & Apollo Auto-Detection

- **Unified Scrollable `StreamingScreen.kt`**:
  - Renders a compact `ConsoleTabHeader` (and optional `UnifiedFilterBar`) above **one** vertically scrollable `LazyVerticalGrid` (`Modifier.weight(1f).fillMaxSize()`, `ConsoleScreenChrome.GridContentPadding`, `FocusMemoryStore("tab:STREAMING")`):
    1. `item(key = "streaming_services", span = { GridItemSpan(maxLineSpan) })`: `StreamingServicesShelf` rendered as sleek `108.dp` square vertical tiles (`RowContentPadding`); focusing any tile triggers `gridState.animateScrollToItem(0, 0)` so scrolling back up always reveals the top shelf.
    2. `item(key = "pc_streaming_header", span = { GridItemSpan(maxLineSpan) })`: **"PC Streaming (Apollo + Playnite)"** section header with live connection badge (`Host Online`, `Apollo Only`, `Not Configured`, or `Offline`), active route (`Tailscale Active` / `LAN`), and installed/total game count.
    3. PC game tiles (`itemsIndexed` directly inside the same `LazyVerticalGrid`, zero nested scrolling) or full-width `ConsoleEmptyStateCard` (`scrollable = false, fillViewport = false, heightIn(min = 200.dp)`).
- **Streaming Services (`StreamingServicesRegistry`)**:
  - Built-in services: **PXPlay**, **XBXPlay**, **Xbox Cloud** (with web fallback `https://www.xbox.com/play`), and **Steam Link**, filtered via `filterVisibleForStreamingTab` and refreshed on app resume.
- **Playnite Bridge Easy Setup (`playnite-bridge/` + `data/pc/PcDiscoveryClient.kt`)**:
  - **UDP LAN Discovery (`LanDiscoveryResponder.cs`, port `47996`)**: responds to `"ODINDECK_DISCOVER_V1"` with `{hostName, lanIp, tailscaleIp, port}` (never broadcasts tokens/secrets).
  - **6-Digit Pairing (`POST /api/v1/pair`)**: time-limited (10 min) and rate-limited (5 failed attempts) endpoint returning `SharedLanToken`, LAN IP, Tailscale CGNAT IP (`100.64.0.0/10`), MAC address, port, and host name.
  - **1-Click Windows Firewall Helper (`SettingsView.xaml`)**: opens inbound TCP `47995` & UDP `47996` with **`-Profile Any`** so both Home LAN and Tailscale virtual adapters work without manual rule edits.
  - **Android `PcDiscoveryClient` & `PcStreamingFacade`**: wired into **Settings → PC Streaming** with **Discover PC on LAN**, **6-Digit Pairing Code** + **Pair PC**, and **Test PC Connection** (live Playnite + Apollo status pills).
- **Apollo Auto-Detection & Apollo-Only Fallback (`ApolloAdminClient.kt` + `GameLaunchCoordinator.kt`)**:
  - `ApolloAdminClient.autoDetectUuids(apps)` automatically detects `steamBigPictureAppUuid` and `playniteFullscreenAppUuid` plus `hostUuid`/`hostName` whenever `fetchApps()` succeeds, persisting them into `ApolloExtraConfig` while preserving explicit non-blank overrides.
  - `GameLaunchCoordinator.syncPcLibrary()` tries Playnite Bridge first, falls back to upserting Apollo apps (`pcSourceStore = "Apollo"`) with diagnostic context if Playnite Bridge is unreachable while Apollo is configured, and surfaces unwrapped errors via `LauncherViewModel.syncAllLibraries()` and `syncAllLibraries(pcOnly = true)` whenever PC Streaming is configured.

---

## 6. 4-Source Artwork Scraper Pipeline, Live Key Verification & Full-Library Scrape

- Located in `data/scraper/ArtworkScraperRepository.kt` and `data/scraper/ScraperProviders.kt`, configured in **Settings → Artwork Scrapers** and **Settings → RetroAchievements**, and gated per-source by `LauncherPreferences.enabledScraperIds`:
  1. **SteamGridDB API v2**: 1:1 square covers (`512x512`/`1024x1024`) + widescreen heroes (`250ms` pacing, `429`/`5xx` exponential backoff).
  2. **ScreenScraper API v2**: queries `jeuInfos.php` when all 4 credentials (`KEY_SS_USER`, `KEY_SS_PASSWORD`, `KEY_SS_DEV_ID`, `KEY_SS_DEV_PASSWORD`) are saved; downloads volatile credentialed media directly to `filesDir/custom_art/` and persists only local file paths.
  3. **IGDB API v4 via Twitch OAuth2**: exchanges `KEY_IGDB_CLIENT_ID` + `KEY_IGDB_CLIENT_SECRET` at `id.twitch.tv/oauth2/token` (cached until expiry), queries `/v4/games`.
  4. **Libretro Thumbnails (28 Canonical Systems)**: zero-key fallback covering all 28 canonical platforms.
- **Live Key Verification (`SettingsViewModel`)**:
  - `verifySteamGridDb`, `verifyScreenScraper`, `verifyIgdb`, and `RetroAchievementsRepository.fetchUserProfile()` run automatically upon saving keys and via **`Test Connections`**, populating `scraperConnectionStates` status badges and notification banners.
- **Cancellable Full-Library Artwork Scrape (`ArtworkScraperRepository.scrapeLibrary` + `LauncherViewModel`)**:
  - Exposed in **Settings → Artwork Scrapers** via **`Scrape Missing Artwork`**, **`Re-Scrape Entire Library`**, live `LinearProgressIndicator` (`LibraryScrapeProgress`), and **`Cancel Scrape`** (cooperative `ensureActive()` cancellation + `300ms` pacing).
- **Game & System Entry Points**:
  - **Game Detail (`GameDetailSheet.kt`)**: **Scrape Cover**, **Scrape Hero**, **Auto-Scrape**, and **Scrape `<Platform>` System**, plus source-badged candidate picker.
  - **Whole-Console Batch Scrape (`scrapeMissingForPlatform`)**: triggered from Game Detail, **System Catalog** header, or **Systems** `X` options dialog.

---

## 7. Canonical Platform Unification (`PlatformCanonicalizer`)

- Located in `core/model/PlatformCanonicalizer.kt`.
- Single source of truth for all 28 canonical console slugs, alias mappings (e.g., `gc`/`ngc`/`gamecube` → `ngc`; `ds`/`nds` → `nds`; `3ds`/`n3ds` → `3ds`; `ps`/`ps1`/`psx` → `psx`; `vita`/`psvita` → `psvita`; `md`/`megadrive`/`genesis` → `genesis`), and formal display names/abbreviations.
- **Database pruning**: Both `RommSyncRepository.syncFullCatalog()` and `LocalRomScanner.scanBaseRomFolder()` call `PlatformDao.pruneMissingBySource(...)` and preserve existing `customIconPath` values across re-syncs.
- **Canonical view merging**:
  - `LauncherViewModel.platforms` combines `PlatformDao.observeAll()` and `GameDao.observeAllVisible()` through `PlatformCanonicalizer.mergePlatforms(...)`, collapsing duplicate folders and overlapping sources into one unified `canonical_<slug>` system with deduplicated counts.
  - `LauncherViewModel.filteredPlatformGames` resolves canonical and legacy platform IDs through `PlatformCanonicalizer.mergeGamesForCanonicalPlatform(...)`, deduplicating by normalized title while preferring installed entries with a `localPath` and enriching them with RomM artwork/RetroAchievements/playtime metadata.
  - Custom system icons set in `MainActivity.pickSystemIconLauncher` or reset in `LauncherViewModel.resetCustomSystemIcon` update all underlying `PlatformEntity` rows matching that canonical slug via `PlatformDao.updateCustomIconForIds(...)`.

---

## 8. Controller-Based System Icons, Tile Mini-Badges & Dynamic Console Theme

### 1:1 Controller-Based Vector Icons (`SystemIconCatalog`)
- Every one of the 28 canonical systems maps 1:1 to a strictly unique `SystemIconGlyph` (zero shared glyphs), split across 3 family renderer files to respect `detekt` complexity budgets:
  - `ui/systems/NintendoControllerIcons.kt` (12 glyphs)
  - `ui/systems/SonyMicrosoftControllerIcons.kt` (7 glyphs)
  - `ui/systems/SegaRetroControllerIcons.kt` (9 glyphs + `GENERIC_CONTROLLER`)
- **Game Tile System Mini-Badge (`SystemMiniBadge`)**:
  - Controlled by `LauncherPreferences.showSystemBadgeOnTiles` (default `true`, toggled in **Settings → Appearance & Audio**) and provided via `LocalShowSystemBadgeOnTiles`.
  - Rendered in `TileOverlayBadges` (`OdinDeckComponents.kt`) inside a `22.dp` rounded dark pill using the system's unique glyph in `ConsoleColorPalettes.resolve(canonicalSlug).primary` at full alpha when installed, and muted gray (`#94A3B8`) at `0.48f` alpha when uninstalled so uninstalled tiles remain uniformly desaturated.

### Dynamic Console Theme (`OdinDeck Dynamic Console`)
- Built-in theme ID `LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID = "odindeck_dynamic_console"` registered in `ThemePackRepository` and selectable in **Settings → Appearance & Audio**.
- `ui/theme/ConsoleColorPalettes.kt` defines 28 curated, WCAG ≥ 4.5:1 dark palettes keyed by canonical console slug.
- `ui/theme/OdinDeckTheme.kt` smoothly crossfades `primary`, `secondary`, containers, surfaces, background, and outline over `260ms` (`animateColorAsState`) based on `activeConsoleSlug` derived deterministically in `OdinDeckAppHost` from the active catalog, game detail, focused platform, or focused game.

---

## 9. Release Artifact Retention Policy

- `releases/debug/` retains **only the 2 newest APKs** (the current build plus 1 immediately previous known-good fallback build — e.g., `releases/debug/OdinDeck-v0.7.0-debug.apk` and `releases/debug/OdinDeck-v0.6.2-debug.apk`).
- `releases/` also distributes the matching Playnite Bridge `.pext` package (`releases/OdinDeckPlayniteBridge-v0.7.0.pext`) and raw release binaries in `releases/playnite-bridge/`.
- Older historical and superseded APKs are pruned on each release so repository size stays lean.
