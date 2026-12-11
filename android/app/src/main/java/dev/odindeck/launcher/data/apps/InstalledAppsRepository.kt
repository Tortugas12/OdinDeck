package dev.odindeck.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appsDataStore by preferencesDataStore(name = "odindeck_apps")

enum class AppCategory(
    val displayName: String,
    val shortLabel: String,
) {
    GAME("Android Games", "Games"),
    EMULATOR("Emulators", "Emulators"),
    APP("Android Apps", "Apps"),
}

@Immutable
data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val category: AppCategory = AppCategory.APP,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
)

@Singleton
class InstalledAppsRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val json: Json,
    ) {
        private val pinnedKey = stringSetPreferencesKey("pinned_packages")
        private val hiddenKey = stringSetPreferencesKey("hidden_packages")
        private val categoryOverridesKey = stringPreferencesKey("category_overrides_json")
        private val stringMapSerializer = MapSerializer(String.serializer(), String.serializer())

        fun observePinnedPackages(): Flow<Set<String>> = context.appsDataStore.data.map { prefs -> prefs[pinnedKey] ?: emptySet() }

        fun observeHiddenPackages(): Flow<Set<String>> = context.appsDataStore.data.map { prefs -> prefs[hiddenKey] ?: emptySet() }

        fun observeCategoryOverrides(): Flow<Map<String, AppCategory>> =
            context.appsDataStore.data.map { prefs -> decodeCategoryOverrides(prefs[categoryOverridesKey]) }

        suspend fun togglePinned(packageName: String) {
            context.appsDataStore.edit { prefs ->
                val current = prefs[pinnedKey]?.toMutableSet() ?: mutableSetOf()
                if (!current.add(packageName)) {
                    current.remove(packageName)
                }
                prefs[pinnedKey] = current
            }
        }

        suspend fun toggleHidden(packageName: String) {
            context.appsDataStore.edit { prefs ->
                val current = prefs[hiddenKey]?.toMutableSet() ?: mutableSetOf()
                if (!current.add(packageName)) {
                    current.remove(packageName)
                }
                prefs[hiddenKey] = current
            }
        }

        suspend fun setCategoryOverride(
            packageName: String,
            category: AppCategory,
        ) {
            context.appsDataStore.edit { prefs ->
                val map = decodeCategoryOverrides(prefs[categoryOverridesKey]).toMutableMap()
                map[packageName] = category
                val rawMap = map.mapValues { it.value.name }
                prefs[categoryOverridesKey] = json.encodeToString(stringMapSerializer, rawMap)
            }
        }

        suspend fun loadLaunchableApps(): List<InstalledAppItem> {
            val prefs = context.appsDataStore.data.first()
            return loadLaunchableApps(
                pinnedPackages = prefs[pinnedKey] ?: emptySet(),
                hiddenPackages = prefs[hiddenKey] ?: emptySet(),
                categoryOverrides = decodeCategoryOverrides(prefs[categoryOverridesKey]),
            )
        }

        suspend fun loadLaunchableApps(
            pinnedPackages: Set<String>,
            hiddenPackages: Set<String> = emptySet(),
            categoryOverrides: Map<String, AppCategory> = emptyMap(),
        ): List<InstalledAppItem> =
            withContext(Dispatchers.IO) {
                val launcherApps = context.getSystemService(LauncherApps::class.java)
                val activities = launcherApps?.getActivityList(null, Process.myUserHandle()).orEmpty()
                val emulatorPackages =
                    emulatorRegistry
                        .getAllSpecs()
                        .flatMap { it.packageNames }
                        .toSet()
                val seen = mutableSetOf<String>()
                activities
                    .filter { info ->
                        val pkg = info.applicationInfo.packageName
                        pkg != context.packageName && seen.add(pkg)
                    }.map { info ->
                        val appInfo = info.applicationInfo
                        val pkg = appInfo.packageName
                        val isGame = isAndroidGame(appInfo)
                        InstalledAppItem(
                            packageName = pkg,
                            label =
                                info.label
                                    ?.toString()
                                    .orEmpty()
                                    .ifBlank { pkg },
                            icon = runCatching { info.getBadgedIcon(0) }.getOrNull(),
                            category = resolveCategory(pkg, isGame, emulatorPackages, categoryOverrides),
                            isPinned = pkg in pinnedPackages,
                            isHidden = pkg in hiddenPackages,
                        )
                    }.sortedBy { it.label.lowercase() }
            }

        fun buildLaunchIntent(packageName: String): Intent? =
            context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        private fun decodeCategoryOverrides(raw: String?): Map<String, AppCategory> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                json
                    .decodeFromString(stringMapSerializer, raw)
                    .mapNotNull { (pkg, catName) ->
                        runCatching { AppCategory.valueOf(catName) }.getOrNull()?.let { pkg to it }
                    }.toMap()
            }.getOrDefault(emptyMap())
        }

        @Suppress("DEPRECATION")
        private fun isAndroidGame(appInfo: ApplicationInfo): Boolean =
            appInfo.category == ApplicationInfo.CATEGORY_GAME ||
                (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0

        companion object {
            fun resolveCategory(
                packageName: String,
                isAndroidGame: Boolean,
                emulatorPackages: Set<String>,
                overrides: Map<String, AppCategory>,
            ): AppCategory =
                when {
                    packageName in overrides -> overrides.getValue(packageName)
                    packageName in emulatorPackages -> AppCategory.EMULATOR
                    isAndroidGame -> AppCategory.GAME
                    else -> AppCategory.APP
                }

            fun filterApps(
                apps: List<InstalledAppItem>,
                category: AppCategory?,
                includeHidden: Boolean = false,
            ): List<InstalledAppItem> =
                apps.filter { app ->
                    (includeHidden || !app.isHidden) && (category == null || app.category == category)
                }
        }
    }
