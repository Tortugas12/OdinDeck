package dev.odindeck.launcher.data.drivers

import kotlinx.serialization.Serializable

@Serializable
enum class GpuFamily(
    val id: String,
    val displayName: String,
) {
    ADRENO_8XX("adreno_8xx", "Qualcomm Adreno 8xx (Snapdragon 8 Elite)"),
    ADRENO_7XX("adreno_7xx", "Qualcomm Adreno 7xx (Snapdragon 8 Gen 2 / Gen 3)"),
    ADRENO_6XX("adreno_6xx", "Qualcomm Adreno 6xx (Snapdragon 865 / 870 / 888)"),
    MALI("mali", "ARM Mali / Immortalis"),
    UNKNOWN("unknown", "Unknown GPU"),
}

@Serializable
data class GpuHardwareInfo(
    val vendor: String = "",
    val renderer: String = "",
    val glVersion: String = "",
    val vulkanApiVersion: String? = null,
    val vulkanDriverName: String? = null,
    val family: GpuFamily = GpuFamily.UNKNOWN,
)

@Serializable
enum class DriverCompatibility {
    RECOMMENDED,
    COMPATIBLE,
    UNTAGGED,
    INCOMPATIBLE,
}

@Serializable
enum class GpuDriverUpdateCadence {
    OFF,
    DAILY,
    WEEKLY,
}

@Serializable
data class GpuDriverFeed(
    val id: String,
    val ownerRepo: String,
    val displayName: String,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
)

@Serializable
data class GpuFamilyRule(
    val id: String,
    val displayName: String = "",
    val rendererRegex: String,
    val recommendedPatterns: List<String> = emptyList(),
    val compatiblePatterns: List<String> = emptyList(),
    val incompatiblePatterns: List<String> = emptyList(),
)

@Serializable
data class GpuDriverManifest(
    val schemaVersion: Int = 1,
    val manifestVersion: String = "",
    val updatedAt: String = "",
    val gpuFamilies: List<GpuFamilyRule> = emptyList(),
)

@Serializable
data class GpuDriverRelease(
    val id: String,
    val feedId: String,
    val feedRepo: String,
    val tagName: String,
    val title: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val publishedAt: String,
    val sha256: String? = null,
    val releaseNotes: String = "",
    val compatibility: DriverCompatibility = DriverCompatibility.UNTAGGED,
)

@Serializable
data class GpuDriverEtagEntry(
    val key: String,
    val etag: String,
    val cachedJson: String = "",
    val lastCheckedEpochMs: Long = 0L,
)

@Serializable
data class GpuDriverInstallRecord(
    val releaseId: String,
    val feedId: String,
    val assetName: String,
    val tagName: String,
    val targetEmulatorPackage: String,
    val installedPath: String,
    val rollbackZipPath: String? = null,
    val installedAtEpochMs: Long = 0L,
)

data class EmulatorDriverTarget(
    val id: String,
    val displayName: String,
    val packageNames: List<String>,
    val relativeDriverDir: String,
    val supportsDirectInjection: Boolean = true,
    val useExternalStorageRoot: Boolean = false,
)

sealed interface DriverInstallResult {
    data class Installed(
        val targets: List<String>,
        val rollbackPath: String?,
    ) : DriverInstallResult

    data class SafFallbackRequired(
        val safFileName: String,
        val safUri: String?,
        val targetEmulator: EmulatorDriverTarget?,
    ) : DriverInstallResult

    data class DownloadedToFolder(
        val safFileName: String,
        val safUri: String?,
        val installedEmulators: List<EmulatorDriverTarget>,
    ) : DriverInstallResult

    data class Failure(
        val message: String,
    ) : DriverInstallResult
}

object GpuDriverDefaults {
    val DEFAULT_FEEDS: List<GpuDriverFeed> =
        listOf(
            GpuDriverFeed(
                id = "k11mch1_adrenotools",
                ownerRepo = "K11MCH1/AdrenoToolsDrivers",
                displayName = "K11MCH1 AdrenoTools",
                enabled = true,
                isBuiltIn = true,
            ),
            GpuDriverFeed(
                id = "mrpurple_turnip",
                ownerRepo = "MrPurple666/purple-turnip",
                displayName = "MrPurple666 Purple Turnip",
                enabled = true,
                isBuiltIn = true,
            ),
            GpuDriverFeed(
                id = "weabchan_turnip_ci",
                ownerRepo = "Weab-chan/freedreno_turnip-CI",
                displayName = "Weab-chan Turnip CI",
                enabled = true,
                isBuiltIn = true,
            ),
            GpuDriverFeed(
                id = "stevenmxz_turnip_ci",
                ownerRepo = "StevenMXZ/freedreno_turnip-CI",
                displayName = "StevenMXZ Turnip CI",
                enabled = true,
                isBuiltIn = true,
            ),
        )

    val EMULATOR_TARGETS: List<EmulatorDriverTarget> =
        listOf(
            EmulatorDriverTarget("eden", "Eden", listOf("dev.eden.eden_emulator"), "gpu_drivers"),
            EmulatorDriverTarget(
                "sudachi",
                "Sudachi",
                listOf("org.sudachi.sudachi_emu.ea", "org.sudachi.sudachi_emu"),
                "gpu_drivers",
            ),
            EmulatorDriverTarget(
                "citron",
                "Citron",
                listOf("org.citron.citron_emu", "org.citron.citron_emu.ea"),
                "gpu_drivers",
            ),
            EmulatorDriverTarget(
                "yuzu",
                "Yuzu",
                listOf("org.yuzu.yuzu_emu", "org.yuzu.yuzu_emu.ea"),
                "gpu_drivers",
            ),
            EmulatorDriverTarget("kenjinx", "Kenji-NX", listOf("org.kenjinx.android"), "drivers"),
            EmulatorDriverTarget(
                "dolphin",
                "Dolphin",
                listOf("org.dolphinemu.dolphinemu", "org.dolphinemu.mmjr", "org.dolphinemu.handheld"),
                "GpuDrivers",
            ),
            EmulatorDriverTarget(
                "azahar",
                "Azahar / Lime3DS",
                listOf(
                    "org.azahar_emu.azahar",
                    "org.azahar_emu.azaharplus",
                    "io.github.azaharplus.azaharplus",
                    "io.github.lime3ds.android",
                ),
                "Azahar/gpu_drivers",
                useExternalStorageRoot = true,
            ),
            EmulatorDriverTarget(
                "vita3k",
                "Vita3K",
                listOf("org.vita3k.emulator", "org.vita3k.emulator.ikhoeyZX"),
                "Vita3K/driver",
                useExternalStorageRoot = true,
            ),
            EmulatorDriverTarget("cemu", "Cemu", listOf("info.cemu.cemu"), "customDrivers"),
            EmulatorDriverTarget(
                "watermelonds",
                "WatermelonDS",
                listOf("me.magnum.melondualds", "me.magnum.melondualds.nightly"),
                "gpu_drivers",
            ),
            EmulatorDriverTarget("aps3e", "aPS3e", listOf("aenu.aps3e"), "gpu_drivers"),
        )
}
