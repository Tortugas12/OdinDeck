package dev.odindeck.launcher.core.storage

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Interface for storing sensitive API tokens, cookies, and credentials.
 */
object SecretStoreFallbackNotice {
    private val mutableActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = mutableActive.asStateFlow()

    internal fun reportFallback(active: Boolean) {
        mutableActive.value = active
    }
}

interface SecretStore {
    fun get(key: String): String?

    fun put(
        key: String,
        value: String?,
    )

    fun remove(key: String)

    fun clearAll()

    companion object {
        const val KEY_ROMM_TOKEN = "romm_bearer_token"
        const val KEY_APOLLO_PASSWORD = "apollo_password"
        const val KEY_APOLLO_COOKIE = "apollo_auth_cookie"
        const val KEY_PLAYNITE_TOKEN = "playnite_lan_token"
        const val KEY_RA_API_KEY = "ra_api_key"
        const val KEY_SGDB_API_KEY = "sgdb_api_key"
        const val KEY_SS_USER = "screenscraper_user"
        const val KEY_SS_PASSWORD = "screenscraper_password"
        const val KEY_SS_DEV_ID = "screenscraper_dev_id"
        const val KEY_SS_DEV_PASSWORD = "screenscraper_dev_password"
        const val KEY_IGDB_CLIENT_ID = "igdb_client_id"
        const val KEY_IGDB_CLIENT_SECRET = "igdb_client_secret"
        const val KEY_JELLYFIN_ACCESS_TOKEN = "jellyfin_access_token"
        const val KEY_JELLYFIN_USER_ID = "jellyfin_user_id"
        const val KEY_JELLYFIN_DEVICE_ID = "jellyfin_device_id"
        const val KEY_REDUMP_IMPORTER_TOKEN = "redump_importer_bearer_token"
        const val KEY_SEERR_API_KEY = "seerr_api_key"
    }
}

@Singleton
class EncryptedSecretStore internal constructor(
    private val prefsFactory: () -> SharedPreferences,
    private val deletePrefs: (String) -> Unit,
) : SecretStore {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        prefsFactory = { createEncryptedSharedPreferences(context, SECURE_PREFS_NAME) },
        deletePrefs = { name -> context.deleteSharedPreferences(name) },
    )

    private val inMemoryFallback = ConcurrentHashMap<String, String>()

    /** True when both EncryptedSharedPreferences init attempts failed and storage is ephemeral RAM-only. */
    @Volatile
    var isUsingEphemeralFallback: Boolean = false
        private set

    private val prefs: SharedPreferences? by lazy {
        runCatching { deletePrefs("${SECURE_PREFS_PREFIX}_fallback") }
        runCatching { prefsFactory() }
            .recoverCatching { firstError ->
                // Retry once without wiping stored credentials in case of a transient Keystore glitch.
                Log.w(TAG, "Encrypted prefs init failed; retrying without wiping stored credentials", firstError)
                prefsFactory()
            }.onFailure { secondError ->
                isUsingEphemeralFallback = true
                SecretStoreFallbackNotice.reportFallback(true)
                Log.e(TAG, "Encrypted prefs retry failed; preserving store and using ephemeral RAM fallback", secondError)
            }.getOrNull()
    }

    override fun get(key: String): String? = prefs?.getString(key, null) ?: inMemoryFallback[key]

    override fun put(
        key: String,
        value: String?,
    ) {
        val target = prefs
        if (target != null) {
            target
                .edit()
                .apply {
                    if (value == null) remove(key) else putString(key, value)
                }.apply()
        } else if (value == null) {
            inMemoryFallback.remove(key)
        } else {
            inMemoryFallback[key] = value
        }
    }

    override fun remove(key: String) {
        val target = prefs
        if (target != null) {
            target.edit().remove(key).apply()
        } else {
            inMemoryFallback.remove(key)
        }
    }

    override fun clearAll() {
        val target = prefs
        if (target != null) {
            target.edit().clear().apply()
        } else {
            inMemoryFallback.clear()
        }
    }

    private companion object {
        const val TAG = "OdinDeckSecretStore"
        const val SECURE_PREFS_PREFIX = "odindeck_secure"
        const val SECURE_PREFS_NAME = "${SECURE_PREFS_PREFIX}_prefs"
    }
}

@Suppress("DEPRECATION")
private fun createEncryptedSharedPreferences(
    context: Context,
    prefsName: String,
): SharedPreferences {
    val masterKey =
        MasterKey
            .Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    return EncryptedSharedPreferences.create(
        context,
        prefsName,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}
