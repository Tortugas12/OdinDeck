package dev.odindeck.launcher.data.backup

import dev.odindeck.launcher.data.theme.LauncherPreferences
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Reads and writes the settings backup file. Passwords and tokens live elsewhere and are never part of it. */
object LauncherBackupManager {
    const val FILE_NAME = "odindeck_settings.json"
    const val MIME_TYPE = "application/json"
    const val MAX_FILE_BYTES = 1_000_000
    private const val SCHEMA_VERSION = 2
    private const val KEY_SCHEMA_VERSION = "schemaVersion"
    private const val KEY_SETTINGS = "settings"

    /** Settings that only make sense on the device they were made on, or that must be granted there again. */
    internal val DEVICE_ONLY_SETTINGS =
        setOf(
            "onboardingCompleted",
            "allowRootSaves",
            "allowShizukuSaves",
            "baseRomTreeUri",
            "baseRomDisplayName",
            "baseBiosTreeUri",
            "baseBiosDisplayName",
            "themesTreeUri",
            "jellyfinLocalFolderUri",
            "jellyfinMoviesFolderUri",
            "jellyfinTvFolderUri",
            "gpuDriverSafTreeUri",
            "gpuDriverEtagCacheJson",
            "gpuDriverHistoryJson",
            "gpuDriverNotifiedReleaseIdsJson",
            "dualScreenDisplayOverrideId",
        )

    private val json =
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @OptIn(ExperimentalSerializationApi::class)
    internal val portableSettings: Set<String> =
        LauncherPreferences.serializer().descriptor.let { d ->
            (0 until d.elementsCount).map(d::getElementName).toSet() - DEVICE_ONLY_SETTINGS
        }

    fun exportToJson(
        prefs: LauncherPreferences,
        exportedAtMs: Long = System.currentTimeMillis(),
    ): String {
        val all = json.encodeToJsonElement(LauncherPreferences.serializer(), prefs).jsonObject
        return json.encodeToString(
            JsonObject.serializer(),
            JsonObject(
                mapOf(
                    KEY_SCHEMA_VERSION to JsonPrimitive(SCHEMA_VERSION),
                    "exportedAtMs" to JsonPrimitive(exportedAtMs),
                    KEY_SETTINGS to JsonObject(all.filterKeys { it in portableSettings }),
                ),
            ),
        )
    }

    /** Returns [current] with the settings from the backup applied. Settings the backup does not mention stay as they are. */
    fun importFromJson(
        rawJson: String,
        current: LauncherPreferences,
    ): Result<LauncherPreferences> =
        runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val version = root[KEY_SCHEMA_VERSION]?.jsonPrimitive?.intOrNull ?: error("No version")
            require(version in 1..SCHEMA_VERSION) { "Unsupported version $version" }
            // Version 1 kept a few settings, under the same names, next to the version number.
            val saved = (if (version == 1) root else root.getValue(KEY_SETTINGS).jsonObject).filterKeys { it in portableSettings }
            require(saved.isNotEmpty()) { "No settings" }
            val merged = json.encodeToJsonElement(LauncherPreferences.serializer(), current).jsonObject + saved
            json.decodeFromJsonElement(LauncherPreferences.serializer(), JsonObject(merged)).let {
                it.copy(heroBlurDp = it.heroBlurDp.coerceIn(0f, 32f), heroDimAlpha = it.heroDimAlpha.coerceIn(0.25f, 0.92f))
            }
        }
}
