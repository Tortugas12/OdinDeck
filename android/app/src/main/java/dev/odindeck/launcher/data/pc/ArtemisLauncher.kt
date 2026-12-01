package dev.odindeck.launcher.data.pc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles Artemis (Moonlight Noir) package auto-detection, explicit ShortcutTrampoline
 * intent handoff (with AppId strictly as String), .art FileProvider fallback,
 * and installed vs. uninstalled PC game click flows.
 */
@Singleton
class ArtemisLauncher
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val apolloClient: ApolloAdminClient,
        private val playniteClient: PlayniteBridgeClient,
    ) {
        data class LaunchTarget(
            val hostUuid: String,
            val hostName: String,
            val appUuid: String?,
            val appId: String?,
            val appName: String,
            val hdr: Boolean = false,
        )

        sealed interface PcLaunchResult {
            data class LaunchedIntent(
                val intent: Intent,
                val triggeredInstall: Boolean,
            ) : PcLaunchResult

            data class Error(
                val message: String,
            ) : PcLaunchResult
        }

        fun detectInstalledArtemisPackage(overridePackage: String? = null): String? {
            if (!overridePackage.isNullOrBlank() && isInstalled(overridePackage)) {
                return overridePackage
            }
            return ARTEMIS_PACKAGES.firstOrNull { isInstalled(it) }
        }

        /**
         * Builds the explicit Artemis ShortcutTrampoline intent.
         * Contract: UUID, Name, AppUUID, AppId (strictly String, NEVER Int), AppName, optional HDR boolean.
         */
        fun buildTrampolineIntent(
            artemisPackage: String,
            target: LaunchTarget,
        ): Intent =
            Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(artemisPackage, TRAMPOLINE_CLASS)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_UUID, target.hostUuid)
                putExtra(EXTRA_NAME, target.hostName)
                if (!target.appUuid.isNullOrBlank()) {
                    putExtra(EXTRA_APP_UUID, target.appUuid)
                }
                if (!target.appId.isNullOrBlank()) {
                    putExtra(EXTRA_APP_ID, target.appId)
                }
                putExtra(EXTRA_APP_NAME, target.appName)
                putExtra(EXTRA_HDR, target.hdr)
            }

        /**
         * Future-proof fallback generating a temporary `.art` shortcut file shared via FileProvider.
         */
        fun buildArtShortcutFallbackIntent(target: LaunchTarget): Intent {
            val dir = File(context.cacheDir, "art_shortcuts").apply { mkdirs() }
            val file = File(dir, "${target.appUuid ?: target.appName.hashCode()}.art")
            val content =
                buildString {
                    appendLine("UUID=${target.hostUuid}")
                    appendLine("Name=${target.hostName}")
                    if (!target.appUuid.isNullOrBlank()) appendLine("AppUUID=${target.appUuid}")
                    if (!target.appId.isNullOrBlank()) appendLine("AppId=${target.appId}")
                    appendLine("AppName=${target.appName}")
                    appendLine("HDR=${target.hdr}")
                }
            file.writeText(content)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/octet-stream")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        /**
         * Executes the complete OdinDeck PC/Artemis click flow:
         * - Installed + matched Apollo app -> Launch Artemis directly to AppUUID.
         * - Installed + no Apollo entry -> Trigger Playnite StartGame + launch Artemis into Playnite Fullscreen.
         * - Uninstalled -> Trigger Playnite/Steam install AND launch Artemis into Steam Big Picture (or Playnite Fullscreen).
         */
        suspend fun preparePcGameLaunch(game: GameItem): PcLaunchResult {
            val extra = apolloClient.getExtraConfig()
            val artemisPkg =
                detectInstalledArtemisPackage(extra.artemisPackageOverride)
                    ?: return PcLaunchResult.Error("Artemis (com.limelight.noir) is not installed on this device.")

            val apolloInfo = apolloClient.fetchApps().getOrNull()
            val hostUuid = apolloInfo?.hostUuid?.takeIf { it.isNotBlank() } ?: extra.hostUuid
            val hostName = apolloInfo?.hostName?.takeIf { it.isNotBlank() } ?: extra.hostName.ifBlank { "Gaming PC" }

            if (game.isInstalled) {
                val targetAppUuid = game.apolloAppUuid?.takeIf { it.isNotBlank() }
                if (targetAppUuid != null) {
                    val intent =
                        buildTrampolineIntent(
                            artemisPkg,
                            LaunchTarget(hostUuid, hostName, targetAppUuid, game.apolloAppId, game.title, extra.hdrEnabled),
                        )
                    return PcLaunchResult.LaunchedIntent(intent, triggeredInstall = false)
                }
                playniteClient.triggerRemoteLaunch(game.remoteId)
                val fallbackUuid = extra.playniteFullscreenAppUuid.ifBlank { extra.steamBigPictureAppUuid }
                val intent =
                    buildTrampolineIntent(
                        artemisPkg,
                        LaunchTarget(hostUuid, hostName, fallbackUuid, null, "Playnite Fullscreen", extra.hdrEnabled),
                    )
                return PcLaunchResult.LaunchedIntent(intent, triggeredInstall = false)
            }

            // Uninstalled PC game -> trigger host install + open Steam Big Picture / Playnite Fullscreen via Artemis
            playniteClient.triggerRemoteInstall(game.remoteId)
            val isSteam = !game.steamAppId.isNullOrBlank() || game.pcSourceStore.equals("Steam", ignoreCase = true)
            val streamAppUuid =
                if (isSteam && extra.steamBigPictureAppUuid.isNotBlank()) {
                    extra.steamBigPictureAppUuid
                } else {
                    extra.playniteFullscreenAppUuid.ifBlank { extra.steamBigPictureAppUuid }
                }
            val streamAppName = if (isSteam) "Steam Big Picture" else "Playnite Fullscreen"
            val intent =
                buildTrampolineIntent(
                    artemisPkg,
                    LaunchTarget(hostUuid, hostName, streamAppUuid, null, streamAppName, extra.hdrEnabled),
                )
            return PcLaunchResult.LaunchedIntent(intent, triggeredInstall = true)
        }

        private fun isInstalled(pkg: String): Boolean =
            runCatching {
                context.packageManager.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)

        companion object {
            val ARTEMIS_PACKAGES =
                listOf(
                    "com.limelight.root.noir",
                    "com.limelight.noir",
                    "com.limelight.root.noirdebug",
                    "com.limelight.noirdebug",
                )
            const val TRAMPOLINE_CLASS = "com.limelight.ShortcutTrampoline"
            const val EXTRA_UUID = "UUID"
            const val EXTRA_NAME = "Name"
            const val EXTRA_APP_UUID = "AppUUID"
            const val EXTRA_APP_ID = "AppId"
            const val EXTRA_APP_NAME = "AppName"
            const val EXTRA_HDR = "HDR"
        }
    }
