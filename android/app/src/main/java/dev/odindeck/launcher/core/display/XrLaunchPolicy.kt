package dev.odindeck.launcher.core.display

import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.data.pc.ApolloAppDto

enum class Launch3dResolution { LAUNCH_2D, LAUNCH_3D_SBS, PROMPT_USER }

/** Pure 2D-default + 3D SBS and UltraWide 32:9 policy. */
object XrLaunchPolicy {
    val DEFAULT_3D_CAPABLE_SLUGS: Set<String> = setOf("3ds", "n3ds", "vb")
    private val ULTRAWIDE_APP_TOKENS = listOf("32:9", "ultrawide", "viture")

    fun isGame3dCapable(
        platformSlug: String,
        gameId: String,
        user3dGameIds: Set<String>,
    ): Boolean =
        gameId in user3dGameIds ||
            platformSlug.lowercase() in DEFAULT_3D_CAPABLE_SLUGS ||
            PlatformCanonicalizer.canonicalSlug(platformSlug) in DEFAULT_3D_CAPABLE_SLUGS

    fun resolve3dLaunchAction(
        isXrConnected: Boolean,
        is3dCapable: Boolean,
        gameId: String,
        always3dIds: Set<String>,
        neverPromptIds: Set<String>,
    ): Launch3dResolution =
        when {
            !isXrConnected || !is3dCapable -> Launch3dResolution.LAUNCH_2D
            gameId in always3dIds -> Launch3dResolution.LAUNCH_3D_SBS
            gameId in neverPromptIds -> Launch3dResolution.LAUNCH_2D
            else -> Launch3dResolution.PROMPT_USER
        }

    fun resolveApolloUltraWideUuid(
        configuredUuid: String,
        availableApps: List<ApolloAppDto>,
    ): String? {
        configuredUuid.trim().takeIf { it.isNotEmpty() }?.let { return it }
        return availableApps
            .firstOrNull { app ->
                val name = app.name.lowercase()
                app.uuid.isNotBlank() && ULTRAWIDE_APP_TOKENS.any { name.contains(it) }
            }?.uuid
    }

    fun shouldAutoEnable3dSbsOnConnect(
        wasConnected: Boolean,
        isConnected: Boolean,
        default3dSbsOnConnect: Boolean,
        ultraWideEnabled: Boolean,
        hasActiveGame: Boolean,
        isAlreadySbsWide: Boolean,
        pluginAlreadySbs: Boolean,
    ): Boolean =
        !wasConnected &&
            isConnected &&
            default3dSbsOnConnect &&
            !ultraWideEnabled &&
            !hasActiveGame &&
            !(isAlreadySbsWide && pluginAlreadySbs)

    fun shouldDisplaySyncRevertStaleSbs(
        isExternalDisplaySbsWide: Boolean,
        pluginReportedSbsActive: Boolean,
        isSbsSwitchPending: Boolean,
    ): Boolean = !isExternalDisplaySbsWide && pluginReportedSbsActive && !isSbsSwitchPending
}
