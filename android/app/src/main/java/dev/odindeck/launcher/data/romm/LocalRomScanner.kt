package dev.odindeck.launcher.data.romm

import android.net.Uri
import dev.odindeck.launcher.core.model.CompletionStatus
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
import dev.odindeck.launcher.data.db.pruneMissingBySource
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
class LocalRomScanner
    @Inject
    constructor(
        private val safHelper: SafDirectoryHelper,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val themeRepository: ThemePackRepository,
        private val platformDao: PlatformDao,
        private val gameDao: GameDao,
    ) {
        suspend fun scanBaseRomFolder(): Result<LocalScanSummary> {
            val prefs = themeRepository.observePreferences().first()
            val treeUriStr =
                prefs.baseRomTreeUri
                    ?: return Result.failure(IllegalStateException("Select a Base ROM Folder in Settings first."))
            val treeUri = Uri.parse(treeUriStr)
            val allowedExts =
                emulatorRegistry
                    .getAllSpecs()
                    .flatMap { it.supportedExtensions }
                    .map { it.lowercase() }
                    .toSet() + DEFAULT_ROM_EXTENSIONS

            val scanned = collectLocalFiles(treeUri, allowedExts)
            val existingRommGames = gameDao.getBySourceType(SourceType.ROMM.name)
            val existingLocalGames = gameDao.getBySourceType(SourceType.LOCAL.name).associateBy { it.id }
            val existingPlatformsById = platformDao.getAll().associateBy { it.id }
            val now = System.currentTimeMillis()

            val plan = buildReconciliationPlan(scanned, existingRommGames, existingLocalGames, now)

            for ((rommGameId, docUri) in plan.rommInstallUpdates) {
                gameDao.updateInstallState(rommGameId, isInstalled = true, localPath = docUri, updatedAt = now)
            }
            if (plan.localPlatforms.isNotEmpty()) {
                val platformsWithIcons =
                    plan.localPlatforms.map { platform ->
                        val prevIcon = existingPlatformsById[platform.id]?.customIconPath
                        if (prevIcon.isNullOrBlank()) platform else platform.copy(customIconPath = prevIcon)
                    }
                platformDao.upsertAll(platformsWithIcons)
                platformDao.pruneMissingBySource(SourceType.LOCAL.name, platformsWithIcons.map { it.id })
            } else {
                platformDao.deleteBySourceType(SourceType.LOCAL.name)
            }
            if (plan.localGames.isNotEmpty()) {
                gameDao.upsertAll(plan.localGames)
                gameDao.pruneMissingBySource(SourceType.LOCAL.name, plan.localGames.map { it.id })
            } else {
                gameDao.deleteBySourceType(SourceType.LOCAL.name)
            }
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

        private fun collectLocalFiles(
            treeUri: Uri,
            allowedExts: Set<String>,
        ): List<ScannedLocalFile> {
            val results = mutableListOf<ScannedLocalFile>()
            val topLevelDirs = safHelper.listChildren(treeUri).filter { it.isDirectory }
            for (dir in topLevelDirs) {
                val slug = resolvePlatformSlug(dir.name)
                val children = safHelper.listChildren(treeUri, dir.documentId)
                collectFilesFromPlatformDir(treeUri, dir.name, slug, children, allowedExts, results)
            }
            return results
        }

        private fun collectFilesFromPlatformDir(
            treeUri: Uri,
            folderName: String,
            slug: String,
            children: List<SafEntry>,
            allowedExts: Set<String>,
            out: MutableList<ScannedLocalFile>,
        ) {
            for (entry in children) {
                if (entry.isDirectory) {
                    val nested = safHelper.listChildren(treeUri, entry.documentId)
                    val preferred =
                        nested.firstOrNull { !it.isDirectory && it.name.endsWith(".m3u", ignoreCase = true) }
                            ?: nested.firstOrNull { !it.isDirectory && hasAllowedExt(it.name, allowedExts) }
                    if (preferred != null) {
                        out.add(ScannedLocalFile(folderName, slug, preferred.name, preferred.uri, preferred.sizeBytes))
                    }
                } else if (hasAllowedExt(entry.name, allowedExts)) {
                    out.add(ScannedLocalFile(folderName, slug, entry.name, entry.uri, entry.sizeBytes))
                }
            }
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

            fun resolvePlatformSlug(folderName: String): String = PlatformCanonicalizer.canonicalSlug(folderName)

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

                for (file in scannedFiles) {
                    val baseTitle = ParsingUtils.parseMultiDiscName(file.displayName).baseTitle
                    val normalizedFile = ParsingUtils.normalizeMatchKey(baseTitle)
                    val candidates = rommBySlugAndKey[file.canonicalSlug].orEmpty()
                    val matchedRomm =
                        candidates.firstOrNull { rom ->
                            rom.fileName.equals(file.displayName, ignoreCase = true) ||
                                ParsingUtils.normalizeMatchKey(rom.title) == normalizedFile ||
                                ParsingUtils.normalizeMatchKey(rom.fileName.substringBeforeLast('.')) == normalizedFile
                        }

                    if (matchedRomm != null) {
                        rommUpdates[matchedRomm.id] = file.documentUri
                    } else {
                        val localId = "local_${file.canonicalSlug}_$normalizedFile"
                        val prev = existingLocalGames[localId]
                        val platformId = "local_${file.canonicalSlug}"
                        localGames.add(
                            GameEntity(
                                id = localId,
                                remoteId = localId,
                                platformId = platformId,
                                platformSlug = file.canonicalSlug,
                                sourceType = SourceType.LOCAL.name,
                                title = baseTitle.ifBlank { file.displayName },
                                sortTitle = baseTitle.ifBlank { file.displayName },
                                fileName = file.displayName,
                                isInstalled = true,
                                localPath = file.documentUri,
                                coverUrl = prev?.coverUrl,
                                heroUrl = prev?.heroUrl,
                                customCoverPath = prev?.customCoverPath,
                                customHeroPath = prev?.customHeroPath,
                                fileSizeBytes = file.sizeBytes,
                                lastPlayedAt = prev?.lastPlayedAt,
                                addedAt = prev?.addedAt ?: now,
                                playCount = prev?.playCount ?: 0,
                                playtimeSeconds = prev?.playtimeSeconds ?: 0L,
                                controllerSupport = ControllerSupport.FULL.name,
                                isFavorite = prev?.isFavorite ?: false,
                                isHidden = prev?.isHidden ?: false,
                                completionStatus = prev?.completionStatus ?: CompletionStatus.NONE.name,
                                updatedAt = now,
                            ),
                        )
                        val (cnt, bytes) = localCountBySlug[file.canonicalSlug] ?: (0 to 0L)
                        localCountBySlug[file.canonicalSlug] = (cnt + 1) to (bytes + file.sizeBytes)
                    }
                }

                val localPlatforms =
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

                return ReconciliationPlan(
                    rommInstallUpdates = rommUpdates,
                    localPlatforms = localPlatforms,
                    localGames = localGames.distinctBy { it.id },
                )
            }
        }
    }
