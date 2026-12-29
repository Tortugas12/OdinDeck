package dev.odindeck.launcher.core.config

import android.content.Context
import android.content.SharedPreferences
import dev.odindeck.launcher.ui.ConsoleTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StreamingOnlyMode(
    val id: String,
    val label: String,
) {
    AUTO(id = "auto", label = "Auto"),
    FORCE_STREAMING_ONLY(id = "force_streaming", label = "Force Streaming Only"),
    FORCE_SHOW_ALL(id = "force_show_all", label = "Always Show All"),
    ;

    companion object {
        fun fromId(raw: String?): StreamingOnlyMode = entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

/**
 * Pure policy helper for deciding whether empty RomM/Emulator chrome should auto-hide.
 * `AUTO` stays off until `sourcesLoaded`, so tabs are not hidden (and the active tab not reset) during cold start.
 * Keeps Jellyfin/Artemis tabs (`HOME`, `MEDIA`, `STREAMING`) always accessible and never returns an empty list.
 */
object StreamingOnlyPolicy {
    private val ROM_EMULATOR_TABS = setOf(ConsoleTab.ALL_GAMES, ConsoleTab.SYSTEMS, ConsoleTab.BIOS)

    fun isStreamingOnlyActive(
        mode: StreamingOnlyMode,
        hasRommConfigured: Boolean,
        hasLocalRoms: Boolean,
        hasEmulatorsConfigured: Boolean,
        sourcesLoaded: Boolean = true,
    ): Boolean =
        when (mode) {
            StreamingOnlyMode.FORCE_STREAMING_ONLY -> true
            StreamingOnlyMode.FORCE_SHOW_ALL -> false
            StreamingOnlyMode.AUTO -> sourcesLoaded && !hasRommConfigured && !hasLocalRoms && !hasEmulatorsConfigured
        }

    fun filterTabs(
        baseTabs: List<ConsoleTab>,
        streamingOnlyActive: Boolean,
        hasJellyfinDownloads: Boolean,
        hasSeerrActive: Boolean,
        hasRedumpActive: Boolean,
    ): List<ConsoleTab> {
        val safeBase = baseTabs.ifEmpty { listOf(ConsoleTab.HOME) }
        if (!streamingOnlyActive) return safeBase
        val filtered =
            safeBase.filter { tab ->
                when {
                    tab in ROM_EMULATOR_TABS -> false
                    tab == ConsoleTab.DOWNLOADS -> hasJellyfinDownloads || hasSeerrActive || hasRedumpActive
                    else -> true
                }
            }
        return filtered.ifEmpty { listOf(ConsoleTab.HOME) }
    }

    fun shouldShowDownloadQueueBadge(
        activeDownloadCount: Int,
        streamingOnlyActive: Boolean,
        hasJellyfinDownloads: Boolean,
    ): Boolean = activeDownloadCount > 0 && (!streamingOnlyActive || hasJellyfinDownloads)
}

/**
 * Dedicated SharedPreferences store for Streaming-Only Mode so Settings can toggle it
 * without modifying the protected SettingsViewModel.
 */
object StreamingOnlyModeStore {
    const val PREFS_NAME = "odindeck_streaming_mode_prefs"
    const val KEY_MODE = "streaming_only_mode"

    @Volatile
    private var initialized = false

    private val modeFlow = MutableStateFlow(StreamingOnlyMode.AUTO)
    val mode: StateFlow<StreamingOnlyMode> = modeFlow.asStateFlow()

    fun ensureLoaded(context: Context): StreamingOnlyMode {
        if (!initialized) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            modeFlow.value = readMode(prefs)
            initialized = true
        }
        return modeFlow.value
    }

    fun setMode(
        context: Context,
        next: StreamingOnlyMode,
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_MODE, next.id).apply()
        initialized = true
        modeFlow.value = next
    }

    internal fun readMode(prefs: SharedPreferences): StreamingOnlyMode =
        StreamingOnlyMode.fromId(prefs.getString(KEY_MODE, StreamingOnlyMode.AUTO.id))
}
