package dev.odindeck.launcher.data.pc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.XrLaunchPolicy
import dev.odindeck.launcher.core.model.GameItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles pluggable 7-client PC streaming resolution via [PcStreamingClientRegistry],
 * explicit ShortcutTrampoline intent handoff (with AppId strictly as String and verified
 * non-blank Host UUID), `AppId` enforcement for `AppUUID`-less clients (Moonlight & Starwire),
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
                val clientDisplayName: String = "PC Stream",
                val bannerMessage: String? = null,
            ) : PcLaunchResult

            data class Error(
                val message: String,
            ) : PcLaunchResult
        }

        fun queryInstalledClientPackages(extraPackage: String? = null): Set<String> {
            val candidates =
                if (!extraPackage.isNullOrBlank()) {
                    PcStreamingClientRegistry.ALL_KNOWN_PACKAGES + extraPackage.trim()
                } else {
                    PcStreamingClientRegistry.ALL_KNOWN_PACKAGES
                }
            return candidates.filterTo(mutableSetOf()) { isInstalled(it) }
        }

        fun detectInstalledClients(extraPackage: String? = null): List<InstalledPcStreamingClient> =
            PcStreamingClientRegistry.resolveInstalledClients(queryInstalledClientPackages(extraPackage))

        fun resolveActiveClient(extra: ApolloAdminClient.ApolloExtraConfig): PcClientResolution =
            PcStreamingClientRegistry.resolveSelection(
                selectedClientId = extra.pcStreamingClientId,
                installedPackages = queryInstalledClientPackages(extra.artemisPackageOverride),
                legacyPackageOverride = extra.artemisPackageOverride,
            )

        /** The client that Auto stands for, whatever is selected now. */
        fun resolveAutoClient(extra: ApolloAdminClient.ApolloExtraConfig): InstalledPcStreamingClient? {
            val auto = resolveActiveClient(extra.copy(pcStreamingClientId = PcStreamingClientRegistry.CLIENT_AUTO))
            return (auto as? PcClientResolution.Resolved)?.client
        }

        fun detectInstalledArtemisPackage(overridePackage: String? = null): String? {
            val resolution =
                PcStreamingClientRegistry.resolveSelection(
                    selectedClientId = PcStreamingClientRegistry.CLIENT_AUTO,
                    installedPackages = queryInstalledClientPackages(overridePackage),
                    legacyPackageOverride = overridePackage,
                )
            return (resolution as? PcClientResolution.Resolved)?.client?.packageName
        }

        /**
         * Builds the explicit ShortcutTrampoline intent for any registered PC streaming client.
         * Contract: UUID, Name, AppUUID, AppId (strictly String, NEVER Int), AppName, optional HDR boolean.
         */
        fun buildTrampolineIntent(
            clientPackage: String,
            target: LaunchTarget,
        ): Intent =
            Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(clientPackage, TRAMPOLINE_CLASS)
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
         * Executes the complete OdinDeck PC streaming click flow using the selected client
         * (with strict no-silent-fallback when an explicit client is missing).
         */
        suspend fun preparePcGameLaunch(
            game: GameItem,
            ultraWideConfiguredUuid: String? = null,
        ): PcLaunchResult {
            val resolution = resolveActiveClient(apolloClient.getExtraConfig())
            val client = (resolution as? PcClientResolution.Resolved)?.client
            if (client == null || !canStartTrampoline(client.packageName)) {
                return PcLaunchResult.Error(clientProblem(resolution))
            }

            val apolloInfo = apolloClient.fetchApps().getOrNull()
            val extra = apolloClient.getExtraConfig()
            val (hostUuid, hostName) = resolveHostIdentity(apolloInfo, extra)
            if (hostUuid.isBlank()) {
                return PcLaunchResult.Error(
                    resolveString(R.string.pc_streaming_error_host_uuid_missing, client.spec.displayName) {
                        "Could not resolve PC Host UUID from Apollo (:47989/serverinfo). " +
                            "Ensure Apollo/Sunshine is running and pair your PC in ${client.spec.displayName}."
                    },
                )
            }

            val apolloApps = apolloInfo?.apps.orEmpty()
            // Checked first, so a launch that cannot work never starts or installs anything on the PC.
            val ultraWide = ultraWideConfiguredUuid?.let { resolveUltraWideRoute(it, apolloApps) }
            if (ultraWide != null && !client.spec.supportsAppUuid && ultraWide.appId.isNullOrBlank()) {
                return PcLaunchResult.Error(appIdRequiredMessage(client.spec.displayName, ultraWide.appName))
            }
            val result =
                if (game.isInstalled) {
                    prepareInstalledLaunch(client, hostUuid, hostName, game, extra, apolloApps)
                } else {
                    prepareInstallLaunch(client, hostUuid, hostName, game, extra, apolloApps)
                }
            if (result is PcLaunchResult.LaunchedIntent) {
                ultraWide?.applyTo(result.intent)
                usbAnywhereClient.triggerHandoffDoIfEnabled()
            }
            return result
        }

        /** Why the selected client cannot be used, in words for the user. */
        private fun clientProblem(resolution: PcClientResolution): String =
            when (resolution) {
                is PcClientResolution.Resolved -> {
                    val name = resolution.client.spec.displayName
                    resolveString(R.string.pc_streaming_client_error_launch_failed, name) {
                        "Could not launch $name. Verify it is installed or choose another client in Settings → PC Streaming."
                    }
                }
                is PcClientResolution.SelectedMissing ->
                    resolveString(R.string.pc_streaming_client_error_missing_selected, resolution.displayName) {
                        "${resolution.displayName} is not installed. Select another client in Settings → PC Streaming."
                    }
                PcClientResolution.NoneInstalled ->
                    resolveString(R.string.pc_streaming_client_none_installed) { "No supported PC streaming client installed" }
            }

        /** The 32:9 Apollo profile that replaces the game's own app entry (AppId stays a String). */
        private data class UltraWideRoute(
            val appUuid: String,
            val appId: String?,
            val appName: String,
            val hasOwnName: Boolean,
        ) {
            fun applyTo(intent: Intent) {
                intent.putExtra(EXTRA_APP_UUID, appUuid)
                if (appId.isNullOrBlank()) intent.removeExtra(EXTRA_APP_ID) else intent.putExtra(EXTRA_APP_ID, appId)
                if (hasOwnName) intent.putExtra(EXTRA_APP_NAME, appName)
            }
        }

        private fun resolveUltraWideRoute(
            configuredUuid: String,
            apps: List<ApolloAppDto>,
        ): UltraWideRoute? {
            val uuid = XrLaunchPolicy.resolveApolloUltraWideUuid(configuredUuid, apps) ?: return null
            val matched = apps.firstOrNull { it.uuid.equals(uuid, ignoreCase = true) }
            val ownName = matched?.name?.takeIf { it.isNotBlank() }
            return UltraWideRoute(
                appUuid = uuid,
                appId = PcStreamingClientRegistry.resolveAppIdForLaunch(matched?.id, uuid, apps),
                appName = ownName ?: "32:9 UltraWide",
                hasOwnName = ownName != null,
            )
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
            client: InstalledPcStreamingClient,
            hostUuid: String,
            hostName: String,
            game: GameItem,
            extra: ApolloAdminClient.ApolloExtraConfig,
            apolloApps: List<ApolloAppDto>,
        ): PcLaunchResult {
            val targetAppUuid = game.apolloAppUuid?.takeIf { it.isNotBlank() }
            val resolvedUuid: String?
            val explicitAppId: String?
            val appName: String
            if (targetAppUuid != null) {
                resolvedUuid = targetAppUuid
                explicitAppId = game.apolloAppId
                appName = game.title
            } else {
                resolvedUuid = extra.playniteFullscreenAppUuid.ifBlank { extra.steamBigPictureAppUuid }
                explicitAppId = null
                appName = "Playnite Fullscreen"
            }
            val resolvedAppId = PcStreamingClientRegistry.resolveAppIdForLaunch(explicitAppId, resolvedUuid, apolloApps)
            if (!client.spec.supportsAppUuid && resolvedAppId.isNullOrBlank()) {
                return PcLaunchResult.Error(appIdRequiredMessage(client.spec.displayName, appName))
            }
            if (targetAppUuid == null) playniteClient.triggerRemoteLaunch(game.remoteId)
            val intent =
                buildTrampolineIntent(
                    client.packageName,
                    LaunchTarget(hostUuid, hostName, resolvedUuid, resolvedAppId, appName, extra.hdrEnabled),
                )
            val banner =
                resolveString(R.string.pc_streaming_launch_game, game.title, client.spec.displayName) {
                    "Launching ${game.title} via ${client.spec.displayName}…"
                }
            return PcLaunchResult.LaunchedIntent(
                intent = intent,
                triggeredInstall = false,
                clientDisplayName = client.spec.displayName,
                bannerMessage = banner,
            )
        }

        private suspend fun prepareInstallLaunch(
            client: InstalledPcStreamingClient,
            hostUuid: String,
            hostName: String,
            game: GameItem,
            extra: ApolloAdminClient.ApolloExtraConfig,
            apolloApps: List<ApolloAppDto>,
        ): PcLaunchResult {
            val isSteam = !game.steamAppId.isNullOrBlank() || game.pcSourceStore.equals("Steam", ignoreCase = true)
            val streamAppUuid =
                if (isSteam && extra.steamBigPictureAppUuid.isNotBlank()) {
                    extra.steamBigPictureAppUuid
                } else {
                    extra.playniteFullscreenAppUuid.ifBlank { extra.steamBigPictureAppUuid }
                }
            val streamAppName = if (isSteam) "Steam Big Picture" else "Playnite Fullscreen"
            val resolvedAppId = PcStreamingClientRegistry.resolveAppIdForLaunch(null, streamAppUuid, apolloApps)
            if (!client.spec.supportsAppUuid && resolvedAppId.isNullOrBlank()) {
                return PcLaunchResult.Error(appIdRequiredMessage(client.spec.displayName, streamAppName))
            }
            playniteClient.triggerRemoteInstall(game.remoteId)
            val intent =
                buildTrampolineIntent(
                    client.packageName,
                    LaunchTarget(hostUuid, hostName, streamAppUuid, resolvedAppId, streamAppName, extra.hdrEnabled),
                )
            val banner =
                resolveString(R.string.pc_streaming_launch_installing, client.spec.displayName) {
                    "Triggered install on PC & opening ${client.spec.displayName}…"
                }
            return PcLaunchResult.LaunchedIntent(
                intent = intent,
                triggeredInstall = true,
                clientDisplayName = client.spec.displayName,
                bannerMessage = banner,
            )
        }

        private fun appIdRequiredMessage(
            clientName: String,
            appName: String,
        ): String =
            resolveString(R.string.pc_streaming_client_error_app_id_required, clientName, appName) {
                "$clientName requires a numeric AppId for $appName. Re-sync Apollo apps or use a client that supports AppUUID."
            }

        private fun resolveString(
            @StringRes resId: Int,
            vararg args: Any,
            fallback: () -> String,
        ): String =
            runCatching {
                if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback()

        private fun isInstalled(pkg: String): Boolean =
            runCatching {
                context.packageManager.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)

        /** False when the installed build has no shortcut entry point that other apps may start. */
        private fun canStartTrampoline(pkg: String): Boolean =
            runCatching { context.packageManager.getActivityInfo(ComponentName(pkg, TRAMPOLINE_CLASS), 0).exported }
                .getOrDefault(false)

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
