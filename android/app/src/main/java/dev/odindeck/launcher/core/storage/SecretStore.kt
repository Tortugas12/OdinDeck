package dev.odindeck.launcher.core.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Interface for storing sensitive API tokens, cookies, and credentials.
 */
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
    }
}

@Singleton
class EncryptedSecretStore
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : SecretStore {
        @Suppress("DEPRECATION")
        private val prefs: SharedPreferences by lazy {
            runCatching {
                val masterKey =
                    MasterKey
                        .Builder(context)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build()
                EncryptedSharedPreferences.create(
                    context,
                    "odindeck_secure_prefs",
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }.getOrElse {
                context.getSharedPreferences("odindeck_secure_fallback", Context.MODE_PRIVATE)
            }
        }

        override fun get(key: String): String? = prefs.getString(key, null)

        override fun put(
            key: String,
            value: String?,
        ) {
            prefs
                .edit()
                .apply {
                    if (value == null) remove(key) else putString(key, value)
                }.apply()
        }

        override fun remove(key: String) {
            prefs.edit().remove(key).apply()
        }

        override fun clearAll() {
            prefs.edit().clear().apply()
        }
    }
