package dev.odindeck.launcher.data.download

import android.net.Uri
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.romm.MultiDiscManager
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class DownloadProgress(
    val taskId: String,
    val gameId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val status: DownloadStatus,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Singleton
class RomDownloadEngine
    @Inject
    constructor(
        @param:Named("lan") private val httpClient: OkHttpClient,
        private val downloadTaskDao: DownloadTaskDao,
        private val gameDao: GameDao,
        private val platformDao: PlatformDao,
        private val archiveExtractor: ArchiveExtractor,
        private val multiDiscManager: MultiDiscManager,
        private val diskSpaceGuard: DiskSpaceGuard,
        private val safHelper: SafDirectoryHelper,
        private val themeRepository: ThemePackRepository,
    ) {
        private val _liveProgress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
        val liveProgress: StateFlow<Map<String, DownloadProgress>> = _liveProgress.asStateFlow()

        suspend fun executeTask(
            task: DownloadTaskEntity,
            authHeader: String?,
            onProgressNotification: (DownloadProgress) -> Unit = {},
        ): Result<File> {
            val partFile = File(task.partFilePath)
            val targetFile = File(task.targetPath)
            partFile.parentFile?.mkdirs()
            targetFile.parentFile?.mkdirs()

            if (!hasEnoughStorage(task, partFile, targetFile)) {
                val msg = "Insufficient storage space for ${task.gameTitle}."
                downloadTaskDao.updateStatus(task.taskId, DownloadStatus.FAILED.name, msg, System.currentTimeMillis())
                return Result.failure(IllegalStateException(msg))
            }

            return try {
                val downloadedFile = downloadWithResume(task, partFile, targetFile, authHeader, onProgressNotification)
                val stagedPlayableFile = finalizeDownloadedFile(task, downloadedFile)
                val finalSize = stagedPlayableFile.length().coerceAtLeast(task.totalBytes)
                val persistedPathOrUri = commitToSafIfConfigured(task, stagedPlayableFile)
                markCompleted(task, persistedPathOrUri, finalSize, onProgressNotification)
                Result.success(stagedPlayableFile)
            } catch (ce: CancellationException) {
                downloadTaskDao.updateStatus(task.taskId, DownloadStatus.PAUSED.name, null, System.currentTimeMillis())
                throw ce
            } catch (err: Exception) {
                val friendly = ErrorUnwrapper.unwrap(err)
                if (!friendly.isRetryable) {
                    cleanupStaging(partFile)
                }
                downloadTaskDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.FAILED.name,
                    errorMessage = friendly.message,
                    updatedAt = System.currentTimeMillis(),
                )
                Result.failure(err)
            }
        }

        suspend fun cancelAndCleanup(taskId: String) {
            val task = downloadTaskDao.getById(taskId) ?: return
            cleanupStaging(File(task.partFilePath))
            downloadTaskDao.updateStatus(taskId, DownloadStatus.CANCELLED.name, null, System.currentTimeMillis())
            _liveProgress.update { it - taskId }
        }

        private suspend fun commitToSafIfConfigured(
            task: DownloadTaskEntity,
            stagedFile: File,
        ): String {
            val baseRomTreeUriStr =
                runCatching {
                    themeRepository.observePreferences().first().baseRomTreeUri
                }.getOrNull()
            if (baseRomTreeUriStr.isNullOrBlank()) {
                return stagedFile.absolutePath
            }
            val treeUri = Uri.parse(baseRomTreeUriStr)
            val copiedUri =
                safHelper
                    .copyFileToSaf(
                        treeUri = treeUri,
                        subfolderName = task.platformSlug,
                        sourceFile = stagedFile,
                        targetFileName = stagedFile.name,
                    ).getOrThrow()

            // Delete staging directory immediately once safely streamed into SAF
            cleanupStaging(File(task.partFilePath))
            return copiedUri
        }

        private fun cleanupStaging(partFile: File) {
            partFile.delete()
            val parent = partFile.parentFile
            if (parent != null && parent.parentFile?.name == "download_staging") {
                parent.deleteRecursively()
            }
        }

        private fun hasEnoughStorage(
            task: DownloadTaskEntity,
            partFile: File,
            targetFile: File,
        ): Boolean {
            if (task.totalBytes <= 0L) return true
            val existingOffset = if (partFile.exists()) partFile.length() else 0L
            val remainingBytes = (task.totalBytes - existingOffset).coerceAtLeast(0L)
            val check =
                diskSpaceGuard.checkSpace(
                    directory = targetFile.parentFile ?: targetFile,
                    expectedFileSizeBytes = remainingBytes,
                    willExtractArchive = task.extractArchive && archiveExtractor.isSupportedArchive(task.fileName),
                )
            return check.hasEnoughSpace
        }

        private suspend fun markCompleted(
            task: DownloadTaskEntity,
            persistedPathOrUri: String,
            finalSize: Long,
            onProgressNotification: (DownloadProgress) -> Unit,
        ) {
            val now = System.currentTimeMillis()
            downloadTaskDao.updateProgress(
                taskId = task.taskId,
                bytesDownloaded = finalSize,
                totalBytes = finalSize,
                etag = task.etag,
                status = DownloadStatus.COMPLETED.name,
                updatedAt = now,
            )
            gameDao.updateInstallState(
                gameId = task.gameId,
                isInstalled = true,
                localPath = persistedPathOrUri,
                updatedAt = now,
            )
            platformDao.refreshInstalledCounts()
            emitProgress(
                DownloadProgress(
                    taskId = task.taskId,
                    gameId = task.gameId,
                    bytesDownloaded = finalSize.coerceAtLeast(1L),
                    totalBytes = finalSize.coerceAtLeast(1L),
                    status = DownloadStatus.COMPLETED,
                ),
                onProgressNotification,
            )
        }

        private suspend fun downloadWithResume(
            task: DownloadTaskEntity,
            partFile: File,
            targetFile: File,
            authHeader: String?,
            onProgressNotification: (DownloadProgress) -> Unit,
        ): File {
            var offset = if (partFile.exists()) partFile.length() else 0L
            val request = buildDownloadRequest(task, offset, authHeader)

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    error(ErrorUnwrapper.mapHttpCode(response.code).message)
                }
                val isPartial = response.code == 206
                if (!isPartial && offset > 0L) {
                    offset = 0L
                    partFile.delete()
                }
                val body = response.body
                val contentLength = body.contentLength()
                val totalBytes = resolveTotalBytes(isPartial, offset, contentLength, task.totalBytes)
                val etag = response.header("ETag") ?: task.etag

                streamToPartFile(
                    input = body.byteStream(),
                    partFile = partFile,
                    offset = offset,
                    totalBytes = totalBytes,
                    etag = etag,
                    task = task,
                    onProgressNotification = onProgressNotification,
                )
            }

            return promotePartFile(partFile, targetFile)
        }

        private fun buildDownloadRequest(
            task: DownloadTaskEntity,
            offset: Long,
            authHeader: String?,
        ): Request {
            val builder = Request.Builder().url(task.downloadUrl)
            if (!authHeader.isNullOrBlank()) {
                builder.header("Authorization", authHeader)
            }
            if (offset > 0L) {
                builder.header("Range", "bytes=$offset-")
                if (!task.etag.isNullOrBlank()) {
                    builder.header("If-Range", task.etag)
                }
            }
            return builder.build()
        }

        private fun resolveTotalBytes(
            isPartial: Boolean,
            offset: Long,
            contentLength: Long,
            fallbackTotal: Long,
        ): Long =
            when {
                isPartial && contentLength > 0L -> offset + contentLength
                contentLength > 0L -> contentLength
                else -> fallbackTotal
            }

        private suspend fun streamToPartFile(
            input: InputStream,
            partFile: File,
            offset: Long,
            totalBytes: Long,
            etag: String?,
            task: DownloadTaskEntity,
            onProgressNotification: (DownloadProgress) -> Unit,
        ) {
            RandomAccessFile(partFile, "rw").use { raf ->
                raf.seek(offset)
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                var bytesWritten = offset
                var lastPersistTime = 0L

                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    raf.write(buffer, 0, read)
                    bytesWritten += read

                    val now = System.currentTimeMillis()
                    if (now - lastPersistTime >= PROGRESS_INTERVAL_MS || bytesWritten == totalBytes) {
                        lastPersistTime = now
                        persistProgress(task, bytesWritten, totalBytes, etag, now, onProgressNotification)
                    }
                }
            }
        }

        private suspend fun persistProgress(
            task: DownloadTaskEntity,
            bytesWritten: Long,
            totalBytes: Long,
            etag: String?,
            now: Long,
            onProgressNotification: (DownloadProgress) -> Unit,
        ) {
            downloadTaskDao.updateProgress(
                taskId = task.taskId,
                bytesDownloaded = bytesWritten,
                totalBytes = totalBytes,
                etag = etag,
                status = DownloadStatus.DOWNLOADING.name,
                updatedAt = now,
            )
            emitProgress(
                DownloadProgress(
                    taskId = task.taskId,
                    gameId = task.gameId,
                    bytesDownloaded = bytesWritten,
                    totalBytes = totalBytes,
                    status = DownloadStatus.DOWNLOADING,
                ),
                onProgressNotification,
            )
        }

        private fun promotePartFile(
            partFile: File,
            targetFile: File,
        ): File {
            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            return targetFile
        }

        private suspend fun finalizeDownloadedFile(
            task: DownloadTaskEntity,
            downloadedFile: File,
        ): File {
            if (!task.extractArchive || !archiveExtractor.isSupportedArchive(downloadedFile.name)) {
                return downloadedFile
            }
            downloadTaskDao.updateStatus(
                taskId = task.taskId,
                status = DownloadStatus.EXTRACTING.name,
                errorMessage = null,
                updatedAt = System.currentTimeMillis(),
            )
            val extractDir = File(downloadedFile.parentFile, downloadedFile.nameWithoutExtension)
            val extractedFiles = archiveExtractor.extract(downloadedFile, extractDir)
            downloadedFile.delete()

            val m3u = multiDiscManager.generateM3uIfMultiDisc(extractDir, task.gameTitle)
            return m3u ?: extractedFiles.maxByOrNull { it.length() } ?: extractDir
        }

        private fun emitProgress(
            progress: DownloadProgress,
            callback: (DownloadProgress) -> Unit,
        ) {
            _liveProgress.update { it + (progress.taskId to progress) }
            callback(progress)
        }

        companion object {
            private const val STREAM_BUFFER_SIZE = 64 * 1024
            private const val PROGRESS_INTERVAL_MS = 400L
        }
    }
