package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.scraper.ScraperConnectionStatus
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.ScraperUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.scrapersSettingsItems(
    data: SettingsScreenData,
    form: ScraperFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val prefs = data.prefs
    val scraperState = data.scraperState
    val toggleScraper: (String, Boolean) -> Unit = { id, enabled ->
        actions.onUpdatePrefs { current ->
            val next = if (enabled) current.enabledScraperIds + id else current.enabledScraperIds - id
            current.copy(enabledScraperIds = next)
        }
    }
    val sgdbEnabled = "steamgriddb" in prefs.enabledScraperIds

    item(key = "scr_header") {
        SettingsSectionHeader(
            title = "Artwork Scrapers",
            subtitle = "Enable artwork sources, verify API keys live, and scrape covers/heroes across your library.",
        )
    }
    if (data.scraperConnectionStates.isNotEmpty()) {
        item(key = "scr_conn_badges") {
            ScraperConnectionBadgesRow(data.scraperConnectionStates)
        }
    }
    item(key = "scr_toggle_sgdb") {
        ConsoleToggleRow(
            label = "SteamGridDB (Covers & Heroes)",
            checked = sgdbEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { toggleScraper("steamgriddb", it) },
        )
    }
    if (sgdbEnabled) {
        item(key = "scr_sgdb_key") {
            ConsoleTextField(
                fieldKey = "sgdb_key",
                isSecret = true,
                value = form.sgdbKey,
                onValueChange = { form.sgdbKey = it },
                label = if (scraperState.hasSgdbKey) "SteamGridDB API Key (saved)" else "SteamGridDB API Key",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    screenScraperCredentialItems(prefs, scraperState, form, activeEditingFieldKey, onRequestTextEdit, toggleScraper)
    igdbAndLibretroItems(prefs, scraperState, form, activeEditingFieldKey, onRequestTextEdit, toggleScraper, actions)
    libraryScrapeItems(data.libraryScrapeProgress, actions)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScraperConnectionBadgesRow(states: Map<String, ScraperConnectionStatus>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        states.values
            .filter { it.isConfigured }
            .forEach { st ->
                SettingsStatusPill(
                    text = "${st.provider}: ${st.detail}",
                    active = st.isConnected,
                )
            }
    }
}

private fun LazyListScope.screenScraperCredentialItems(
    prefs: LauncherPreferences,
    scraperState: ScraperUiState,
    form: ScraperFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    toggleScraper: (String, Boolean) -> Unit,
) {
    val ssEnabled = "screenscraper" in prefs.enabledScraperIds
    item(key = "scr_toggle_ss") {
        ConsoleToggleRow(
            label = "ScreenScraper (Retro Box Art & Fanart)",
            checked = ssEnabled,
            onCheckedChange = { toggleScraper("screenscraper", it) },
        )
    }
    if (!ssEnabled) return
    item(key = "scr_ss_user_row") {
        SettingsDualFieldRow(
            leftKey = "ss_user",
            leftValue = form.ssUser,
            onLeftChange = { form.ssUser = it },
            leftLabel = "ScreenScraper Username",
            rightKey = "ss_pass",
            isRightSecret = true,
            rightValue = form.ssPass,
            onRightChange = { form.ssPass = it },
            rightLabel = if (scraperState.hasSsPassword) "ScreenScraper Password (saved)" else "ScreenScraper Password",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "scr_ss_dev_row") {
        SettingsDualFieldRow(
            leftKey = "ss_dev_id",
            leftValue = form.ssDevId,
            onLeftChange = { form.ssDevId = it },
            leftLabel = if (scraperState.hasSsDevId) "ScreenScraper Dev ID (saved)" else "ScreenScraper Dev ID",
            rightKey = "ss_dev_pass",
            isRightSecret = true,
            rightValue = form.ssDevPass,
            onRightChange = { form.ssDevPass = it },
            rightLabel = if (scraperState.hasSsDevPassword) "ScreenScraper Dev Password (saved)" else "ScreenScraper Dev Password",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.igdbAndLibretroItems(
    prefs: LauncherPreferences,
    scraperState: ScraperUiState,
    form: ScraperFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    toggleScraper: (String, Boolean) -> Unit,
    actions: SettingsActions,
) {
    val igdbEnabled = "igdb" in prefs.enabledScraperIds
    item(key = "scr_toggle_igdb") {
        ConsoleToggleRow(
            label = "IGDB (Twitch API Credentials)",
            checked = igdbEnabled,
            onCheckedChange = { toggleScraper("igdb", it) },
        )
    }
    if (igdbEnabled) {
        item(key = "scr_igdb_row") {
            SettingsDualFieldRow(
                leftKey = "igdb_client_id",
                leftValue = form.igdbClientId,
                onLeftChange = { form.igdbClientId = it },
                leftLabel = "Twitch / IGDB Client ID",
                rightKey = "igdb_client_secret",
                isRightSecret = true,
                rightValue = form.igdbClientSecret,
                onRightChange = { form.igdbClientSecret = it },
                rightLabel = if (scraperState.hasIgdbClientSecret) "IGDB Client Secret (saved)" else "IGDB Client Secret",
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
            )
        }
    }
    item(key = "scr_toggle_libretro") {
        ConsoleToggleRow(
            label = "Libretro Thumbnails (Built-in, No Key Needed)",
            checked = "libretro" in prefs.enabledScraperIds,
            onCheckedChange = { toggleScraper("libretro", it) },
        )
    }
    item(key = "scr_save") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = {
                    actions.onSaveScrapers(
                        form.sgdbKey,
                        form.ssUser,
                        form.ssPass,
                        form.ssDevId,
                        form.ssDevPass,
                        form.igdbClientId,
                        form.igdbClientSecret,
                    )
                },
            ) { Text(stringResource(R.string.ui_save_verify_keys)) }
            ConsoleTonalButton(onClick = actions.onTestScraperConnections) {
                Text(stringResource(R.string.ui_test_connections))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.libraryScrapeItems(
    progress: LibraryScrapeProgress,
    actions: SettingsActions,
) {
    item(key = "scr_library_header") {
        SettingsSectionHeader(
            title = "Library Artwork Scraper",
            subtitle = "Fetch missing covers and heroes for your entire library, or force a full re-scrape.",
        )
    }
    if (progress.isRunning) {
        item(key = "scr_library_progress") {
            val fraction =
                if (progress.total > 0) {
                    (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ui_scraping, progress.current, progress.total, progress.currentTitle),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.ui_updated_skipped_failed, progress.updatedCount, progress.failedCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    item(key = "scr_library_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = { actions.onStartLibraryScrape(false) },
                enabled = !progress.isRunning,
            ) { Text(stringResource(R.string.ui_scrape_missing_artwork)) }
            ConsoleOutlinedButton(
                onClick = { actions.onStartLibraryScrape(true) },
                enabled = !progress.isRunning,
            ) { Text(stringResource(R.string.ui_re_scrape_entire_library)) }
            if (progress.isRunning) {
                ConsoleOutlinedButton(onClick = actions.onCancelLibraryScrape) {
                    Text(stringResource(R.string.ui_cancel_scrape))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.retroAchievementsSettingsItems(
    data: SettingsScreenData,
    form: RaFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val prefs = data.prefs
    val raState = data.raState
    val liveRa = data.scraperConnectionStates["retroachievements"]
    val isEnabled = prefs.isPluginEnabled(PluginId.RETROACHIEVEMENTS)

    item(key = "ra_header") {
        SettingsSectionHeader(
            title = "RetroAchievements",
            subtitle = "Track achievements across supported retro consoles and protect Hardcore sessions.",
        )
    }
    item(key = "ra_plugin_enable") {
        ConsoleToggleRow(
            label = "Enable RetroAchievements",
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.RETROACHIEVEMENTS, enabled) },
        )
    }
    if (!isEnabled) {
        item(key = "ra_disabled_notice") {
            PluginDisabledNoticeCard(
                description = "RetroAchievements is disabled. Your username, API key, and Hardcore guard setting are preserved.",
            )
        }
        return
    }
    item(key = "ra_status") {
        val label =
            when {
                liveRa != null && liveRa.isConfigured -> liveRa.detail
                raState.isConfigured -> "Configured as ${raState.raUsername}"
                else -> "Not Configured"
            }
        val active = liveRa?.isConnected ?: raState.isConfigured
        SettingsStatusPill(text = label, active = active)
    }
    item(key = "ra_user") {
        ConsoleTextField(
            fieldKey = "ra_user",
            value = form.raUser,
            onValueChange = { form.raUser = it },
            label = "RetroAchievements Username",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "ra_key") {
        ConsoleTextField(
            fieldKey = "ra_key",
            isSecret = true,
            value = form.raKey,
            onValueChange = { form.raKey = it },
            label = if (raState.hasRaKey) "Web API Key (saved)" else "Web API Key",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "ra_hardcore") {
        ConsoleToggleRow("Hardcore Save Guard", prefs.raHardcoreGuard) { v ->
            actions.onUpdatePrefs { it.copy(raHardcoreGuard = v) }
        }
    }
    item(key = "ra_save") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = { actions.onSaveRa(form.raUser, form.raKey) }) {
                Text(stringResource(R.string.ui_save_verify_keys))
            }
            ConsoleTonalButton(onClick = actions.onTestScraperConnections) {
                Text(stringResource(R.string.ui_test_connections))
            }
        }
    }
}
