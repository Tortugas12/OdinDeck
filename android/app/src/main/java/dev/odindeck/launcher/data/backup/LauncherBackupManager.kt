package dev.odindeck.launcher.data.backup

import dev.odindeck.launcher.data.theme.LauncherPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class EncryptedSecretsBlob(
    val saltB64: String,
    val ivB64: String,
    val ciphertextB64: String,
    val iterations: Int = PBKDF2_ITERATIONS,
)

@Serializable
data class LauncherConfigBackup(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val activeThemeId: String = LauncherPreferences.BUILTIN_DARK_ID,
    val heroBlurDp: Float = 18f,
    val heroDimAlpha: Float = 0.72f,
    val swapNintendoButtons: Boolean = false,
    val hideControlHintsWithGamepad: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val bgmEnabled: Boolean = false,
    val defaultStartupTab: String = LauncherPreferences.DEFAULT_STARTUP_TAB,
    val showSystemBadgeOnTiles: Boolean = true,
    val gridColumns: Int = LauncherPreferences.DEFAULT_GRID_COLUMNS,
    val libraryLayoutMode: String = LauncherPreferences.LIBRARY_LAYOUT_GRID,
    val tileAspectRatio: String = LauncherPreferences.TILE_ASPECT_SQUARE,
    val systemIconPack: String = LauncherPreferences.DEFAULT_SYSTEM_ICON_PACK,
    val enabledPluginIds: Set<String> = emptySet(),
    val enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
    val favoritePlatformSlugs: Set<String> = emptySet(),
    val showQuickConsoleMediaStrip: Boolean = true,
    val edgeSwipeGesturesEnabled: Boolean = true,
    val showPerformanceHud: Boolean = false,
    val buttonRemapJson: String? = null,
    val encryptedSecrets: EncryptedSecretsBlob? = null,
)

data class ImportedConfigBundle(
    val backup: LauncherConfigBackup,
    val decryptedSecrets: Map<String, String> = emptyMap(),
)

private const val CURRENT_SCHEMA_VERSION = 1
private const val PBKDF2_ITERATIONS = 120_000
private const val KEY_LENGTH_BITS = 256
private const val SALT_BYTES = 16
private const val GCM_IV_BYTES = 12
private const val GCM_TAG_BITS = 128

object LauncherBackupManager {
    private val json =
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun exportToJson(
        prefs: LauncherPreferences,
        secrets: Map<String, String>? = null,
        passphrase: String? = null,
        exportedAtMs: Long = System.currentTimeMillis(),
    ): String {
        val encrypted =
            if (!secrets.isNullOrEmpty() && !passphrase.isNullOrBlank()) {
                encryptSecrets(secrets, passphrase)
            } else {
                null
            }
        val payload =
            LauncherConfigBackup(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                exportedAtMs = exportedAtMs,
                activeThemeId = prefs.activeThemeId,
                heroBlurDp = prefs.heroBlurDp,
                heroDimAlpha = prefs.heroDimAlpha,
                swapNintendoButtons = prefs.swapNintendoButtons,
                hideControlHintsWithGamepad = prefs.hideControlHintsWithGamepad,
                hapticsEnabled = prefs.hapticsEnabled,
                sfxEnabled = prefs.sfxEnabled,
                bgmEnabled = prefs.bgmEnabled,
                defaultStartupTab = prefs.defaultStartupTab,
                showSystemBadgeOnTiles = prefs.showSystemBadgeOnTiles,
                gridColumns = prefs.gridColumns,
                libraryLayoutMode = prefs.libraryLayoutMode,
                tileAspectRatio = prefs.tileAspectRatio,
                systemIconPack = prefs.systemIconPack,
                enabledPluginIds = prefs.enabledPluginIds,
                enabledScraperIds = prefs.enabledScraperIds,
                favoritePlatformSlugs = prefs.favoritePlatformSlugs,
                showQuickConsoleMediaStrip = prefs.showQuickConsoleMediaStrip,
                edgeSwipeGesturesEnabled = prefs.edgeSwipeGesturesEnabled,
                showPerformanceHud = prefs.showPerformanceHud,
                buttonRemapJson = prefs.buttonRemapJson,
                encryptedSecrets = encrypted,
            )
        return json.encodeToString(LauncherConfigBackup.serializer(), payload)
    }

    fun importFromJson(
        rawJson: String,
        passphrase: String? = null,
    ): Result<ImportedConfigBundle> =
        runCatching {
            val backup = json.decodeFromString(LauncherConfigBackup.serializer(), rawJson)
            require(backup.schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
                "Unsupported backup schema version: ${backup.schemaVersion}"
            }
            val secrets =
                if (backup.encryptedSecrets != null && !passphrase.isNullOrBlank()) {
                    decryptSecrets(backup.encryptedSecrets, passphrase)
                } else {
                    emptyMap()
                }
            ImportedConfigBundle(backup = backup, decryptedSecrets = secrets)
        }

    fun applyToPreferences(
        current: LauncherPreferences,
        backup: LauncherConfigBackup,
    ): LauncherPreferences =
        current.copy(
            activeThemeId = backup.activeThemeId,
            heroBlurDp = backup.heroBlurDp.coerceIn(0f, 32f),
            heroDimAlpha = backup.heroDimAlpha.coerceIn(0.25f, 0.92f),
            swapNintendoButtons = backup.swapNintendoButtons,
            hideControlHintsWithGamepad = backup.hideControlHintsWithGamepad,
            hapticsEnabled = backup.hapticsEnabled,
            sfxEnabled = backup.sfxEnabled,
            bgmEnabled = backup.bgmEnabled,
            defaultStartupTab = backup.defaultStartupTab,
            showSystemBadgeOnTiles = backup.showSystemBadgeOnTiles,
            gridColumns = backup.gridColumns.coerceIn(LauncherPreferences.MIN_GRID_COLUMNS, LauncherPreferences.MAX_GRID_COLUMNS),
            libraryLayoutMode =
                backup.libraryLayoutMode.takeIf { it in LauncherPreferences.ALLOWED_LIBRARY_LAYOUTS }
                    ?: current.libraryLayoutMode,
            tileAspectRatio =
                backup.tileAspectRatio.takeIf { it in LauncherPreferences.ALLOWED_TILE_ASPECT_RATIOS }
                    ?: current.tileAspectRatio,
            systemIconPack =
                backup.systemIconPack.takeIf { it in LauncherPreferences.ALLOWED_SYSTEM_ICON_PACKS }
                    ?: current.systemIconPack,
            enabledPluginIds = backup.enabledPluginIds.ifEmpty { current.enabledPluginIds },
            enabledScraperIds = backup.enabledScraperIds.ifEmpty { current.enabledScraperIds },
            favoritePlatformSlugs = backup.favoritePlatformSlugs,
            showQuickConsoleMediaStrip = backup.showQuickConsoleMediaStrip,
            edgeSwipeGesturesEnabled = backup.edgeSwipeGesturesEnabled,
            showPerformanceHud = backup.showPerformanceHud,
            buttonRemapJson = backup.buttonRemapJson,
        )

    fun encryptSecrets(
        secrets: Map<String, String>,
        passphrase: String,
    ): EncryptedSecretsBlob {
        require(passphrase.isNotBlank()) { "Passphrase must not be blank" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(rng::nextBytes)
        val iv = ByteArray(GCM_IV_BYTES).also(rng::nextBytes)
        val key = deriveAesKey(passphrase, salt, PBKDF2_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = json.encodeToString(secrets).toByteArray(Charsets.UTF_8)
        val ciphertext = cipher.doFinal(plaintext)
        val encoder = Base64.getEncoder()
        return EncryptedSecretsBlob(
            saltB64 = encoder.encodeToString(salt),
            ivB64 = encoder.encodeToString(iv),
            ciphertextB64 = encoder.encodeToString(ciphertext),
            iterations = PBKDF2_ITERATIONS,
        )
    }

    fun decryptSecrets(
        blob: EncryptedSecretsBlob,
        passphrase: String,
    ): Map<String, String> {
        val decoder = Base64.getDecoder()
        val salt = decoder.decode(blob.saltB64)
        val iv = decoder.decode(blob.ivB64)
        val ciphertext = decoder.decode(blob.ciphertextB64)
        val key = deriveAesKey(passphrase, salt, blob.iterations.coerceAtLeast(10_000))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
        return json.decodeFromString(plaintext)
    }

    private fun deriveAesKey(
        passphrase: String,
        salt: ByteArray,
        iterations: Int,
    ): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = factory.generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }
}
