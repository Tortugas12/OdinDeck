package dev.odindeck.launcher.data.romm

import android.net.Uri
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.bios.BiosVerificationStatus
import dev.odindeck.launcher.data.bios.OfflineBiosCheckResult
import dev.odindeck.launcher.data.bios.OfflineBiosManifest
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class BiosFileItem(
    val id: Long,
    val fileName: String,
    val fileSizeBytes: Long,
    val platformId: Long?,
    val platformSlug: String,
    val platformName: String,
    val isVerified: Boolean,
    val md5Hash: String?,
    val missingOnServer: Boolean,
    val localDocumentUri: String? = null,
) {
    val isDownloadedLocally: Boolean get() = !localDocumentUri.isNullOrBlank()
}

/**
 * Strictly manual RomM BIOS / Firmware manager.
 * Never auto-downloads BIOS files; guards against RomM's `missing_from_fs == true` (HTTP 500)
 * and persists manually downloaded BIOS files into the user's SAF Base BIOS Folder.
 */
@Singleton
class BiosRepository
    @Inject
    constructor(
        private val authManager: RommAuthManager,
        private val serverConfigDao: ServerConfigDao,
        private val platformDao: PlatformDao,
        private val safHelper: SafDirectoryHelper,
        private val themeRepository: ThemePackRepository,
    ) {
        suspend fun fetchBiosFiles(platformId: Long? = null): Result<List<BiosFileItem>> {
            val config = serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
            val token = authManager.getStoredToken()
            val candidates = config?.let { authManager.resolveCandidateBaseUrls(it) }.orEmpty()
            if (config == null || token.isNullOrBlank() || candidates.isEmpty()) {
                return verifyOfflineBiosFolder()
            }

            return runCatchingCancellable {
                val authHeader = authManager.buildBearerHeader(token)
                val firmware = fetchFirmwareWithFallback(candidates, authHeader, platformId, config.trustSelfSignedCerts)

                val prefs = themeRepository.observePreferences().first()
                val platformsById = platformDao.getAll().associateBy { it.id.removePrefix("romm_").toLongOrNull() }
                val localIndex = indexLocalBiosFiles(prefs.baseBiosTreeUri, prefs.biosFlatLayout)

                firmware
                    .map { dto ->
                        val plat = dto.platformId?.let { platformsById[it] }
                        val slug = dto.platformSlug.ifBlank { plat?.fsSlug ?: plat?.slug ?: "bios" }
                        val platName = plat?.name ?: slug.uppercase()
                        val localKey =
                            if (prefs.biosFlatLayout) {
                                dto.fileName.lowercase()
                            } else {
                                "${slug.lowercase()}/${dto.fileName.lowercase()}"
                            }
                        BiosFileItem(
                            id = dto.id,
                            fileName = dto.fileName,
                            fileSizeBytes = dto.fileSizeBytes,
                            platformId = dto.platformId,
                            platformSlug = slug,
                            platformName = platName,
                            isVerified = dto.isVerified,
                            md5Hash = dto.md5Hash,
                            missingOnServer = dto.missingFromFs,
                            localDocumentUri = localIndex[localKey] ?: localIndex[dto.fileName.lowercase()],
                        )
                    }.sortedWith(compareBy<BiosFileItem> { it.platformName.lowercase() }.thenBy { it.fileName.lowercase() })
            }
        }

        suspend fun downloadBiosFile(item: BiosFileItem): Result<String> {
            val stagingDir = safHelper.stagingDirForTask("bios_${item.id}")
            return try {
                runCatchingCancellable {
                    check(!item.missingOnServer) { "${item.fileName} is marked missing on the RomM server." }
                    val prefs = themeRepository.observePreferences().first()
                    val biosTreeStr = checkNotNull(prefs.baseBiosTreeUri) { "Select a Base BIOS Folder first." }
                    val config =
                        checkNotNull(serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)) {
                            "RomM server is not configured."
                        }
                    val token = checkNotNull(authManager.getStoredToken()) { "RomM API token is missing." }
                    val candidates = authManager.resolveCandidateBaseUrls(config)
                    check(candidates.isNotEmpty()) { "RomM server URL is blank." }

                    val authHeader = authManager.buildBearerHeader(token)
                    val encodedName = SafDirectoryHelper.encodeUrlPathSegment(item.fileName)
                    val stagedFile = File(stagingDir, item.fileName)
                    downloadFirmwareWithFallback(
                        candidates = candidates,
                        authHeader = authHeader,
                        item = item,
                        encodedName = encodedName,
                        trustSelfSigned = config.trustSelfSignedCerts,
                        stagedFile = stagedFile,
                    )
                    val subfolder = if (prefs.biosFlatLayout) null else item.platformSlug
                    safHelper
                        .copyFileToSaf(
                            treeUri = Uri.parse(biosTreeStr),
                            subfolderName = subfolder,
                            sourceFile = stagedFile,
                            targetFileName = item.fileName,
                        ).getOrThrow()
                }
            } finally {
                stagingDir.deleteRecursively()
            }
        }

        private suspend fun fetchFirmwareWithFallback(
            candidates: List<String>,
            authHeader: String,
            platformId: Long?,
            trustSelfSigned: Boolean,
        ): List<RommFirmwareDto> {
            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt =
                    runCatchingCancellable {
                        val service = authManager.createService(candidate, trustSelfSigned)
                        val resp = service.getFirmware(authHeader, platformId)
                        if (!resp.isSuccessful || resp.body() == null) {
                            authManager.verifyAuthAfterHttpError(candidate, resp.code(), trustSelfSigned)
                            error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
                        }
                        resp.body()!!
                    }
                if (attempt.isSuccess) return attempt.getOrThrow()
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) throw lastError else error("Could not reach RomM server.")
        }

        private suspend fun downloadFirmwareWithFallback(
            candidates: List<String>,
            authHeader: String,
            item: BiosFileItem,
            encodedName: String,
            trustSelfSigned: Boolean,
            stagedFile: File,
        ) {
            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt =
                    runCatchingCancellable {
                        val service = authManager.createService(candidate, trustSelfSigned)
                        val resp = service.downloadFirmwareContent(authHeader, item.id, encodedName)
                        check(resp.code() != 500) {
                            "Server reported file missing on disk (HTTP 500) for ${item.fileName}."
                        }
                        val body =
                            checkNotNull(resp.body()?.takeIf { resp.isSuccessful }) {
                                authManager.verifyAuthAfterHttpError(candidate, resp.code(), trustSelfSigned)
                                ErrorUnwrapper.mapHttpCode(resp.code()).message
                            }
                        body.byteStream().use { input ->
                            FileOutputStream(stagedFile).use { output -> input.copyTo(output, bufferSize = 32 * 1024) }
                        }
                    }
                if (attempt.isSuccess) return
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) throw lastError else error("Could not download BIOS from RomM server.")
        }

        fun deleteLocalBiosFile(item: BiosFileItem): Boolean {
            val uri = item.localDocumentUri ?: return false
            return safHelper.deleteDocument(uri)
        }

        suspend fun verifyOfflineBiosFolder(): Result<List<BiosFileItem>> =
            runCatchingCancellable {
                val prefs = themeRepository.observePreferences().first()
                val localIndex = indexLocalBiosFiles(prefs.baseBiosTreeUri, prefs.biosFlatLayout)
                OfflineBiosManifest.STANDARD_SPECS.mapIndexed { idx, spec ->
                    val nestedKey = "${spec.platformSlug.lowercase()}/${spec.fileName.lowercase()}"
                    val localUri = localIndex[nestedKey] ?: localIndex[spec.fileName.lowercase()]
                    val actualMd5 =
                        if (!localUri.isNullOrBlank() && !spec.expectedMd5.isNullOrBlank()) {
                            runCatching {
                                safHelper.openInputStream(Uri.parse(localUri))?.use { OfflineBiosManifest.computeMd5(it) }
                            }.getOrNull()
                        } else {
                            null
                        }
                    val result: OfflineBiosCheckResult = OfflineBiosManifest.evaluateFile(spec, localUri, actualMd5)
                    BiosFileItem(
                        id = -(idx + 1).toLong(),
                        fileName = spec.fileName,
                        fileSizeBytes = 0L,
                        platformId = null,
                        platformSlug = spec.platformSlug,
                        platformName = spec.platformName,
                        isVerified = result.status == BiosVerificationStatus.VERIFIED,
                        md5Hash = spec.expectedMd5,
                        missingOnServer = true,
                        localDocumentUri = result.localDocumentUri,
                    )
                }
            }

        private fun indexLocalBiosFiles(
            baseBiosTreeUri: String?,
            flatLayout: Boolean,
        ): Map<String, String> {
            if (baseBiosTreeUri.isNullOrBlank()) return emptyMap()
            val treeUri = Uri.parse(baseBiosTreeUri)
            val index = mutableMapOf<String, String>()
            val topChildren = safHelper.listChildren(treeUri)
            for (entry in topChildren) {
                if (!entry.isDirectory) {
                    index[entry.name.lowercase()] = entry.uri
                } else if (!flatLayout) {
                    val subFiles = safHelper.listChildren(treeUri, entry.documentId).filter { !it.isDirectory }
                    for (file in subFiles) {
                        index["${entry.name.lowercase()}/${file.name.lowercase()}"] = file.uri
                    }
                }
            }
            return index
        }
    }
