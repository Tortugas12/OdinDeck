# OdinDeck Architecture & Invariants (`rev_06` / v0.6.1-debug)

`OdinDeck` (`dev.odindeck.launcher`, debug app ID `dev.odindeck.launcher.debug` labeled `"OdinDeck Debug"`) is an Android 15 handheld gaming launcher designed for the AYN Odin 3 Pro (16:9 landscape, 120Hz) with gamepad-first navigation, least-privilege SAF storage, RomM + Local ROM + Playnite/Apollo PC streaming libraries, Tailscale dual-endpoint routing, built-in streaming service launchers, and deterministic UI state machines.

---

## 1. Navigation, Cold-Start Readiness & Back Hierarchy

### Cold-Start Preferences Readiness Gate (`SettingsViewModel` + `OdinDeckAppHost`)
- `SettingsViewModel` exposes `preferencesLoaded: StateFlow<Boolean>` backed by a nullable `StateFlow<LauncherPreferences?>` (`initialValue = null`).
- `OdinDeckAppHost` renders only a clean themed background `Surface` until `preferencesLoaded == true`, then initializes `navState` directly from the persisted `onboardingCompleted` and `defaultStartupTab` values — eliminating any cold-start Onboarding flash.

### `AnimatedContent` Target Capture (`OdinDeckAppHost`)
- `OdinDeckShell` passes `targetState = navState` with `contentKey = { it.screenKey }` into `AnimatedContent`, and renders `ConsoleScreenStage(state = state.copy(navState = stageNavState), ...)` from the lambda's `stageNavState` parameter (never ignoring `targetState` with `_ ->`), preventing exiting and entering screens from double-mounting or racing focus.

### Tab-Isolated Navigation (`ConsoleNavReducer`)
- Located in `ui/ConsoleNavState.kt`.
- Every top-level `ConsoleTab` (`HOME`, `ALL_GAMES`, `SYSTEMS`, `STREAMING`, `APPS`, `BIOS`, `DOWNLOADS`) owns an isolated backstack inside `ConsoleNavState.tabStacks`.
- Switching tabs via `L1` / `R1` or HUD pills **never** stacks one tab onto another.
- Pressing `B` / Back at any tab root is a strict no-op (`BackEffect.CONSUMED_AT_TAB_ROOT`) and never jumps back to Home.
- `OdinDeckSideEffects` wraps `shellState`, `focusState`, `prefs`, and `onBack` in `rememberUpdatedState` so `LaunchedEffect(gamepadActions)` always evaluates live `settingsFocusState` and `filterEditingFieldKey`.

### Two-Zone Settings Focus & 3-Level Back Hierarchy (`SettingsFocusReducer`)
- Located in `ui/settings/SettingsFocusState.kt` and wired into `ui/OdinDeckAppHost.kt` + `ui/settings/SettingsScreen.kt`.
- Settings is split into two explicit `focusGroup()` zones:
  - `SettingsFocusZone.CATEGORY_RAIL` — left navigation rail with per-category `FocusRequester` map and `railListState`; before requesting focus on `selected`, `SettingsCategoryRail` calls `railListState.scrollToItem(selectedIndex)` so off-screen categories are always composed and visible. D-pad/analog up/down previews the highlighted category live in the right pane without stealing focus.
  - `SettingsFocusZone.DETAIL_PANE` — right scrollable `Column` (`verticalScroll` + `focusGroup()`, never a lazy single-item `LazyColumn`) so every interactive control is composed and reachable.
- **Zone-Locked Rail Focus & Non-Hijacking Right-Pane Taps**: `SettingsCategoryRail` and every rail item apply `Modifier.focusProperties { canFocus = isRailZoneActive }`, and `onPreviewFocus` is guarded by `focused && isRailZoneActive`. `SettingsFocusState.focusFirstDetailControl` is set `true` only by `onCategoryActivated` (and consumed after `detailFirstFocus.requestFocus()`); tapping any lower control in `SettingsDetailScrollPane` invokes `onDetailControlFocused` (`focusFirstDetailControl = false`), entering `DETAIL_PANE` without hijacking focus back to item 0.
- Pressing `A` / tap on a category transfers focus into the first interactive control in `SettingsDetailPane`.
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
  - `ConsoleToggleRow` (single row focus target; inner `Switch` uses `focusProperties { canFocus = false }`)
  - `ConsoleStepperRow` (gamepad `-` / `+` buttons with focus rings)
  - `ConsoleTextField` — symmetric two-phase focus handoff (`overlayMounted` + `textFieldCanFocus`): entering edit mode enables `OutlinedTextField` focus and requests IME before releasing the browse overlay; exiting edit mode re-mounts the browse overlay and transfers focus back before disabling the text field, preventing dropped focus or prematurely dismissed keyboards.

### Bounded-Height Scroll Guard & Focus-Safe Viewport Padding (`ConsoleScreenChrome.kt`)
- Located in `ui/components/ConsoleScreenChrome.kt`.
- **Bounded-Height Scroll Guard**: Never attach unconditional `Modifier.verticalScroll` inside reusable cards. `ConsoleEmptyStateCard` uses `BoxWithConstraints` and enables `Modifier.verticalScroll(rememberScrollState())` **only** when `shouldEnableEmptyStateScroll(constraints.hasBoundedHeight, scrollable)` is `true` (and `HomeScreen`'s `LazyColumn` explicitly passes `scrollable = false, fillViewport = false`), mathematically preventing Compose `Constraints.Infinity` crash loops.
- Focus-scaled tiles (`1.045f`–`1.06f` + `2.5.dp` ring) require viewport breathing room inside `LazyVerticalGrid`, `LazyColumn`, and `LazyRow`:
  - `GridContentPadding = PaddingValues(top = 8.dp, bottom = 24.dp, start = 6.dp, end = 6.dp)` — used by all `LazyVerticalGrid` screens (`AndroidAppsScreen`, `SystemLibraryScreen`, `SystemsScreen`, `StreamingScreen`).
  - `ListContentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp)` — used by `LazyColumn` screens (`BiosBrowserScreen`, `DownloadQueueScreen`, `GameDetailSheet`, `SettingsCategoryRail`).
  - `RowContentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)` — used by horizontal focusable `LazyRow` carousels and chip rows (`HomeScreen`, `AndroidAppsScreen`, `BiosBrowserScreen`, `GameDetailSheet`).
- `HomeScreen` invokes `listState.animateScrollToItem(0, 0)` whenever either Spotlight button gains focus so scrolling up to Spotlight always reveals the full banner (title, badges, buttons).

### Banned Anti-Patterns (Enforced by CI / Static Audit)
- **Banned**: Unconditional `Modifier.verticalScroll` inside reusable cards or any component that may be placed inside a `LazyColumn` (causes fatal infinite-height measurement crash).
- **Banned**: Ignoring `AnimatedContent`'s `targetState` lambda parameter (`{ _ -> ... }`).
- **Banned**: Raw focusable Material3 `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`, `FilterChip`, `Switch`, or `OutlinedTextField` outside `ConsoleControls.kt` (only touch-only header/row badges explicitly marked `Modifier.focusProperties { canFocus = false }` are exempt).
- **Banned**: Swapping composable types (`if (selected) ConsoleButton else ConsoleTonalButton`) for stateful toggle buttons — always use `ConsoleSelectableButton`.
- **Banned**: Using zero-top/zero-side `ListBottomPadding` on any focusable `LazyVerticalGrid` or `LazyColumn`.
- **Banned**: Wrapping `SettingsDetailPane` in a single-item `LazyColumn` (traps D-pad focus and recycles inputs).
- **Banned**: Clearing `focusedGame` / `focusedPlatform` / `focusedApp` when closing Settings (breaks cursor/context restoration and dynamic console theming).
- **Banned**: Requesting `MANAGE_EXTERNAL_STORAGE` or mutating system/lock-screen wallpaper before launching emulators.

---

## 3. Focus & Scroll Restoration (`FocusMemoryStore`)

- Located in `ui/input/InitialFocusHelper.kt` and provided via `LocalFocusMemoryStore`.
- Every tab persists both `lastFocusedItemId` and `(firstVisibleItemIndex, firstVisibleItemScrollOffset)`:
  - `HomeScreen` (`"tab:HOME"`) — restores spotlight buttons, Sync button, favorite/recent game tiles, or pinned apps plus `LazyColumn` scroll offset.
  - `SystemLibraryScreen` (`"tab:ALL_GAMES"` and `"system:<platformId>"`) — restores exact game tile and grid scroll offset.
  - `SystemsScreen` (`"tab:SYSTEMS"`) — restores exact canonical system tile and grid scroll offset.
  - `StreamingScreen` (`"tab:STREAMING"`) — restores focus across both streaming service cards (`"svc:<id>"`) and PC game tiles (`game.id`) plus grid scroll offset.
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
  - `SettingsViewModel` pre-fills saved non-secret fields for RomM, PC Streaming, and Scrapers/RA and indicates saved secrets without exposing them.
  - `ConsoleHudBar` renders a compact emerald `TS` indicator badge whenever Tailscale is connected; `StreamingScreen` surfaces `Tailscale Active` / `LAN` in its subtitle.

---

## 5. Streaming Services Integration (`StreamingServicesRegistry`)

- Located in `data/pc/StreamingServicesRegistry.kt` and wired via `ui/streaming/StreamingServicesViewModel.kt` into `ui/streaming/StreamingScreen.kt`.
- Always renders 4 equal-width focusable service cards (`StreamingServicesRow`) at the top of the **Streaming** tab (both when PC Streaming is configured and when unconfigured):
  1. **PXPlay** (`psplay.grill.com`, `com.grill.pxplay`)
  2. **XBXPlay** (`com.grill.xbxplay`)
  3. **Xbox Cloud** (`com.redphx.betterxcloud`, `io.github.redphx.betterxcloud`, `com.gamepass`, `com.gamepass.beta`, `com.microsoft.xboxone.smartglass`, with always-launchable web fallback `https://www.xbox.com/play`)
  4. **Steam Link** (`com.valvesoftware.steamlink`)
- Loads real installed Android launcher icons when available (falling back to themed vector emblems), displays compact status pills (`Installed` / `Web` / `Install`), and shows a friendly status banner with Google Play store handoff (`market://details?id=...`) when an app without a web fallback is not installed.

---

## 6. Canonical Platform Unification (`PlatformCanonicalizer`)

- Located in `core/model/PlatformCanonicalizer.kt`.
- Single source of truth for all 28 canonical console slugs, alias mappings (e.g., `gc`/`ngc`/`gamecube` → `ngc`; `ds`/`nds` → `nds`; `3ds`/`n3ds` → `3ds`; `ps`/`ps1`/`psx` → `psx`; `vita`/`psvita` → `psvita`; `md`/`megadrive`/`genesis` → `genesis`), and formal display names/abbreviations.
- **Database pruning**: Both `RommSyncRepository.syncFullCatalog()` and `LocalRomScanner.scanBaseRomFolder()` call `PlatformDao.pruneMissingBySource(...)` and preserve existing `customIconPath` values across re-syncs.
- **Canonical view merging**:
  - `LauncherViewModel.platforms` combines `PlatformDao.observeAll()` and `GameDao.observeAllVisible()` through `PlatformCanonicalizer.mergePlatforms(...)`, collapsing duplicate folders (`ngc/` + `gc/`) and overlapping sources (RomM + Local) into one unified `canonical_<slug>` system with deduplicated counts.
  - `LauncherViewModel.filteredPlatformGames` resolves canonical and legacy platform IDs through `PlatformCanonicalizer.mergeGamesForCanonicalPlatform(...)`, deduplicating by normalized title while preferring installed entries with a `localPath` and enriching them with RomM artwork/RetroAchievements/playtime metadata.
  - Custom system icons set in `MainActivity.pickSystemIconLauncher` or reset in `LauncherViewModel.resetCustomSystemIcon` update all underlying `PlatformEntity` rows matching that canonical slug via `PlatformDao.updateCustomIconForIds(...)`.

---

## 7. Controller-Based System Icons & Dynamic Console Theme

### 1:1 Controller-Based Vector Icons (`SystemIconCatalog`)
- Every one of the 28 canonical systems maps 1:1 to a strictly unique `SystemIconGlyph` (zero shared glyphs), split across 3 family renderer files to respect `detekt` complexity budgets:
  - `ui/systems/NintendoControllerIcons.kt` (12 glyphs: NES, SNES, N64 3-prong trident, GameCube, Wii Remote, Wii U GamePad, Switch Joy-Cons, GB, GBC, GBA, NDS, 3DS)
  - `ui/systems/SonyMicrosoftControllerIcons.kt` (7 glyphs: PS1 digital pad, PS2 DualShock 2, PS3 DualShock 3, PSP, PS Vita, OG Xbox Duke, Xbox 360)
  - `ui/systems/SegaRetroControllerIcons.kt` (9 glyphs + `GENERIC_CONTROLLER`: Genesis, Master System, Game Gear, Saturn, Dreamcast, PC Gamepad, Arcade Fightstick, PC Engine, Atari 2600)
- All vector icons render with active theme colors (`primary`, `secondary`, `onSurface`), automatically adapting to Dark, Light, external Theme Packs, and Dynamic Console themes.

### Dynamic Console Theme (`OdinDeck Dynamic Console`)
- Built-in theme ID `LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID = "odindeck_dynamic_console"` registered in `ThemePackRepository` and selectable in **Settings → Appearance & Audio**.
- `ui/theme/ConsoleColorPalettes.kt` defines 28 curated, WCAG ≥ 4.5:1 dark palettes keyed by canonical console slug.
- `ui/theme/OdinDeckTheme.kt` smoothly crossfades `primary`, `secondary`, containers, surfaces, background, and outline over `260ms` (`animateColorAsState`) based on `activeConsoleSlug` derived deterministically in `OdinDeckAppHost` from the active catalog, game detail, focused platform, or focused game.

---

## 8. Release Artifact Retention Policy

- `releases/` retains **only the 2 newest APKs** (the current build plus 1 immediately previous known-good fallback build — e.g., `releases/debug/OdinDeck-v0.6.1-debug.apk` and `releases/debug/OdinDeck-v0.5.0-debug.apk`).
- Older historical and superseded APKs are pruned on each release so repository size stays lean.
