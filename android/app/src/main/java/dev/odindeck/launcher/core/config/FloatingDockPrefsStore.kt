package dev.odindeck.launcher.core.config

import android.content.Context
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dynamic bottom content clearance (dp) reserved for the floating glass bottom dock
 * plus the gamepad hint bar when stacked beneath it.
 */
val LocalBottomDockClearanceDp = compositionLocalOf { 0 }

/**
 * Persisted toggle store for the floating glass bottom dock without modifying protected
 * SettingsViewModel.kt.
 */
object FloatingDockPrefsStore {
    private const val PREFS_NAME = "odindeck_floating_dock_prefs"
    private const val KEY_ENABLED = "floating_dock_enabled"

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _enabled.value = prefs.getBoolean(KEY_ENABLED, true)
            loaded = true
        }
    }

    fun setEnabled(
        context: Context,
        value: Boolean,
    ) {
        _enabled.value = value
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs
            .edit()
            .putBoolean(KEY_ENABLED, value)
            .apply()
    }
}
