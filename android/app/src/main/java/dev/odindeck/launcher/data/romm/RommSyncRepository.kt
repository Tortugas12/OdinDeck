package dev.odindeck.launcher.data.romm

import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.PlatformEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RommSyncRepository {
    private val context: Context
    private val authManager: RommAuthManager
    private val multiDiscManager: MultiDiscManager
    private val safHelper: SafDirectoryHelper
    private val platformDao: PlatformDao
    private val gameDao: GameDao
    private val serverConfigDao: ServerConfigDao
    private val themeRepository: ThemePackRepository?

    @Inject
    constructor(
        @ApplicationContext context: Context,
        authManager: RommAuthManager,
        multiDiscManager: MultiDiscManager,
        safHelper: SafDirectoryHelper,
        platformDao: PlatformDao,
        gameDao: GameDao,
        serverConfigDao: ServerConfigDao,
        themeRepository: ThemePackRepository,
    ) {
        this.context = context
        this.authManager = authManager
        this.multiDiscManager = multiDiscManager
        this.safHelper = safHelper
        this.platformDao = platformDao
        this.gameDao = gameDao
        this.serverConfigDao = serverConfigDao
        this.themeRepository = themeRepository
    }

    constructor(
        context: Context,
        authManager: RommAuthManager,
        multiDiscManager: MultiDiscManager,
        safHelper: SafDirectoryHelper,
        platformDao: PlatformDao,
        gameDao: GameDao,
        serverConfigDao: ServerConfigDao,
    ) {
        this.context = context
        this.authManager = authManager
        this.multiDiscManager = multiDiscManager
        this.safHelper = safHelper
        this.platformDao = platformDao
        this.gameDao = gameDao
        this.serverConfigDao = serverConfigDao
        this.themeRepository = null
    }

    data class SyncStatus(
        val isRunning: Boolean = false,
        val lastError: String? = null,
    )

    data class SyncSummary(
        val platformCount: Int,
        val romCount: Int,
        val installedCount: Int,
    )

    private data class SafIndexedRom(
        val displayName: String,
        val normalizedBaseTitle: String,
        val normalizedStem: String,
        val uri: String,
    )

    private data class SafRomIndex(
        val byCanonicalSlug: Map<String, List<SafIndexedRom>> = emptyMap(),
        val allUris: Set<String> = emptySet(),
        val isFolderReadable: Boolean = true,
    )

    /**
     * App-private fallback ROM directory used only when the user has not selected a SAF Base ROM Folder.
     */
    fun romsRootDir(): File = File(context.filesDir, "roms").apply { mkdirs() }

    private val _syncStatus = MutableStateFlow(SyncStatus())

    /** Whether a sync is running, and why the last one failed. */
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    suspend fun syncFullCatalog(): Result<SyncSummary> {
        _syncStatus.update { it.copy(isRunning = true) }
        var error = _syncStatus.value.lastError
        try {
            return loadFullCatalog().onSuccess { error = null }.onFailure { error = ErrorUnwrapper.unwrap(it).message }
        } finally {
            _syncStatus.value = SyncStatus(isRunning = false, lastError = error)
        }
    }

    private suspend fun loadFullCatalog(): Result<SyncSummary> {
        val config =
            serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
                ?: return Result.failure(IllegalStateException("RomM server is not configured."))
        val token =
            authManager.getStoredToken()
                ?: return Result.failure(IllegalStateException("RomM API token is missing."))
        val candidates = authManager.resolveCandidateBaseUrls(config)
        if (candidates.isEmpty()) {
            return Result.failure(IllegalStateException("RomM server URL is blank."))
        }

        return runCatchingCancellable {
            val authHeader = authManager.buildBearerHeader(token)
            val (baseUrl, service, remotePlatforms) =
                fetchPlatformsWithFallback(candidates, authHeader, config.trustSelfSignedCerts)
            val now = System.currentTimeMillis()
            val existingGames = gameDao.getBySourceType(SourceType.ROMM.name).associateBy { it.id }
            val existingPlatforms = platformDao.getAll().associateBy { it.id }
            val safIndex = buildSafRomIndex()

            val platformEntities =
                remotePlatforms.map { dto ->
                    val platformId = "romm_${dto.id}"
                    PlatformEntity(
                        id = platformId,
                        slug = dto.slug,
                        fsSlug = dto.fsSlug.ifBlank { dto.slug },
                        name = dto.name,
                        abbreviation = dto.abbreviation?.takeIf { it.isNotBlank() } ?: dto.slug.uppercase(),
                        sourceType = SourceType.ROMM.name,
                        romCount = dto.romCount,
                        installedCount = 0,
                        totalSizeBytes = dto.fsSizeBytes,
                        raPlatformId = dto.raId,
                        customIconPath = existingPlatforms[platformId]?.customIconPath,
                        updatedAt = now,
                    )
                }
            // Everything is fetched before anything is written, so a failed page leaves the library untouched.
            val semaphore = Semaphore(permits = 4)
            var isCatalogComplete = true
            val allGameEntities =
                coroutineScope {
                    remotePlatforms
                        .map { platform ->
                            async {
                                val (roms, isComplete) =
                                    semaphore.withPermit {
                                        fetchAllPlatformRoms(service, authHeader, platform.id, baseUrl, config.trustSelfSignedCerts)
                                    }
                                if (!isComplete) isCatalogComplete = false
                                val grouped = multiDiscManager.consolidateCatalogRoms(roms)
                                val fsSlug = platform.fsSlug.ifBlank { platform.slug }
                                grouped.map { entry ->
                                    mapRomToEntity(
                                        dto = entry.primary,
                                        platform = platform,
                                        fsSlug = fsSlug,
                                        baseUrl = baseUrl,
                                        existingPath = existingGames["romm_${entry.primary.id}"]?.localPath,
                                        discGroupKey = entry.groupKey,
                                        discCount = entry.discCount,
                                        safIndex = safIndex,
                                        now = now,
                                    )
                                }
                            }
                        }.awaitAll()
                        .flatten()
                }

            platformDao.upsertAll(platformEntities)
            platformDao.pruneMissingBySource(SourceType.ROMM.name, platformEntities.map { it.id })
            val canPrune = isCatalogComplete
            gameDao.saveListing(SourceType.ROMM.name, allGameEntities, existingGames) { canPrune }
            platformDao.refreshInstalledCounts()
            val latestConfig = serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) ?: config
            serverConfigDao.upsert(latestConfig.copy(lastSyncAt = now, updatedAt = now))

            SyncSummary(
                platformCount = platformEntities.size,
                romCount = allGameEntities.size,
                installedCount = allGameEntities.count { it.isInstalled },
            )
        }
    }

    private suspend fun fetchPlatformsWithFallback(
        candidates: List<String>,
        authHeader: String,
        trustSelfSigned: Boolean,
    ): Triple<String, RommApiService, List<RommPlatformDto>> {
        var lastError: Throwable? = null
        for (candidate in candidates) {
            val attempt =
                runCatchingCancellable {
                    val service = authManager.createService(candidate, trustSelfSigned)
                    val resp = service.getPlatforms(authHeader)
                    if (!resp.isSuccessful) {
                        authManager.verifyAuthAfterHttpError(candidate, resp.code(), trustSelfSigned)
                        error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
                    }
                    Triple(candidate, service, resp.body() ?: error("RomM sent an empty reply."))
                }
            if (attempt.isSuccess) return attempt.getOrThrow()
            lastError = attempt.exceptionOrNull()
        }
        if (lastError != null) throw lastError else error("Could not reach RomM server.")
    }

    suspend fun fetchRomDetail(romId: Long): Result<RommRomDto> {
        val config =
            serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
                ?: return Result.failure(IllegalStateException("RomM not configured"))
        val token =
            authManager.getStoredToken()
                ?: return Result.failure(IllegalStateException("RomM token missing"))
        val candidates = authManager.resolveCandidateBaseUrls(config)
        if (candidates.isEmpty()) {
            return Result.failure(IllegalStateException("RomM URL blank"))
        }
        return runCatchingCancellable {
            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt =
                    runCatchingCancellable {
                        val service = authManager.createService(candidate, config.trustSelfSignedCerts)
                        val resp = service.getRomDetail(authManager.buildBearerHeader(token), romId)
                        if (resp.isSuccessful && resp.body() != null) {
                            resp.body()!!
                        } else {
                            authManager.verifyAuthAfterHttpError(candidate, resp.code(), config.trustSelfSignedCerts)
                            error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
                        }
                    }
                if (attempt.isSuccess) return@runCatchingCancellable attempt.getOrThrow()
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) throw lastError else error("Could not fetch ROM details from RomM.")
        }
    }

    /**
     * Deletes a downloaded local ROM (SAF content:// document or app-private File) while keeping
     * the RomM catalog entry and optionally preserving local save files.
     */
    suspend fun deleteLocalRom(
        gameId: String,
        preserveSaves: Boolean = true,
    ): Boolean {
        val game = gameDao.getById(gameId) ?: return false
        val localPath = game.localPath ?: return false
        val deleted =
            if (localPath.startsWith("content://", ignoreCase = true)) {
                safHelper.deleteDocument(localPath)
            } else {
                val target = File(localPath)
                if (target.exists()) {
                    if (target.isDirectory) deleteDirectoryContent(target, preserveSaves) else target.delete()
                } else {
                    true
                }
            }
        gameDao.updateInstallState(
            gameId = gameId,
            isInstalled = false,
            localPath = null,
            updatedAt = System.currentTimeMillis(),
        )
        platformDao.refreshInstalledCounts()
        return deleted
    }

    fun schedulePeriodicSync() {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        val request =
            PeriodicWorkRequestBuilder<RommSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /**
     * Loads every page for one platform. Throws on any failed page. The flag is false when the server ran out of
     * games before reaching its own total, in which case missing games must not be treated as deleted.
     */
    private suspend fun fetchAllPlatformRoms(
        service: RommApiService,
        authHeader: String,
        platformId: Long,
        baseUrl: String,
        trustSelfSigned: Boolean,
    ): Pair<List<RommRomDto>, Boolean> {
        val collected = mutableListOf<RommRomDto>()
        while (true) {
            val resp =
                service.getRoms(
                    authHeader = authHeader,
                    platformId = platformId,
                    limit = ROM_PAGE_SIZE,
                    offset = collected.size,
                    withProviderMetadata = false,
                    withFiles = false,
                )
            if (!resp.isSuccessful) {
                authManager.verifyAuthAfterHttpError(baseUrl, resp.code(), trustSelfSigned)
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
            val page = resp.body() ?: error("RomM sent an empty reply.")
            collected.addAll(page.items)
            val hasEverything = page.total != null && collected.size >= page.total
            if (hasEverything || page.total == null || page.items.isEmpty()) return collected to hasEverything
        }
    }

    private fun mapRomToEntity(
        dto: RommRomDto,
        platform: RommPlatformDto,
        fsSlug: String,
        baseUrl: String,
        existingPath: String?,
        discGroupKey: String?,
        discCount: Int,
        safIndex: SafRomIndex,
        now: Long,
    ): GameEntity {
        val reconciledPath = findLocalRomFile(fsSlug, dto.name, dto.fsName, existingPath, safIndex)
        val coverUrl = resolveCoverUrl(baseUrl, dto)
        val raMatched = dto.raMetadata?.hashMatch != false && (dto.raId != null || dto.raMetadata?.raId != null)
        return GameEntity(
            id = "romm_${dto.id}",
            remoteId = dto.id.toString(),
            platformId = "romm_${platform.id}",
            platformSlug = platform.slug,
            sourceType = SourceType.ROMM.name,
            title = dto.name,
            sortTitle = dto.name,
            fileName = dto.fsName,
            isInstalled = reconciledPath != null,
            localPath = reconciledPath,
            coverUrl = coverUrl,
            fileSizeBytes = dto.fsSizeBytes,
            addedAt = now,
            controllerSupport = ControllerSupport.FULL.name,
            raGameId = dto.raId ?: dto.raMetadata?.raId,
            raHash = dto.raHash,
            raHashMatched = raMatched,
            raTotalCount = dto.raMetadata?.numAchievements ?: 0,
            summary = dto.summary,
            discGroupKey = discGroupKey,
            discCount = discCount,
            updatedAt = now,
        )
    }

    private suspend fun buildSafRomIndex(): SafRomIndex {
        val treeUriStr =
            runCatchingCancellable { themeRepository?.observePreferences()?.first()?.baseRomTreeUri }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return SafRomIndex()
        val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: return SafRomIndex()
        val bySlug = mutableMapOf<String, MutableList<SafIndexedRom>>()
        val allUris = mutableSetOf<String>()

        val topLevel = safHelper.readChildren(treeUri) ?: return SafRomIndex(isFolderReadable = false)
        for (dir in topLevel.filter { it.isDirectory }) {
            val canonicalSlug = PlatformCanonicalizer.canonicalSlug(dir.name)
            val bucket = bySlug.getOrPut(canonicalSlug) { mutableListOf() }
            for (child in safHelper.listChildren(treeUri, dir.documentId)) {
                val entry =
                    if (child.isDirectory) {
                        val nested = safHelper.listChildren(treeUri, child.documentId).filter { !it.isDirectory }
                        nested.firstOrNull { it.name.endsWith(".m3u", ignoreCase = true) } ?: nested.firstOrNull()
                    } else {
                        child
                    }
                if (entry != null) {
                    val baseTitle = ParsingUtils.parseMultiDiscName(entry.name).baseTitle
                    bucket.add(
                        SafIndexedRom(
                            displayName = entry.name,
                            normalizedBaseTitle = ParsingUtils.normalizeMatchKey(baseTitle),
                            normalizedStem = ParsingUtils.normalizeMatchKey(entry.name.substringBeforeLast('.')),
                            uri = entry.uri,
                        ),
                    )
                    allUris.add(entry.uri)
                }
            }
        }
        return SafRomIndex(byCanonicalSlug = bySlug, allUris = allUris)
    }

    private fun resolveCoverUrl(
        baseUrl: String,
        dto: RommRomDto,
    ): String? {
        val assetPath =
            dto.pathCoverLarge?.takeIf { it.isNotBlank() }
                ?: dto.pathCoverSmall?.takeIf { it.isNotBlank() }
        if (assetPath != null) {
            val cleanPath = if (assetPath.startsWith("/")) assetPath else "/$assetPath"
            val bust = dto.updatedAt?.let { "?ts=${it.hashCode()}" }.orEmpty()
            return "$baseUrl$cleanPath$bust"
        }
        return dto.urlCover?.takeIf { it.isNotBlank() }
    }

    private fun findLocalRomFile(
        fsSlug: String,
        title: String,
        fileName: String,
        existingPath: String?,
        safIndex: SafRomIndex,
    ): String? {
        val verifiedExisting = verifyExistingLocalPath(existingPath, safIndex)
        if (verifiedExisting != null) return verifiedExisting

        val safMatch = matchInSafIndex(fsSlug, title, fileName, safIndex)
        if (safMatch != null) return safMatch

        if (fileName.isBlank()) return null
        val platformDir = File(romsRootDir(), fsSlug)
        val direct = File(platformDir, fileName)
        if (direct.exists()) return direct.absolutePath

        val baseDir = File(platformDir, fileName.substringBeforeLast('.'))
        val files = if (baseDir.isDirectory) baseDir.listFiles().orEmpty() else emptyArray()
        val resolved =
            files.firstOrNull { it.extension.equals("m3u", ignoreCase = true) }
                ?: files.firstOrNull { it.isFile }
        return resolved?.absolutePath
    }

    private fun verifyExistingLocalPath(
        existingPath: String?,
        safIndex: SafRomIndex,
    ): String? {
        if (existingPath.isNullOrBlank()) return null
        return if (existingPath.startsWith("content://", ignoreCase = true)) {
            // With the storage unplugged there is no telling, so the game stays marked as installed.
            val stillPresent =
                !safIndex.isFolderReadable || existingPath in safIndex.allUris || safHelper.documentExists(existingPath)
            if (stillPresent) existingPath else null
        } else if (File(existingPath).exists()) {
            existingPath
        } else {
            null
        }
    }

    private fun matchInSafIndex(
        fsSlug: String,
        title: String,
        fileName: String,
        safIndex: SafRomIndex,
    ): String? {
        val candidates = safIndex.byCanonicalSlug[PlatformCanonicalizer.canonicalSlug(fsSlug)].orEmpty()
        if (candidates.isEmpty()) return null
        val normalizedTitle = ParsingUtils.normalizeMatchKey(title)
        val normalizedStem = ParsingUtils.normalizeMatchKey(fileName.substringBeforeLast('.'))
        return candidates
            .firstOrNull { rom ->
                (fileName.isNotBlank() && rom.displayName.equals(fileName, ignoreCase = true)) ||
                    (normalizedTitle.isNotBlank() && rom.normalizedBaseTitle == normalizedTitle) ||
                    (normalizedStem.isNotBlank() && (rom.normalizedStem == normalizedStem || rom.normalizedBaseTitle == normalizedStem))
            }?.uri
    }

    private fun deleteDirectoryContent(
        dir: File,
        preserveSaves: Boolean,
    ): Boolean {
        val saveExtensions = setOf("sav", "srm", "mcr", "eep", "fla", "dsv")
        var allDeleted = true
        dir.listFiles().orEmpty().forEach { child ->
            if (preserveSaves && child.isFile && child.extension.lowercase() in saveExtensions) {
                return@forEach
            }
            if (!child.deleteRecursively()) {
                allDeleted = false
            }
        }
        if (dir.listFiles().isNullOrEmpty()) {
            dir.delete()
        }
        return allDeleted
    }

    companion object {
        private const val ROM_PAGE_SIZE = 100
        private const val UNIQUE_SYNC_WORK_NAME = "odindeck_romm_periodic_sync"
    }
}

@HiltWorker
class RommSyncWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val syncRepository: RommSyncRepository,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val result = syncRepository.syncFullCatalog()
            return if (result.isSuccess) Result.success() else Result.retry()
        }
    }
