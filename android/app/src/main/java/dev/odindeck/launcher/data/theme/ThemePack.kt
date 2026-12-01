package dev.odindeck.launcher.data.theme

import android.content.Context
import android.os.Environment
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.config.BrandConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private val Context.themeDataStore by preferencesDataStore(name = "odindeck_theme_prefs")

@Serializable
data class ThemePack(
    val id: String,
    val name: String,
    val isDark: Boolean = true,
    val accentHex: String = "#4F9EFF",
    val secondaryAccentHex: String = "#7CE8FF",
    val backgroundHex: String = "#0B101A",
    val surfaceHex: String = "#151D2E",
    val surfaceVariantHex: String = "#1E2940",
    val onSurfaceHex: String = "#F4F7FC",
    val mutedTextHex: String = "#9AA8C2",
    val surfaceOpacity: Float = 0.86f,
    val cardCornerRadiusDp: Int = 14,
    val platformCardRadiusDp: Int = 20,
    val gridColumns: Int = 5,
    val heroBlurRadiusDp: Int = 18,
    val heroScrimAlpha: Float = 0.68f,
    val fontScale: Float = 1.0f,
    val bgmPath: String? = null,
    val packDirPath: String? = null,
)

data class LauncherPreferences(
    val activeThemeId: String = BUILTIN_DARK_ID,
    val customThemeJson: String? = null,
    val heroBlurDp: Float = 18f,
    val heroDimAlpha: Float = 0.68f,
    val swapNintendoButtons: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val bgmEnabled: Boolean = false,
    val allowRootSaves: Boolean = false,
    val allowShizukuSaves: Boolean = false,
    val raHardcoreGuard: Boolean = false,
    val onboardingCompleted: Boolean = false,
) {
    companion object {
        const val BUILTIN_DARK_ID = "odindeck_dark"
        const val BUILTIN_LIGHT_ID = "odindeck_light"
    }
}

@Singleton
class ThemePackRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val json: Json,
    ) {
        private val keyThemeId = stringPreferencesKey("active_theme_id")
        private val keyCustomThemeJson = stringPreferencesKey("custom_theme_json")
        private val keyHeroBlur = floatPreferencesKey("hero_blur_dp")
        private val keyHeroDim = floatPreferencesKey("hero_dim_alpha")
        private val keySwapNintendo = booleanPreferencesKey("swap_nintendo_buttons")
        private val keyHaptics = booleanPreferencesKey("haptics_enabled")
        private val keySfx = booleanPreferencesKey("sfx_enabled")
        private val keyBgm = booleanPreferencesKey("bgm_enabled")
        private val keyAllowRoot = booleanPreferencesKey("allow_root_saves")
        private val keyAllowShizuku = booleanPreferencesKey("allow_shizuku_saves")
        private val keyRaHardcore = booleanPreferencesKey("ra_hardcore_guard")
        private val keyOnboardingDone = booleanPreferencesKey("onboarding_completed")

        val builtinDark =
            ThemePack(
                id = LauncherPreferences.BUILTIN_DARK_ID,
                name = "${BrandConfig.appName} Dark",
                isDark = true,
                accentHex = "#4F9EFF",
                secondaryAccentHex = "#7CE8FF",
                backgroundHex = "#0B101A",
                surfaceHex = "#141D2E",
                surfaceVariantHex = "#1F2B42",
                onSurfaceHex = "#F3F7FD",
                mutedTextHex = "#95A5C2",
            )

        val builtinLight =
            ThemePack(
                id = LauncherPreferences.BUILTIN_LIGHT_ID,
                name = "${BrandConfig.appName} Light",
                isDark = false,
                accentHex = "#246BFD",
                secondaryAccentHex = "#00A3C4",
                backgroundHex = "#EEF3FA",
                surfaceHex = "#FFFFFF",
                surfaceVariantHex = "#E2EAF6",
                onSurfaceHex = "#101828",
                mutedTextHex = "#52607A",
                surfaceOpacity = 0.92f,
                heroScrimAlpha = 0.50f,
            )

        fun observePreferences(): Flow<LauncherPreferences> =
            context.themeDataStore.data.map { p ->
                LauncherPreferences(
                    activeThemeId = p[keyThemeId] ?: LauncherPreferences.BUILTIN_DARK_ID,
                    customThemeJson = p[keyCustomThemeJson],
                    heroBlurDp = p[keyHeroBlur] ?: 18f,
                    heroDimAlpha = p[keyHeroDim] ?: 0.68f,
                    swapNintendoButtons = p[keySwapNintendo] ?: false,
                    hapticsEnabled = p[keyHaptics] ?: true,
                    sfxEnabled = p[keySfx] ?: true,
                    bgmEnabled = p[keyBgm] ?: false,
                    allowRootSaves = p[keyAllowRoot] ?: false,
                    allowShizukuSaves = p[keyAllowShizuku] ?: false,
                    raHardcoreGuard = p[keyRaHardcore] ?: false,
                    onboardingCompleted = p[keyOnboardingDone] ?: false,
                )
            }

        fun resolveThemePack(prefs: LauncherPreferences): ThemePack {
            val base =
                when (prefs.activeThemeId) {
                    LauncherPreferences.BUILTIN_LIGHT_ID -> builtinLight
                    LauncherPreferences.BUILTIN_DARK_ID -> builtinDark
                    else -> prefs.customThemeJson?.let { parseThemePackJson(it).getOrNull() } ?: builtinDark
                }
            return base.copy(
                heroBlurRadiusDp = prefs.heroBlurDp.toInt().coerceIn(0, 32),
                heroScrimAlpha = prefs.heroDimAlpha.coerceIn(0.2f, 0.95f),
            )
        }

        fun parseThemePackJson(
            rawJson: String,
            packDirPath: String? = null,
        ): Result<ThemePack> =
            runCatching {
                val parsed = json.decodeFromString(ThemePack.serializer(), rawJson)
                require(parsed.id.isNotBlank() && parsed.name.isNotBlank()) { "Theme pack must specify id and name." }
                parsed.copy(
                    gridColumns = parsed.gridColumns.coerceIn(3, 8),
                    cardCornerRadiusDp = parsed.cardCornerRadiusDp.coerceIn(0, 28),
                    packDirPath = packDirPath,
                )
            }

        fun scanExternalThemePacks(): List<ThemePack> {
            val dir = File(Environment.getExternalStorageDirectory(), BrandConfig.themesRelativePath)
            if (!dir.exists() || !dir.isDirectory) return listOf(builtinDark, builtinLight)
            val external =
                dir
                    .listFiles()
                    .orEmpty()
                    .filter { it.isDirectory }
                    .mapNotNull { packDir ->
                        val themeFile = File(packDir, "theme.json")
                        if (themeFile.exists()) {
                            parseThemePackJson(themeFile.readText(), packDir.absolutePath).getOrNull()
                        } else {
                            null
                        }
                    }
            return listOf(builtinDark, builtinLight) + external
        }

        suspend fun selectTheme(pack: ThemePack) {
            context.themeDataStore.edit { p ->
                p[keyThemeId] = pack.id
                if (pack.id != LauncherPreferences.BUILTIN_DARK_ID &&
                    pack.id != LauncherPreferences.BUILTIN_LIGHT_ID
                ) {
                    p[keyCustomThemeJson] = json.encodeToString(ThemePack.serializer(), pack)
                }
            }
        }

        suspend fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
            context.themeDataStore.edit { p ->
                val current =
                    LauncherPreferences(
                        activeThemeId = p[keyThemeId] ?: LauncherPreferences.BUILTIN_DARK_ID,
                        customThemeJson = p[keyCustomThemeJson],
                        heroBlurDp = p[keyHeroBlur] ?: 18f,
                        heroDimAlpha = p[keyHeroDim] ?: 0.68f,
                        swapNintendoButtons = p[keySwapNintendo] ?: false,
                        hapticsEnabled = p[keyHaptics] ?: true,
                        sfxEnabled = p[keySfx] ?: true,
                        bgmEnabled = p[keyBgm] ?: false,
                        allowRootSaves = p[keyAllowRoot] ?: false,
                        allowShizukuSaves = p[keyAllowShizuku] ?: false,
                        raHardcoreGuard = p[keyRaHardcore] ?: false,
                        onboardingCompleted = p[keyOnboardingDone] ?: false,
                    )
                val updated = transform(current)
                p[keyThemeId] = updated.activeThemeId
                p[keyHeroBlur] = updated.heroBlurDp
                p[keyHeroDim] = updated.heroDimAlpha
                p[keySwapNintendo] = updated.swapNintendoButtons
                p[keyHaptics] = updated.hapticsEnabled
                p[keySfx] = updated.sfxEnabled
                p[keyBgm] = updated.bgmEnabled
                p[keyAllowRoot] = updated.allowRootSaves
                p[keyAllowShizuku] = updated.allowShizukuSaves
                p[keyRaHardcore] = updated.raHardcoreGuard
                p[keyOnboardingDone] = updated.onboardingCompleted
            }
        }
    }
