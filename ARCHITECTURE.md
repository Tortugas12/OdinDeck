# OdinDeck Architecture & Invariants (`rev_04` / v0.5.0)

`OdinDeck` (`dev.odindeck.launcher`) is an Android 15 handheld gaming launcher designed for the AYN Odin 3 Pro (16:9 landscape, 120Hz) with gamepad-first navigation, least-privilege SAF storage, RomM + Local ROM + Playnite/Apollo PC streaming libraries, and deterministic UI state machines.

---

## 1. Navigation & Back Hierarchy

### Tab-Isolated Navigation (`ConsoleNavReducer`)
- Located in `ui/ConsoleNavState.kt`.
- Every top-level `ConsoleTab` (`HOME`, `ALL_GAMES`, `SYSTEMS`, `STREAMING`, `APPS`, `BIOS`, `DOWNLOADS`) owns an isolated backstack inside `ConsoleNavState.tabStacks`.
- Switching tabs via `L1` / `R1` or HUD pills **never** stacks one tab onto another.
- Pressing `B` / Back at any tab root is a strict no-op (`BackEffect.CONSUMED_AT_TAB_ROOT`) and never jumps back to Home.

### Two-Zone Settings Focus & 3-Level Back Hierarchy (`SettingsFocusReducer`)
- Located in `ui/settings/SettingsFocusState.kt` and wired into `ui/OdinDeckAppHost.kt` + `ui/settings/SettingsScreen.kt`.
- Settings is split into two explicit `focusGroup()` zones:
  - `SettingsFocusZone.CATEGORY_RAIL` — left navigation rail with per-category `FocusRequester` map; D-pad/analog up/down previews the highlighted category live in the right pane without stealing focus.
  - `SettingsFocusZone.DETAIL_PANE` — right scrollable `Column` (`verticalScroll` + `focusGroup()`, never a lazy single-item `LazyColumn`) so every interactive control is composed and reachable.
- Pressing `A` / tap on a category transfers focus into the first interactive control in `SettingsDetailPane`.
- Both `GamepadAction.BACK` (`B`) and Android `BackHandler` route through `SettingsFocusReducer.onBack`:
  1. **Level 1 (`editingFieldKey != null`)** → closes the IME, deselects the field (`CLOSED_KEYBOARD_AND_DESELECTED_FIELD`), and restores the focus ring to that field's outer container.
  2. **Level 2 (`zone == DETAIL_PANE`)** → returns focus to the active category in `CATEGORY_RAIL` (`RETURNED_TO_CATEGORY_RAIL`).
  3. **Level 3 (`zone == CATEGORY_RAIL`)** → exits Settings (`EXIT_SETTINGS`) and restores the exact prior tab, focused item/control, and scroll offset.
- `UnifiedFilterBar` follows the same gated IME contract: pressing `B` while editing the search `ConsoleTextField` closes the keyboard & deselects the search field first; a second `B` closes the filter bar.

---

## 2. Universal Focus Outline & Banned Anti-Patterns (`ConsoleControls.kt`)

- Located in `ui/components/ConsoleControls.kt`.
- Every focusable interactive control across every screen, modal, and onboarding view MUST render the identical `consoleFocusRing` gradient outline (`2.5.dp`, `Brush.linearGradient(primary, secondary)`) used by game and system tiles.
- Standard primitives:
  - `ConsoleButton`, `ConsoleTonalButton`, `ConsoleOutlinedButton`, `ConsoleTextButton`
  - `ConsoleFilterChip`
  - `ConsoleToggleRow` (single row focus target; inner `Switch` uses `focusProperties { canFocus = false }`)
  - `ConsoleStepperRow` (gamepad `-` / `+` buttons with focus rings)
  - `ConsoleTextField` (focus-first container: D-pad/analog browses freely without opening the IME; `A` or tap enters edit mode and shows the keyboard; `B` / Back / Done hides the keyboard and keeps the focus ring on the field)

### Banned Anti-Patterns (Enforced by CI / Static Audit)
- **Banned**: Raw focusable Material3 `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`, `FilterChip`, `Switch`, or `OutlinedTextField` outside `ConsoleControls.kt` (only touch-only header/row badges explicitly marked `Modifier.focusProperties { canFocus = false }` are exempt).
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
  - `StreamingScreen` (`"tab:STREAMING"`) — restores exact PC game tile and grid scroll offset.
  - `AndroidAppsScreen` (`"tab:APPS"`) — restores exact app tile and grid scroll offset.
  - `BiosBrowserScreen` (`"tab:BIOS"`) — restores exact BIOS row and `LazyColumn` scroll offset.
  - `DownloadQueueScreen` (`"tab:DOWNLOADS"`) — restores exact download task card and `LazyColumn` scroll offset.

---

## 4. Canonical Platform Unification (`PlatformCanonicalizer`)

- Located in `core/model/PlatformCanonicalizer.kt`.
- Single source of truth for all 28 canonical console slugs, alias mappings (e.g., `gc`/`ngc`/`gamecube` → `ngc`; `ds`/`nds` → `nds`; `3ds`/`n3ds` → `3ds`; `ps`/`ps1`/`psx` → `psx`; `vita`/`psvita` → `psvita`; `md`/`megadrive`/`genesis` → `genesis`), and formal display names/abbreviations.
- **Database pruning**: Both `RommSyncRepository.syncFullCatalog()` and `LocalRomScanner.scanBaseRomFolder()` call `PlatformDao.pruneMissingBySource(...)` and preserve existing `customIconPath` values across re-syncs.
- **Canonical view merging**:
  - `LauncherViewModel.platforms` combines `PlatformDao.observeAll()` and `GameDao.observeAllVisible()` through `PlatformCanonicalizer.mergePlatforms(...)`, collapsing duplicate folders (`ngc/` + `gc/`) and overlapping sources (RomM + Local) into one unified `canonical_<slug>` system with deduplicated counts.
  - `LauncherViewModel.filteredPlatformGames` resolves canonical and legacy platform IDs through `PlatformCanonicalizer.mergeGamesForCanonicalPlatform(...)`, deduplicating by normalized title while preferring installed entries with a `localPath` and enriching them with RomM artwork/RetroAchievements/playtime metadata.
  - Custom system icons set in `MainActivity.pickSystemIconLauncher` or reset in `LauncherViewModel.resetCustomSystemIcon` update all underlying `PlatformEntity` rows matching that canonical slug via `PlatformDao.updateCustomIconForIds(...)`.

---

## 5. Controller-Based System Icons & Dynamic Console Theme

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
