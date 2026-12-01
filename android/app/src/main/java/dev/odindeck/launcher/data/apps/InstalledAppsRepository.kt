package dev.odindeck.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appsDataStore by preferencesDataStore(name = "odindeck_apps")

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isPinned: Boolean = false,
)

@Singleton
class InstalledAppsRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val pinnedKey = stringSetPreferencesKey("pinned_packages")

        fun observePinnedPackages(): Flow<Set<String>> = context.appsDataStore.data.map { prefs -> prefs[pinnedKey] ?: emptySet() }

        suspend fun togglePinned(packageName: String) {
            context.appsDataStore.edit { prefs ->
                val current = prefs[pinnedKey]?.toMutableSet() ?: mutableSetOf()
                if (!current.add(packageName)) {
                    current.remove(packageName)
                }
                prefs[pinnedKey] = current
            }
        }

        suspend fun loadLaunchableApps(pinnedPackages: Set<String>): List<InstalledAppItem> =
            withContext(Dispatchers.IO) {
                val launcherApps = context.getSystemService(LauncherApps::class.java)
                val activities = launcherApps?.getActivityList(null, Process.myUserHandle()).orEmpty()
                val seen = mutableSetOf<String>()
                activities
                    .filter { info ->
                        val pkg = info.applicationInfo.packageName
                        pkg != context.packageName && seen.add(pkg)
                    }.map { info ->
                        val pkg = info.applicationInfo.packageName
                        InstalledAppItem(
                            packageName = pkg,
                            label =
                                info.label
                                    ?.toString()
                                    .orEmpty()
                                    .ifBlank { pkg },
                            icon = runCatching { info.getBadgedIcon(0) }.getOrNull(),
                            isPinned = pkg in pinnedPackages,
                        )
                    }.sortedBy { it.label.lowercase() }
            }

        fun buildLaunchIntent(packageName: String): Intent? =
            context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
