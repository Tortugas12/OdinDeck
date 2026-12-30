package dev.odindeck.launcher.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.HostDeps
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.jellyfin.JellyfinLibraryUiState
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun GlobalSearchOverlay(
    deps: HostDeps,
    navState: ConsoleNavState,
    prefs: LauncherPreferences,
    isEditingSearch: Boolean,
    onEditingSearchChange: (Boolean) -> Unit,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = rememberGlobalSearchResults(deps = deps, prefs = prefs, query = query)
    val inputFocusRequester = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    var panelHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { acquireFocusWithRetry(inputFocusRequester, inputModeManager) }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (overlayRecoveryEpoch > 0 && !panelHasFocus && !isEditingSearch) {
            acquireFocusWithRetry(inputFocusRequester, inputModeManager)
        }
    }
    val onSelectResult: (GlobalSearchResult) -> Unit = { selected ->
        onDismiss()
        dispatchSearchSelection(selected, deps, navState, onUpdateNav)
    }

    val density = LocalDensity.current
    val ime = WindowInsets.ime
    // An open keyboard leaves little height on a phone held sideways. The results need all of it.
    val keyboardOpen by remember(density, ime) { derivedStateOf { ime.getBottom(density) > 0 } }
    val edge = if (keyboardOpen) 6.dp else null

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                    .focusProperties { canFocus = false },
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .imePadding()
                    .padding(top = edge ?: 42.dp, start = 24.dp, end = 24.dp, bottom = edge ?: 48.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .onFocusChanged { panelHasFocus = it.hasFocus }
                    .onPreviewKeyEvent { keyEvent ->
                        val ch = if (isEditingSearch) null else extractPrintableChar(keyEvent.nativeKeyEvent)
                        if (ch != null) {
                            query += ch
                            onEditingSearchChange(true)
                            inputFocusRequester.requestFocus()
                            true
                        } else {
                            false
                        }
                    }.focusProperties {
                        canFocus = false
                        onExit = { cancelFocusChange() }
                    }.focusGroup(),
        ) {
            GlobalSearchPanelContent(
                query = query,
                results = results,
                isEditingSearch = isEditingSearch,
                isCompact = keyboardOpen,
                inputFocusRequester = inputFocusRequester,
                onQueryChange = { query = it },
                onEditingSearchChange = onEditingSearchChange,
                onSelectResult = onSelectResult,
            )
        }
    }
}

@Composable
private fun rememberGlobalSearchResults(
    deps: HostDeps,
    prefs: LauncherPreferences,
    query: String,
): List<GlobalSearchResult> {
    val games by deps.launcherViewModel.allGames.collectAsStateWithLifecycle()
    val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
    val streamingServices by deps.streamingServicesViewModel.services.collectAsStateWithLifecycle()
    val jellyfinLibState by
        deps.jellyfinViewModel?.libraryState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinLibraryUiState()) }
    val mediaItems =
        remember(prefs.enabledPluginIds, jellyfinLibState) {
            if (PluginId.JELLYFIN in prefs.enabledPluginIds) {
                (jellyfinLibState.continueWatching + jellyfinLibState.movies + jellyfinLibState.tvShows).distinctBy { it.id }
            } else {
                emptyList()
            }
        }
    val settingsTargets =
        remember(prefs.enabledPluginIds) {
            GlobalSearchEngine.defaultSettingsTargets(PluginRegistry.visibleSettingsSections(prefs.enabledPluginIds))
        }
    val results by
        produceState(
            initialValue = emptyList<GlobalSearchResult>(),
            query,
            games,
            apps,
            streamingServices,
            mediaItems,
            settingsTargets,
        ) {
            if (query.isNotBlank()) delay(SEARCH_DEBOUNCE_MS)
            value =
                withContext(Dispatchers.Default) {
                    GlobalSearchEngine.search(
                        query = query,
                        games = games,
                        apps = apps,
                        streamingServices = streamingServices,
                        visibleSettingsSections = settingsTargets,
                        mediaItems = mediaItems,
                    )
                }
        }
    return results
}

private fun dispatchSearchSelection(
    selected: GlobalSearchResult,
    deps: HostDeps,
    navState: ConsoleNavState,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    when (selected) {
        is GlobalSearchResult.GameResult -> deps.launchOrDownload(selected.game)
        is GlobalSearchResult.AppResult ->
            deps.settingsViewModel.buildAppLaunchIntent(selected.app.packageName)?.let { intent ->
                deps.launcherViewModel.companionRuntime.externalLaunchCoordinator
                    .launchExternalApp(intent, selected.app.packageName)
            }
        is GlobalSearchResult.StreamingResult -> {
            val coordinator = deps.launcherViewModel.companionRuntime.externalLaunchCoordinator
            deps.streamingServicesViewModel.launchService(
                service = selected.service,
                onLaunchIntent = { intent ->
                    coordinator.launchExternalApp(
                        intent = intent,
                        targetPackage = intent.component?.packageName ?: intent.`package`,
                    )
                },
                onBanner = { msg, isError -> deps.launcherViewModel.postBanner(msg, isError) },
            )
        }
        is GlobalSearchResult.MediaResult -> {
            deps.jellyfinViewModel?.selectMediaItem(selected.item)
            onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.MEDIA))
        }
        is GlobalSearchResult.SettingsResult ->
            onUpdateNav(ConsoleNavReducer.openSettings(navState, selected.target.sectionKey))
    }
}

@Composable
private fun GlobalSearchPanelContent(
    query: String,
    results: List<GlobalSearchResult>,
    isEditingSearch: Boolean,
    isCompact: Boolean,
    inputFocusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onEditingSearchChange: (Boolean) -> Unit,
    onSelectResult: (GlobalSearchResult) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = if (isCompact) 6.dp else 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ConsoleTextField(
                fieldKey = GLOBAL_SEARCH_FIELD_KEY,
                value = query,
                onValueChange = onQueryChange,
                activeEditingFieldKey = if (isEditingSearch) GLOBAL_SEARCH_FIELD_KEY else null,
                onRequestEdit = { key -> onEditingSearchChange(key != null) },
                placeholder = stringResource(R.string.ui_search_everything),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            val clearInteraction = remember { MutableInteractionSource() }
                            val clearFocused by clearInteraction.collectIsFocusedAsState()
                            IconButton(
                                onClick = { onQueryChange("") },
                                interactionSource = clearInteraction,
                                modifier =
                                    Modifier.consoleFocusRing(
                                        isFocused = clearFocused,
                                        cornerRadius = 12.dp,
                                        primaryColor = MaterialTheme.colorScheme.primary,
                                        secondaryColor = MaterialTheme.colorScheme.secondary,
                                    ),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ui_clear_search))
                            }
                        }
                    } else {
                        null
                    },
                imeAction = ImeAction.Search,
                onImeAction = {
                    onEditingSearchChange(false)
                    results.firstOrNull()?.let(onSelectResult)
                },
                focusRequester = inputFocusRequester,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(if (isCompact) 2.dp else 10.dp))
        Text(
            text =
                if (query.isBlank()) {
                    stringResource(R.string.ui_quick_jumps_recent_games)
                } else {
                    stringResource(R.string.ui_results, results.size)
                },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        Spacer(Modifier.height(if (isCompact) 2.dp else 6.dp))
        if (results.isEmpty() && query.isNotBlank()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = if (isCompact) 6.dp else 28.dp),
            ) {
                Text(
                    text = stringResource(R.string.ui_no_matches_for, query.trim()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 4.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            ) {
                items(
                    items = results,
                    key = { it.stableKey },
                    contentType = { it::class.simpleName },
                ) { item ->
                    GlobalSearchResultRow(item = item, onClick = { onSelectResult(item) })
                }
            }
        }
    }
}

@Composable
private fun GlobalSearchResultRow(
    item: GlobalSearchResult,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val (icon, badge) = resolveResultPresentation(item)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)) else null,
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 12.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (focused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.displaySubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
    }
}

private fun resolveResultPresentation(item: GlobalSearchResult): Pair<ImageVector, String> =
    when (item) {
        is GlobalSearchResult.GameResult -> Icons.Rounded.SportsEsports to "GAME"
        is GlobalSearchResult.AppResult -> Icons.Rounded.Apps to "APP"
        is GlobalSearchResult.StreamingResult -> Icons.Rounded.CloudQueue to "STREAM"
        is GlobalSearchResult.MediaResult -> Icons.Rounded.Movie to "VIDEOS"
        is GlobalSearchResult.SettingsResult -> Icons.Rounded.Settings to "SETTINGS"
    }

private fun extractPrintableChar(native: android.view.KeyEvent): Char? {
    if (native.action != android.view.KeyEvent.ACTION_DOWN) return null
    if (native.isCtrlPressed || native.isAltPressed || native.isMetaPressed) return null
    val ch = native.unicodeChar
    if (ch == 0 || Character.isISOControl(ch)) return null
    return ch.toChar()
}

private const val GLOBAL_SEARCH_FIELD_KEY = "global_search"
private const val SEARCH_DEBOUNCE_MS = 100L
