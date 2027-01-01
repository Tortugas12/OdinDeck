package dev.odindeck.launcher.data.pc

/**
 * Specification for a supported Moonlight/Sunshine/Apollo-compatible PC streaming client.
 *
 * All registered clients launch via [ArtemisLauncher.TRAMPOLINE_CLASS] and read `AppId`
 * strictly as a `String` extra.
 */
data class PcStreamingClientSpec(
    val id: String,
    val displayName: String,
    val autoPriority: Int,
    val supportsAppUuid: Boolean,
    val releasePackages: List<String>,
    val debugPackages: List<String>,
    val sharesDebugPackageWithPrimary: Boolean = false,
) {
    /** Packages ordered by preference: root release -> non-root release -> root debug -> non-root debug. */
    val allPackages: List<String>
        get() = releasePackages + debugPackages
}

data class InstalledPcStreamingClient(
    val spec: PcStreamingClientSpec,
    val packageName: String,
    val isDebugBuild: Boolean = false,
)

sealed interface PcClientResolution {
    data class Resolved(
        val client: InstalledPcStreamingClient,
    ) : PcClientResolution

    data class SelectedMissing(
        val clientId: String,
        val displayName: String,
    ) : PcClientResolution

    data object NoneInstalled : PcClientResolution
}

data class PcStreamingClientUiState(
    val selectedClientId: String = PcStreamingClientRegistry.CLIENT_AUTO,
    val installedClients: List<InstalledPcStreamingClient> = emptyList(),
    val autoClient: InstalledPcStreamingClient? = null,
    val resolution: PcClientResolution = PcClientResolution.NoneInstalled,
) {
    val activeClientDisplayName: String?
        get() = (resolution as? PcClientResolution.Resolved)?.client?.spec?.displayName
}

/**
 * Pure Kotlin registry and resolution engine for OdinDeck's 7 built-in PC streaming clients.
 *
 * Has zero Android `PackageManager` dependencies so resolution, priority ordering,
 * debug-package deduplication, and `AppId` lookup can be unit-tested directly on the JVM.
 */
object PcStreamingClientRegistry {
    const val CLIENT_AUTO = "auto"
    const val CLIENT_ARTEMIS = "artemis"
    const val CLIENT_ARTEMIS_DUAL_SCREEN = "artemis_dual_screen"
    const val CLIENT_ARTEMIDE = "artemide"
    const val CLIENT_NIGHTJAR = "nightjar"
    const val CLIENT_DELOS = "delos"
    const val CLIENT_STARWIRE = "starwire"
    const val CLIENT_MOONLIGHT = "moonlight"
    const val CLIENT_CUSTOM_OVERRIDE = "custom_override"

    private val SHARED_NOIR_DEBUG_PACKAGES =
        listOf(
            "com.limelight.root.noirdebug",
            "com.limelight.noirdebug",
        )

    val BUILTIN_CLIENTS: List<PcStreamingClientSpec> =
        listOf(
            PcStreamingClientSpec(
                id = CLIENT_ARTEMIS,
                displayName = "Artemis",
                autoPriority = 1,
                supportsAppUuid = true,
                releasePackages =
                    listOf(
                        "com.limelight.root.noir",
                        "com.limelight.noir",
                    ),
                debugPackages = SHARED_NOIR_DEBUG_PACKAGES,
            ),
            PcStreamingClientSpec(
                id = CLIENT_ARTEMIS_DUAL_SCREEN,
                displayName = "Artemis-Dual-Screen",
                autoPriority = 2,
                supportsAppUuid = true,
                releasePackages =
                    listOf(
                        "com.limelight.root.dualscreen",
                        "com.limelight.dualscreen",
                    ),
                debugPackages = SHARED_NOIR_DEBUG_PACKAGES,
                sharesDebugPackageWithPrimary = true,
            ),
            PcStreamingClientSpec(
                id = CLIENT_ARTEMIDE,
                displayName = "Artemide",
                autoPriority = 3,
                supportsAppUuid = true,
                releasePackages =
                    listOf(
                        "com.limelight.root.perf",
                        "com.limelight.perf",
                    ),
                debugPackages = SHARED_NOIR_DEBUG_PACKAGES,
                sharesDebugPackageWithPrimary = true,
            ),
            PcStreamingClientSpec(
                id = CLIENT_NIGHTJAR,
                displayName = "Nightjar",
                autoPriority = 4,
                supportsAppUuid = true,
                releasePackages = listOf("com.butterpollo.client"),
                debugPackages = listOf("com.butterpollo.client.debug"),
            ),
            PcStreamingClientSpec(
                id = CLIENT_DELOS,
                displayName = "DELOS",
                autoPriority = 5,
                supportsAppUuid = true,
                releasePackages = listOf("io.github.meitoncz.delos"),
                debugPackages = listOf("io.github.meitoncz.delos.debug"),
            ),
            PcStreamingClientSpec(
                id = CLIENT_STARWIRE,
                displayName = "Starwire",
                autoPriority = 6,
                supportsAppUuid = false,
                releasePackages =
                    listOf(
                        "com.starwire.root",
                        "com.starwire",
                    ),
                debugPackages =
                    listOf(
                        "com.starwire.root.debug",
                        "com.starwire.debug",
                    ),
            ),
            PcStreamingClientSpec(
                id = CLIENT_MOONLIGHT,
                displayName = "Moonlight",
                autoPriority = 7,
                supportsAppUuid = false,
                releasePackages =
                    listOf(
                        "com.limelight.root",
                        "com.limelight",
                        "com.limelight.unofficial",
                    ),
                debugPackages =
                    listOf(
                        "com.limelight.root.debug",
                        "com.limelight.debug",
                    ),
            ),
        )

    /** All unique known package IDs ordered by client auto-priority and variant preference. */
    val ALL_KNOWN_PACKAGES: List<String> =
        BUILTIN_CLIENTS
            .sortedBy { it.autoPriority }
            .flatMap { it.allPackages }
            .distinct()

    fun findSpecById(clientId: String?): PcStreamingClientSpec? {
        val normalized = clientId?.trim().orEmpty()
        if (normalized.isBlank() || normalized == CLIENT_AUTO) return null
        return BUILTIN_CLIENTS.firstOrNull { it.id == normalized }
    }

    fun findSpecByPackage(packageName: String?): PcStreamingClientSpec? {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isBlank()) return null
        return BUILTIN_CLIENTS
            .sortedBy { it.autoPriority }
            .firstOrNull { pkg in it.releasePackages }
            ?: BUILTIN_CLIENTS
                .sortedBy { it.autoPriority }
                .firstOrNull { pkg in it.debugPackages }
    }

    /**
     * Resolves all installed PC streaming clients in deterministic [PcStreamingClientSpec.autoPriority] order.
     *
     * Shared `com.limelight.noirdebug` / `com.limelight.root.noirdebug` packages are attributed
     * to Artemis and deduplicated so Artemis-Dual-Screen and Artemide only appear when a distinct
     * release build is also installed.
     */
    fun resolveInstalledClients(installedPackages: Set<String>): List<InstalledPcStreamingClient> {
        val sortedSpecs = BUILTIN_CLIENTS.sortedBy { it.autoPriority }
        val resolved = mutableListOf<InstalledPcStreamingClient>()
        for (spec in sortedSpecs) {
            val matchedRelease = spec.releasePackages.firstOrNull { it in installedPackages }
            if (matchedRelease != null) {
                resolved += InstalledPcStreamingClient(spec = spec, packageName = matchedRelease, isDebugBuild = false)
                continue
            }
            if (!spec.sharesDebugPackageWithPrimary) {
                val matchedDebug = spec.debugPackages.firstOrNull { it in installedPackages }
                if (matchedDebug != null) {
                    resolved += InstalledPcStreamingClient(spec = spec, packageName = matchedDebug, isDebugBuild = true)
                }
            }
        }
        return resolved
    }

    /**
     * Resolves the active PC streaming client according to the user's global selector.
     *
     * Enforces strict no-silent-fallback: if an explicit client ID is selected and is not
     * installed, returns [PcClientResolution.SelectedMissing] instead of falling back.
     */
    fun resolveSelection(
        selectedClientId: String?,
        installedPackages: Set<String>,
        legacyPackageOverride: String? = null,
    ): PcClientResolution {
        val normalizedId = selectedClientId?.trim().orEmpty().ifBlank { CLIENT_AUTO }
        val installed = resolveInstalledClients(installedPackages)

        if (normalizedId != CLIENT_AUTO) {
            val matched = installed.firstOrNull { it.spec.id == normalizedId }
            return if (matched != null) {
                PcClientResolution.Resolved(matched)
            } else {
                val specName = findSpecById(normalizedId)?.displayName ?: normalizedId
                PcClientResolution.SelectedMissing(clientId = normalizedId, displayName = specName)
            }
        }

        val overridePkg = legacyPackageOverride?.trim().orEmpty()
        if (overridePkg.isNotBlank() && overridePkg in installedPackages) {
            val knownSpec = findSpecByPackage(overridePkg)
            if (knownSpec != null) {
                val isDebug = overridePkg in knownSpec.debugPackages && overridePkg !in knownSpec.releasePackages
                return PcClientResolution.Resolved(
                    InstalledPcStreamingClient(spec = knownSpec, packageName = overridePkg, isDebugBuild = isDebug),
                )
            }
            val customSpec =
                PcStreamingClientSpec(
                    id = CLIENT_CUSTOM_OVERRIDE,
                    displayName = overridePkg,
                    autoPriority = 0,
                    supportsAppUuid = true,
                    releasePackages = listOf(overridePkg),
                    debugPackages = emptyList(),
                )
            return PcClientResolution.Resolved(
                InstalledPcStreamingClient(spec = customSpec, packageName = overridePkg, isDebugBuild = false),
            )
        }

        val autoClient = installed.firstOrNull()
        return if (autoClient != null) {
            PcClientResolution.Resolved(autoClient)
        } else {
            PcClientResolution.NoneInstalled
        }
    }

    /**
     * Resolves a non-blank `String` `AppId` for clients that ignore `AppUUID` (Moonlight & Starwire).
     */
    fun resolveAppIdForLaunch(
        explicitAppId: String?,
        appUuid: String?,
        apolloApps: List<ApolloAppDto>,
    ): String? {
        val direct = explicitAppId?.trim().orEmpty()
        if (direct.isNotBlank()) return direct
        val targetUuid = appUuid?.trim().orEmpty()
        if (targetUuid.isBlank()) return null
        return apolloApps
            .firstOrNull { it.uuid.equals(targetUuid, ignoreCase = true) }
            ?.id
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }
}
