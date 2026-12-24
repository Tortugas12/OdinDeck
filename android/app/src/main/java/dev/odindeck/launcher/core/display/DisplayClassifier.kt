package dev.odindeck.launcher.core.display

import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.core.model.PlatformCanonicalizer

enum class DisplayRole {
    MAIN,
    BUILTIN_COMPANION,
    EXTERNAL_DISPLAY,
    VIRTUAL_OVERLAY,
    WIRELESS_CAST,
}

data class DisplayDescriptor(
    val displayId: Int,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val refreshHz: Float,
    val flags: Int,
    val isInternalSink: Boolean?,
    val isDirectExternalSink: Boolean?,
    val isWirelessCastPresentation: Boolean = false,
)

data class ClassifiedDisplay(
    val descriptor: DisplayDescriptor,
    val role: DisplayRole,
)

enum class ExternalDisplayKind { NONE, MONITOR, TV_COUCH, VITURE_BEAST, XR_GLASSES }

enum class HandheldExternalMode { OLED_BLACKOUT, COMPANION_DECK }

data class DisplayInventorySnapshot(
    val displays: List<ClassifiedDisplay> = emptyList(),
    val selectedCompanion: ClassifiedDisplay? = null,
    val selectedExternal: ClassifiedDisplay? = null,
    val externalKind: ExternalDisplayKind = ExternalDisplayKind.NONE,
)

object DisplayClassifier {
    const val DISPLAY_FLAG_PRIVATE = 4
    const val DISPLAY_FLAG_PRESENTATION = 8

    private const val MIN_SIMULATED_EXTERNAL_WIDTH_PX = 1280
    private val SIMULATED_OVERLAY_NAME_REGEX = Regex("^Overlay #\\d+$", RegexOption.IGNORE_CASE)
    private val VIRTUAL_NAME_TOKENS =
        listOf("virtual", "overlay", "scrcpy", "mirror", "cast", "miracast", "wfd", "wireless display")
    private val EXTERNAL_NAME_TOKENS = listOf("hdmi", "displayport", "viture", "beast", "external")
    private val EXTERNAL_WORD_TOKENS = setOf("dp", "tv", "monitor", "dock")
    private val BUILTIN_COMPANION_NAME_TOKENS =
        listOf("screen-2", "secondary oled", "secondary display", "sub screen", "bottom screen")
    private val WORD_SPLIT_REGEX = Regex("[^a-z0-9]+")
    private const val MIN_EXTERNAL_STANDARD_WIDTH_PX = 1920

    private fun hasExternalNameToken(lowerName: String): Boolean {
        if (EXTERNAL_NAME_TOKENS.any { token -> lowerName.contains(token) }) return true
        val words = lowerName.split(WORD_SPLIT_REGEX)
        return words.any { it in EXTERNAL_WORD_TOKENS }
    }

    private fun isBuiltInCompanionCandidate(
        descriptor: DisplayDescriptor,
        lowerName: String,
        isThorDevice: Boolean,
    ): Boolean {
        if (descriptor.isDirectExternalSink == true) return false
        if (hasExternalNameToken(lowerName)) return false
        val hasBuiltInCompanionName = BUILTIN_COMPANION_NAME_TOKENS.any { token -> lowerName.contains(token) }
        if (hasBuiltInCompanionName && descriptor.widthPx < MIN_EXTERNAL_STANDARD_WIDTH_PX) {
            return true
        }
        if (isThorDevice) {
            val isThorInternalSize =
                descriptor.widthPx in 1000..1400 &&
                    descriptor.heightPx in 900..1400
            if (isThorInternalSize) return true
        }
        return descriptor.isInternalSink == true &&
            descriptor.widthPx in 1 until MIN_EXTERNAL_STANDARD_WIDTH_PX
    }

    private fun isDebugSimulatedCompanionOverlay(
        descriptor: DisplayDescriptor,
        isPrivateFlag: Boolean,
        allowDebugSimulatedOverlays: Boolean,
    ): Boolean {
        if (!allowDebugSimulatedOverlays || isPrivateFlag) return false
        return descriptor.widthPx in 1000..1400 &&
            descriptor.heightPx in 900..1400 &&
            SIMULATED_OVERLAY_NAME_REGEX.matches(descriptor.name.trim())
    }

    private fun isDebugSimulatedExternalOverlay(
        descriptor: DisplayDescriptor,
        isPrivateFlag: Boolean,
        allowDebugSimulatedOverlays: Boolean,
    ): Boolean {
        if (!allowDebugSimulatedOverlays || isPrivateFlag) return false
        return descriptor.widthPx >= MIN_SIMULATED_EXTERNAL_WIDTH_PX &&
            SIMULATED_OVERLAY_NAME_REGEX.matches(descriptor.name.trim())
    }

    fun classify(
        descriptor: DisplayDescriptor,
        deviceModel: String = "",
        allowDebugSimulatedOverlays: Boolean = BuildConfig.DEBUG,
    ): DisplayRole {
        val lowerName = descriptor.name.lowercase()
        val isPrivateFlag = (descriptor.flags and DISPLAY_FLAG_PRIVATE) != 0
        val isThorDevice = deviceModel.contains("Thor", ignoreCase = true)
        return when {
            descriptor.displayId == 0 -> DisplayRole.MAIN
            isDebugSimulatedCompanionOverlay(descriptor, isPrivateFlag, allowDebugSimulatedOverlays) ->
                DisplayRole.BUILTIN_COMPANION
            isDebugSimulatedExternalOverlay(descriptor, isPrivateFlag, allowDebugSimulatedOverlays) ->
                DisplayRole.EXTERNAL_DISPLAY
            descriptor.isWirelessCastPresentation -> DisplayRole.WIRELESS_CAST
            isPrivateFlag || VIRTUAL_NAME_TOKENS.any { token -> lowerName.contains(token) } ->
                DisplayRole.VIRTUAL_OVERLAY
            descriptor.isDirectExternalSink == true || hasExternalNameToken(lowerName) ->
                DisplayRole.EXTERNAL_DISPLAY
            isBuiltInCompanionCandidate(descriptor, lowerName, isThorDevice) ->
                DisplayRole.BUILTIN_COMPANION
            else -> DisplayRole.EXTERNAL_DISPLAY
        }
    }

    fun selectCompanionDisplay(
        displays: List<ClassifiedDisplay>,
        overrideDisplayId: Int = -1,
    ): ClassifiedDisplay? {
        if (overrideDisplayId > 0) {
            val overridden =
                displays.firstOrNull {
                    it.descriptor.displayId == overrideDisplayId && it.role != DisplayRole.MAIN
                }
            if (overridden != null) {
                return overridden
            }
        }
        return displays.firstOrNull { it.role == DisplayRole.BUILTIN_COMPANION }
    }

    fun buildInventory(
        descriptors: List<DisplayDescriptor>,
        deviceModel: String = "",
        overrideDisplayId: Int = -1,
        attachedUsbVidPids: Set<Pair<Int, Int>> = emptySet(),
        allowDebugSimulatedOverlays: Boolean = BuildConfig.DEBUG,
        externalDisplayOverrideId: Int = -1,
    ): DisplayInventorySnapshot {
        val classified = descriptors.map { ClassifiedDisplay(it, classify(it, deviceModel, allowDebugSimulatedOverlays)) }
        val selected = selectCompanionDisplay(classified, overrideDisplayId)
        val externalCandidates =
            classified.filter {
                it.role == DisplayRole.EXTERNAL_DISPLAY && it.descriptor.displayId != selected?.descriptor?.displayId
            }
        val external =
            externalCandidates.firstOrNull {
                externalDisplayOverrideId > 0 && it.descriptor.displayId == externalDisplayOverrideId
            } ?: externalCandidates.maxWithOrNull(
                compareBy<ClassifiedDisplay>(
                    {
                        val kind = UsbDisplayDetector.detectExternalDisplayKind(it.descriptor, attachedUsbVidPids)
                        kind == ExternalDisplayKind.VITURE_BEAST || kind == ExternalDisplayKind.XR_GLASSES
                    },
                    { it.descriptor.isDirectExternalSink == true },
                    { it.descriptor.widthPx.toLong() * it.descriptor.heightPx.toLong() },
                    { it.descriptor.refreshHz },
                ),
            )
        val externalKind =
            external
                ?.let { UsbDisplayDetector.detectExternalDisplayKind(it.descriptor, attachedUsbVidPids) }
                ?: ExternalDisplayKind.NONE
        return DisplayInventorySnapshot(
            displays = classified,
            selectedCompanion = selected,
            selectedExternal = external,
            externalKind = externalKind,
        )
    }
}

object DualScreenAutoYieldPolicy {
    val DEFAULT_YIELD_SLUGS: Set<String> = setOf("nds", "ds", "3ds", "n3ds", "wiiu")

    val DEFAULT_YIELD_PACKAGES: Set<String> =
        setOf(
            "org.azahar_emu.azahar",
            "org.azahar_emu.azaharplus",
            "io.github.azaharplus.azaharplus",
            "io.github.lime3ds.android",
            "org.citra.citra_emu",
            "org.citra.citra_emu.canary",
            "org.citra.emu",
            "me.magnum.melonds",
            "me.magnum.melonds.nightly",
            "me.magnum.melonds.dev",
            "me.magnum.melondualds",
            "me.magnum.melondualds.nightly",
            "me.magnum.melondualds.playstore",
            "com.seedlessds.app",
            "com.seedlessds.app.playstore",
            "com.dsemu.drastic",
            "info.cemu.cemu",
        )

    fun shouldYield(
        platformSlug: String?,
        packageName: String?,
        userExclusions: Set<String> = emptySet(),
    ): Boolean = resolveYieldReason(platformSlug, packageName, userExclusions) != null

    fun resolveYieldReason(
        platformSlug: String?,
        packageName: String?,
        userExclusions: Set<String> = emptySet(),
    ): String? {
        val normalizedSlug =
            platformSlug
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(PlatformCanonicalizer::canonicalSlug)
        val normalizedPackage = packageName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val normalizedExclusions =
            userExclusions
                .asSequence()
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .flatMap { entry ->
                    sequenceOf(entry, PlatformCanonicalizer.canonicalSlug(entry))
                }.toSet()

        return when {
            normalizedSlug != null && normalizedSlug in DEFAULT_YIELD_SLUGS ->
                "Auto-yielded for dual-screen system ($normalizedSlug)"
            normalizedPackage != null && normalizedPackage in DEFAULT_YIELD_PACKAGES ->
                "Auto-yielded for dual-screen emulator ($normalizedPackage)"
            normalizedSlug != null && normalizedSlug in normalizedExclusions ->
                "Auto-yielded by custom exclusion ($normalizedSlug)"
            normalizedPackage != null && normalizedPackage in normalizedExclusions ->
                "Auto-yielded by custom exclusion ($normalizedPackage)"
            else -> null
        }
    }
}

private const val ROTATION_90 = 1
private const val ROTATION_270 = 3

internal fun resolvePhysicalDisplayDimensions(
    physicalWidthPx: Int,
    physicalHeightPx: Int,
    rotation: Int,
    fallbackWidthPx: Int,
    fallbackHeightPx: Int,
): Pair<Int, Int> {
    if (physicalWidthPx <= 0 || physicalHeightPx <= 0) {
        return fallbackWidthPx to fallbackHeightPx
    }
    if (rotation == ROTATION_90 || rotation == ROTATION_270) {
        return physicalHeightPx to physicalWidthPx
    }
    val fallbackIsExactRotatedLogical =
        fallbackWidthPx == physicalHeightPx &&
            fallbackHeightPx == physicalWidthPx
    return if (fallbackIsExactRotatedLogical) {
        fallbackWidthPx to fallbackHeightPx
    } else {
        physicalWidthPx to physicalHeightPx
    }
}

internal fun shouldAllowBuiltInCompanion(
    pluginEnabled: Boolean,
    dualScreenAutoLaunch: Boolean,
    selectedCompanion: ClassifiedDisplay?,
    selectedExternal: ClassifiedDisplay?,
    hasExplicitCompanionOverride: Boolean = false,
): Boolean {
    if (!pluginEnabled || !dualScreenAutoLaunch || selectedCompanion == null) return false
    if (selectedExternal == null) return true
    return selectedCompanion.role == DisplayRole.BUILTIN_COMPANION ||
        (hasExplicitCompanionOverride && selectedCompanion.descriptor.displayId != selectedExternal.descriptor.displayId)
}

internal fun shouldForceHandheldOledBlack(state: CompanionDisplayState): Boolean =
    state.activeExternalDisplayId != null && state.activeCompanionDisplayId != null
