# OdinDeck Architecture & Invariants (`rev_08` / v0.7.2)

`OdinDeck` (`dev.odindeck.launcher`, debug app ID `dev.odindeck.launcher.debug` labeled `"OdinDeck Debug"`) is an Android 15 handheld gaming launcher designed for the AYN Odin 3 Pro (16:9 landscape, 120Hz) with gamepad-first navigation, least-privilege SAF storage (with direct-to-SAF ROM streaming and real SD card volume free-space tracking), RomM + Local ROM + Playnite/Apollo PC streaming libraries, Tailscale VPN-compatible UIDT downloads and dual-endpoint failover across all RomM clients, a 5-service Streaming Apps Hub, a 4-source artwork scraper pipeline, Coil 3 `SingletonImageLoader` RAM/disk caching (`OdinDeckApp`), and deterministic UI state machines.

---

## 1. Navigation, Cold-Start Readiness & Back Hierarchy

### Cold-Start Preferences Readiness Gate (`SettingsViewModel` + `OdinDeckAppHost`)
- `SettingsViewModel` exposes `preferencesLoaded: StateFlow<Boolean>` backed by a nullable `StateFlow<LauncherPreferences?>` (`initialValue = null`).
- `OdinDeckAppHost` renders only a clean themed background `Surface` until `preferencesLoaded == true`, then initializes `navState` directly from the persisted `onboardingCompleted` and `defaultStartupTab` values — eliminating any cold-start Onboarding flash.

### `AnimatedContent` Target Capture (`OdinDeckAppHost`)
- `OdinDeckShell` passes `targetState = navState` with `contentKey = { it.screenKey }` into `AnimatedContent`, and renders `ConsoleScreenStage(state = state.copy(navState = stageNavState), ...)` from the lambda's `stageNavState` parameter (never ignoring `targetState` with `_ ->`), preventing exiting and entering screens from double-mounting or racing focus.

### Pinned `L1` / `R1` Top HUD Bar (`ConsoleHudBar`)
- Located in `ui/components/ConsoleHudBar.kt`.
- Left-aligned `TabStrip` (no `BrandWordmark`) pins `HudShoulderChip("L1")` and `HudShoulderChip("R1")` *outside* the horizontally scrollable 7-tab strip (`Modifier.weight(1f, fill = false).horizontalScroll(...)`) with tightened outer horizontal padding (`14.dp`), tab pill padding (`horizontal = 6.dp`), an explicit `8.dp` spacer before `SystemStatusCluster`, and `7.dp` status spacing so all 7 tabs (`Home` through `Downloads`), `L1`/`R1`, the emerald `TS` badge, and system status icons never truncate on 16:9 landscape.
- `SystemStatusCluster` renders one unified activity status pill via `resolveHudActivityLabel(...)` in strict priority order: active downloads (`"$activeDownloadCount DL"`) > active artwork scrape (`"Scraping X/Y"` or `"Scraping..."`) > active sync (`"Syncing"`).
- HUD `activeDownloadCount` counts strictly active download states (`QUEUED`, `DOWNLOADING`, `EXTRACTING`) — never completed or failed entries.

### Tab-Isolated Navigation (`ConsoleNavReducer`)
- Located in `ui/ConsoleNavState.kt` (also hosting canonical `SECTION_*` constants; legacy `ConsoleNavigation.kt` removed in `rev_07`).
- Every top-level `ConsoleTab` (`HOME`, `ALL_GAMES`, `SYSTEMS`, `STREAMING`, `APPS`, `BIOS`, `DOWNLOADS`) owns an isolated backstack inside `ConsoleNavState.tabStacks`.
- `supportsFilterBar` is enabled strictly on `ConsoleTab.ALL_GAMES` and `TabDestination.SystemCatalog` (including `"pc_artemis"` under `Systems → PC Streaming`), and disabled on the `ConsoleTab.STREAMING` apps hub.
- Switching tabs via `L1` / `R1` or HUD pills **never** stacks one tab onto another.
- Pressing `B` / Back at any tab root is a strict no-op (`BackEffect.CONSUMED_AT_TAB_ROOT`) and never jumps back to Home.
- `OdinDeckSideEffects` wraps `shellState`, `focusState`, `prefs`, and `onBack` in `rememberUpdatedState` so `LaunchedEffect(gamepadActions)` always evaluates live `settingsFocusState` and `filterEditingFieldKey`.

### 10-Page Settings, Multi-Item `LazyColumn` & 3-Level Back Hierarchy (`SettingsFocusReducer`)
- Located in `ui/settings/SettingsFocusState.kt`, `ui/settings/SettingsScreen.kt`, `ui/settings/SettingsIntegrationSections.kt`, and `ui/settings/SettingsSystemSections.kt`.
- Settings is organized into **10 dedicated pages** (`ConsoleNavState.SETTINGS_SECTIONS`):
  `ROMM` (`RomM Server`), `STORAGE` (`Storage & Library`), `PC_STREAMING` (`PC Streaming`), `STREAMING_SERVICES` (`Streaming Services`), `TAILSCALE` (`Tailscale VPN`), `EMULATORS` (`Emulators`), `SCRAPERS` (`Artwork Scrapers`), `RETROACHIEVEMENTS` (`RetroAchievements`), `APPEARANCE` (`Appearance & Audio` — Themes, System Icon Pack selector, Library Layout `Grid`/`Single Row`, Grid Columns `4–8` default `6`, tile badge toggle, blur/dim/haptics/SFX), and `SYSTEM` (`System & Device`, including **Open Android Device Settings** via `Settings.ACTION_SETTINGS` and `BuildConfig.VERSION_NAME`).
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
  - `ConsoleSelectableButton(selected: Boolean, ...)` — single stable `Button` composable that only swaps `ButtonDefaults.buttonColors` on selection changes so Compose never unmounts/remounts the focused node when toggling Themes, System Icon Packs, Library Layout, Startup Tab, or Tailscale Routing Mode.
  - `ConsoleFilterChip`
  - `ConsoleToggleRow` (outer `Box.consoleClickable` wrapping a purely visual `Surface`; inner `Switch` uses `focusProperties { canFocus = false }`)
  - `ConsoleStepperRow` (gamepad `-` / `+` buttons with focus rings, including Grid Columns `4–8`)
  - `ConsoleTextField` — symmetric two-phase focus handoff (`overlayMounted` + `textFieldCanFocus`): entering edit mode enables `OutlinedTextField` focus and requests IME before releasing the browse overlay; exiting edit mode re-mounts the browse overlay and transfers focus back before disabling the text field, preventing dropped focus or prematurely dismissed keyboards.

### Bounded-Height Scroll Guard, Home Hero Row, Library Modes & Viewport Padding (`ConsoleScreenChrome.kt`)
- Located in `ui/components/ConsoleScreenChrome.kt` (`ScreenTopPadding = 10.dp`, `GridSpacing = 12.dp`, and shared `resolveEffectiveGridColumns(...)`).
- **Home 2-Column Hero Overview (`HomeScreen.kt`)**: When active games exist, renders a `178.dp` top Hero Row combining `SpotlightQuickResumeBanner` (`weight(0.56f)`) on the left and `CompactLibraryOverviewPanel` (`weight(0.44f)`, compact Sync button + 2×2 stats grid) on the right, with `14.dp` section spacing so **Favorites** and **Continue Playing** sit above the fold on 16:9 handhelds. `listState.animateScrollToItem(0, 0)` runs whenever Spotlight or Sync gains focus.
- **Configurable Library Grid & Single-Row Carousel (`SystemLibraryScreen.kt`)**: Supports `LauncherPreferences.LIBRARY_LAYOUT_GRID` (`gridColumns` `4–8`, default `6`, cleanly fitting 2 full rows) and `LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW` (vertically centered large `184.dp` horizontal `LazyRow` carousel with `titleMaxLines = 2`). Both modes restore exact item focus and scroll offsets via `FocusMemoryStore`, while `SystemsScreen` clamps columns to `4..6`.
- **Bounded-Height Scroll Guard**: Never attach unconditional `Modifier.verticalScroll` inside reusable cards. `ConsoleEmptyStateCard` uses `BoxWithConstraints` and enables `Modifier.verticalScroll(rememberScrollState())` **only** when `shouldEnableEmptyStateScroll(constraints.hasBoundedHeight, scrollable)` is `true` (and `HomeScreen`'s `LazyColumn` explicitly passes `scrollable = false, fillViewport = false`), mathematically preventing Compose `Constraints.Infinity` crash loops.
- Focus-scaled tiles (`1.045f`–`1.06f` + `2.5.dp` ring) require viewport breathing room inside `LazyVerticalGrid`, `LazyColumn`, and `LazyRow`:
  - `GridContentPadding = PaddingValues(top = 8.dp, bottom = 24.dp, start = 6.dp, end = 6.dp)` — used by all `LazyVerticalGrid` screens (`AndroidAppsScreen`, `SystemLibraryScreen`, `SystemsScreen`, `StreamingScreen`).
  - `ListContentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp)` — used by `LazyColumn` screens (`BiosBrowserScreen`, `DownloadQueueScreen`, `GameDetailSheet`, `SettingsCategoryRail`, `SettingsDetailScrollPane`).
  - `RowContentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)` — used by horizontal focusable `LazyRow` carousels and chip rows (`HomeScreen`, `SystemLibraryScreen` single-row, `AndroidAppsScreen`, `BiosBrowserScreen`, `GameDetailSheet`).

### Banned Anti-Patterns (Enforced by CI / Static Audit)
- **Banned**: `NetworkRequest.Builder()` for `JobScheduler` without `.removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)` (breaks Tailscale VPN downloads) or discarding `JobScheduler.schedule()`'s return code without a tracked coroutine fallback.
- **Banned**: `String.toRequestBody(...)` or `"application/json; charset=utf-8"` for Apollo/Sunshine or Playnite Bridge JSON POST bodies (OkHttp appends `; charset=utf-8` which triggers Apollo HTTP 400). Always send `payload.toByteArray(Charsets.UTF_8).toRequestBody("application/json".toMediaType())`.
- **Banned**: Hardcoding `config.baseUrl` directly in any RomM network caller (`RommAuthManager`, `RommSyncRepository`, `DownloadQueueManager`, `RomDownloadEngine`, `BiosRepository`, `SaveSyncEngine`). Always resolve ordered LAN/Tailscale candidates via `RommAuthManager.resolveCandidateBaseUrls(config)`.
- **Banned**: Calling `Environment.getExternalStorageDirectory()` for user storage or theme pack scanning (fails on Android 15 scoped storage). Always use SAF tree URIs (`themesTreeUri`, `baseRomTreeUri`, `baseBiosTreeUri`) or `StorageManager.storageVolumes`.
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
- **Banned**: Per-item `postBanner("Scraping ...")` calls during batch scraping, `BrandWordmark` in HUD, `@Suppress("UNUSED_VARIABLE")`, or un-remembered `File.exists()` checks inside `@Composable` bodies.

---

## 3. Focus & Scroll Restoration (`FocusMemoryStore`)

- Located in `ui/input/InitialFocusHelper.kt` and provided via `LocalFocusMemoryStore` (alongside `LocalSystemIconPack`).
- Every tab persists both `lastFocusedItemId` and `(firstVisibleItemIndex, firstVisibleItemScrollOffset)`:
  - `HomeScreen` (`"tab:HOME"`) — restores spotlight buttons, Sync button, favorite/recent game tiles, or pinned apps plus `LazyColumn` scroll offset.
  - `SystemLibraryScreen` (`"tab:ALL_GAMES"` and `"system:<platformId>"`) — restores exact game tile and grid or single-row carousel scroll offset.
  - `SystemsScreen` (`"tab:SYSTEMS"`) — restores exact canonical system tile (including `"PC Streaming"` folder) and grid scroll offset.
  - `StreamingScreen` (`"tab:STREAMING"`) — restores focus across streaming service tiles (`"svc:<id>"`) and `"action:wake_pc"` plus grid scroll offset.
  - `AndroidAppsScreen` (`"tab:APPS"`) — restores exact app tile and grid scroll offset.
  - `BiosBrowserScreen` (`"tab:BIOS"`) — restores exact BIOS row and `LazyColumn` scroll offset.
  - `DownloadQueueScreen` (`"tab:DOWNLOADS"`) — restores exact download task card and `LazyColumn` scroll offset.

---

## 4. Tailscale Integration, Dual-Endpoint Failover & SAF Direct-Stream Downloads

- **`core/network/TailscaleManager.kt`**:
  - Detects the official Tailscale Android app (`com.tailscale.ipn`), tracks active `TRANSPORT_VPN` interfaces with IPv4 addresses in Tailscale's CGNAT range (`100.64.0.0/10`) via `ConnectivityManager.NetworkCallback`, exposes `observeStatus(): Flow<TailscaleStatus>`, and explicitly targets `com.tailscale.ipn.IPNReceiver` via `setClassName(...)` on `CONNECT_VPN` / `DISCONNECT_VPN` broadcasts (with `buildOpenAppIntent()` available as an Android 15 background-kill fallback).
- **`core/network/EndpointResolver.kt`**:
  - Pure deterministic `resolveOrderedEndpoints(lanEndpoint, tailscaleEndpoint, isTailscaleConnected, mode, isOnWifi)` supporting `TailscaleRoutingMode` (`AUTO`, `PREFER_LAN`, `FORCE_TAILSCALE`), persisted in `LauncherPreferences.tailscaleRoutingMode`.
  - Validates CGNAT `100.64.0.0/10` IPs and MagicDNS `*.ts.net` hostnames; `TlsHelper.buildProbeUrls` probes `http://` first for `100.64.0.0/10` IPs and `https://` first for `*.ts.net`.
- **Zero-Migration Persistence & Unified RomM Failover**:
  - Optional Tailscale URLs/hosts for `romm`, `apollo`, and `playnite` are stored inside existing `ServerConfigEntity.extraJson` payloads, keeping Room DB cleanly at `version = 1` with zero schema migration risk.
  - Every RomM client (`RommAuthManager`, `RommSyncRepository`, `DownloadQueueManager`, `RomDownloadEngine`, `BiosRepository`, `SaveSyncEngine`) as well as `ApolloAdminClient` and `PlayniteBridgeClient` resolves ordered LAN/Tailscale endpoints and automatically fails over on network error.
- **VPN-Compatible UIDT Downloads & SAF Direct Streaming (`RomDownloadJobService.kt`, `RomDownloadEngine.kt`, `DiskSpaceGuard.kt`, `SafDirectoryHelper.kt`)**:
  - `DownloadQueueManager.scheduleUidtJob()` explicitly removes `NET_CAPABILITY_NOT_VPN` so Android 15 `JobScheduler` runs over Tailscale VPN, checks `JobScheduler.schedule()`'s return code, and falls back to a tracked `ConcurrentHashMap<String, Job>` coroutine on `RESULT_FAILURE` (cancelled cleanly by `pauseTask` / `cancelTask`). `RomDownloadJobService` tracks concurrent tasks in a per-`taskId` `ConcurrentHashMap`.
  - `MainActivity` requests runtime `POST_NOTIFICATIONS` on Android 13+ on startup and before queueing ROM downloads.
  - `DiskSpaceGuard.availableBytesForSafTree()` measures real free space on the user's selected SAF `baseRomTreeUri` volume (via `DocumentsContract.getTreeDocumentId` + `StorageManager.storageVolumes` `StatFs`, falling back to `Os.fstatvfs(pfd.fileDescriptor)` and then internal `romsRootDir`), surfaced reactively in `LauncherViewModel.freeStorageBytes: StateFlow<Long>`.
  - `SafDirectoryHelper.findOrCreateCanonicalSubfolder()` reuses existing alias folders (e.g., `gc/` when `ngc` is requested).
  - Non-archive ROM downloads stream directly from OkHttp into SAF (`openOrCreateChildDocument` + `openOutputStream("w"/"wa")`) with zero internal staging usage; archive downloads check both internal staging and target SAF volume space, copy multi-disc extracted directories via `SafDirectoryHelper.copyDirectoryToSaf()` (preserving `.m3u` + sibling `.chd`/`.bin`/`.cue`), and clean up staging inside `finally`.
  - `RommSyncRepository.syncFullCatalog()` indexes `<baseRomTreeUri>` once per sync across canonical alias folders (and 1-level multi-disc subfolders) to reconcile already-installed SD card ROMs immediately and clear deleted `content://` entries.
  - `ThemePackRepository.scanExternalThemePacks(themesTreeUri)` reads external `theme.json` packs strictly via SAF `themesTreeUri`, reactively observed in `SettingsViewModel`.

---

## 5. Systems vs. Streaming Reorganization, Apollo Exact-JSON & `:47989/serverinfo`

- **Systems Tab (`SystemsScreen.kt` + `SystemLibraryScreen.kt`)**:
  - Synced Playnite/Apollo PC games (`SourceType.PLAYNITE_PC`, `id = "pc_artemis"`) appear inside **Systems** as **`"PC Streaming"`** (`abbreviation = "STR"`, canonical slug `"pc_streaming"`, distinct from local `"pc"` / `"Local PC"`) alongside consoles, displaying a subtle online/offline status dot next to the tile count badge on `SystemIconTile`.
  - Opening **Systems → PC Streaming** (`SystemCatalog("pc_artemis")`) provides full `UnifiedFilterBar`, search, `SquareGameTile`, Quick Actions, Game Detail → Artemis launch, and a **Wake PC** header button.
- **Streaming Tab (`StreamingScreen.kt` — Clean Streaming Apps Launcher Hub)**:
  - Dedicated `LazyVerticalGrid` (`ConsoleScreenChrome.GridContentPadding`, `FocusMemoryStore("tab:STREAMING")`) of built-in **Streaming Apps** (`StreamingServicesRegistry`):
    1. **Artemis** (`com.limelight.root.noir`, `com.limelight.noir`, `com.limelight.root.noirdebug`, `com.limelight.noirdebug`, `com.limelight`)
    2. **PXPlay** (`psplay.grill.com`, `com.grill.pxplay`)
    3. **XBXPlay** (`com.grill.xbxplay`)
    4. **Xbox Cloud** (installed app or web fallback `https://www.xbox.com/play`)
    5. **Steam Link** (`com.valvesoftware.steamlink`)
  - Includes a gamepad-focusable actions row (`ConsoleTonalButton` **Wake PC** when configured, **Manage Streaming Apps**, **PC Streaming Settings**).
  - `ThemePackRepository` applies a one-time `artemis_default_migrated` DataStore migration so in-place upgrades from `v0.7.0` immediately include `"artemis"` until/unless toggled off in Settings.
- **Apollo Exact-JSON, Sunshine Basic Auth & `:47989/serverinfo` UUID Capture (`ApolloAdminClient.kt` + `ArtemisLauncher.kt`)**:
  - `ApolloAdminClient.login()` (and `PcDiscoveryClient.pairWithCode()`) encodes JSON payloads as explicit UTF-8 `ByteArray` with `"application/json".toMediaType()` so OkHttp never appends `; charset=utf-8` (fixing Apollo HTTP 400).
  - Non-2xx Apollo responses surface up to 300 chars of the server error body alongside `ErrorUnwrapper.mapHttpCode(400)`.
  - `fetchAppsFromEndpoint()` falls back to Sunshine HTTP Basic Auth (`Credentials.basic`) when `/api/login` cookie auth fails.
  - `ApolloAdminClient.fetchServerInfo()` queries unauthenticated `http://<host>:47989/serverinfo` (fallback `https://<host>:47984/serverinfo`), parses `<uniqueid>` and `<hostname>` via `parseServerInfoXml()`, and persists them into `ApolloExtraConfig` whenever `fetchServerInfo()`, `fetchApps()`, or `PcStreamingFacade.testConnections()` succeeds.
  - `ArtemisLauncher.preparePcGameLaunch()` auto-fetches `hostUuid` via `fetchServerInfo()` when omitted by `/api/apps` and returns a clear `PcLaunchResult.Error` if still blank — never launching Artemis with an empty `UUID`.
- **Playnite Bridge Easy Setup (`playnite-bridge/` + `data/pc/PcDiscoveryClient.kt`)**:
  - UDP LAN Discovery (`LanDiscoveryResponder.cs`, port `47996`), 6-digit pairing (`POST /api/v1/pair`), and 1-click Windows Firewall rule (`-Profile Any` for TCP `47995` & UDP `47996`).

---

## 6. 4-Source Artwork Scraper Pipeline, Live Key Verification, Unified Scrape Pill & Coil Cache

- Located in `data/scraper/ArtworkScraperRepository.kt` and `data/scraper/ScraperProviders.kt`, configured in **Settings → Artwork Scrapers** and **Settings → RetroAchievements**, and gated per-source by `LauncherPreferences.enabledScraperIds`:
  1. **SteamGridDB API v2**: 1:1 square covers (`512x512`/`1024x1024`) + widescreen heroes (`250ms` pacing, `429`/`5xx` exponential backoff).
  2. **ScreenScraper API v2**: queries `jeuInfos.php` when all 4 credentials (`KEY_SS_USER`, `KEY_SS_PASSWORD`, `KEY_SS_DEV_ID`, `KEY_SS_DEV_PASSWORD`) are saved; downloads volatile credentialed media directly to `filesDir/custom_art/` and persists only local file paths.
  3. **IGDB API v4 via Twitch OAuth2**: exchanges `KEY_IGDB_CLIENT_ID` + `KEY_IGDB_CLIENT_SECRET` at `id.twitch.tv/oauth2/token` (cached until expiry), queries `/v4/games`.
  4. **Libretro Thumbnails (29 Canonical Systems)**: zero-key fallback covering all 29 canonical platforms.
- **Coil 3 Caching (`OdinDeckApp`)**: `OdinDeckApp` implements `SingletonImageLoader.Factory` with a 25% memory cache (`MemoryCache`), a `150MB` disk cache under `cacheDir/coil_art_cache`, and `.crossfade(150)` for smooth 120Hz scrolling across large libraries.
- **Live Key Verification (`SettingsViewModel`)**:
  - `verifySteamGridDb`, `verifyScreenScraper`, `verifyIgdb`, and `RetroAchievementsRepository.fetchUserProfile()` run automatically upon saving keys and via **`Test Connections`**, populating `scraperConnectionStates` status badges and notification banners.
- **Unified Cancellable Artwork Scrape (`ArtworkScraperRepository` + `LauncherViewModel`)**:
  - Both `startLibraryScrape()` (Library) and `scrapePlatformArtwork()` (System) share one cancellable `libraryScrapeJob` and `_libraryScrapeProgress` (`LibraryScrapeProgress` with `scopeLabel`), check `coroutineContext.ensureActive()` per item, reset progress in `finally`, route live `Scraping X/Y` progress directly to `ConsoleHudBar` (zero per-item `postBanner` popups), and emit at most one final summary/cancel banner.
  - Exposed in **Settings → Artwork Scrapers** (`Scrape Missing Artwork`, `Re-Scrape Entire Library`, `Cancel Scrape`), **Game Detail**, **System Catalog** header, and **Systems** `X` options dialog.

---

## 7. Canonical Platform Unification (`PlatformCanonicalizer`)

- Located in `core/model/PlatformCanonicalizer.kt`.
- Single source of truth for all 29 canonical console/platform slugs separating `"pc"` (`"Local PC"`, `"PC"`) and `"pc_streaming"` (`"PC Streaming"`, `"STR"`, mapping `pcartemis` / `pcstreaming` / `streaming`), plus console aliases (`gc`/`ngc`/`gamecube` → `ngc`; `ds`/`nds` → `nds`; `3ds`/`n3ds` → `3ds`; `ps`/`ps1`/`psx` → `psx`; `vita`/`psvita` → `psvita`; `md`/`megadrive`/`genesis` → `genesis`), and formal display names/abbreviations.
- **Database pruning**: Both `RommSyncRepository.syncFullCatalog()` and `LocalRomScanner.scanBaseRomFolder()` call `PlatformDao.pruneMissingBySource(...)` and preserve existing `customIconPath` values across re-syncs.
- **Canonical view merging**:
  - `LauncherViewModel.platforms` combines `PlatformDao.observeAll()` and `GameDao.observeAllVisible()` through `PlatformCanonicalizer.mergePlatforms(...)`, collapsing duplicate folders and overlapping sources into one unified `canonical_<slug>` system with deduplicated counts, while normalizing `PLAYNITE_PC` to `"PC Streaming"` (`"STR"`) with live visible PC game counts.
  - `LauncherViewModel.filteredPlatformGames` resolves canonical and legacy platform IDs through `PlatformCanonicalizer.mergeGamesForCanonicalPlatform(...)`, deduplicating by normalized title while preferring installed entries with a `localPath` and enriching them with RomM artwork/RetroAchievements/playtime metadata.
  - Custom system icons set in `MainActivity.pickSystemIconLauncher` or reset in `LauncherViewModel.resetCustomSystemIcon` update all underlying `PlatformEntity` rows matching that canonical slug via `PlatformDao.updateCustomIconForIds(...)`.

---

## 8. 3 Selectable Hardware System Icon Packs, Tile Mini-Badges & Dynamic Console Theme

### 1:1 Hardware & Controller Vector Icons (`SystemIconCatalog` + `HardwareIconStyle`)
- Every one of the 29 canonical systems maps 1:1 to a strictly unique `SystemIconGlyph` (zero shared glyphs), notably separating `LOCAL_PC` (desktop PC tower + monitor & keyboard) from `PC_STREAMING` (host monitor + wireless arcs + handheld receiver), rendered across 3 family files plus shared `ui/systems/HardwareIconStyle.kt`:
  - `ui/systems/NintendoControllerIcons.kt` (12 glyphs)
  - `ui/systems/SonyMicrosoftControllerIcons.kt` (7 glyphs)
  - `ui/systems/SegaRetroControllerIcons.kt` (10 glyphs + `GENERIC_CONTROLLER`)
- Supports 3 selectable packs via `SystemIconPack` (`SILHOUETTE` "Hardware Silhouettes", `EMBLEMS` "Modern Console Emblems", `BLUEPRINT` "Technical Blueprint"), persisted in `LauncherPreferences.systemIconPack` and provided via `LocalSystemIconPack`. `SystemIconBadge` memoizes `customIconPath` `File.exists()` with `remember(customIconPath)`.
- **Game Tile System Mini-Badge (`SystemMiniBadge`)**:
  - Controlled by `LauncherPreferences.showSystemBadgeOnTiles` (default `true`, toggled in **Settings → Appearance & Audio**) and `LocalSystemIconPack`, provided via `LocalShowSystemBadgeOnTiles`.
  - Rendered in `TileOverlayBadges` (`OdinDeckComponents.kt`) inside a `22.dp` rounded dark pill using clean monochrome `SILHOUETTE` or `BLUEPRINT` styling in `ConsoleColorPalettes.resolve(canonicalSlug).primary` at full alpha when installed, and muted gray (`#94A3B8`) at `0.48f` alpha when uninstalled so uninstalled tiles remain uniformly desaturated.

### Dynamic Console Theme (`OdinDeck Dynamic Console`)
- Built-in theme ID `LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID = "odindeck_dynamic_console"` registered in `ThemePackRepository` and selectable in **Settings → Appearance & Audio**.
- `ui/theme/ConsoleColorPalettes.kt` defines 29 curated, WCAG ≥ 4.5:1 dark palettes keyed by canonical console slug (including `#34D399` emerald / `#38BDF8` sky for `"pc_streaming"`).
- `ui/theme/OdinDeckTheme.kt` smoothly crossfades `primary`, `secondary`, containers, surfaces, background, and outline over `260ms` (`animateColorAsState`) based on `activeConsoleSlug` derived deterministically in `OdinDeckAppHost` from the active catalog, game detail, focused platform, or focused game.

---

## 9. Release Artifact Retention Policy

- `releases/debug/` retains **only the 2 newest APKs** (the current build plus 1 immediately previous known-good fallback build — e.g., `releases/debug/OdinDeck-v0.7.2-debug.apk` and `releases/debug/OdinDeck-v0.7.1-debug.apk`).
- `releases/` also distributes the matching Playnite Bridge `.pext` package (`releases/OdinDeckPlayniteBridge-v0.7.0.pext`) and raw release binaries in `releases/playnite-bridge/`. Whenever any file under `playnite-bridge/` is modified, `playnite-bridge/` MUST be rebuilt in Release mode (`dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`), `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext` updated (pruning superseded `.pext` files), and committed/pushed together with the source change.
- Older historical and superseded APKs are pruned on each release so repository size stays lean.
