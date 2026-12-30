package dev.odindeck.launcher.data.pc

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class StreamingServiceSpec(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val packageNames: List<String>,
    val webFallbackUrl: String? = null,
    val accentColorArgb: Long,
)

enum class StreamingLaunchMode {
    INSTALLED_APP,
    WEB_FALLBACK,
    NOT_INSTALLED,
}

data class ResolvedStreamingService(
    val spec: StreamingServiceSpec,
    val installedPackage: String? = null,
    val icon: Drawable? = null,
    val launchMode: StreamingLaunchMode = StreamingLaunchMode.NOT_INSTALLED,
) {
    val isInstalled: Boolean get() = installedPackage != null

    val primaryPackage: String get() = installedPackage ?: spec.packageNames.first()

    val statusLabel: String
        get() =
            when (launchMode) {
                StreamingLaunchMode.INSTALLED_APP -> "Installed"
                StreamingLaunchMode.WEB_FALLBACK -> "Web"
                StreamingLaunchMode.NOT_INSTALLED -> "Install"
            }
}

/**
 * Resolves built-in handheld game streaming apps (PXPlay, XBXPlay, Xbox Cloud, Steam Link),
 * loads their installed Android launcher icons, and builds launch or web/Play Store fallback intents.
 */
@Singleton
class StreamingServicesRegistry
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        fun resolveServices(activePcClient: PcClientResolution? = null): List<ResolvedStreamingService> {
            val pm = context.packageManager
            val installed = mutableSetOf<String>()
            for (spec in BUILTIN_SERVICES) {
                for (pkg in spec.packageNames) {
                    val present = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
                    if (present) installed.add(pkg)
                }
            }
            val dynamicUsbAnywhere =
                runCatching { pm.getInstalledApplications(0) }
                    .getOrDefault(emptyList())
                    .map { it.packageName }
                    .firstOrNull { it.contains("usbanywhere", ignoreCase = true) }
            if (dynamicUsbAnywhere != null) {
                installed.add(dynamicUsbAnywhere)
            }
            return resolveSpecs(
                installedPackages = installed,
                activePcClient = activePcClient,
                iconLoader = { pkg -> runCatching { pm.getApplicationIcon(pkg) }.getOrNull() },
            )
        }

        fun buildLaunchIntent(service: ResolvedStreamingService): Intent? {
            val pkg = service.installedPackage
            if (pkg != null) {
                val appIntent = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
                if (appIntent != null) {
                    return appIntent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                }
            }
            val webUrl = service.spec.webFallbackUrl
            if (!webUrl.isNullOrBlank()) {
                return Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            return null
        }

        fun buildStoreIntent(service: ResolvedStreamingService): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${service.primaryPackage}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        companion object {
            const val SERVICE_ARTEMIS = "artemis"
            const val SERVICE_PXPLAY = "pxplay"
            const val SERVICE_XBXPLAY = "xbxplay"
            const val SERVICE_XBOX_CLOUD = "xbox_cloud"
            const val SERVICE_STEAM_LINK = "steam_link"
            const val SERVICE_USBANYWHERE = "usbanywhere"
            const val XBOX_CLOUD_WEB_URL = "https://www.xbox.com/play"

            val BUILTIN_SERVICES: List<StreamingServiceSpec> =
                listOf(
                    StreamingServiceSpec(
                        id = SERVICE_ARTEMIS,
                        displayName = "PC Stream",
                        subtitle = "Apollo / Moonlight PC Streaming",
                        packageNames = PcStreamingClientRegistry.ALL_KNOWN_PACKAGES,
                        webFallbackUrl = null,
                        accentColorArgb = 0xFF7C3AEDL,
                    ),
                    StreamingServiceSpec(
                        id = SERVICE_PXPLAY,
                        displayName = "PXPlay",
                        subtitle = "PS4 / PS5 Remote Play",
                        packageNames = listOf("psplay.grill.com", "com.grill.pxplay"),
                        webFallbackUrl = null,
                        accentColorArgb = 0xFF0070D1L,
                    ),
                    StreamingServiceSpec(
                        id = SERVICE_XBXPLAY,
                        displayName = "XBXPlay",
                        subtitle = "Xbox Remote Play",
                        packageNames = listOf("com.grill.xbxplay"),
                        webFallbackUrl = null,
                        accentColorArgb = 0xFF107C10L,
                    ),
                    StreamingServiceSpec(
                        id = SERVICE_XBOX_CLOUD,
                        displayName = "Xbox Cloud",
                        subtitle = "Xbox Cloud Gaming",
                        packageNames =
                            listOf(
                                "com.redphx.betterxcloud",
                                "io.github.redphx.betterxcloud",
                                "com.gamepass",
                                "com.gamepass.beta",
                                "com.microsoft.xboxone.smartglass",
                            ),
                        webFallbackUrl = XBOX_CLOUD_WEB_URL,
                        accentColorArgb = 0xFF10B981L,
                    ),
                    StreamingServiceSpec(
                        id = SERVICE_STEAM_LINK,
                        displayName = "Steam Link",
                        subtitle = "Valve PC Streaming",
                        packageNames = listOf("com.valvesoftware.steamlink"),
                        webFallbackUrl = null,
                        accentColorArgb = 0xFF1B9CFCL,
                    ),
                    StreamingServiceSpec(
                        id = SERVICE_USBANYWHERE,
                        displayName = "USBAnywhere",
                        subtitle = "USB-over-IP Controller Bridge",
                        packageNames = UsbAnywhereClient.PREFERRED_PACKAGES,
                        webFallbackUrl = UsbAnywhereClient.GITHUB_RELEASES_URL,
                        accentColorArgb = 0xFF06B6D4L,
                    ),
                )

            /**
             * Pure package resolution helper used both at runtime and in JVM unit tests.
             */
            fun resolveSpecs(
                installedPackages: Set<String>,
                specs: List<StreamingServiceSpec> = BUILTIN_SERVICES,
                activePcClient: PcClientResolution? = null,
                iconLoader: (String) -> Drawable? = { null },
            ): List<ResolvedStreamingService> =
                specs.map { spec ->
                    val matchedPackage = resolveMatchedPackage(spec, installedPackages, activePcClient)
                    val resolvedSpec = resolveDynamicSpec(spec, matchedPackage, activePcClient)
                    val mode =
                        when {
                            matchedPackage != null -> StreamingLaunchMode.INSTALLED_APP
                            !resolvedSpec.webFallbackUrl.isNullOrBlank() -> StreamingLaunchMode.WEB_FALLBACK
                            else -> StreamingLaunchMode.NOT_INSTALLED
                        }
                    ResolvedStreamingService(
                        spec = resolvedSpec,
                        installedPackage = matchedPackage,
                        icon = matchedPackage?.let(iconLoader),
                        launchMode = mode,
                    )
                }

            private fun resolveMatchedPackage(
                spec: StreamingServiceSpec,
                installedPackages: Set<String>,
                activePcClient: PcClientResolution?,
            ): String? {
                if (spec.id == SERVICE_ARTEMIS && activePcClient != null) {
                    return (activePcClient as? PcClientResolution.Resolved)?.client?.packageName
                }
                return spec.packageNames.firstOrNull { it in installedPackages }
                    ?: if (spec.id == SERVICE_USBANYWHERE) {
                        installedPackages.firstOrNull { it.contains("usbanywhere", ignoreCase = true) }
                    } else {
                        null
                    }
            }

            private fun resolveDynamicSpec(
                spec: StreamingServiceSpec,
                matchedPackage: String?,
                activePcClient: PcClientResolution?,
            ): StreamingServiceSpec {
                if (spec.id != SERVICE_ARTEMIS) return spec
                val activeName =
                    (activePcClient as? PcClientResolution.Resolved)?.client?.spec?.displayName
                        ?: PcStreamingClientRegistry.findSpecByPackage(matchedPackage)?.displayName
                return if (!activeName.isNullOrBlank()) {
                    spec.copy(subtitle = activeName)
                } else {
                    spec
                }
            }

            /**
             * Filters streaming services for the Streaming tab: only enabled services that are
             * either installed locally or support a web fallback (Xbox Cloud) are shown.
             */
            fun filterVisibleForStreamingTab(
                services: List<ResolvedStreamingService>,
                enabledIds: Set<String>,
            ): List<ResolvedStreamingService> =
                services.filter { svc ->
                    svc.spec.id in enabledIds &&
                        (
                            svc.launchMode == StreamingLaunchMode.INSTALLED_APP ||
                                svc.launchMode == StreamingLaunchMode.WEB_FALLBACK
                        )
                }

            /**
             * Filters Remote Play / streaming apps for Home and the Remote Play tab:
             * keeps only locally installed apps and strictly excludes USBAnywhere
             * (which lives inside the Menu drawer).
             */
            fun filterInstalledRemotePlayServices(
                services: List<ResolvedStreamingService>,
                enabledIds: Set<String>? = null,
            ): List<ResolvedStreamingService> =
                services.filter { svc ->
                    svc.isInstalled &&
                        svc.spec.id != SERVICE_USBANYWHERE &&
                        (enabledIds == null || svc.spec.id in enabledIds)
                }

            /**
             * Returns the launch target identifier: installed package name, web fallback URL, or null.
             */
            fun resolveLaunchTarget(service: ResolvedStreamingService): String? = service.installedPackage ?: service.spec.webFallbackUrl
        }
    }
