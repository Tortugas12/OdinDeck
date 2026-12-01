package dev.odindeck.launcher.data.session

import android.content.Intent
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.download.DownloadQueueManager
import dev.odindeck.launcher.data.emulator.EmulatorIntentBuilder
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.pc.ApolloAdminClient
import dev.odindeck.launcher.data.pc.ArtemisLauncher
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.pc.WakeOnLanSender
import javax.inject.Inject
import javax.inject.Singleton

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
        private val playniteClient: PlayniteBridgeClient,
        private val wolSender: WakeOnLanSender,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val emulatorIntentBuilder: EmulatorIntentBuilder,
    ) {
        suspend fun launchOrDownload(game: GameItem): LaunchActionResult =
            if (game.sourceType == SourceType.PLAYNITE_PC) {
                launchPcGame(game)
            } else {
                launchOrDownloadRom(game)
            }

        suspend fun wakePcHost(): LaunchActionResult {
            val mac = serverConfigDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO)?.macAddress.orEmpty()
            if (mac.isBlank()) {
                return LaunchActionResult.Error("Configure your PC MAC address in Settings to use Wake-on-LAN.")
            }
            val online = wolSender.wakeAndPollUntilOnline(mac) { playniteClient.checkHealth().isSuccess }
            return LaunchActionResult.Info(if (online) "PC is awake and online!" else "WoL sent; waiting for PC...")
        }

        suspend fun syncPcLibrary(): Result<Int> = playniteClient.syncPcLibrary()

        suspend fun pauseDownload(taskId: String) = downloadQueueManager.pauseTask(taskId)

        suspend fun resumeDownload(taskId: String) = downloadQueueManager.resumeTask(taskId)

        suspend fun cancelDownload(taskId: String) = downloadQueueManager.cancelTask(taskId)

        private suspend fun launchPcGame(game: GameItem): LaunchActionResult =
            when (val result = artemisLauncher.preparePcGameLaunch(game)) {
                is ArtemisLauncher.PcLaunchResult.LaunchedIntent -> {
                    val msg =
                        if (result.triggeredInstall) {
                            "Triggered install on PC & opening Artemis..."
                        } else {
                            "Launching ${game.title} via Artemis..."
                        }
                    LaunchActionResult.LaunchIntent(result.intent, msg)
                }
                is ArtemisLauncher.PcLaunchResult.Error -> LaunchActionResult.Error(result.message)
            }

        private suspend fun launchOrDownloadRom(game: GameItem): LaunchActionResult {
            if (!game.isInstalled || game.localPath.isNullOrBlank()) {
                val entity = gameDao.getById(game.id) ?: return LaunchActionResult.Error("Game not found.")
                return downloadQueueManager
                    .enqueueRomDownload(entity)
                    .fold(
                        onSuccess = { LaunchActionResult.Info("Queued download: ${game.title}") },
                        onFailure = { LaunchActionResult.Error(it.message ?: "Download failed to queue.") },
                    )
            }
            val resolved = emulatorRegistry.resolveForGame(game.platformSlug, game.id)
            if (resolved == null || !resolved.isInstalled) {
                return LaunchActionResult.Error(
                    "No installed emulator found for ${game.platformSlug}. Configure in Settings.",
                )
            }
            val intent =
                emulatorIntentBuilder.buildLaunchIntent(resolved, game.localPath, game.platformSlug)
                    ?: return LaunchActionResult.Error("Could not build launch intent for ${resolved.spec.displayName}.")
            return LaunchActionResult.LaunchIntent(intent, null)
        }
    }
