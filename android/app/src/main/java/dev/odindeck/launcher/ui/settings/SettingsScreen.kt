package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.RommConnectionUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleStepperRow
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

private enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
) {
    ROMM_BIOS("RomM & BIOS", Icons.Rounded.Cloud),
    STORAGE("Storage & Folders", Icons.Rounded.Folder),
    APPEARANCE("Appearance & Audio", Icons.Rounded.Palette),
    PC_STREAMING("PC Streaming", Icons.Rounded.Computer),
    EMULATORS("Emulators", Icons.Rounded.Memory),
    SCRAPERS_RA("Scrapers & RA", Icons.Rounded.Star),
    SYSTEM("System & Home", Icons.Rounded.Gamepad),
}

@Composable
fun SettingsScreen(
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    rommState: RommConnectionUiState = RommConnectionUiState(),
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

    val selectedCategory =
        remember(activeFocusState.selectedCategoryName) {
            SettingsCategory.entries.firstOrNull {
                it.name.equals(activeFocusState.selectedCategoryName, ignoreCase = true)
            } ?: SettingsCategory.ROMM_BIOS
        }

    val detailFirstFocus = remember(selectedCategory) { FocusRequester() }

    LaunchedEffect(activeFocusState.zone, selectedCategory) {
        if (activeFocusState.zone == SettingsFocusZone.DETAIL_PANE && activeFocusState.editingFieldKey == null) {
            withFrameNanos { }
            runCatching { detailFirstFocus.requestFocus() }
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "Settings",
            subtitle = "${selectedCategory.title} • Press L1 / R1 to switch categories",
            onBack = actions.onBack,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SettingsCategoryRail(
                selected = selectedCategory,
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
                modifier = Modifier.width(220.dp).fillMaxHeight(),
            )
            SettingsDetailScrollPane(
                selectedCategory = selectedCategory,
                activeFocusState = activeFocusState,
                updateFocusState = updateFocusState,
                detailFirstFocus = detailFirstFocus,
                prefs = prefs,
                availableThemes = availableThemes,
                emulators = emulators,
                diagnostics = diagnostics,
                rommState = rommState,
                actions = actions,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun SettingsDetailScrollPane(
    selectedCategory: SettingsCategory,
    activeFocusState: SettingsFocusState,
    updateFocusState: (SettingsFocusState) -> Unit,
    detailFirstFocus: FocusRequester,
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    rommState: RommConnectionUiState,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val detailScrollState = rememberScrollState()
    LaunchedEffect(selectedCategory) {
        detailScrollState.scrollTo(0)
    }

    Column(
        modifier =
            modifier
                .verticalScroll(detailScrollState)
                .focusGroup()
                .onFocusChanged { state ->
                    if (state.hasFocus && activeFocusState.zone != SettingsFocusZone.DETAIL_PANE) {
                        updateFocusState(
                            SettingsFocusReducer.onCategoryActivated(activeFocusState, selectedCategory.name),
                        )
                    }
                }.padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingsDetailPane(
            category = selectedCategory,
            prefs = prefs,
            availableThemes = availableThemes,
            emulators = emulators,
            diagnostics = diagnostics,
            rommState = rommState,
            activeEditingFieldKey = activeFocusState.editingFieldKey,
            onRequestTextEdit = { key ->
                val next =
                    if (key != null) {
                        SettingsFocusReducer.onEnterTextEdit(activeFocusState, key)
                    } else {
                        SettingsFocusReducer.onExitTextEdit(activeFocusState)
                    }
                updateFocusState(next)
            },
            firstControlFocus = detailFirstFocus,
            actions = actions,
        )
    }
}

@Composable
private fun SettingsCategoryRail(
    selected: SettingsCategory,
    isRailZoneActive: Boolean,
    onPreviewFocus: (SettingsCategory) -> Unit,
    onActivate: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val requesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }

    LaunchedEffect(isRailZoneActive, selected) {
        if (isRailZoneActive) {
            withFrameNanos { }
            runCatching { requesters[selected]?.requestFocus() }
        }
    }

    LazyColumn(
        modifier = modifier.focusGroup(),
        contentPadding = ConsoleScreenChrome.ListBottomPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(SettingsCategory.entries, key = { it.name }) { category ->
            val isSelected = category == selected
            val interactionSource = remember { MutableInteractionSource() }
            val focused by interactionSource.collectIsFocusedAsState()
            LaunchedEffect(focused) {
                if (focused) onPreviewFocus(category)
            }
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
                        ).consoleClickable(
                            interactionSource = interactionSource,
                            onClick = { onActivate(category) },
                            focusRequester = requesters[category],
                        ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDetailPane(
    category: SettingsCategory,
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    rommState: RommConnectionUiState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    when (category) {
        SettingsCategory.ROMM_BIOS ->
            RommSettingsCard(
                rommState = rommState,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = firstControlFocus,
                actions = actions,
            )
        SettingsCategory.STORAGE ->
            StorageAndSavesCard(
                prefs = prefs,
                diagnostics = diagnostics,
                firstControlFocus = firstControlFocus,
                actions = actions,
            )
        SettingsCategory.APPEARANCE ->
            AppearanceAndAudioCard(
                prefs = prefs,
                themes = availableThemes,
                firstControlFocus = firstControlFocus,
                actions = actions,
            )
        SettingsCategory.PC_STREAMING ->
            PcStreamingSettingsCard(
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = firstControlFocus,
                onSavePcStreaming = actions.onSavePcStreaming,
            )
        SettingsCategory.EMULATORS ->
            EmulatorSummaryCard(
                emulators = emulators,
                firstControlFocus = firstControlFocus,
            )
        SettingsCategory.SCRAPERS_RA ->
            ScrapersAndRaCard(
                prefs = prefs,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                firstControlFocus = firstControlFocus,
                onSaveScraperRa = actions.onSaveScraperRa,
                onUpdatePrefs = actions.onUpdatePrefs,
            )
        SettingsCategory.SYSTEM ->
            SystemAndHomeCard(
                prefs = prefs,
                firstControlFocus = firstControlFocus,
                onUpdatePrefs = actions.onUpdatePrefs,
                onRequestHomeRole = actions.onRequestHomeRole,
            )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RommSettingsCard(
    rommState: RommConnectionUiState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    var url by remember(rommState.baseUrl) { mutableStateOf(rommState.baseUrl) }
    var token by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var trustSelfSigned by remember(rommState.trustSelfSigned) { mutableStateOf(rommState.trustSelfSigned) }

    SettingsCard("RomM Server & BIOS Manager") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusColor = if (rommState.isConnected) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
            val statusText =
                when {
                    rommState.isChecking -> "Connecting..."
                    rommState.isConnected ->
                        buildString {
                            append("Connected")
                            if (rommState.username.isNotBlank()) append(" (${rommState.username})")
                        }
                    else -> "Not Connected"
                }
            Text(text = statusText, color = statusColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            if (rommState.lastSyncAt > 0L) {
                Text(
                    text = "Synced ${ParsingUtils.formatRelativeTime(rommState.lastSyncAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        rommState.statusError?.takeIf { it.isNotBlank() }?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        ConsoleTextField(
            fieldKey = "romm_url",
            value = url,
            onValueChange = { url = it },
            label = "Server URL or LAN IP",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            focusRequester = firstControlFocus,
            modifier = Modifier.fillMaxWidth(),
        )
        ConsoleTextField(
            fieldKey = "romm_token",
            value = token,
            onValueChange = { token = it },
            label = "Client API Token (rmm_...)",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
        ConsoleTextField(
            fieldKey = "romm_pairing_code",
            value = pairingCode,
            onValueChange = { pairingCode = it },
            label = "Or 8-digit Pairing Code",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
        ConsoleToggleRow("Trust Self-Signed LAN Certs", trustSelfSigned) { trustSelfSigned = it }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = { actions.onSaveRomm(url, token, trustSelfSigned) }) { Text("Save Token") }
            ConsoleTonalButton(onClick = { actions.onPairRommCode(url, pairingCode, trustSelfSigned) }) { Text("Pair Code") }
            ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text("Open BIOS Manager") }
        }
        if (rommState.isConnected) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTonalButton(onClick = actions.onSyncRommNow) { Text("Sync Now") }
                ConsoleTonalButton(onClick = actions.onTestRomm) { Text("Test Connection") }
                ConsoleOutlinedButton(onClick = actions.onDisconnectRomm) { Text("Disconnect") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageAndSavesCard(
    prefs: LauncherPreferences,
    diagnostics: SaveStorageDiagnostics,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    SettingsCard("Least-Privilege SAF Folders & Android 15 Save Bridge") {
        Text(
            text = "OdinDeck uses Android SAF folder permissions only — no All Files Access required.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Base ROM Folder: ${prefs.baseRomDisplayName.ifBlank { "Not selected" }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        Text(
            text = "Base BIOS Folder: ${prefs.baseBiosDisplayName.ifBlank { "Not selected" }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTonalButton(onClick = actions.onPickRomFolder, focusRequester = firstControlFocus) {
                Text("Pick ROM Folder")
            }
            ConsoleTonalButton(onClick = actions.onPickBiosFolder) { Text("Pick BIOS Folder") }
            ConsoleTonalButton(onClick = actions.onPickThemesFolder) { Text("Themes Folder") }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = actions.onScanLocalRoms) { Text("Scan Local ROMs") }
            ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text("Browse RomM BIOS") }
        }
        ConsoleToggleRow("Flat BIOS Folder Layout (no platform subfolder)", prefs.biosFlatLayout) { v ->
            actions.onUpdatePrefs { it.copy(biosFlatLayout = v) }
        }
        ConsoleToggleRow("Enable Root (libsu) for Android/data Saves", prefs.allowRootSaves) { v ->
            actions.onUpdatePrefs { it.copy(allowRootSaves = v) }
        }
        ConsoleToggleRow("Enable Shizuku Fallback for Android/data Saves", prefs.allowShizukuSaves) { v ->
            actions.onUpdatePrefs { it.copy(allowShizukuSaves = v) }
        }
        Text(
            text =
                "Active Locked-Save Tier: ${diagnostics.activeLockedTier.name} " +
                    "(Root: ${diagnostics.rootGranted}, Shizuku: ${diagnostics.shizukuAvailable})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceAndAudioCard(
    prefs: LauncherPreferences,
    themes: List<ThemePack>,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    SettingsCard("Theme Pack, Motion & Console Audio") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            themes.forEachIndexed { index, pack ->
                val requester = if (index == 0) firstControlFocus else null
                if (prefs.activeThemeId == pack.id) {
                    ConsoleButton(onClick = { actions.onSelectTheme(pack) }, focusRequester = requester) {
                        Text(pack.name)
                    }
                } else {
                    ConsoleTonalButton(onClick = { actions.onSelectTheme(pack) }, focusRequester = requester) {
                        Text(pack.name)
                    }
                }
            }
        }
        ConsoleStepperRow(
            label = "Hero Blur Radius: ${prefs.heroBlurDp.toInt()} dp",
            fraction = (prefs.heroBlurDp / 32f).coerceIn(0f, 1f),
            onDecrement = { actions.onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp - 2f).coerceAtLeast(0f)) } },
            onIncrement = { actions.onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp + 2f).coerceAtMost(32f)) } },
            firstFocusRequester = if (themes.isEmpty()) firstControlFocus else null,
        )
        ConsoleStepperRow(
            label = "Hero Dimming: ${(prefs.heroDimAlpha * 100).toInt()}%",
            fraction = prefs.heroDimAlpha.coerceIn(0f, 1f),
            onDecrement = { actions.onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha - 0.05f).coerceAtLeast(0.25f)) } },
            onIncrement = { actions.onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha + 0.05f).coerceAtMost(0.92f)) } },
        )
        ConsoleToggleRow("Haptic Feedback", prefs.hapticsEnabled) { v ->
            actions.onUpdatePrefs { it.copy(hapticsEnabled = v) }
        }
        ConsoleToggleRow("Procedural UI Sound Effects", prefs.sfxEnabled) { v ->
            actions.onUpdatePrefs { it.copy(sfxEnabled = v) }
        }
    }
}

@Composable
private fun PcStreamingSettingsCard(
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    onSavePcStreaming: (String, String, String, String, String, String) -> Unit,
) {
    var hostIp by remember { mutableStateOf("") }
    var apolloUser by remember { mutableStateOf("") }
    var apolloPass by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf("") }
    var playniteToken by remember { mutableStateOf("") }
    var steamBpUuid by remember { mutableStateOf("") }

    SettingsCard("PC Streaming (Apollo + Artemis + Playnite Bridge)") {
        ConsoleTextField(
            fieldKey = "pc_host_ip",
            value = hostIp,
            onValueChange = { hostIp = it },
            label = "PC LAN IP Address",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            focusRequester = firstControlFocus,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ConsoleTextField(
                fieldKey = "pc_apollo_user",
                value = apolloUser,
                onValueChange = { apolloUser = it },
                label = "Apollo Username",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
            ConsoleTextField(
                fieldKey = "pc_apollo_pass",
                value = apolloPass,
                onValueChange = { apolloPass = it },
                label = "Apollo Password",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
        }
        ConsoleTextField(
            fieldKey = "pc_playnite_token",
            value = playniteToken,
            onValueChange = { playniteToken = it },
            label = "Playnite Bridge Bearer Token (Port 47995)",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ConsoleTextField(
                fieldKey = "pc_mac",
                value = mac,
                onValueChange = { mac = it },
                label = "PC MAC (Wake-on-LAN)",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
            ConsoleTextField(
                fieldKey = "pc_steam_bp_uuid",
                value = steamBpUuid,
                onValueChange = { steamBpUuid = it },
                label = "Steam Big Picture AppUUID",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
        }
        ConsoleButton(onClick = { onSavePcStreaming(hostIp, apolloUser, apolloPass, mac, playniteToken, steamBpUuid) }) {
            Text("Save PC Streaming Config")
        }
    }
}

@Composable
private fun ScrapersAndRaCard(
    prefs: LauncherPreferences,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    onSaveScraperRa: (String, String, String) -> Unit,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
) {
    var sgdbKey by remember { mutableStateOf("") }
    var raUser by remember { mutableStateOf("") }
    var raKey by remember { mutableStateOf("") }

    SettingsCard("Artwork Scrapers & RetroAchievements") {
        ConsoleTextField(
            fieldKey = "sgdb_key",
            value = sgdbKey,
            onValueChange = { sgdbKey = it },
            label = "SteamGridDB API v2 Key",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            focusRequester = firstControlFocus,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ConsoleTextField(
                fieldKey = "ra_user",
                value = raUser,
                onValueChange = { raUser = it },
                label = "RA Username",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
            ConsoleTextField(
                fieldKey = "ra_key",
                value = raKey,
                onValueChange = { raKey = it },
                label = "RA Web API Key",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
        }
        ConsoleToggleRow("RetroAchievements Hardcore Save Guard", prefs.raHardcoreGuard) { v ->
            onUpdatePrefs { it.copy(raHardcoreGuard = v) }
        }
        ConsoleButton(onClick = { onSaveScraperRa(sgdbKey, raUser, raKey) }) { Text("Save Keys") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemAndHomeCard(
    prefs: LauncherPreferences,
    firstControlFocus: FocusRequester,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onRequestHomeRole: () -> Unit,
) {
    SettingsCard("Gamepad Layout, Startup Tab & Default Home App") {
        ConsoleToggleRow(
            label = "Nintendo A/B Button Swap",
            checked = prefs.swapNintendoButtons,
            onCheckedChange = { v -> onUpdatePrefs { it.copy(swapNintendoButtons = v) } },
            focusRequester = firstControlFocus,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Default Startup Tab",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTab.entries.forEach { tab ->
                    val isSelected = prefs.defaultStartupTab.equals(tab.name, ignoreCase = true)
                    if (isSelected) {
                        ConsoleButton(onClick = { onUpdatePrefs { it.copy(defaultStartupTab = tab.name) } }) {
                            Text(tab.label)
                        }
                    } else {
                        ConsoleTonalButton(onClick = { onUpdatePrefs { it.copy(defaultStartupTab = tab.name) } }) {
                            Text(tab.label)
                        }
                    }
                }
            }
        }
        ConsoleTonalButton(onClick = onRequestHomeRole) { Text("Set OdinDeck as Default Home App") }
    }
}

@Composable
private fun EmulatorSummaryCard(
    emulators: List<ResolvedEmulator>,
    firstControlFocus: FocusRequester,
) {
    val installedCount = emulators.count { it.isInstalled }
    SettingsCard("Detected Emulators ($installedCount / ${emulators.size} installed)") {
        emulators.forEachIndexed { index, item ->
            val interactionSource = remember { MutableInteractionSource() }
            val focused by interactionSource.collectIsFocusedAsState()
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .consoleFocusRing(
                            isFocused = focused,
                            cornerRadius = 12.dp,
                            primaryColor = MaterialTheme.colorScheme.primary,
                            secondaryColor = MaterialTheme.colorScheme.secondary,
                        ).consoleClickable(
                            interactionSource = interactionSource,
                            onClick = {},
                            focusRequester = if (index == 0) firstControlFocus else null,
                        ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.spec.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (item.isInstalled) "Installed" else "Not installed",
                        style = MaterialTheme.typography.labelMedium,
                        color =
                            if (item.isInstalled) {
                                Color(0xFF34D399)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        }
    }
}
