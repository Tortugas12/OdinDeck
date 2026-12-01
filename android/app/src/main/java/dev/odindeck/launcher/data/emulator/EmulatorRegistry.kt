package dev.odindeck.launcher.data.emulator

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.data.db.EmulatorOverrideDao
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
enum class RomArgType {
    DATA_URI,
    EXTRA_URI,
    EXTRA_PATH,
    RETROARCH,
    TITLE_ID,
    VITA_START_PARAMS,
    APP_ONLY,
}

@Serializable
data class EmulatorSpec(
    val id: String,
    val displayName: String,
    val platformSlugs: List<String>,
    val packageNames: List<String>,
    val activity: String? = null,
    val fallbackActivities: List<String> = emptyList(),
    val action: String = Intent.ACTION_VIEW,
    val romArgType: RomArgType = RomArgType.DATA_URI,
    val extraKey: String? = null,
    val mimeType: String? = null,
    val supportedExtensions: List<String> = emptyList(),
    val defaultSavePaths: List<String> = emptyList(),
    val isAndroidDataLocked: Boolean = false,
    val defaultCores: Map<String, String> = emptyMap(),
)

data class ResolvedEmulator(
    val spec: EmulatorSpec,
    val installedPackage: String?,
    val override: EmulatorOverrideEntity? = null,
) {
    val isInstalled: Boolean get() = installedPackage != null
    val effectivePackage: String?
        get() = override?.customPackageName?.takeIf { it.isNotBlank() } ?: installedPackage
    val effectiveActivity: String?
        get() = override?.customActivityName?.takeIf { it.isNotBlank() } ?: spec.activity
    val effectiveAction: String
        get() = override?.customAction?.takeIf { it.isNotBlank() } ?: spec.action
    val effectiveRomArgType: RomArgType
        get() =
            override
                ?.customRomArgType
                ?.let { runCatching { RomArgType.valueOf(it) }.getOrNull() }
                ?: spec.romArgType
    val effectiveExtraKey: String?
        get() = override?.customExtraKey?.takeIf { it.isNotBlank() } ?: spec.extraKey
}

@Singleton
class EmulatorRegistryRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val json: Json,
        private val overrideDao: EmulatorOverrideDao,
    ) {
        private val cachedSpecs: List<EmulatorSpec> by lazy {
            loadBundledSpecs()
        }

        fun getAllSpecs(): List<EmulatorSpec> = cachedSpecs

        fun observeOverrides(): Flow<List<EmulatorOverrideEntity>> = overrideDao.observeAll()

        fun detectInstalledEmulators(): List<ResolvedEmulator> =
            cachedSpecs.map { spec ->
                ResolvedEmulator(
                    spec = spec,
                    installedPackage = findInstalledPackage(spec.packageNames),
                )
            }

        suspend fun resolveForGame(
            platformSlug: String,
            gameId: String,
        ): ResolvedEmulator? {
            val gameOverride = overrideDao.getByKey("game:$gameId")
            val platformOverride = overrideDao.getByKey(platformSlug.lowercase())
            val activeOverride = gameOverride ?: platformOverride

            if (activeOverride != null) {
                val matchedSpec =
                    cachedSpecs.firstOrNull { it.id == activeOverride.emulatorId }
                        ?: EmulatorSpec(
                            id = activeOverride.emulatorId,
                            displayName = activeOverride.emulatorId,
                            platformSlugs = listOf(platformSlug.lowercase()),
                            packageNames = listOfNotNull(activeOverride.customPackageName),
                            activity = activeOverride.customActivityName,
                            action = activeOverride.customAction ?: Intent.ACTION_VIEW,
                            romArgType =
                                activeOverride.customRomArgType
                                    ?.let { runCatching { RomArgType.valueOf(it) }.getOrNull() }
                                    ?: RomArgType.DATA_URI,
                            extraKey = activeOverride.customExtraKey,
                        )
                val pkg =
                    activeOverride.customPackageName
                        ?: findInstalledPackage(matchedSpec.packageNames)
                return ResolvedEmulator(matchedSpec, pkg, activeOverride)
            }

            val candidates =
                cachedSpecs.filter { spec ->
                    spec.platformSlugs.any { it.equals(platformSlug, ignoreCase = true) }
                }
            val installedMatch =
                candidates.firstNotNullOfOrNull { spec ->
                    findInstalledPackage(spec.packageNames)?.let { pkg ->
                        ResolvedEmulator(spec, pkg)
                    }
                }
            return installedMatch ?: candidates.firstOrNull()?.let { ResolvedEmulator(it, null) }
        }

        suspend fun saveOverride(override: EmulatorOverrideEntity) {
            overrideDao.upsert(override)
        }

        suspend fun clearOverride(key: String) {
            overrideDao.deleteByKey(key)
        }

        private fun loadBundledSpecs(): List<EmulatorSpec> {
            val raw =
                context.assets
                    .open("emulators.json")
                    .bufferedReader()
                    .use { it.readText() }
            return parseSpecs(raw, json)
        }

        private fun findInstalledPackage(packageNames: List<String>): String? {
            val pm = context.packageManager
            return packageNames.firstOrNull { pkg -> isPackageInstalled(pm, pkg) }
        }

        private fun isPackageInstalled(
            pm: PackageManager,
            packageName: String,
        ): Boolean =
            runCatching {
                pm.getPackageInfo(packageName, 0)
                true
            }.getOrDefault(false)

        companion object {
            fun parseSpecs(
                rawJson: String,
                json: Json,
            ): List<EmulatorSpec> = json.decodeFromString<List<EmulatorSpec>>(rawJson)
        }
    }

@Singleton
class EmulatorIntentBuilder
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        fun buildLaunchIntent(
            resolved: ResolvedEmulator,
            romPathOrUri: String?,
            platformSlug: String,
            titleId: String? = null,
        ): Intent? {
            val pkg = resolved.effectivePackage ?: return null
            val argType = resolved.effectiveRomArgType

            if (argType == RomArgType.APP_ONLY || romPathOrUri.isNullOrBlank()) {
                return context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            val isContentUri = romPathOrUri.startsWith("content://", ignoreCase = true)
            val romFile = if (isContentUri) null else File(romPathOrUri)
            val contentUri: Uri =
                if (isContentUri) {
                    Uri.parse(romPathOrUri)
                } else {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        romFile!!,
                    )
                }

            val intent =
                Intent(resolved.effectiveAction).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    applyTargetComponent(this, pkg, resolved.effectiveActivity)
                }

            applyRomArgument(
                intent = intent,
                pkg = pkg,
                resolved = resolved,
                romPath = romFile?.absolutePath ?: romPathOrUri,
                contentUri = contentUri,
                platformSlug = platformSlug,
                titleId = titleId,
            )
            return intent
        }

        fun buildLaunchIntent(
            resolved: ResolvedEmulator,
            romFile: File?,
            platformSlug: String,
            titleId: String? = null,
        ): Intent? = buildLaunchIntent(resolved, romFile?.absolutePath, platformSlug, titleId)

        private fun applyTargetComponent(
            intent: Intent,
            pkg: String,
            activityName: String?,
        ) {
            if (!activityName.isNullOrBlank()) {
                val fqClass = if (activityName.startsWith(".")) "$pkg$activityName" else activityName
                intent.component = ComponentName(pkg, fqClass)
            } else {
                intent.setPackage(pkg)
            }
        }

        private fun applyRomArgument(
            intent: Intent,
            pkg: String,
            resolved: ResolvedEmulator,
            romPath: String,
            contentUri: Uri,
            platformSlug: String,
            titleId: String?,
        ) {
            when (resolved.effectiveRomArgType) {
                RomArgType.DATA_URI -> {
                    if (!resolved.spec.mimeType.isNullOrBlank()) {
                        intent.setDataAndType(contentUri, resolved.spec.mimeType)
                    } else {
                        intent.data = contentUri
                    }
                    context.grantUriPermission(pkg, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                RomArgType.EXTRA_URI -> {
                    val key = resolved.effectiveExtraKey ?: "AutoStartFile"
                    intent.putExtra(key, contentUri.toString())
                    context.grantUriPermission(pkg, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                RomArgType.EXTRA_PATH -> {
                    intent.putExtra(resolved.effectiveExtraKey ?: "ROM", romPath)
                }
                RomArgType.RETROARCH -> {
                    val core =
                        resolved.override?.retroArchCore
                            ?: resolved.spec.defaultCores[platformSlug.lowercase()]
                            ?: "snes9x"
                    intent.putExtra("ROM", romPath)
                    intent.putExtra("LIBRETRO", "/data/data/$pkg/cores/${core}_libretro_android.so")
                    intent.putExtra("CONFIGFILE", "/storage/emulated/0/Android/data/$pkg/files/retroarch.cfg")
                    intent.putExtra("QUITFOCUS", "")
                    context.grantUriPermission(pkg, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                RomArgType.TITLE_ID -> applyTitleIdExtra(intent, resolved, romPath, contentUri, titleId)
                RomArgType.VITA_START_PARAMS -> {
                    if (!titleId.isNullOrBlank()) {
                        intent.putExtra(resolved.effectiveExtraKey ?: "AppStartParameters", arrayOf("-r", titleId))
                    }
                }
                RomArgType.APP_ONLY -> Unit
            }
        }

        private fun applyTitleIdExtra(
            intent: Intent,
            resolved: ResolvedEmulator,
            romPath: String,
            contentUri: Uri,
            titleId: String?,
        ) {
            if (!titleId.isNullOrBlank()) {
                intent.putExtra(resolved.effectiveExtraKey ?: "title_id", titleId)
            } else {
                intent.putExtra("uri", contentUri.toString())
                intent.putExtra("path", romPath)
            }
        }
    }
