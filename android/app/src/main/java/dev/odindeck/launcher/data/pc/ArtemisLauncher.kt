package dev.odindeck.launcher.data.pc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.display.XrLaunchPolicy
import dev.odindeck.launcher.core.model.GameItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles Artemis (Moonlight Noir) package auto-detection, explicit ShortcutTrampoline
 * intent handoff (with AppId strictly as String and verified non-blank Host UUID),
 * and installed vs. uninstalled PC game click flows.
 */
@Singleton
class ArtemisLauncher
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val apolloClient: ApolloAdminClient,
        private val playniteClient: PlayniteBridgeClient,
        private val usbAnywhereClient: UsbAnywhereClient,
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
                addFlags(TRAMPOLINE_LAUNCH_FLAGS)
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
         * Executes the complete OdinDeck PC/Artemis click flow:
         * - Installed + matched Apollo app -> Launch Artemis directly to AppUUID.
         * - Installed + no Apollo entry -> Trigger Playnite StartGame + launch Artemis into Playnite Fullscreen.
         * - Uninstalled -> Trigger Playnite/Steam install AND launch Artemis into Steam Big Picture (or Playnite Fullscreen).
         */
        suspend fun preparePcGameLaunch(
            game: GameItem,
            ultraWideConfiguredUuid: String? = null,
        ): PcLaunchResult {
            val initialExtra = apolloClient.getExtraConfig()
            val artemisPkg =
                detectInstalledArtemisPackage(initialExtra.artemisPackageOverride)
                    ?: return PcLaunchResult.Error("Artemis (com.limelight.noir) is not installed on this device.")

            val apolloInfo = apolloClient.fetchApps().getOrNull()
            val extra = apolloClient.getExtraConfig()
            val (hostUuid, hostName) = resolveHostIdentity(apolloInfo, extra)
            if (hostUuid.isBlank()) {
                return PcLaunchResult.Error(
                    "Could not resolve PC Host UUID from Apollo (:47989/serverinfo). " +
                        "Ensure Apollo/Sunshine is running and pair your PC in Artemis.",
                )
            }

            val result =
                if (game.isInstalled) {
                    prepareInstalledLaunch(artemisPkg, hostUuid, hostName, game, extra)
                } else {
                    prepareInstallLaunch(artemisPkg, hostUuid, hostName, game, extra)
                }
            if (result is PcLaunchResult.LaunchedIntent) {
                if (ultraWideConfiguredUuid != null) {
                    applyUltraWideRoute(result.intent, ultraWideConfiguredUuid, apolloInfo?.apps.orEmpty())
                }
                usbAnywhereClient.triggerHandoffDoIfEnabled()
            }
            return result
        }

        /** Routes the trampoline to the 32:9 Apollo profile (AppId stays a String; fallbacks remain intact). */
        private fun applyUltraWideRoute(
            intent: Intent,
            configuredUuid: String,
            apps: List<ApolloAppDto>,
        ) {
            val uuid = XrLaunchPolicy.resolveApolloUltraWideUuid(configuredUuid, apps) ?: return
            val matched = apps.firstOrNull { it.uuid == uuid }
            intent.putExtra(EXTRA_APP_UUID, uuid)
            if (matched?.id.isNullOrBlank()) intent.removeExtra(EXTRA_APP_ID) else intent.putExtra(EXTRA_APP_ID, matched.id)
            matched?.name?.takeIf { it.isNotBlank() }?.let { intent.putExtra(EXTRA_APP_NAME, it) }
        }

        private suspend fun resolveHostIdentity(
            apolloInfo: ApolloAppsResponse?,
            extra: ApolloAdminClient.ApolloExtraConfig,
        ): Pair<String, String> {
            var hostUuid =
                apolloInfo
                    ?.hostUuid
                    ?.trim()
                    .orEmpty()
                    .ifBlank { extra.hostUuid.trim() }
            var hostName =
                apolloInfo
                    ?.hostName
                    ?.trim()
                    .orEmpty()
                    .ifBlank { extra.hostName.trim() }
            if (hostUuid.isBlank()) {
                val serverInfo = apolloClient.fetchServerInfo().getOrNull()
                if (serverInfo != null) {
                    hostUuid = serverInfo.hostUuid.trim()
                    if (hostName.isBlank()) {
                        hostName = serverInfo.hostName.trim()
                    }
                }
            }
            return hostUuid to hostName.ifBlank { "Gaming PC" }
        }

        private suspend fun prepareInstalledLaunch(
            artemisPkg: String,
            hostUuid: String,
            hostName: String,
            game: GameItem,
            extra: ApolloAdminClient.ApolloExtraConfig,
        ): PcLaunchResult {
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

        private suspend fun prepareInstallLaunch(
            artemisPkg: String,
            hostUuid: String,
            hostName: String,
            game: GameItem,
            extra: ApolloAdminClient.ApolloExtraConfig,
        ): PcLaunchResult {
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
            const val TRAMPOLINE_LAUNCH_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            const val EXTRA_UUID = "UUID"
            const val EXTRA_NAME = "Name"
            const val EXTRA_APP_UUID = "AppUUID"
            const val EXTRA_APP_ID = "AppId"
            const val EXTRA_APP_NAME = "AppName"
            const val EXTRA_HDR = "HDR"
        }
    }
