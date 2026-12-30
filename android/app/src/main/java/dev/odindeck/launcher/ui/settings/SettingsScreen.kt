package dev.odindeck.launcher.ui.settings

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.ClassifiedDisplay
import dev.odindeck.launcher.core.model.StorageSystemBreakdown
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.core.plugin.DiscoveredExternalPlugin
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.pc.PcStreamingClientUiState
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.redump.RedumpAuthManager
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.scraper.ScraperConnectionStatus
import dev.odindeck.launcher.data.seerr.SeerrAuthManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.PcStreamingUiState
import dev.odindeck.launcher.ui.RaUiState
import dev.odindeck.launcher.ui.RommConnectionUiState
import dev.odindeck.launcher.ui.ScraperUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.discover.SeerrUiState
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.JellyfinConnectionUiState
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrLiveImuSample
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

internal enum class SettingsCategory(
    val title: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val pluginId: String? = null,
) {
    STORAGE("Storage & Library", R.string.settings_category_storage, Icons.Rounded.Folder),
    EMULATORS("Emulators", R.string.settings_category_emulators, Icons.Rounded.Memory),
    SCRAPERS("Artwork Scrapers", R.string.settings_category_scrapers, Icons.Rounded.Image),
    ROMM("RomM Server", R.string.settings_category_romm, Icons.Rounded.Cloud, PluginId.ROMM),
    STREAMING_SERVICES(
        "Remote Play",
        R.string.settings_category_streaming_services,
        Icons.Rounded.LiveTv,
        PluginId.STREAMING_HUB,
    ),
    JELLYFIN("Jellyfin Media", R.string.settings_category_jellyfin, Icons.Rounded.Movie, PluginId.JELLYFIN),
    TAILSCALE("Tailscale VPN", R.string.settings_category_tailscale, Icons.Rounded.VpnKey, PluginId.TAILSCALE),
    RETROACHIEVEMENTS(
        "RetroAchievements",
        R.string.settings_category_retroachievements,
        Icons.Rounded.Star,
        PluginId.RETROACHIEVEMENTS,
    ),
    DUAL_SCREEN(
        "Dual-Screen",
        R.string.settings_category_dual_screen,
        Icons.Rounded.Splitscreen,
        PluginId.DUAL_SCREEN_COMPANION,
    ),
    XR_DISPLAY("External & XR", R.string.settings_category_xr_display, Icons.Rounded.Tv),
    APPEARANCE("Appearance & Audio", R.string.settings_category_appearance, Icons.Rounded.Palette),
    ROOT_SHIZUKU("Root & Shizuku", R.string.settings_category_root_shizuku, Icons.Rounded.AdminPanelSettings),
    SYSTEM("System & Device", R.string.settings_category_system, Icons.Rounded.Gamepad),
    EXTERNAL_PLUGINS("External Plugins", R.string.settings_category_external_plugins, Icons.Rounded.Extension),
}

internal data class SettingsScreenData(
    val prefs: LauncherPreferences,
    val availableThemes: List<ThemePack>,
    val emulators: List<ResolvedEmulator>,
    val streamingServices: List<ResolvedStreamingService>,
    val diagnostics: SaveStorageDiagnostics,
    val rommState: RommConnectionUiState,
    val pcStreamingState: PcStreamingUiState,
    val pcStreamingClientState: PcStreamingClientUiState = PcStreamingClientUiState(),
    val scraperState: ScraperUiState,
    val raState: RaUiState,
    val tailscaleStatus: TailscaleStatus,
    val storageBreakdown: List<StorageSystemBreakdown> = emptyList(),
    val scraperConnectionStates: Map<String, ScraperConnectionStatus> = emptyMap(),
    val libraryScrapeProgress: LibraryScrapeProgress = LibraryScrapeProgress(),
    val detectedDisplays: List<ClassifiedDisplay> = emptyList(),
    val externalPlugins: List<DiscoveredExternalPlugin> = emptyList(),
    val xrState: XrDeviceStateDto? = null,
    val liveImuFlow: StateFlow<XrLiveImuSample?>? = null,
    val jellyfinState: JellyfinConnectionUiState = JellyfinConnectionUiState(),
    val seerrState: SeerrUiState = SeerrUiState(),
    val redumpImporterState: RedumpImporterUiState = RedumpImporterUiState(),
)

internal class RommFormState(
    initialUrl: String,
    initialTailscaleUrl: String,
    initialTrust: Boolean,
) {
    var url by mutableStateOf(initialUrl)
    var tailscaleUrl by mutableStateOf(initialTailscaleUrl)
    var token by mutableStateOf("")
    var pairingCode by mutableStateOf("")
    var trustSelfSigned by mutableStateOf(initialTrust)
}

internal class PcStreamingFormState(
    initial: PcStreamingUiState,
) {
    var hostIp by mutableStateOf(initial.hostIp)
    var tailscaleHost by mutableStateOf(initial.tailscaleHost)
    var apolloUser by mutableStateOf(initial.apolloUser)
    var apolloPass by mutableStateOf("")
    var mac by mutableStateOf(initial.macAddress)
    var playniteToken by mutableStateOf("")
    var steamBpUuid by mutableStateOf(initial.steamBigPictureUuid)
    var pairingCode by mutableStateOf("")
}

internal class ScraperFormState(
    initial: ScraperUiState,
) {
    var sgdbKey by mutableStateOf("")
    var ssUser by mutableStateOf(initial.ssUsername)
    var ssPass by mutableStateOf("")
    var ssDevId by mutableStateOf("")
    var ssDevPass by mutableStateOf("")
    var igdbClientId by mutableStateOf(initial.igdbClientId)
    var igdbClientSecret by mutableStateOf("")
}

internal class RaFormState(
    initialUsername: String,
) {
    var raUser by mutableStateOf(initialUsername)
    var raKey by mutableStateOf("")
}

internal class DualScreenFormState(
    initialPort: Int,
) {
    var retroArchPortText by mutableStateOf(initialPort.toString())
    var exclusionInput by mutableStateOf("")
}

internal class JellyfinFormState(
    initialUrl: String,
    initialTailscaleUrl: String,
    initialConnectionMode: String,
    initialUsername: String,
    initialTrust: Boolean,
) {
    var url by mutableStateOf(initialUrl)
    var tailscaleUrl by mutableStateOf(initialTailscaleUrl)
    var connectionMode by mutableStateOf(initialConnectionMode)
    var username by mutableStateOf(initialUsername)
    var password by mutableStateOf("")
    var trustSelfSigned by mutableStateOf(initialTrust)
}

internal data class SettingsFormStates(
    val romm: RommFormState,
    val pcStreaming: PcStreamingFormState,
    val scraper: ScraperFormState,
    val ra: RaFormState,
    val dualScreen: DualScreenFormState,
    val jellyfin: JellyfinFormState,
    val seerr: SeerrFormState,
    val redumpImporter: RedumpImporterFormState,
)

@Composable
internal fun rememberSettingsFormStates(data: SettingsScreenData): SettingsFormStates {
    // The certificate switches save themselves. Rebuilding a form for one would throw away what was typed in it.
    val rommForm =
        remember(data.rommState.baseUrl, data.rommState.tailscaleUrl) {
            RommFormState(data.rommState.baseUrl, data.rommState.tailscaleUrl, data.rommState.trustSelfSigned)
        }
    val pcForm =
        remember(
            data.pcStreamingState.hostIp,
            data.pcStreamingState.tailscaleHost,
            data.pcStreamingState.apolloUser,
            data.pcStreamingState.macAddress,
            data.pcStreamingState.steamBigPictureUuid,
        ) {
            PcStreamingFormState(data.pcStreamingState)
        }
    val scraperForm =
        remember(data.scraperState.ssUsername, data.scraperState.igdbClientId) {
            ScraperFormState(data.scraperState)
        }
    val raForm = remember(data.raState.raUsername) { RaFormState(data.raState.raUsername) }
    val dualScreenForm = remember(data.prefs.dualScreenRetroArchPort) { DualScreenFormState(data.prefs.dualScreenRetroArchPort) }
    val jellyfinForm =
        remember(
            data.jellyfinState.baseUrl,
            data.jellyfinState.tailscaleUrl,
            data.jellyfinState.connectionMode,
            data.jellyfinState.username,
        ) {
            JellyfinFormState(
                data.jellyfinState.baseUrl,
                data.jellyfinState.tailscaleUrl,
                data.jellyfinState.connectionMode,
                data.jellyfinState.username,
                data.jellyfinState.trustSelfSigned,
            )
        }
    val seerrForm =
        remember(
            data.seerrState.baseUrl,
            data.seerrState.tailscaleUrl,
            data.seerrState.connectionMode,
        ) {
            SeerrFormState(
                data.seerrState.baseUrl,
                data.seerrState.tailscaleUrl,
                data.seerrState.connectionMode,
                data.seerrState.trustSelfSigned,
            )
        }
    val redumpForm =
        remember(
            data.redumpImporterState.baseUrl,
            data.redumpImporterState.tailscaleUrl,
        ) {
            RedumpImporterFormState(
                data.redumpImporterState.baseUrl,
                data.redumpImporterState.tailscaleUrl,
                data.redumpImporterState.trustSelfSigned,
            )
        }
    return remember(rommForm, pcForm, scraperForm, raForm, dualScreenForm, jellyfinForm, seerrForm, redumpForm) {
        SettingsFormStates(rommForm, pcForm, scraperForm, raForm, dualScreenForm, jellyfinForm, seerrForm, redumpForm)
    }
}

@Composable
fun SettingsScreen(
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    streamingServices: List<ResolvedStreamingService> = emptyList(),
    rommState: RommConnectionUiState = RommConnectionUiState(),
    pcStreamingState: PcStreamingUiState = PcStreamingUiState(),
    pcStreamingClientState: PcStreamingClientUiState = PcStreamingClientUiState(),
    scraperState: ScraperUiState = ScraperUiState(),
    raState: RaUiState = RaUiState(),
    tailscaleStatus: TailscaleStatus = TailscaleStatus(),
    storageBreakdown: List<StorageSystemBreakdown> = emptyList(),
    scraperConnectionStates: Map<String, ScraperConnectionStatus> = emptyMap(),
    libraryScrapeProgress: LibraryScrapeProgress = LibraryScrapeProgress(),
    detectedDisplays: List<ClassifiedDisplay> = emptyList(),
    externalPlugins: List<DiscoveredExternalPlugin> = emptyList(),
    xrState: XrDeviceStateDto? = null,
    liveImuFlow: StateFlow<XrLiveImuSample?>? = null,
    jellyfinState: JellyfinConnectionUiState = JellyfinConnectionUiState(),
    seerrState: SeerrUiState = SeerrUiState(),
    redumpImporterState: RedumpImporterUiState = RedumpImporterUiState(),
    initialSection: String? = null,
    onSelectSection: ((String) -> Unit)? = null,
    focusState: SettingsFocusState? = null,
    onUpdateFocusState: ((SettingsFocusState) -> Unit)? = null,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    var localFocusState by remember(initialSection) {
        mutableStateOf(SettingsFocusReducer.initial(initialSection))
    }
    val activeFocusState = focusState ?: localFocusState
    val updateFocusState: (SettingsFocusState) -> Unit = { updated ->
        if (onUpdateFocusState != null) onUpdateFocusState(updated) else localFocusState = updated
    }

    val visibleCategories =
        remember(prefs.enabledPluginIds) {
            val visibleKeys = PluginRegistry.visibleSettingsSections(prefs.enabledPluginIds)
            visibleKeys.mapNotNull { key ->
                SettingsCategory.entries.firstOrNull { it.name.equals(key, ignoreCase = true) }
            }
        }
    val selectedCategory =
        remember(activeFocusState.selectedCategoryName, visibleCategories) {
            val normalized = SettingsFocusReducer.normalizeCategory(activeFocusState.selectedCategoryName)
            visibleCategories.firstOrNull { it.name.equals(normalized, ignoreCase = true) }
                ?: visibleCategories.firstOrNull()
                ?: SettingsCategory.STORAGE
        }
    val isXrSectionMounted = selectedCategory == SettingsCategory.XR_DISPLAY
    LifecycleResumeEffect(isXrSectionMounted, actions.onSetImuTelemetryEnabled) {
        if (isXrSectionMounted) {
            actions.onSetImuTelemetryEnabled(true)
        }
        onPauseOrDispose {
            if (isXrSectionMounted) {
                actions.onSetImuTelemetryEnabled(false)
            }
        }
    }

    val detailFirstFocus = remember(selectedCategory) { FocusRequester() }
    val data =
        SettingsScreenData(
            prefs = prefs,
            availableThemes = availableThemes,
            emulators = emulators,
            streamingServices = streamingServices,
            diagnostics = diagnostics,
            rommState = rommState,
            pcStreamingState = pcStreamingState,
            pcStreamingClientState = pcStreamingClientState,
            scraperState = scraperState,
            raState = raState,
            tailscaleStatus = tailscaleStatus,
            storageBreakdown = storageBreakdown,
            scraperConnectionStates = scraperConnectionStates,
            libraryScrapeProgress = libraryScrapeProgress,
            detectedDisplays = detectedDisplays,
            externalPlugins = externalPlugins,
            xrState = xrState,
            liveImuFlow = liveImuFlow,
            jellyfinState = jellyfinState,
            seerrState = seerrState,
            redumpImporterState = redumpImporterState,
        )

    SettingsScreenLayout(
        visibleCategories = visibleCategories,
        selectedCategory = selectedCategory,
        data = data,
        activeFocusState = activeFocusState,
        updateFocusState = updateFocusState,
        onSelectSection = onSelectSection,
        detailFirstFocus = detailFirstFocus,
        actions = actions,
        modifier = modifier,
    )
}

@Composable
private fun SettingsScreenLayout(
    visibleCategories: List<SettingsCategory>,
    selectedCategory: SettingsCategory,
    data: SettingsScreenData,
    activeFocusState: SettingsFocusState,
    updateFocusState: (SettingsFocusState) -> Unit,
    onSelectSection: ((String) -> Unit)?,
    detailFirstFocus: FocusRequester,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val isCompactPortrait =
        dev.odindeck.launcher.ui.components
            .rememberIsCompactWidth()
    val showingDetail = activeFocusState.zone == SettingsFocusZone.DETAIL_PANE
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = if (isCompactPortrait && showingDetail) stringResource(selectedCategory.titleRes) else "Settings",
            subtitle =
                when {
                    isCompactPortrait && showingDetail -> "Settings"
                    isCompactPortrait -> "Select a category"
                    else -> "${stringResource(selectedCategory.titleRes)} • Press L1 / R1 to switch pages"
                },
            onBack =
                if (isCompactPortrait && showingDetail) {
                    { updateFocusState(SettingsFocusReducer.onBack(activeFocusState).state) }
                } else {
                    actions.onBack
                },
        )
        Spacer(Modifier.height(14.dp))
        val categoryRail: @Composable (Modifier) -> Unit = { railModifier ->
            SettingsCategoryRail(
                categories = visibleCategories,
                selected = selectedCategory,
                data = data,
                isRailZoneActive = activeFocusState.zone == SettingsFocusZone.CATEGORY_RAIL,
                onPreviewFocus = { cat ->
                    if (activeFocusState.selectedCategoryName != cat.name ||
                        activeFocusState.zone != SettingsFocusZone.CATEGORY_RAIL
                    ) {
                        updateFocusState(SettingsFocusReducer.onCategoryPreviewFocused(activeFocusState, cat.name))
                        onSelectSection?.invoke(cat.name)
                    }
                },
                onActivate = { cat ->
                    updateFocusState(SettingsFocusReducer.onCategoryActivated(activeFocusState, cat.name))
                    onSelectSection?.invoke(cat.name)
                },
                modifier = railModifier,
            )
        }
        val detailPane: @Composable (Modifier) -> Unit = { detailModifier ->
            SettingsDetailScrollPane(
                selectedCategory = selectedCategory,
                activeFocusState = activeFocusState,
                updateFocusState = updateFocusState,
                detailFirstFocus = detailFirstFocus,
                data = data,
                actions = actions,
                modifier = detailModifier,
            )
        }
        if (isCompactPortrait) {
            Box(modifier = Modifier.fillMaxSize().padding(bottom = 10.dp)) {
                if (!showingDetail) {
                    categoryRail(Modifier.fillMaxSize())
                } else {
                    detailPane(Modifier.fillMaxSize())
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxSize().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                categoryRail(Modifier.width(236.dp).fillMaxHeight())
                detailPane(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SettingsDetailScrollPane(
    selectedCategory: SettingsCategory,
    activeFocusState: SettingsFocusState,
    updateFocusState: (SettingsFocusState) -> Unit,
    detailFirstFocus: FocusRequester,
    data: SettingsScreenData,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    // Hoisted above LazyColumn so scrolling items off-screen never resets unsaved input text.
    val forms = rememberSettingsFormStates(data)
    val detailListState = rememberLazyListState()
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val inputModeManager = LocalInputModeManager.current

    LaunchedEffect(selectedCategory) {
        detailListState.scrollToItem(0)
    }

    LaunchedEffect(stageRestoreEpoch) {
        if (stageRestoreEpoch > 0 &&
            activeFocusState.zone == SettingsFocusZone.DETAIL_PANE &&
            activeFocusState.editingFieldKey == null
        ) {
            acquireFocusWithRetry(detailFirstFocus, inputModeManager)
        }
    }

    LaunchedEffect(activeFocusState.zone, activeFocusState.focusFirstDetailControl, selectedCategory) {
        if (activeFocusState.zone == SettingsFocusZone.DETAIL_PANE &&
            activeFocusState.focusFirstDetailControl &&
            activeFocusState.editingFieldKey == null
        ) {
            detailListState.scrollToItem(0)
            acquireFocusWithRetry(detailFirstFocus, inputModeManager)
            updateFocusState(SettingsFocusReducer.consumeDetailFirstFocusRequest(activeFocusState))
        }
    }

    val onRequestTextEdit: (String?) -> Unit = { key ->
        val next =
            if (key != null) {
                SettingsFocusReducer.onEnterTextEdit(activeFocusState, key)
            } else {
                SettingsFocusReducer.onExitTextEdit(activeFocusState)
            }
        updateFocusState(next)
    }

    LazyColumn(
        state = detailListState,
        contentPadding = ConsoleScreenChrome.ListContentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .onFocusChanged { state ->
                    if (state.hasFocus && activeFocusState.zone != SettingsFocusZone.DETAIL_PANE) {
                        updateFocusState(
                            SettingsFocusReducer.onDetailControlFocused(activeFocusState, selectedCategory.name),
                        )
                    }
                }.focusProperties {
                    canFocus = false
                    right = FocusRequester.Cancel
                }.focusGroup(),
    ) {
        settingsDetailItems(
            selectedCategory = selectedCategory,
            data = data,
            forms = forms,
            activeEditingFieldKey = activeFocusState.editingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
            detailFirstFocus = detailFirstFocus,
            actions = actions,
        )
    }
}

internal fun LazyListScope.settingsDetailItems(
    selectedCategory: SettingsCategory,
    data: SettingsScreenData,
    forms: SettingsFormStates,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    detailFirstFocus: FocusRequester,
    actions: SettingsActions,
) {
    when (selectedCategory) {
        SettingsCategory.STORAGE ->
            storageSettingsItems(
                prefs = data.prefs,
                storageBreakdown = data.storageBreakdown,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        SettingsCategory.EMULATORS ->
            emulatorsSettingsItems(data.emulators, detailFirstFocus, actions.onOpenGpuDriverManager)
        SettingsCategory.SCRAPERS ->
            scrapersSettingsItems(
                data = data,
                form = forms.scraper,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        SettingsCategory.ROMM ->
            rommWithRedumpSettingsItems(
                data = data,
                forms = forms,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        SettingsCategory.STREAMING_SERVICES ->
            remotePlayWithPcStreamingSettingsItems(
                data = data,
                forms = forms,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        SettingsCategory.JELLYFIN ->
            jellyfinWithSeerrSettingsItems(
                data = data,
                forms = forms,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        SettingsCategory.TAILSCALE ->
            tailscaleSettingsItems(data.prefs, data.tailscaleStatus, detailFirstFocus, actions)
        SettingsCategory.RETROACHIEVEMENTS ->
            retroAchievementsSettingsItems(
                data = data,
                form = forms.ra,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        else ->
            settingsSystemDetailItems(
                selectedCategory = selectedCategory,
                data = data,
                forms = forms,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                detailFirstFocus = detailFirstFocus,
                actions = actions,
            )
    }
}

private fun LazyListScope.remotePlayWithPcStreamingSettingsItems(
    data: SettingsScreenData,
    forms: SettingsFormStates,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    streamingServicesSettingsItems(data.prefs, data.streamingServices, firstControlFocus, actions)
    if (data.prefs.isPluginEnabled(PluginId.STREAMING_HUB)) {
        item(key = "remote_play_pc_divider") { Spacer(Modifier.height(10.dp)) }
        pcStreamingSettingsItems(
            prefs = data.prefs,
            pcState = data.pcStreamingState,
            pcClientState = data.pcStreamingClientState,
            form = forms.pcStreaming,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
            firstControlFocus = null,
            actions = actions,
        )
    }
}

private fun LazyListScope.rommWithRedumpSettingsItems(
    data: SettingsScreenData,
    forms: SettingsFormStates,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    rommSettingsItems(
        prefs = data.prefs,
        rommState = data.rommState,
        form = forms.romm,
        activeEditingFieldKey = activeEditingFieldKey,
        onRequestTextEdit = onRequestTextEdit,
        firstControlFocus = firstControlFocus,
        actions = actions,
    )
    if (data.prefs.isPluginEnabled(PluginId.ROMM)) {
        item(key = "romm_redump_divider") { Spacer(Modifier.height(10.dp)) }
        redumpImporterSettingsItems(
            prefs = data.prefs,
            state = data.redumpImporterState,
            form = forms.redumpImporter,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
            callbacks =
                RedumpSettingsCallbacks(
                    onToggleEnabled = { enabled -> actions.onTogglePlugin(PluginId.REDUMP_IMPORTER, enabled) },
                    onSave = actions.onSaveRedumpImporter,
                    onSetTrust = { actions.onSetServerTrust(RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER, it) },
                    onTest = actions.onTestRedumpImporter,
                    onDisconnect = actions.onDisconnectRedumpImporter,
                ),
        )
    }
}

private fun LazyListScope.jellyfinWithSeerrSettingsItems(
    data: SettingsScreenData,
    forms: SettingsFormStates,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    jellyfinSettingsItems(
        prefs = data.prefs,
        jellyfinState = data.jellyfinState,
        form = forms.jellyfin,
        activeEditingFieldKey = activeEditingFieldKey,
        onRequestTextEdit = onRequestTextEdit,
        firstControlFocus = firstControlFocus,
        actions = actions,
    )
    if (data.prefs.isPluginEnabled(PluginId.JELLYFIN)) {
        item(key = "jellyfin_seerr_divider") { Spacer(Modifier.height(10.dp)) }
        seerrSettingsItems(
            prefs = data.prefs,
            state = data.seerrState,
            form = forms.seerr,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
            callbacks =
                SeerrSettingsCallbacks(
                    onToggleEnabled = { enabled -> actions.onTogglePlugin(PluginId.SEERR, enabled) },
                    onSave = actions.onSaveSeerr,
                    onSetTrust = { actions.onSetServerTrust(SeerrAuthManager.CONFIG_KEY_SEERR, it) },
                    onTest = actions.onTestSeerr,
                    onDisconnect = actions.onDisconnectSeerr,
                ),
        )
    }
}

private fun LazyListScope.settingsSystemDetailItems(
    selectedCategory: SettingsCategory,
    data: SettingsScreenData,
    forms: SettingsFormStates,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    detailFirstFocus: FocusRequester,
    actions: SettingsActions,
) {
    when (selectedCategory) {
        SettingsCategory.DUAL_SCREEN ->
            dualScreenSettingsItems(
                prefs = data.prefs,
                detectedDisplays = data.detectedDisplays,
                form = forms.dualScreen,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        SettingsCategory.XR_DISPLAY ->
            xrDisplaySettingsItems(
                prefs = data.prefs,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = detailFirstFocus,
                actions = actions,
                xrState = data.xrState,
                liveImuFlow = data.liveImuFlow,
            )
        SettingsCategory.APPEARANCE ->
            appearanceSettingsItems(data.prefs, data.availableThemes, detailFirstFocus, actions)
        SettingsCategory.ROOT_SHIZUKU ->
            rootShizukuSettingsItems(data.prefs, data.diagnostics, detailFirstFocus, actions)
        SettingsCategory.SYSTEM ->
            systemSettingsItems(data.prefs, detailFirstFocus, actions)
        SettingsCategory.EXTERNAL_PLUGINS ->
            externalPluginsSettingsItems(
                prefs = data.prefs,
                externalPlugins = data.externalPlugins,
                firstControlFocus = detailFirstFocus,
                actions = actions,
            )
        else -> Unit
    }
}

@Composable
private fun SettingsCategoryRail(
    categories: List<SettingsCategory>,
    selected: SettingsCategory,
    data: SettingsScreenData,
    isRailZoneActive: Boolean,
    onPreviewFocus: (SettingsCategory) -> Unit,
    onActivate: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val railListState = rememberLazyListState()
    val railScope = rememberCoroutineScope()
    val railEntries = remember(categories) { buildGroupedRailItems(categories) }
    val requesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val inputModeManager = LocalInputModeManager.current
    var focusedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var previousZone by remember { mutableStateOf<SettingsFocusZone?>(null) }
    var previousEpoch by remember { mutableIntStateOf(stageRestoreEpoch) }

    val currentZone = if (isRailZoneActive) SettingsFocusZone.CATEGORY_RAIL else SettingsFocusZone.DETAIL_PANE
    LaunchedEffect(currentZone, selected, railEntries, stageRestoreEpoch) {
        val shouldFocus =
            shouldRequestRailFocus(
                previousZone = previousZone,
                currentZone = currentZone,
                previousStageEpoch = previousEpoch,
                currentStageEpoch = stageRestoreEpoch,
                railItemAlreadyFocused = focusedCategory == selected,
            )
        previousZone = currentZone
        previousEpoch = stageRestoreEpoch
        if (shouldFocus) {
            val selectedIndex = scrollIndexForCategory(railEntries, selected)
            val layoutInfo = railListState.layoutInfo
            val fullyVisibleIndices =
                layoutInfo.visibleItemsInfo
                    .filter { item ->
                        item.offset >= layoutInfo.viewportStartOffset &&
                            item.offset + item.size <= layoutInfo.viewportEndOffset
                    }.map { it.index }
                    .toSet()
            if (shouldScrollRailToSelected(selectedIndex, fullyVisibleIndices)) {
                railListState.animateScrollToItem(selectedIndex)
            }
            requesters[selected]?.let { acquireFocusWithRetry(it, inputModeManager) }
        }
    }

    LazyColumn(
        state = railListState,
        modifier =
            modifier
                .focusProperties {
                    canFocus = false
                    onEnter = {
                        requesters[selected]?.let { target ->
                            runCatching { target.requestFocus() }
                        }
                    }
                }.focusGroup(),
        contentPadding = ConsoleScreenChrome.ListContentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(railEntries, key = { it.key }) { entry ->
            when (entry) {
                is SettingsRailEntry.Header -> SettingsRailGroupHeader(title = entry.group.title)
                is SettingsRailEntry.Category -> {
                    val category = entry.category
                    SettingsRailItem(
                        category = category,
                        isSelected = category == selected,
                        isFirst = entry.isFirst,
                        isLast = entry.isLast,
                        statusDotActive = resolveRailStatusDot(category, data),
                        isDisabledPlugin = category.pluginId != null && !data.prefs.isPluginEnabled(category.pluginId),
                        focusRequester = requesters[category],
                        onFocusChanged = { isFocused ->
                            if (isFocused) {
                                focusedCategory = category
                                onPreviewFocus(category)
                                if (entry.isFirst &&
                                    shouldScrollToHeaderOnUp(
                                        railListState.firstVisibleItemIndex,
                                        railListState.firstVisibleItemScrollOffset,
                                    )
                                ) {
                                    railScope.launch { railListState.animateScrollToItem(0) }
                                }
                            } else if (focusedCategory == category) {
                                focusedCategory = null
                            }
                        },
                        onActivate = { onActivate(category) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsRailGroupHeader(title: String) {
    Text(
        text = title.uppercase(Locale.US),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .focusProperties { canFocus = false }
                .padding(start = 6.dp, top = 6.dp, bottom = 2.dp),
    )
}

internal fun resolveRailStatusDot(
    category: SettingsCategory,
    data: SettingsScreenData,
): Boolean? {
    if (category.pluginId != null && !data.prefs.isPluginEnabled(category.pluginId)) {
        return false
    }
    return when (category) {
        SettingsCategory.ROMM -> data.rommState.isConnected
        SettingsCategory.STREAMING_SERVICES -> true
        SettingsCategory.JELLYFIN -> data.jellyfinState.isConnected
        SettingsCategory.TAILSCALE -> data.tailscaleStatus.isConnected
        SettingsCategory.SCRAPERS -> data.prefs.enabledScraperIds.isNotEmpty()
        SettingsCategory.RETROACHIEVEMENTS -> data.raState.isConfigured
        SettingsCategory.DUAL_SCREEN -> true
        SettingsCategory.XR_DISPLAY -> data.xrState?.isConnected == true
        SettingsCategory.EXTERNAL_PLUGINS ->
            data.externalPlugins.any { data.prefs.isExternalPluginEnabled(it.manifest.id) }
        else -> null
    }
}

@Composable
private fun SettingsRailItem(
    category: SettingsCategory,
    isSelected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    statusDotActive: Boolean?,
    isDisabledPlugin: Boolean,
    focusRequester: FocusRequester?,
    onFocusChanged: (Boolean) -> Unit,
    onActivate: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        onFocusChanged(focused)
    }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .focusProperties {
                    left = FocusRequester.Cancel
                    if (isFirst) up = FocusRequester.Cancel
                    if (isLast) down = FocusRequester.Cancel
                }.onPreviewKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    if (native.action == KeyEvent.ACTION_DOWN && native.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        onActivate()
                        true
                    } else {
                        false
                    }
                }.consoleClickable(
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    interactionSource = interactionSource,
                    onClick = onActivate,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color =
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            border =
                if (!focused && !isSelected) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                } else {
                    null
                },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            SettingsRailRowContent(
                category = category,
                isSelected = isSelected,
                statusDotActive = statusDotActive,
                isDisabledPlugin = isDisabledPlugin,
            )
        }
    }
}

@Composable
private fun SettingsRailRowContent(
    category: SettingsCategory,
    isSelected: Boolean,
    statusDotActive: Boolean?,
    isDisabledPlugin: Boolean = false,
) {
    val contentAlpha = if (isDisabledPlugin && !isSelected) 0.55f else 1f
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = category.icon,
            contentDescription = null,
            tint =
                if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
            modifier = Modifier.size(18.dp).alpha(contentAlpha),
        )
        Text(
            text = stringResource(category.titleRes),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color =
                if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).alpha(contentAlpha),
        )
        if (statusDotActive != null) {
            Box(
                modifier =
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (statusDotActive) {
                                Color(0xFF34D399)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
            )
        }
    }
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    subtitle: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SettingsStatusPill(
    text: String,
    active: Boolean,
) {
    val accent = if (active) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.16f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
