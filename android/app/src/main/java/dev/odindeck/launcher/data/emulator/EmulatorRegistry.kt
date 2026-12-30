package dev.odindeck.launcher.data.emulator

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.UserHandle
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.data.db.EmulatorOverrideDao
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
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
    GAMENATIVE_SHORTCUT,
    DROIDDECK_SHORTCUT,
}

private val URI_GRANT_ROM_ARG_TYPES = setOf(RomArgType.DATA_URI, RomArgType.EXTRA_URI, RomArgType.RETROARCH)

data class PcShortcutSpec(
    val source: String = "STEAM",
    val appId: Int? = null,
    val directUri: String? = null,
)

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

/**
 * Picks the best installed emulator for [platformSlug]:
 * 1. Installed standalone emulators (preserves curated `emulators.json` order, e.g. melonDS / WatermelonDS over RetroArch).
 * 2. Installed RetroArch when the matching `defaultCores[platformSlug]` core is present (or no core is declared).
 * 3. Any remaining installed candidate as a last-resort fallback.
 */
internal fun selectBestInstalledEmulator(
    candidates: List<ResolvedEmulator>,
    platformSlug: String,
    retroArchCoreInstalled: (packageName: String, coreName: String) -> Boolean = { _, _ -> true },
): ResolvedEmulator? {
    val installed = candidates.filter { it.isInstalled }
    if (installed.isEmpty()) return null
    val normalizedSlug = platformSlug.lowercase()
    val standalone = installed.firstOrNull { it.spec.romArgType != RomArgType.RETROARCH }
    if (standalone != null) return standalone
    val retroArchWithCore =
        installed.firstOrNull { emu ->
            val pkg = emu.installedPackage ?: return@firstOrNull false
            val coreName = emu.spec.defaultCores[normalizedSlug] ?: return@firstOrNull true
            retroArchCoreInstalled(pkg, coreName)
        }
    return retroArchWithCore ?: installed.firstOrNull()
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

        private val installedPackageCache = ConcurrentHashMap<String, Boolean>()

        init {
            registerPackageChangeCallback()
        }

        fun invalidatePackageCache() {
            installedPackageCache.clear()
        }

        private fun registerPackageChangeCallback() {
            runCatching {
                val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return
                launcherApps.registerCallback(
                    object : LauncherApps.Callback() {
                        override fun onPackageRemoved(
                            packageName: String?,
                            user: UserHandle?,
                        ) = invalidatePackageCache()

                        override fun onPackageAdded(
                            packageName: String?,
                            user: UserHandle?,
                        ) = invalidatePackageCache()

                        override fun onPackageChanged(
                            packageName: String?,
                            user: UserHandle?,
                        ) = invalidatePackageCache()

                        override fun onPackagesAvailable(
                            packageNames: Array<out String>?,
                            user: UserHandle?,
                            replacing: Boolean,
                        ) = invalidatePackageCache()

                        override fun onPackagesUnavailable(
                            packageNames: Array<out String>?,
                            user: UserHandle?,
                            replacing: Boolean,
                        ) = invalidatePackageCache()
                    },
                )
            }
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

        fun getCandidateEmulatorsForPlatform(platformSlug: String): List<ResolvedEmulator> =
            cachedSpecs
                .filter { spec -> spec.platformSlugs.any { it.equals(platformSlug, ignoreCase = true) } }
                .map { spec ->
                    ResolvedEmulator(
                        spec = spec,
                        installedPackage = findInstalledPackage(spec.packageNames),
                    )
                }

        fun getOtherInstalledEmulators(platformSlug: String): List<ResolvedEmulator> =
            cachedSpecs
                .filter { spec -> spec.platformSlugs.none { it.equals(platformSlug, ignoreCase = true) } }
                .mapNotNull { spec ->
                    findInstalledPackage(spec.packageNames)?.let { pkg ->
                        ResolvedEmulator(spec = spec, installedPackage = pkg)
                    }
                }

        suspend fun getGameOverride(gameId: String): EmulatorOverrideEntity? = overrideDao.getByKey("game:$gameId")

        suspend fun getPlatformOverride(platformSlug: String): EmulatorOverrideEntity? = overrideDao.getByKey(platformSlug.lowercase())

        suspend fun resolveForPlatform(platformSlug: String): ResolvedEmulator? =
            resolveWithOverride(platformSlug, overrideDao.getByKey(platformSlug.lowercase()))

        suspend fun resolveForGame(
            platformSlug: String,
            gameId: String,
        ): ResolvedEmulator? {
            val gameOverride = overrideDao.getByKey("game:$gameId")
            val platformOverride = overrideDao.getByKey(platformSlug.lowercase())
            return resolveWithOverride(platformSlug, gameOverride ?: platformOverride)
        }

        private fun resolveWithOverride(
            platformSlug: String,
            activeOverride: EmulatorOverrideEntity?,
        ): ResolvedEmulator? {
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

            val candidates = getCandidateEmulatorsForPlatform(platformSlug)
            val bestInstalled =
                selectBestInstalledEmulator(
                    candidates = candidates,
                    platformSlug = platformSlug,
                    retroArchCoreInstalled = ::isRetroArchCoreInstalled,
                )
            return bestInstalled ?: candidates.firstOrNull()
        }

        private fun isRetroArchCoreInstalled(
            packageName: String,
            coreName: String,
        ): Boolean {
            val normalizedCore = coreName.trim().lowercase()
            if (normalizedCore.isBlank()) return true
            val fileName = "${normalizedCore}_libretro_android.so"
            val readableExternalDirs =
                listOf(
                    File("/storage/emulated/0/RetroArch/cores"),
                    File("/storage/emulated/0/Android/data/$packageName/files/cores"),
                ).filter { dir -> runCatching { dir.isDirectory && dir.canRead() }.getOrDefault(false) }
            if (readableExternalDirs.isNotEmpty()) {
                return readableExternalDirs.any { dir -> File(dir, fileName).exists() }
            }
            // Android 11+ scoped storage blocks inspecting /data/data/<pkg>/cores from another app;
            // treat the declared default core as available rather than falsely disqualifying RetroArch.
            return true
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
            installedPackageCache.getOrPut(packageName) {
                runCatching {
                    pm.getPackageInfo(packageName, 0)
                    true
                }.getOrDefault(false)
            }

        companion object {
            fun parseSpecs(
                rawJson: String,
                json: Json,
            ): List<EmulatorSpec> = json.decodeFromString(ListSerializer(EmulatorSpec.serializer()), rawJson)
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

            return when {
                argType == RomArgType.APP_ONLY || romPathOrUri.isNullOrBlank() -> launchAppOnly(pkg)
                argType == RomArgType.GAMENATIVE_SHORTCUT -> {
                    val shortcut = readShortcutText(romPathOrUri)?.let(::parsePcShortcutContent)
                    shortcut?.let { buildGameNativeIntent(pkg, it) } ?: launchAppOnly(pkg)
                }
                argType == RomArgType.DROIDDECK_SHORTCUT -> {
                    val shortcut = readShortcutText(romPathOrUri)?.let(::parsePcShortcutContent)
                    shortcut?.let { buildDroidDeckIntent(pkg, it) } ?: launchAppOnly(pkg)
                }
                else -> buildStandardRomIntent(resolved, pkg, romPathOrUri, platformSlug, titleId)
            }
        }

        private fun buildStandardRomIntent(
            resolved: ResolvedEmulator,
            pkg: String,
            romPathOrUri: String,
            platformSlug: String,
            titleId: String?,
        ): Intent? {
            val isContentUri = romPathOrUri.startsWith("content://", ignoreCase = true)
            val romFile = if (isContentUri) null else File(romPathOrUri)
            val contentUri: Uri =
                if (isContentUri) {
                    Uri.parse(romPathOrUri)
                } else {
                    // Throws for files outside res/xml/file_paths.xml, which can't be shared with the emulator.
                    runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", romFile!!)
                    }.getOrNull() ?: return null
                }

            val intent =
                Intent(resolved.effectiveAction).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    applyTargetComponent(this, pkg, resolved.effectiveActivity, resolved.spec.fallbackActivities)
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

            return if (resolved.effectiveRomArgType == RomArgType.DATA_URI &&
                resolved.effectiveActivity.isNullOrBlank() &&
                intent.resolveActivity(context.packageManager) == null
            ) {
                launchAppOnly(pkg)
            } else {
                intent
            }
        }

        fun buildLaunchIntent(
            resolved: ResolvedEmulator,
            romFile: File?,
            platformSlug: String,
            titleId: String? = null,
        ): Intent? = buildLaunchIntent(resolved, romFile?.absolutePath, platformSlug, titleId)

        private fun launchAppOnly(pkg: String): Intent? =
            context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        private fun readShortcutText(romPathOrUri: String): String? =
            runCatching {
                if (romPathOrUri.startsWith("content://", ignoreCase = true)) {
                    context.contentResolver
                        .openInputStream(Uri.parse(romPathOrUri))
                        ?.bufferedReader()
                        ?.use { it.readText() }
                } else {
                    File(romPathOrUri).takeIf { it.exists() }?.readText()
                }
            }.getOrNull()

        private fun applyTargetComponent(
            intent: Intent,
            pkg: String,
            activityName: String?,
            fallbackActivities: List<String> = emptyList(),
        ) {
            val chosenClass =
                resolveTargetActivityName(
                    pkg = pkg,
                    primaryActivity = activityName,
                    fallbackActivities = fallbackActivities,
                    canResolve = { fqClass ->
                        val probe = Intent(intent.action).setComponent(ComponentName(pkg, fqClass))
                        runCatching { context.packageManager.resolveActivity(probe, 0) != null }.getOrDefault(false)
                    },
                )
            if (chosenClass != null) {
                intent.component = ComponentName(pkg, chosenClass)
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
                }
                RomArgType.EXTRA_URI -> {
                    val key = resolved.effectiveExtraKey ?: "AutoStartFile"
                    intent.putExtra(key, contentUri.toString())
                }
                RomArgType.EXTRA_PATH -> {
                    intent.putExtra(resolved.effectiveExtraKey ?: "ROM", resolvePosixPathFromSafUri(romPath))
                }
                RomArgType.RETROARCH -> {
                    val core =
                        resolved.override?.retroArchCore
                            ?: resolved.spec.defaultCores[platformSlug.lowercase()]
                            ?: "snes9x"
                    intent.putExtra("ROM", resolvePosixPathFromSafUri(romPath))
                    intent.putExtra("LIBRETRO", "/data/data/$pkg/cores/${core}_libretro_android.so")
                    intent.putExtra("CONFIGFILE", "/storage/emulated/0/Android/data/$pkg/files/retroarch.cfg")
                    intent.putExtra("QUITFOCUS", "")
                }
                RomArgType.TITLE_ID -> applyTitleIdExtra(intent, resolved, romPath, contentUri, titleId)
                RomArgType.VITA_START_PARAMS -> {
                    if (!titleId.isNullOrBlank()) {
                        intent.putExtra(resolved.effectiveExtraKey ?: "AppStartParameters", arrayOf("-r", titleId))
                    }
                }
                RomArgType.APP_ONLY,
                RomArgType.GAMENATIVE_SHORTCUT,
                RomArgType.DROIDDECK_SHORTCUT,
                -> Unit
            }
            if (resolved.effectiveRomArgType in URI_GRANT_ROM_ARG_TYPES) {
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (intent.clipData == null) {
                    intent.clipData = ClipData.newRawUri(null, contentUri)
                }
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

        companion object {
            const val GAMENATIVE_ACTION = "app.gamenative.LAUNCH_GAME"

            internal fun resolveTargetActivityName(
                pkg: String,
                primaryActivity: String?,
                fallbackActivities: List<String>,
                canResolve: (fqClass: String) -> Boolean,
            ): String? {
                val candidates =
                    (listOfNotNull(primaryActivity?.takeIf { it.isNotBlank() }) + fallbackActivities)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .map { name -> if (name.startsWith(".")) "$pkg$name" else name }
                if (candidates.isEmpty()) return null
                return candidates.firstOrNull(canResolve) ?: candidates.first()
            }

            fun parsePcShortcutContent(rawContent: String): PcShortcutSpec? {
                val lines =
                    rawContent
                        .lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .toList()
                if (lines.isEmpty()) return null

                val directUri =
                    lines.firstOrNull {
                        it.startsWith("steam://", ignoreCase = true) ||
                            it.startsWith("droiddeck://", ignoreCase = true)
                    }
                if (directUri != null) {
                    val extractedId =
                        Regex("""(\d+)$""")
                            .find(directUri)
                            ?.groupValues
                            ?.getOrNull(1)
                            ?.toIntOrNull()
                    return PcShortcutSpec(source = "STEAM", appId = extractedId, directUri = directUri)
                }

                if (lines.any { it.contains('=') }) {
                    parseKeyValueShortcut(lines)?.let { return it }
                }

                val firstNumeric = lines.first().toIntOrNull() ?: return null
                return PcShortcutSpec(source = "STEAM", appId = firstNumeric)
            }

            private fun parseKeyValueShortcut(lines: List<String>): PcShortcutSpec? {
                var source = "STEAM"
                var appId: Int? = null
                var uri: String? = null
                for (line in lines) {
                    val key = line.substringBefore('=').trim().lowercase()
                    val value = line.substringAfter('=', "").trim()
                    when (key) {
                        "source", "game_source" -> if (value.isNotBlank()) source = value.uppercase()
                        "app_id", "appid", "steam_app_id" -> appId = value.toIntOrNull()
                        "uri", "url" -> if (value.isNotBlank()) uri = value
                    }
                }
                return if (appId != null || !uri.isNullOrBlank()) {
                    PcShortcutSpec(source = source, appId = appId, directUri = uri)
                } else {
                    null
                }
            }

            fun resolveDroidDeckUriString(shortcut: PcShortcutSpec): String? =
                when {
                    !shortcut.directUri.isNullOrBlank() -> shortcut.directUri
                    shortcut.appId != null -> "steam://rungameid/${shortcut.appId}"
                    else -> null
                }

            fun buildGameNativeIntent(
                pkg: String,
                shortcut: PcShortcutSpec,
            ): Intent? {
                val appId = shortcut.appId ?: return null
                return Intent(GAMENATIVE_ACTION).apply {
                    component = ComponentName(pkg, "$pkg.MainActivity")
                    putExtra("game_source", shortcut.source.ifBlank { "STEAM" })
                    putExtra("app_id", appId)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            fun buildDroidDeckIntent(
                pkg: String,
                shortcut: PcShortcutSpec,
            ): Intent? {
                val uriStr = resolveDroidDeckUriString(shortcut) ?: return null
                return Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            fun resolvePosixPathFromSafUri(romPathOrUri: String): String {
                if (!romPathOrUri.startsWith("content://", ignoreCase = true)) {
                    return romPathOrUri
                }
                val rawWithoutQuery = romPathOrUri.substringBefore('?').substringBefore('#')
                val encodedDocId =
                    if ("/document/" in rawWithoutQuery) {
                        rawWithoutQuery.substringAfterLast("/document/")
                    } else {
                        rawWithoutQuery.substringAfterLast('/')
                    }
                val decoded =
                    runCatching {
                        URLDecoder.decode(encodedDocId, Charsets.UTF_8.name())
                    }.getOrDefault(encodedDocId)
                val colonIdx = decoded.indexOf(':')
                val posixPath =
                    if (colonIdx > 0) {
                        val volumeId = decoded.substring(0, colonIdx)
                        val relPath = decoded.substring(colonIdx + 1).trimStart('/')
                        val rootPath =
                            if (volumeId.equals("primary", ignoreCase = true)) {
                                "/storage/emulated/0"
                            } else {
                                "/storage/$volumeId"
                            }
                        if (relPath.isEmpty()) rootPath else "$rootPath/$relPath"
                    } else {
                        romPathOrUri
                    }
                return posixPath
            }
        }
    }
