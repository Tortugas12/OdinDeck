package dev.odindeck.launcher.data.session

import android.content.Intent
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.download.DownloadQueueManager
import dev.odindeck.launcher.data.download.PrivateRomMover
import dev.odindeck.launcher.data.emulator.EmulatorIntentBuilder
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.pc.ApolloAdminClient
import dev.odindeck.launcher.data.pc.ArtemisLauncher
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.pc.WakeOnLanSender
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.saves.SaveSyncOutcome
import dev.odindeck.launcher.data.saves.SyncDirection
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class PcSyncSummary(
    val gameCount: Int,
    val message: String,
    val isApolloOnlyFallback: Boolean = false,
)

sealed interface LaunchActionResult {
    data class LaunchIntent(
        val intent: Intent,
        val bannerMessage: String?,
    ) : LaunchActionResult

    data class Info(
        val message: String,
    ) : LaunchActionResult

    data class Error(
        val message: String,
    ) : LaunchActionResult

    /** The game can't be downloaded or opened until the user has chosen a ROM folder. */
    data object NeedsRomFolder : LaunchActionResult
}

/**
 * Coordinates ROM launches (SAF URI / FileProvider), ROM download queueing,
 * Artemis PC streaming handoff, and Wake-on-LAN host wake.
 */
@Singleton
class GameLaunchCoordinator
    @Inject
    constructor(
        private val gameDao: GameDao,
        private val serverConfigDao: ServerConfigDao,
        private val downloadQueueManager: DownloadQueueManager,
        private val artemisLauncher: ArtemisLauncher,
        private val apolloClient: ApolloAdminClient,
        private val playniteClient: PlayniteBridgeClient,
        private val wolSender: WakeOnLanSender,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val emulatorIntentBuilder: EmulatorIntentBuilder,
        private val saveSyncEngine: SaveSyncEngine,
        val privateRomMover: PrivateRomMover,
    ) {
        suspend fun launchGame(
            game: GameItem,
            ultraWideConfiguredUuid: String? = null,
            allowRootSaves: Boolean = false,
            allowShizukuSaves: Boolean = false,
            isRaHardcoreActive: Boolean = false,
        ): LaunchActionResult =
            if (game.sourceType == SourceType.PLAYNITE_PC) {
                launchPcGame(game, ultraWideConfiguredUuid)
            } else {
                launchOrDownloadRom(game, allowRootSaves, allowShizukuSaves, isRaHardcoreActive)
            }

        suspend fun launchOrDownload(game: GameItem): LaunchActionResult = launchGame(game)

        suspend fun wakePcHost(): LaunchActionResult {
            val mac = serverConfigDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO)?.macAddress.orEmpty()
            if (mac.isBlank()) {
                return LaunchActionResult.Error("Configure your PC MAC address in Settings to use Wake-on-LAN.")
            }
            val online = wolSender.wakeAndPollUntilOnline(mac) { playniteClient.checkHealth().isSuccess }
            return LaunchActionResult.Info(if (online) "PC is awake and online!" else "WoL sent; waiting for PC...")
        }

        suspend fun isPcStreamingConfigured(): Boolean = playniteClient.isConfigured() || apolloClient.isConfigured()

        suspend fun syncPcLibrary(): Result<PcSyncSummary> {
            val playniteResult = playniteClient.syncPcLibrary()
            if (playniteResult.isSuccess) {
                val count = playniteResult.getOrThrow()
                return Result.success(PcSyncSummary(gameCount = count, message = "PC: $count games"))
            }
            val playniteErr = playniteResult.exceptionOrNull()
            val playniteReason = playniteErr?.let { ErrorUnwrapper.unwrap(it).message } ?: "Playnite Bridge unreachable."

            if (apolloClient.isConfigured()) {
                val apolloResult = apolloClient.fetchApps()
                if (apolloResult.isSuccess) {
                    val count = playniteClient.syncApolloFallbackApps(apolloResult.getOrThrow())
                    return Result.success(
                        PcSyncSummary(
                            gameCount = count,
                            message = "Apollo: $count apps synced (Playnite Bridge unreachable: $playniteReason)",
                            isApolloOnlyFallback = true,
                        ),
                    )
                }
                val apolloErr = apolloResult.exceptionOrNull()
                val apolloReason = apolloErr?.let { ErrorUnwrapper.unwrap(it).message } ?: "Apollo unreachable."
                val combined =
                    if (playniteClient.isConfigured()) {
                        "Playnite: $playniteReason • Apollo: $apolloReason"
                    } else {
                        "Apollo: $apolloReason"
                    }
                return Result.failure(IllegalStateException(combined))
            }
            return Result.failure(IllegalStateException(playniteReason))
        }

        suspend fun pauseDownload(taskId: String) = downloadQueueManager.pauseTask(taskId)

        suspend fun resumeDownload(taskId: String) = downloadQueueManager.resumeTask(taskId)

        suspend fun prioritizeDownload(taskId: String) = downloadQueueManager.prioritizeTask(taskId)

        suspend fun cancelDownload(taskId: String) = downloadQueueManager.cancelTask(taskId)

        val emulatorRepository: EmulatorRegistryRepository
            get() = emulatorRegistry

        val maxConcurrentRommDownloads: kotlinx.coroutines.flow.StateFlow<Int>
            get() = downloadQueueManager.maxConcurrentDownloads

        suspend fun setMaxConcurrentRommDownloads(limit: Int) = downloadQueueManager.setMaxConcurrentDownloads(limit)

        private suspend fun launchPcGame(
            game: GameItem,
            ultraWideConfiguredUuid: String?,
        ): LaunchActionResult =
            when (val result = artemisLauncher.preparePcGameLaunch(game, ultraWideConfiguredUuid)) {
                is ArtemisLauncher.PcLaunchResult.LaunchedIntent -> {
                    val msg =
                        result.bannerMessage
                            ?: if (result.triggeredInstall) {
                                "Triggered install on PC & opening ${result.clientDisplayName}…"
                            } else {
                                "Launching ${game.title} via ${result.clientDisplayName}…"
                            }
                    LaunchActionResult.LaunchIntent(result.intent, msg)
                }
                is ArtemisLauncher.PcLaunchResult.Error -> LaunchActionResult.Error(result.message)
            }

        private suspend fun launchOrDownloadRom(
            game: GameItem,
            allowRootSaves: Boolean = false,
            allowShizukuSaves: Boolean = false,
            isRaHardcoreActive: Boolean = false,
        ): LaunchActionResult {
            val isDownloaded = game.isInstalled && !game.localPath.isNullOrBlank()
            val needsMove = isDownloaded && privateRomMover.isPrivate(game.localPath)
            if ((!isDownloaded || needsMove) && privateRomMover.romFolder() == null) {
                return LaunchActionResult.NeedsRomFolder
            }
            return if (isDownloaded) {
                playRom(game, needsMove, allowRootSaves, allowShizukuSaves, isRaHardcoreActive)
            } else {
                queueDownload(game)
            }
        }

        private suspend fun queueDownload(game: GameItem): LaunchActionResult {
            val entity = gameDao.getById(game.id) ?: return LaunchActionResult.Error("Game not found.")
            return downloadQueueManager
                .enqueueRomDownload(entity)
                .fold(
                    onSuccess = { LaunchActionResult.Info("Queued download: ${game.title}") },
                    onFailure = { LaunchActionResult.Error(it.message ?: "Download failed to queue.") },
                )
        }

        private suspend fun playRom(
            game: GameItem,
            needsMove: Boolean,
            allowRootSaves: Boolean,
            allowShizukuSaves: Boolean,
            isRaHardcoreActive: Boolean,
        ): LaunchActionResult {
            val resolved = emulatorRegistry.resolveForGame(game.platformSlug, game.id)
            if (resolved == null || !resolved.isInstalled) {
                return LaunchActionResult.Error(
                    "No installed emulator found for ${game.platformSlug}. Configure in Settings.",
                )
            }
            val romPath =
                if (needsMove) {
                    privateRomMover.move(game.id).getOrElse {
                        return LaunchActionResult.Error(it.message ?: "Couldn't move ${game.title} to your ROM folder.")
                    }
                } else {
                    game.localPath.orEmpty()
                }
            val preLaunchBanner =
                runPreLaunchSaveSync(game, allowRootSaves, allowShizukuSaves, isRaHardcoreActive)
            val titleId = extractTitleId(game)
            val intent =
                emulatorIntentBuilder.buildLaunchIntent(
                    resolved = resolved,
                    romPathOrUri = romPath,
                    platformSlug = game.platformSlug,
                    titleId = titleId,
                )
                    ?: return LaunchActionResult.Error("Could not build launch intent for ${resolved.spec.displayName}.")
            return LaunchActionResult.LaunchIntent(intent, preLaunchBanner)
        }

        private suspend fun runPreLaunchSaveSync(
            game: GameItem,
            allowRoot: Boolean,
            allowShizuku: Boolean,
            isRaHardcoreActive: Boolean,
        ): String? {
            if (game.sourceType != SourceType.ROMM) return null
            val outcome =
                withTimeoutOrNull(PRE_LAUNCH_SYNC_TIMEOUT_MS) {
                    saveSyncEngine.bootstrapAndSyncGame(
                        game = game,
                        direction = SyncDirection.PULL_PRE_LAUNCH,
                        allowRoot = allowRoot,
                        allowShizuku = allowShizuku,
                        isRaHardcoreActive = isRaHardcoreActive,
                    )
                }
            return when (outcome) {
                is SaveSyncOutcome.Downloaded -> "Pulled latest cloud save"
                is SaveSyncOutcome.ConflictDetected -> "Save conflict detected — resolve after session"
                else -> null
            }
        }

        companion object {
            private const val PRE_LAUNCH_SYNC_TIMEOUT_MS = 2_500L
            private val TITLE_ID_REGEX =
                Regex("""\b((?:PCS[A-H]|VLJ[MS]|B[LC][UEJA][SM]|NP[UEJ][BA])\d{5})\b""", RegexOption.IGNORE_CASE)

            fun extractTitleId(game: GameItem): String? {
                val candidates = listOfNotNull(game.localPath, game.title, game.remoteId)
                for (text in candidates) {
                    val match = TITLE_ID_REGEX.find(text)
                    if (match != null) return match.groupValues[1].uppercase()
                }
                return null
            }
        }
    }
