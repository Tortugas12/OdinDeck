package dev.odindeck.launcher.data.romm

import android.net.Uri
import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.PlatformEntity
import dev.odindeck.launcher.data.db.RomRootDao
import dev.odindeck.launcher.data.db.RomRootEntity
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class ScannedLocalFile(
    val platformFolder: String,
    val canonicalSlug: String,
    val displayName: String,
    val documentUri: String,
    val sizeBytes: Long,
)

data class LocalScanSummary(
    val scannedFiles: Int,
    val matchedRommGames: Int,
    val standaloneLocalGames: Int,
    val platformCount: Int,
)

/**
 * Scans the user-chosen SAF Base ROM Folder (`<baseRomTreeUri>/<platformFolder>/`) using
 * `emulators.json` supported extensions and canonical platform aliases.
 * Reconciles matches onto existing RomM catalog items AND creates standalone `SourceType.LOCAL`
 * platforms/games when playing offline or with no RomM server configured.
 */
@Singleton
class LocalRomScanner {
    private val safHelper: SafDirectoryHelper
    private val emulatorRegistry: EmulatorRegistryRepository
    private val themeRepository: ThemePackRepository
    private val platformDao: PlatformDao
    private val gameDao: GameDao
    private val romRootDao: RomRootDao?

    @Inject
    constructor(
        safHelper: SafDirectoryHelper,
        emulatorRegistry: EmulatorRegistryRepository,
        themeRepository: ThemePackRepository,
        platformDao: PlatformDao,
        gameDao: GameDao,
        romRootDao: RomRootDao,
    ) {
        this.safHelper = safHelper
        this.emulatorRegistry = emulatorRegistry
        this.themeRepository = themeRepository
        this.platformDao = platformDao
        this.gameDao = gameDao
        this.romRootDao = romRootDao
    }

    constructor(
        safHelper: SafDirectoryHelper,
        emulatorRegistry: EmulatorRegistryRepository,
        themeRepository: ThemePackRepository,
        platformDao: PlatformDao,
        gameDao: GameDao,
    ) {
        this.safHelper = safHelper
        this.emulatorRegistry = emulatorRegistry
        this.themeRepository = themeRepository
        this.platformDao = platformDao
        this.gameDao = gameDao
        this.romRootDao = null
    }

    suspend fun scanBaseRomFolder(): Result<LocalScanSummary> {
        val prefs = themeRepository.observePreferences().first()
        val registeredRoots = romRootDao?.getAll().orEmpty()
        val rootUris =
            buildEffectiveRootUris(
                primaryTreeUri = prefs.baseRomTreeUri,
                additionalRoots = registeredRoots,
            )
        if (rootUris.isEmpty()) {
            return Result.failure(NoRomFolderException())
        }
        val allowedExts =
            emulatorRegistry
                .getAllSpecs()
                .flatMap { it.supportedExtensions }
                .map { it.lowercase() }
                .toSet() + DEFAULT_ROM_EXTENSIONS

        val rootScans = rootUris.map { uriStr -> collectLocalFiles(Uri.parse(uriStr), allowedExts) }
        if (rootScans.none { it.isRootReadable }) {
            return Result.failure(IllegalStateException(UNREADABLE_FOLDER_MESSAGE))
        }
        // A folder that can't be read says nothing about its games, so nothing is removed unless every folder was read.
        val isScanComplete = rootScans.all { it.isComplete }
        val scanned = rootScans.flatMap { it.files }.distinctBy { it.documentUri }
        val existingRommGames = gameDao.getBySourceType(SourceType.ROMM.name)
        val existingLocalGames = gameDao.getBySourceType(SourceType.LOCAL.name).associateBy { it.id }
        val existingPlatformsById = platformDao.getAll().associateBy { it.id }
        val now = System.currentTimeMillis()
        registeredRoots.forEach { root -> romRootDao?.updateLastScanned(root.id, now) }

        val plan = buildReconciliationPlan(scanned, existingRommGames, existingLocalGames, now)

        if (plan.rommInstallUpdates.isNotEmpty()) {
            gameDao.updateInstallStatesBatch(plan.rommInstallUpdates, updatedAt = now)
        }
        if (plan.localPlatforms.isNotEmpty()) {
            val platformsWithIcons =
                plan.localPlatforms.map { platform ->
                    val prevIcon = existingPlatformsById[platform.id]?.customIconPath
                    if (prevIcon.isNullOrBlank()) platform else platform.copy(customIconPath = prevIcon)
                }
            platformDao.upsertAll(platformsWithIcons)
        }
        if (isScanComplete) {
            platformDao.pruneMissingBySource(SourceType.LOCAL.name, plan.localPlatforms.map { it.id })
        }
        gameDao.saveListing(SourceType.LOCAL.name, plan.localGames, existingLocalGames) { isScanComplete }
        platformDao.refreshInstalledCounts()

        return Result.success(
            LocalScanSummary(
                scannedFiles = scanned.size,
                matchedRommGames = plan.rommInstallUpdates.size,
                standaloneLocalGames = plan.localGames.size,
                platformCount = plan.localPlatforms.size,
            ),
        )
    }

    private class RootScan(
        val files: List<ScannedLocalFile>,
        val isRootReadable: Boolean,
        val isComplete: Boolean,
    )

    private fun collectLocalFiles(
        treeUri: Uri,
        allowedExts: Set<String>,
    ): RootScan {
        val topLevel = safHelper.readChildren(treeUri) ?: return RootScan(emptyList(), isRootReadable = false, isComplete = false)
        val results = mutableListOf<ScannedLocalFile>()
        var isComplete = true
        for (dir in topLevel.filter { it.isDirectory }) {
            val slug = resolvePlatformSlug(dir.name)
            val children = safHelper.readChildren(treeUri, dir.documentId)
            val isDirComplete =
                children != null &&
                    collectFilesFromPlatformDir(treeUri, dir.documentId, dir.name, slug, children, allowedExts, results)
            if (!isDirComplete) isComplete = false
        }
        return RootScan(results, isRootReadable = true, isComplete = isComplete)
    }

    /** Returns false if a subfolder couldn't be read. */
    private fun collectFilesFromPlatformDir(
        treeUri: Uri,
        platformDocId: String,
        folderName: String,
        slug: String,
        children: List<SafEntry>,
        allowedExts: Set<String>,
        out: MutableList<ScannedLocalFile>,
    ): Boolean {
        var isComplete = true
        val flatFiles = mutableListOf<SafEntry>()
        for (entry in children) {
            if (entry.isDirectory) {
                val nested = safHelper.readChildren(treeUri, entry.documentId)
                if (nested == null) isComplete = false
                val preferred = pickPreferredSubfolderEntry(nested.orEmpty(), allowedExts)
                if (preferred != null) {
                    out.add(ScannedLocalFile(folderName, slug, preferred.name, preferred.uri, preferred.sizeBytes))
                }
            } else if (hasAllowedExt(entry.name, allowedExts)) {
                flatFiles.add(entry)
            }
        }
        val generatedM3u = generateMissingMultiDiscPlaylists(treeUri, platformDocId, folderName, slug, flatFiles)
        out.addAll(generatedM3u)
        flatFiles.forEach { entry ->
            out.add(ScannedLocalFile(folderName, slug, entry.name, entry.uri, entry.sizeBytes))
        }
        return isComplete
    }

    private fun generateMissingMultiDiscPlaylists(
        treeUri: Uri,
        platformDocId: String,
        folderName: String,
        slug: String,
        flatFiles: List<SafEntry>,
    ): List<ScannedLocalFile> {
        val generated = mutableListOf<ScannedLocalFile>()
        val groups =
            flatFiles.groupBy { entry ->
                ParsingUtils.normalizeMatchKey(ParsingUtils.parseMultiDiscName(entry.name).baseTitle)
            }
        for ((_, group) in groups) {
            val hasM3u = group.any { it.name.endsWith(".m3u", ignoreCase = true) }
            val discs =
                group
                    .mapNotNull { entry ->
                        val parsed = ParsingUtils.parseMultiDiscName(entry.name)
                        parsed.discNumber?.let { num -> Triple(num, parsed.baseTitle, entry) }
                    }.sortedWith(compareBy<Triple<Int, String, SafEntry>> { it.first }.thenBy { it.third.name })
            if (!hasM3u && discs.size >= 2) {
                val baseTitle =
                    discs.first().second.ifBlank {
                        discs
                            .first()
                            .third.name
                            .substringBeforeLast('.')
                    }
                val m3uName = "$baseTitle.m3u"
                val playlistBody = discs.joinToString("\n") { it.third.name }
                val createdUri =
                    runCatching {
                        val docEntry =
                            safHelper.openOrCreateChildDocument(
                                treeUri = treeUri,
                                parentDocumentId = platformDocId,
                                fileName = m3uName,
                                mimeType = "audio/x-mpegurl",
                            ) ?: return@runCatching null
                        safHelper.openOutputStream(Uri.parse(docEntry.uri), mode = "wt")?.use { os ->
                            os.write(playlistBody.toByteArray(Charsets.UTF_8))
                        }
                        docEntry.uri
                    }.getOrNull()
                if (createdUri != null) {
                    generated.add(
                        ScannedLocalFile(
                            platformFolder = folderName,
                            canonicalSlug = slug,
                            displayName = m3uName,
                            documentUri = createdUri,
                            sizeBytes = playlistBody.length.toLong(),
                        ),
                    )
                }
            }
        }
        return generated
    }

    private fun hasAllowedExt(
        fileName: String,
        allowedExts: Set<String>,
    ): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext.isNotEmpty() && ext in allowedExts
    }

    data class ReconciliationPlan(
        val rommInstallUpdates: Map<String, String>,
        val localPlatforms: List<PlatformEntity>,
        val localGames: List<GameEntity>,
    )

    companion object {
        private const val UNREADABLE_FOLDER_MESSAGE =
            "Can't read your ROM folder. Reconnect the storage, or pick the folder again in Settings."

        private val DEFAULT_ROM_EXTENSIONS =
            setOf(
                "chd",
                "iso",
                "rvz",
                "cso",
                "nsp",
                "xci",
                "nds",
                "cci",
                "cia",
                "3dsx",
                "sfc",
                "smc",
                "nes",
                "gba",
                "gb",
                "gbc",
                "z64",
                "n64",
                "v64",
                "md",
                "gen",
                "sms",
                "gg",
                "pce",
                "cue",
                "bin",
                "pbp",
                "m3u",
                "wua",
                "wux",
                "zip",
                "7z",
                "xiso",
                "xex",
                "zar",
                "steam",
                "gamenative",
                "droiddeck",
                "pcgame",
            )

        private val EXTENSION_PRIORITY =
            listOf("m3u", "cue", "chd", "rvz", "iso", "cso", "pbp", "nsp", "xci", "bin")

        internal fun extensionPriorityRank(fileName: String): Int {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val idx = EXTENSION_PRIORITY.indexOf(ext)
            return if (idx >= 0) idx else EXTENSION_PRIORITY.size
        }

        internal fun pickPreferredSubfolderEntry(
            entries: List<SafEntry>,
            allowedExts: Set<String>,
        ): SafEntry? =
            entries
                .filter { entry ->
                    val ext = entry.name.substringAfterLast('.', "").lowercase()
                    !entry.isDirectory && ext.isNotEmpty() && ext in allowedExts
                }.minWithOrNull(
                    compareBy<SafEntry> { extensionPriorityRank(it.name) }
                        .thenBy { ParsingUtils.parseMultiDiscName(it.name).discNumber ?: Int.MAX_VALUE }
                        .thenBy { it.name.lowercase() },
                )

        fun resolvePlatformSlug(folderName: String): String = PlatformCanonicalizer.canonicalSlug(folderName)

        fun buildEffectiveRootUris(
            primaryTreeUri: String?,
            additionalRoots: List<RomRootEntity>,
        ): List<String> {
            val ordered = LinkedHashSet<String>()
            primaryTreeUri?.trim()?.takeIf { it.isNotEmpty() }?.let { ordered.add(it) }
            additionalRoots
                .sortedByDescending { it.isPrimary }
                .mapNotNull { it.treeUri.trim().takeIf(String::isNotEmpty) }
                .forEach { ordered.add(it) }
            return ordered.toList()
        }

        fun buildReconciliationPlan(
            scannedFiles: List<ScannedLocalFile>,
            existingRommGames: List<GameEntity>,
            existingLocalGames: Map<String, GameEntity>,
            now: Long,
        ): ReconciliationPlan {
            val rommBySlugAndKey =
                existingRommGames.groupBy {
                    resolvePlatformSlug(it.platformSlug)
                }
            val rommUpdates = mutableMapOf<String, String>()
            val localGames = mutableListOf<GameEntity>()
            val localCountBySlug = mutableMapOf<String, Pair<Int, Long>>()

            val groupedFiles =
                scannedFiles.groupBy { file ->
                    val baseTitle = ParsingUtils.parseMultiDiscName(file.displayName).baseTitle
                    file.canonicalSlug to ParsingUtils.normalizeMatchKey(baseTitle)
                }

            for ((groupKey, filesInGroup) in groupedFiles) {
                val (canonicalSlug, normalizedFile) = groupKey
                val primary = selectPrimaryGroupFile(filesInGroup)
                val baseTitle = ParsingUtils.parseMultiDiscName(primary.displayName).baseTitle
                val candidates = rommBySlugAndKey[canonicalSlug].orEmpty()
                val matchedRomm =
                    candidates.firstOrNull { rom ->
                        filesInGroup.any { f -> rom.fileName.equals(f.displayName, ignoreCase = true) } ||
                            ParsingUtils.normalizeMatchKey(rom.title) == normalizedFile ||
                            ParsingUtils.normalizeMatchKey(rom.fileName.substringBeforeLast('.')) == normalizedFile
                    }

                if (matchedRomm != null) {
                    rommUpdates[matchedRomm.id] = primary.documentUri
                } else {
                    val localEntity =
                        buildLocalGameEntity(
                            canonicalSlug = canonicalSlug,
                            normalizedFile = normalizedFile,
                            baseTitle = baseTitle,
                            primary = primary,
                            filesInGroup = filesInGroup,
                            prev = existingLocalGames["local_${canonicalSlug}_$normalizedFile"],
                            now = now,
                        )
                    localGames.add(localEntity)
                    val (cnt, bytes) = localCountBySlug[canonicalSlug] ?: (0 to 0L)
                    localCountBySlug[canonicalSlug] = (cnt + 1) to (bytes + localEntity.fileSizeBytes)
                }
            }

            val localPlatforms = buildLocalPlatformEntities(localCountBySlug, now)
            return ReconciliationPlan(
                rommInstallUpdates = rommUpdates,
                localPlatforms = localPlatforms,
                localGames = localGames.distinctBy { it.id },
            )
        }

        private fun selectPrimaryGroupFile(filesInGroup: List<ScannedLocalFile>): ScannedLocalFile =
            filesInGroup.minWith(
                compareBy<ScannedLocalFile> { extensionPriorityRank(it.displayName) }
                    .thenBy { ParsingUtils.parseMultiDiscName(it.displayName).discNumber ?: Int.MAX_VALUE }
                    .thenBy { it.displayName.lowercase() },
            )

        private fun buildLocalGameEntity(
            canonicalSlug: String,
            normalizedFile: String,
            baseTitle: String,
            primary: ScannedLocalFile,
            filesInGroup: List<ScannedLocalFile>,
            prev: GameEntity?,
            now: Long,
        ): GameEntity {
            val discFiles = filesInGroup.filterNot { it.displayName.endsWith(".m3u", ignoreCase = true) }
            val discNumbers =
                discFiles
                    .mapNotNull { ParsingUtils.parseMultiDiscName(it.displayName).discNumber }
                    .distinct()
            val resolvedDiscCount = maxOf(1, discNumbers.size, if (discFiles.size > 1) discFiles.size else 1)
            val totalBytes = if (discFiles.isNotEmpty()) discFiles.sumOf { it.sizeBytes } else primary.sizeBytes
            val localId = "local_${canonicalSlug}_$normalizedFile"
            return GameEntity(
                id = localId,
                remoteId = localId,
                platformId = "local_$canonicalSlug",
                platformSlug = canonicalSlug,
                sourceType = SourceType.LOCAL.name,
                title = baseTitle.ifBlank { primary.displayName },
                sortTitle = baseTitle.ifBlank { primary.displayName },
                fileName = primary.displayName,
                isInstalled = true,
                localPath = primary.documentUri,
                coverUrl = prev?.coverUrl,
                fileSizeBytes = totalBytes,
                addedAt = now,
                controllerSupport = ControllerSupport.FULL.name,
                discCount = resolvedDiscCount,
                updatedAt = now,
            ).mergedWithStored(prev)
        }

        private fun buildLocalPlatformEntities(
            localCountBySlug: Map<String, Pair<Int, Long>>,
            now: Long,
        ): List<PlatformEntity> =
            localCountBySlug.map { (slug, stats) ->
                val (displayName, abbr) = PlatformCanonicalizer.displayNameAndAbbreviation(slug)
                PlatformEntity(
                    id = "local_$slug",
                    slug = "local_$slug",
                    fsSlug = slug,
                    name = displayName,
                    abbreviation = abbr,
                    sourceType = SourceType.LOCAL.name,
                    romCount = stats.first,
                    installedCount = stats.first,
                    totalSizeBytes = stats.second,
                    updatedAt = now,
                )
            }
    }
}

/** No ROM folder has been chosen yet, which is only worth mentioning when the user asked for a local scan. */
class NoRomFolderException : IllegalStateException("Select a Base ROM Folder in Settings first.")
