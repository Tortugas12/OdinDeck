package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.lifecycle.viewModelScope
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.romm.NoRomFolderException
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

sealed interface ArtworkCommand {
    data class Search(
        val game: GameItem,
        val kind: ArtworkKind,
        val enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
    ) : ArtworkCommand

    data class Apply(
        val gameId: String,
        val candidate: ArtworkCandidate,
    ) : ArtworkCommand

    data class AutoScrape(
        val game: GameItem,
        val enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
    ) : ArtworkCommand
}

sealed interface ScrapeCommand {
    data class Platform(
        val platformSlug: String,
        val platformName: String,
        val enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
    ) : ScrapeCommand

    data class Library(
        val forceAll: Boolean,
        val enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
    ) : ScrapeCommand

    data object Cancel : ScrapeCommand
}

internal suspend fun runSyncWork(
    allowRoot: Boolean,
    allowShizuku: Boolean,
    pcOnly: Boolean,
    localOnly: Boolean,
    enabledPluginIds: Set<String> = PluginId.DEFAULT_UPGRADE_ENABLED,
    rommSyncRepository: RommSyncRepository,
    localRomScanner: LocalRomScanner,
    launchCoordinator: GameLaunchCoordinator,
    saveSyncEngine: SaveSyncEngine,
): Pair<String, Boolean> {
    if (localOnly) {
        return localRomScanner.scanBaseRomFolder().fold(
            onSuccess = { summary ->
                val msg =
                    "Scanned ${summary.scannedFiles} local ROMs " +
                        "(${summary.standaloneLocalGames} standalone, ${summary.matchedRommGames} matched to RomM)"
                msg to false
            },
            onFailure = { err -> ErrorUnwrapper.unwrap(err).message to true },
        )
    }
    val rommEnabled = PluginId.ROMM in enabledPluginIds
    val pcEnabled = PluginRegistry.isPcStreamingActive(enabledPluginIds)
    if (pcOnly) {
        if (!pcEnabled) {
            return "PC Streaming is disabled in Plugins." to false
        }
        return launchCoordinator.syncPcLibrary().fold(
            onSuccess = { summary -> summary.message to false },
            onFailure = { err -> "PC sync failed: ${ErrorUnwrapper.unwrap(err).message}" to true },
        )
    }
    val messages = mutableListOf<String>()
    var hadError = false
    if (rommEnabled) {
        rommSyncRepository
            .syncFullCatalog()
            .onSuccess { messages.add("RomM: ${it.romCount} ROMs") }
            .onFailure {
                hadError = true
                messages.add("RomM: ${ErrorUnwrapper.unwrap(it).message}")
            }
    }
    localRomScanner
        .scanBaseRomFolder()
        .onSuccess { if (it.scannedFiles > 0) messages.add("Local: ${it.scannedFiles} ROMs") }
        .onFailure {
            if (it !is NoRomFolderException) {
                hadError = true
                messages.add("Local: ${ErrorUnwrapper.unwrap(it).message}")
            }
        }
    if (pcEnabled) {
        val pcConfigured = launchCoordinator.isPcStreamingConfigured()
        launchCoordinator
            .syncPcLibrary()
            .onSuccess { summary -> messages.add(summary.message) }
            .onFailure { err ->
                if (pcConfigured) {
                    hadError = true
                    messages.add("PC: ${ErrorUnwrapper.unwrap(err).message}")
                }
            }
    }
    if (rommEnabled) {
        saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
    }
    return messages.joinToString(" • ").ifBlank { "Sync complete" } to hadError
}

internal suspend fun runArtworkCommand(
    action: ArtworkCommand,
    scraperRepository: ArtworkScraperRepository,
    onCandidates: (List<ArtworkCandidate>) -> Unit,
    onSyncing: (Boolean) -> Unit,
    onBanner: (String, Boolean) -> Unit,
) {
    when (action) {
        is ArtworkCommand.Search -> {
            onCandidates(emptyList())
            val label = if (action.kind == ArtworkKind.SQUARE_COVER) "cover" else "hero banner"
            onBanner("Searching $label artwork for ${action.game.title}...", false)
            val results = scraperRepository.searchArtworkCandidates(action.game, action.kind, action.enabledScraperIds)
            onCandidates(results)
            val msg =
                if (results.isEmpty()) {
                    "No $label artwork found for ${action.game.title}."
                } else {
                    "Found ${results.size} $label options for ${action.game.title}."
                }
            onBanner(msg, results.isEmpty())
        }
        is ArtworkCommand.Apply -> {
            scraperRepository
                .applyArtworkSelection(action.gameId, action.candidate)
                .onSuccess {
                    val kindLabel = if (action.candidate.kind == ArtworkKind.SQUARE_COVER) "Cover" else "Hero banner"
                    onBanner("$kindLabel updated from ${action.candidate.source}.", false)
                }.onFailure { onBanner(ErrorUnwrapper.unwrap(it).message, true) }
        }
        is ArtworkCommand.AutoScrape -> {
            onSyncing(true)
            onBanner("Auto-scraping artwork for ${action.game.title}...", false)
            val (coverOk, heroOk) = scraperRepository.autoScrapeGame(action.game, action.enabledScraperIds)
            val msg =
                when {
                    coverOk && heroOk -> "Updated cover & hero for ${action.game.title}."
                    coverOk -> "Updated cover for ${action.game.title}."
                    heroOk -> "Updated hero banner for ${action.game.title}."
                    else -> "No matching artwork found for ${action.game.title}."
                }
            onBanner(msg, !coverOk && !heroOk)
            onSyncing(false)
        }
    }
}

internal suspend fun runScrapeCommand(
    command: ScrapeCommand,
    gamesSnapshot: List<GameItem>,
    scraperRepository: ArtworkScraperRepository,
    onProgress: (LibraryScrapeProgress) -> Unit,
    onBanner: (String, Boolean) -> Unit,
) {
    when (command) {
        is ScrapeCommand.Platform -> {
            onProgress(LibraryScrapeProgress(isRunning = true, scopeLabel = command.platformName))
            try {
                val summary =
                    scraperRepository.scrapeMissingForPlatform(
                        platformSlug = command.platformSlug,
                        games = gamesSnapshot,
                        enabledScraperIds = command.enabledScraperIds,
                        onProgress = { idx, total, title ->
                            onProgress(
                                LibraryScrapeProgress(
                                    isRunning = true,
                                    current = idx,
                                    total = total,
                                    currentTitle = title,
                                    scopeLabel = command.platformName,
                                ),
                            )
                        },
                    )
                val msg =
                    if (summary.totalChecked == 0) {
                        "All ${command.platformName} games already have artwork."
                    } else {
                        "Scraped ${command.platformName}: ${summary.updatedCount} updated, ${summary.failedCount} skipped."
                    }
                onBanner(msg, false)
            } catch (ce: CancellationException) {
                onBanner("${command.platformName} scrape cancelled.", false)
                throw ce
            } finally {
                onProgress(LibraryScrapeProgress(isRunning = false))
            }
        }
        is ScrapeCommand.Library -> {
            onProgress(LibraryScrapeProgress(isRunning = true, total = gamesSnapshot.size, scopeLabel = "Library"))
            try {
                val summary =
                    scraperRepository.scrapeLibrary(
                        games = gamesSnapshot,
                        forceAll = command.forceAll,
                        enabledScraperIds = command.enabledScraperIds,
                        onProgress = { p -> onProgress(p.copy(scopeLabel = "Library")) },
                    )
                val msg =
                    if (summary.totalChecked == 0) {
                        "All games already have artwork."
                    } else {
                        "Library scrape complete: ${summary.updatedCount} updated, ${summary.failedCount} skipped/failed"
                    }
                onBanner(msg, false)
            } catch (ce: CancellationException) {
                onBanner("Library scrape cancelled.", false)
                throw ce
            } finally {
                onProgress(LibraryScrapeProgress(isRunning = false))
            }
        }
        ScrapeCommand.Cancel -> Unit
    }
}

fun LauncherViewModel.launchUsbAnywhere(onLaunchIntent: (Intent) -> Unit) {
    onLaunchIntent(usbAnywhereClient.buildLaunchOrDownloadIntent())
}

fun LauncherViewModel.triggerUsbAnywhereUndoIfNeeded() {
    viewModelScope.launch(ioDispatcher) {
        usbAnywhereClient.triggerHandoffUndoIfEnabled()
    }
}
