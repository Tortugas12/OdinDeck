package dev.odindeck.launcher.core.display

import dev.odindeck.launcher.core.model.PlatformCanonicalizer

enum class DisplayRole {
    MAIN,
    BUILTIN_COMPANION,
    EXTERNAL_DISPLAY,
    VIRTUAL_OVERLAY,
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
)

data class ClassifiedDisplay(
    val descriptor: DisplayDescriptor,
    val role: DisplayRole,
)

enum class ExternalDisplayKind { NONE, MONITOR, TV_COUCH, VITURE_BEAST }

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

    private val VIRTUAL_NAME_TOKENS = listOf("virtual", "overlay", "scrcpy", "mirror", "cast")
    private val EXTERNAL_NAME_TOKENS = listOf("hdmi", "displayport", "viture", "beast", "external")

    fun classify(
        descriptor: DisplayDescriptor,
        deviceModel: String = "",
    ): DisplayRole {
        if (descriptor.displayId == 0) {
            return DisplayRole.MAIN
        }
        val lowerName = descriptor.name.lowercase()
        val isPrivateFlag = (descriptor.flags and DISPLAY_FLAG_PRIVATE) != 0
        if (isPrivateFlag || VIRTUAL_NAME_TOKENS.any { token -> lowerName.contains(token) }) {
            return DisplayRole.VIRTUAL_OVERLAY
        }
        if (EXTERNAL_NAME_TOKENS.any { token -> lowerName.contains(token) }) {
            return DisplayRole.EXTERNAL_DISPLAY
        }
        val isThorDevice = deviceModel.contains("Thor", ignoreCase = true)
        val isThorInternalSize =
            isThorDevice &&
                descriptor.widthPx in 1000..1400 &&
                descriptor.heightPx in 900..1400
        if ((descriptor.isInternalSink == true && isThorDevice) || isThorInternalSize) {
            return DisplayRole.BUILTIN_COMPANION
        }
        return DisplayRole.EXTERNAL_DISPLAY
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
    ): DisplayInventorySnapshot {
        val classified = descriptors.map { ClassifiedDisplay(it, classify(it, deviceModel)) }
        val selected = selectCompanionDisplay(classified, overrideDisplayId)
        val external =
            classified.firstOrNull {
                it.role == DisplayRole.EXTERNAL_DISPLAY && it.descriptor.displayId != selected?.descriptor?.displayId
            }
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
