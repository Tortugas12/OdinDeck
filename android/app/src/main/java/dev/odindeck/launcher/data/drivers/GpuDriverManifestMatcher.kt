package dev.odindeck.launcher.data.drivers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GpuDriverManifestMatcher
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val json: Json,
    ) {
        fun loadBundledManifest(): GpuDriverManifest =
            runCatching {
                context.assets.open(ASSET_MANIFEST_FILE).bufferedReader().use { reader ->
                    json.decodeFromString(GpuDriverManifest.serializer(), reader.readText())
                }
            }.getOrDefault(GpuDriverManifest())

        fun parseManifest(rawJson: String): GpuDriverManifest? =
            runCatching {
                json.decodeFromString(GpuDriverManifest.serializer(), rawJson)
            }.getOrNull()

        fun findRuleForHardware(
            hardware: GpuHardwareInfo,
            manifest: GpuDriverManifest,
        ): GpuFamilyRule? {
            if (hardware.renderer.isNotBlank()) {
                val regexMatch =
                    manifest.gpuFamilies.firstOrNull { rule ->
                        runCatching {
                            Regex(rule.rendererRegex).containsMatchIn(hardware.renderer)
                        }.getOrDefault(false)
                    }
                if (regexMatch != null) return regexMatch
            }
            return manifest.gpuFamilies.firstOrNull { it.id == hardware.family.id }
        }

        fun classifyRelease(
            release: GpuDriverRelease,
            hardware: GpuHardwareInfo,
            manifest: GpuDriverManifest,
        ): DriverCompatibility {
            val rule = findRuleForHardware(hardware, manifest) ?: return DriverCompatibility.UNTAGGED
            val searchTarget = "${release.assetName} ${release.tagName} ${release.title}"
            return when {
                matchesAny(rule.incompatiblePatterns, searchTarget) -> DriverCompatibility.INCOMPATIBLE
                matchesAny(rule.recommendedPatterns, searchTarget) -> DriverCompatibility.RECOMMENDED
                matchesAny(rule.compatiblePatterns, searchTarget) -> DriverCompatibility.COMPATIBLE
                else -> DriverCompatibility.UNTAGGED
            }
        }

        fun classifyAll(
            releases: List<GpuDriverRelease>,
            hardware: GpuHardwareInfo,
            manifest: GpuDriverManifest,
        ): List<GpuDriverRelease> =
            releases.map { release ->
                release.copy(compatibility = classifyRelease(release, hardware, manifest))
            }

        private fun matchesAny(
            patterns: List<String>,
            input: String,
        ): Boolean =
            patterns.any { pattern ->
                runCatching { Regex(pattern).containsMatchIn(input) }.getOrDefault(false)
            }

        companion object {
            const val ASSET_MANIFEST_FILE = "gpu_driver_manifest.json"
        }
    }
