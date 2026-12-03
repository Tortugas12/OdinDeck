# OdinDeck Architecture & Invariants (`rev_13` / v1.1.0)

`OdinDeck` (`dev.odindeck.launcher`, debug app ID `dev.odindeck.launcher.debug` labeled `"OdinDeck Debug"`) is an Android handheld gaming launcher designed for the AYN Odin 3 Pro (16:9 landscape, 120Hz) and modern Android handhelds running in true fullscreen immersive mode (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`) with gamepad-first navigation, a **Tier 1 Modular Plugin Engine (`core/plugin/`)**, dynamic HUD tabs & Settings rail, an anchored 3-zone touchscreen bottom bar, unified game & system-folder favoriting (`FavoriteMiniBadge` + DataStore `favoritePlatformSlugs`), wide non-wrapping landscape action popups, least-privilege SAF storage (with direct-to-SAF ROM streaming, real SD card volume free-space tracking, and 1-tap ROM Offload), RomM + Local ROM + Artemis/Moonlight PC streaming libraries, optional LAN + Tailscale USBAnywhere USB/IP companion integration, Tailscale VPN-compatible UIDT downloads and dual-endpoint failover across all RomM clients, a 6-service Streaming Apps Hub with 4 bundled 256×256 WebP icon packs (144 assets + procedural `Canvas` fallback), OLED True Black theming + `OLED_NEON` icon pack, Backlog & Collections lifecycle, symmetric simultaneous floating Left App Drawer (`Select`) + Right Quick Console Drawer (`Start`), hardware Home button (`onNewIntent` + `KEYCODE_BUTTON_MODE` → `GO_HOME`), Playtime & Achievements Stats Dashboard, a permanent 4-source artwork scraper pipeline, Coil 3 `SingletonImageLoader` RAM/disk caching (`OdinDeckApp`), Room `version = 2` (`MIGRATION_1_2`), and deterministic UI state machines.

---

## 1. Navigation, Immersive Fullscreen, Side Drawers & Back Hierarchy

### True Fullscreen Immersive Mode (`MainActivity` + `OdinDeckAppHost`)
- `MainActivity.applyImmersiveFullscreen()` configures `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (Android 11+, `SHORT_EDGES` on P/Q) and hides `WindowInsetsCompat.Type.systemBars()` via `WindowInsetsControllerCompat` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`, invoked in both `onCreate()` (immediately after `enableEdgeToEdge()`) and `onWindowFocusChanged(hasFocus = true)` so returning from emulators or Artemis always re-hides system bars.
- `OdinDeckShell` omits `.statusBarsPadding().navigationBarsPadding()` so `ConsoleHudBar` sits flush at the top edge and the bottom legend bar sits flush at the bottom edge.

### Cold-Start Preferences Readiness Gate (`SettingsViewModel` + `OdinDeckAppHost`)
- `SettingsViewModel` exposes `preferencesLoaded: StateFlow<Boolean>` backed by a nullable `StateFlow<LauncherPreferences?>` (`initialValue = null`).
- `OdinDeckAppHost` renders only a clean themed background `Surface` until `preferencesLoaded == true`, then initializes `navState` directly from the persisted `onboardingCompleted` and sanitized `defaultStartupTab` values — eliminating any cold-start Onboarding flash.
- Zero-data-loss upgrade: legacy `default_startup_tab = "APPS"` (or any tab disabled by plugins) is sanitized transparently to `"HOME"` in `ThemePackRepository.observePreferences()` and `ConsoleNavReducer.resolveTab()`.

### `AnimatedContent` Target Capture (`OdinDeckAppHost`)
- `OdinDeckShell` passes `targetState = navState` with `contentKey = { it.screenKey }` into `AnimatedContent`, and renders `ConsoleScreenStage(state = state.copy(navState = stageNavState), ...)` from the lambda's `stageNavState` parameter (never ignoring `targetState` with `_ ->`), preventing exiting and entering screens from double-mounting or racing focus.

### Pinned `L1` / `R1` Dynamic HUD (`ConsoleHudBar`) & Simultaneous Floating Drawers (`Select` / `Start`)
- Located in `ui/components/ConsoleHudBar.kt`, `ui/components/AppDrawerOverlay.kt`, `ui/apps/AndroidAppsScreen.kt`, and `ui/components/QuickConsoleDrawer.kt`.
- Left-aligned `TabStrip` pins clickable, non-focusable `HudShoulderChip("L1")` and `HudShoulderChip("R1")` outside the horizontally scrollable dynamic `visibleTabs` strip (`Home`, `All Games`, `Systems`, optional `Streaming`, optional `BIOS`, `Downloads`) computed by `PluginRegistry.visibleTabs(prefs.enabledPluginIds)`.
- `SystemStatusCluster` renders one unified activity status pill via `resolveHudActivityLabel(...)` in strict priority order: active downloads (`"$activeDownloadCount DL"`) > active artwork scrape (`"Scraping X/Y"` or `"Scraping..."`) > active sync (`"Syncing"`). The emerald `TS` badge renders only when `PluginId.TAILSCALE` is enabled and Tailscale is connected.
- **Hardware Control Remap (`GamepadInput.kt` + `KeyDispatchHelper.kt` + `MainActivity.kt`)**:
  - `KEYCODE_BUTTON_SELECT` → `GamepadAction.APP_DRAWER` (toggles Left App Drawer independently).
  - `KEYCODE_BUTTON_START` → `GamepadAction.QUICK_MENU` (toggles Right Quick Console Drawer independently).
  - `KEYCODE_BUTTON_MODE` and `MainActivity.onNewIntent()` (`ACTION_MAIN` + `CATEGORY_HOME`) → `GamepadAction.GO_HOME` (dismisses drawers/dialogs, resets Settings focus, calls `ConsoleNavReducer.goHome()`).
  - `KEYCODE_BUTTON_THUMBL` / `KEYCODE_BUTTON_THUMBR` (`L3`/`R3`) remain unmapped (`PassThrough`).
- **Symmetric Non-Overlapping Floating Side Drawers (`HostModalState` + `ActiveDrawer`)**:
  - **Left App Drawer (`AppDrawerOverlay` / `AppDrawerContent`)**: `fillMaxWidth(0.56f)` with `16.dp` top/bottom/start padding, `RoundedCornerShape(22.dp)`, category filter `LazyRow`, 4-column squircle `LazyVerticalGrid`, `FocusMemoryStore("drawer:APPS")`, non-focusable Close (`X`) `IconButton`, and `X` / long-press `AppOptionsDialog`.
  - **Right Quick Console Drawer (`QuickConsoleDrawer`)**: `width(316.dp)` with matching `16.dp` top/bottom/end padding and `RoundedCornerShape(22.dp)`. Plugin controls (**Tailscale VPN**, **Wake Gaming PC**, **Open USBAnywhere**) render strictly from `PluginRegistry.resolveQuickActions(prefs.enabledPluginIds)`, with `firstFocus` dynamically bound to the first rendered control (`TAILSCALE_TOGGLE` → `WAKE_PC` → `OPEN_USB_ANYWHERE` → `Download Queue`).

### Tab-Isolated Navigation (`ConsoleNavReducer`)
- Located in `ui/ConsoleNavState.kt`.
- Every top-level `ConsoleTab` owns an isolated backstack inside `ConsoleNavState.tabStacks`, supporting `TabDestination.SystemCatalog`, `TabDestination.GameDetail`, and `TabDestination.StatsDashboard`.
- `cycleTab(state, forward, visibleTabs)` cycles strictly across `visibleTabs`; `sanitizeActiveTab(state, visibleTabs)` resets `activeTab` to `HOME` if a user disables the plugin backing their current tab.
- Pressing `B` / Back at any tab root is a strict no-op (`BackEffect.CONSUMED_AT_TAB_ROOT`) and never jumps back to Home.

### Dynamic Settings Rail, Multi-Item `LazyColumn` & 3-Level Back Hierarchy (`SettingsFocusReducer`)
- Located in `ui/settings/SettingsFocusState.kt`, `ui/settings/SettingsScreen.kt`, `ui/settings/SettingsPluginsSection.kt`, `ui/settings/SettingsIntegrationSections.kt`, and `ui/settings/SettingsSystemSections.kt`.
- **Settings** starts with permanent **`PLUGINS` (`SettingsCategory.PLUGINS`)** at index 0, followed by enabled plugin pages (`ROMM`, `PC_STREAMING`, `STREAMING_SERVICES`, `TAILSCALE`, `RETROACHIEVEMENTS`) interleaved with permanent core pages (`STORAGE`, `EMULATORS`, `SCRAPERS`, `APPEARANCE`, `SYSTEM`).
- `SettingsFocusState.DEFAULT_CATEGORY = "PLUGINS"`, preserving legacy aliases `"ROMM_BIOS"` → `"ROMM"` and `"SCRAPERS_RA"` → `"SCRAPERS"`.
- Both `SettingsCategoryRail` and `ConsoleNavReducer.cycleSettingsSection(...)` operate strictly on `PluginRegistry.visibleSettingsSections(prefs.enabledPluginIds)`.
- **Hoisted Form State Invariant**: All mutable Settings form holders (`RommFormState`, `PcStreamingFormState`, `ScraperFormState`, `RaFormState`) remain hoisted above the `LazyColumn` inside `SettingsDetailScrollPane`.
- **3-Level Back Hierarchy**: Level 1 (`editingFieldKey != null`) closes IME & deselects field → Level 2 (`DETAIL_PANE`) returns to `CATEGORY_RAIL` → Level 3 (`CATEGORY_RAIL`) exits Settings and restores prior tab/focus/scroll.

---

## 2. Universal Focus Outline, Anchored Bottom Bar, Action Popups & Banned Anti-Patterns

### Shared Controls (`ConsoleControls.kt`) & Anchored 3-Zone Touch Legend (`GamepadHintBar`)
- Every focusable interactive control across every screen, modal, drawer, and Settings page (including `SettingsPluginsSection.kt`) MUST use `ConsoleControls` primitives (`ConsoleButton`, `ConsoleTonalButton`, `ConsoleOutlinedButton`, `ConsoleTextButton`, `ConsoleSelectableButton`, `ConsoleFilterChip`, `ConsoleToggleRow`, `ConsoleStepperRow`, `ConsoleTextField`) with the identical `consoleFocusRing` gradient outline.
- `FavoriteMiniBadge` (`22.dp`, `RoundedCornerShape(7.dp)`, `Color.Black.copy(alpha = 0.74f)`, `FavoriteHeartColor = Color(0xFFEF4444)`) renders at `TopStart` on both `SquareGameTile` and `SystemIconTile`.
- **Anchored 3-Zone Bottom Legend (`GamepadHintBar`)**: Left-pinned `L1 / R1`, center contextual `A`/`B`/`X`/`Y`, right-pinned `Select`/`Start`/`Home` — all marked `Modifier.focusProperties { canFocus = false }` before `.clickable(...)`.
- **Wide Non-Wrapping Landscape Action Popups (`QuickActionsModal` & `SystemIconActionDialog`)**: `DialogProperties(usePlatformDefaultWidth = false)`, `0.60f–0.62f` width, single-line non-wrapping labels.
- **Bounded-Height Scroll Guard**: Never attach unconditional `Modifier.verticalScroll` inside reusable cards placed in a `LazyColumn`.

### Banned Anti-Patterns (Enforced by CI / Static Audit)
- **Banned**: Iterating `ConsoleTab.entries` directly in `TabStrip` (`ConsoleHudBar.kt`) or the Startup Tab selector (`SettingsSystemSections.kt`) — always consume `PluginRegistry.visibleTabs(prefs.enabledPluginIds)`.
- **Banned**: Deleting Room rows (`games`, `platforms`, `save_sync_states`, `collections`) or clearing `SecretStore` credentials when toggling a plugin off — source hiding MUST be strictly non-destructive.
- **Banned**: Committing `*.jks`, `*.keystore`, `keystore.properties`, or `*_modifications_rev_*.md` to Git.
- **Banned**: `NetworkRequest.Builder()` for `JobScheduler` without `.removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)`.
- **Banned**: `String.toRequestBody(...)` or `"application/json; charset=utf-8"` for Apollo/Sunshine or Playnite Bridge JSON POST bodies.
- **Banned**: Hardcoding `config.baseUrl` directly in any RomM network caller — always use `RommAuthManager.resolveCandidateBaseUrls(config)`.
- **Banned**: Calling `Environment.getExternalStorageDirectory()` for user storage or theme packs — always use SAF tree URIs.
- **Banned**: Attaching `.consoleClickable(...)` directly to Material3's non-clickable `Surface(...)` overload.
- **Banned**: Raw focusable Material3 `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`, `FilterChip`, `Switch`, or `OutlinedTextField` outside `ConsoleControls.kt`.
- **Banned**: Swapping composable types (`if (selected) ConsoleButton else ConsoleTonalButton`) for stateful toggle buttons — always use `ConsoleSelectableButton`.
- **Banned**: Incorporating GPL-licensed code into OdinDeck's MIT codebase.

---

## 3. Focus & Scroll Restoration (`FocusMemoryStore`)

- Located in `ui/input/InitialFocusHelper.kt` and provided via `LocalFocusMemoryStore` (alongside `LocalSystemIconPack`).
- Persists `lastFocusedItemId` and `(firstVisibleItemIndex, firstVisibleItemScrollOffset)` across `HomeScreen`, `SystemLibraryScreen`, `SystemsScreen`, `StreamingScreen`, `AppDrawerContent`, `BiosBrowserScreen`, and `DownloadQueueScreen`.

---

## 4. Tailscale Integration, Dual-Endpoint Failover, Room v2, DataStore Favorites & SAF Offload

- **`core/network/TailscaleManager.kt`** & **`core/network/EndpointResolver.kt`**: Detects official Tailscale Android app (`com.tailscale.ipn`), tracks `100.64.0.0/10` VPN interfaces, and resolves ordered LAN/Tailscale endpoints (`AUTO`, `PREFER_LAN`, `FORCE_TAILSCALE`).
- **Room Database `version = 2` (`MIGRATION_1_2`) & DataStore Sets**: Zero Room migration required for `rev_13`. System favorites (`favoritePlatformSlugs`) and enabled plugins (`enabledPluginIds`) persist in DataStore.
- **VPN-Compatible UIDT Downloads & SAF Offload**: `RomDownloadJobService`, `RomDownloadEngine`, `DiskSpaceGuard`, and `SafDirectoryHelper` stream directly to SAF without `MANAGE_EXTERNAL_STORAGE`.

---

## 5. Systems vs. Streaming Reorganization, USBAnywhere Companion, Apollo Exact-JSON & Playnite Bridge

- Synced Playnite/Apollo PC games (`SourceType.PLAYNITE_PC`, `id = "pc_artemis"`) live in **Systems → PC Streaming** (canonical slug `"pc_streaming"`), hidden non-destructively when `PluginId.PC_STREAMING` is off.
- **Streaming Tab** hosts Artemis, PXPlay, XBXPlay, Xbox Cloud, Steam Link, and optional USBAnywhere, hidden when `PluginId.STREAMING_HUB` is off.
- **Optional USBAnywhere Companion (`UsbAnywhereClient.kt`)**: Managed via `PluginId.USB_ANYWHERE` (bidirectionally synced with `usbAnywhereEnabled`), disabled by default, zero GPL code.
- **Playnite Bridge (`playnite-bridge/`)**: UDP LAN Discovery (port `47996`), 6-digit pairing (`POST /api/v1/pair`), and 1-click Windows Firewall rule (`-Profile Any`).

---

## 6. Permanent 4-Source Artwork Scraper Pipeline & Coil Cache

- **Artwork Scrapers remain a permanent core feature** (never hidden by plugins): SteamGridDB API v2, ScreenScraper API v2, IGDB API v4, and zero-key Libretro Thumbnails (29 canonical systems), backed by Coil 3 `SingletonImageLoader` (25% RAM + `150MB` disk cache).

---

## 7. Canonical Platform Unification (`PlatformCanonicalizer`) & Unified Stats Dashboard

- `PlatformCanonicalizer` is the single source of truth for all 29 canonical console/platform slugs separating `"pc"` (`"Local PC"`) and `"pc_streaming"` (`"PC Streaming"`).
- `LauncherViewModel` combines Room flows with `favoritePlatformSlugs` and `enabledPluginIds` to filter disabled source plugins non-destructively and pin favorited systems to the top.

---

## 8. 4 Bundled WebP Icon Packs (144 Assets), Vector Fallbacks, OLED Black & Dynamic Console Theme

- 144 bundled `256×256` WebP assets across `silhouette`, `emblems`, `blueprint`, and `oled_neon` packs covering 29 systems + `default` + 6 streaming services, with procedural `Canvas` fallback and 4 built-in themes (`Dark`, `OLED Black`, `Light`, `Dynamic Console`).

---

## 9. Release Artifact Retention Policy

- Signed release APKs are produced automatically via GitHub Actions (`.github/workflows/build-release-apk.yml`) or locally via `./gradlew :app:assembleRelease` using gitignored `keystore.properties`.
- Whenever `playnite-bridge/` is modified, rebuild in Release mode (`dotnet build playnite-bridge/OdinDeckPlayniteBridge.csproj -c Release`), update `releases/playnite-bridge/` and `releases/OdinDeckPlayniteBridge-v<version>.pext`, and commit together with the source change.

---

## 10. Modular Plugin Engine (`core/plugin/`) & CI Release Signing (`rev_13`)

- **Pure Kotlin Core (`PluginContracts.kt` + `PluginRegistry.kt`)**: Zero Android/Compose imports. Defines `PluginId`, `PluginTier` (`BUILTIN`, `EXTERNAL_APK`), `PluginCapability`, `PluginQuickActionId`, `PluginHudBadgeId`, `@Serializable PluginManifest`, and Tier-2-ready `CompanionCardSpec` stub (preparing for `rev_14` Dual-Screen Companion and `rev_15` External APK / VITURE Beast XR).
- **6 Migrated Tier 1 Plugins**:
  1. `romm` (**RomM Server**) — gates `BIOS` tab, RomM Settings, RomM sync, and `SourceType.ROMM` visibility.
  2. `pc_streaming` (**PC Streaming**) — gates PC Streaming Settings, `Wake Gaming PC` Quick Console action, PC sync, and `SourceType.PLAYNITE_PC` visibility.
  3. `streaming_hub` (**Streaming Services**) — gates `Streaming` tab and Streaming Services Settings.
  4. `tailscale` (**Tailscale VPN**) — gates `TS` HUD badge, `Tailscale VPN` Quick Console toggle, and Tailscale Settings.
  5. `usbanywhere` (**USBAnywhere**) — default OFF; bidirectionally synced with `usbAnywhereEnabled`; gates `Open USBAnywhere` Quick Console button and auto-handoff.
  6. `retroachievements` (**RetroAchievements**) — gates RA Settings, RA tile counters, RA detail section, and RA refresh.
- **Zero-Data-Loss Upgrade (`ThemePack.kt`)**: `keyEnabledPlugins` + `keyPluginsMigrated` initializes upgrading `v1.0.0` installs to `PluginId.DEFAULT_UPGRADE_ENABLED` plus `usbanywhere` if `keyUsbAnywhereEnabled == true`.
- **CI Release Signing (`.github/workflows/build-release-apk.yml`)**: Runs `ktlintCheck`, `detekt`, and `testDebugUnitTest` on every push/PR, decodes `secrets.RELEASE_KEYSTORE_BASE64` into an ephemeral runner when configured, signs `app-release.apk`, and uploads it as a GitHub Actions artifact (falling back cleanly to `app-debug.apk` when secrets are absent).
