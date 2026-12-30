package dev.odindeck.launcher.data.jellyfin.offline

import android.net.Uri
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.download.Range416Action
import dev.odindeck.launcher.data.download.decideRangeNotSatisfiableAction
import dev.odindeck.launcher.data.download.parseContentRangeTotalBytes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

data class JellyfinDownloadProgressUpdate(
    val downloadId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class JellyfinDirectSafDestination(
    val treeUri: Uri,
    val subFolderPath: String? = null,
)

internal class JellyfinHttpException(
    val code: Int,
    message: String,
) : IllegalStateException(message)

internal fun isTransientJellyfinDownloadError(error: Throwable): Boolean =
    when (error) {
        is JellyfinHttpException -> error.code == 408 || error.code == 429 || error.code in 500..599
        is SSLHandshakeException, is SSLPeerUnverifiedException -> false
        is IOException -> true
        else -> false
    }

/**
 * Streaming HTTP download engine for Jellyfin offline media.
 * - ORIGINAL format streams directly to SAF when a SAF folder is configured (eliminating
 *   multi-GB internal staging double-writes) with 512 KB buffering + 16 MiB `fd.sync()` pacing
 *   and HTTP Range byte-range pause/resume.
 * - Transcoded MP4 formats stage locally and always start from 0% when retried.
 * - Never leaks auth tokens into URLs or logs; caller provides OkHttpClient with MediaBrowser Token header.
 */
@Singleton
class JellyfinDownloadEngine
    @Inject
    constructor(
        private val store: JellyfinOfflineStore,
        private val safHelper: SafDirectoryHelper?,
    ) {
        constructor(store: JellyfinOfflineStore) : this(store, null)

        private val activeSafDocumentUris = ConcurrentHashMap<String, String>()

        suspend fun executeDownload(
            record: JellyfinOfflineDownloadRecord,
            okHttpClient: OkHttpClient,
            authHeader: String?,
            freeSpaceBytesProvider: () -> Long,
            exportToDestination: suspend (partFile: File, record: JellyfinOfflineDownloadRecord) -> String,
            onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)? = null,
            directSafDestination: JellyfinDirectSafDestination? = null,
        ): Result<JellyfinOfflineDownloadRecord> {
            if (
                directSafDestination != null &&
                safHelper != null &&
                record.format == JellyfinDownloadFormat.ORIGINAL
            ) {
                val directDownloader =
                    JellyfinDirectSafDownloader(
                        store = store,
                        safHelper = safHelper,
                        activeSafDocumentUris = activeSafDocumentUris,
                        copyStreamLoop = ::copyStreamLoop,
                    )
                return directDownloader.execute(
                    DirectSafContext(
                        record = record,
                        okHttpClient = okHttpClient,
                        authHeader = authHeader,
                        destination = directSafDestination,
                        freeSpaceBytesProvider = freeSpaceBytesProvider,
                        onProgress = onProgress,
                    ),
                )
            }

            val partFile = File(record.partFilePath)
            partFile.parentFile?.mkdirs()

            if (!record.format.supportsRangeResume && partFile.exists()) {
                partFile.delete()
            }

            val existingBytes = if (record.format.supportsRangeResume && partFile.exists()) partFile.length() else 0L
            val estimatedNeeded = (record.totalBytes - existingBytes).coerceAtLeast(MIN_FREE_SPACE_BUFFER_BYTES)
            val availableBytes = runCatchingCancellable { freeSpaceBytesProvider() }.getOrDefault(Long.MAX_VALUE)
            if (availableBytes < estimatedNeeded) {
                val message = "Not enough storage space to download ${record.title}."
                store.updateDownloadStatus(record.id, JellyfinOfflineDownloadStatus.FAILED, errorMessage = message)
                return Result.failure(IllegalStateException(message))
            }

            store.updateDownloadStatus(
                id = record.id,
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                bytesDownloaded = existingBytes,
            )

            return runCatchingCancellable {
                executeAttempt(
                    record = record,
                    okHttpClient = okHttpClient,
                    authHeader = authHeader,
                    partFile = partFile,
                    existingBytes = existingBytes,
                    hasRetriedFromZero = false,
                    exportToDestination = exportToDestination,
                    onProgress = onProgress,
                )
            }.onFailure { err ->
                val msg = ErrorUnwrapper.unwrap(err).message
                val targetStatus =
                    if (isTransientJellyfinDownloadError(err)) {
                        JellyfinOfflineDownloadStatus.QUEUED
                    } else {
                        JellyfinOfflineDownloadStatus.FAILED
                    }
                val persistedBytes = if (partFile.exists()) partFile.length() else existingBytes
                store.updateDownloadStatus(
                    id = record.id,
                    status = targetStatus,
                    bytesDownloaded = persistedBytes,
                    errorMessage = msg,
                )
            }
        }

        private suspend fun executeAttempt(
            record: JellyfinOfflineDownloadRecord,
            okHttpClient: OkHttpClient,
            authHeader: String?,
            partFile: File,
            existingBytes: Long,
            hasRetriedFromZero: Boolean,
            exportToDestination: suspend (partFile: File, record: JellyfinOfflineDownloadRecord) -> String,
            onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
        ): JellyfinOfflineDownloadRecord {
            val request = buildJellyfinDownloadRequest(record, existingBytes, authHeader)
            val outcome =
                okHttpClient.newCall(request).execute().use { response ->
                    handleHttpResponse(
                        response = response,
                        record = record,
                        partFile = partFile,
                        existingBytes = existingBytes,
                        hasRetriedFromZero = hasRetriedFromZero,
                        exportToDestination = exportToDestination,
                        onProgress = onProgress,
                    )
                }
            if (outcome != null) return outcome
            return executeAttempt(
                record = record,
                okHttpClient = okHttpClient,
                authHeader = authHeader,
                partFile = partFile,
                existingBytes = 0L,
                hasRetriedFromZero = true,
                exportToDestination = exportToDestination,
                onProgress = onProgress,
            )
        }

        suspend fun cancelAndCleanup(id: String) {
            val existing = store.getDownload(id) ?: return
            if (existing.status == JellyfinOfflineDownloadStatus.COMPLETED) {
                activeSafDocumentUris.remove(id)
                return
            }
            if (existing.partFilePath.isNotBlank()) {
                runCatchingCancellable { File(existing.partFilePath).delete() }
            }
            val partialSafUri = activeSafDocumentUris.remove(id) ?: existing.documentUri
            if (!partialSafUri.isNullOrBlank()) {
                runCatchingCancellable { safHelper?.deleteDocument(partialSafUri) }
            }
            store.updateDownloadStatus(
                id = id,
                status = JellyfinOfflineDownloadStatus.CANCELLED,
                bytesDownloaded = 0L,
                clearDocumentUri = true,
            )
        }

        private suspend fun handleHttpResponse(
            response: Response,
            record: JellyfinOfflineDownloadRecord,
            partFile: File,
            existingBytes: Long,
            hasRetriedFromZero: Boolean,
            exportToDestination: suspend (partFile: File, record: JellyfinOfflineDownloadRecord) -> String,
            onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
        ): JellyfinOfflineDownloadRecord? {
            val code = response.code
            if (code == HTTP_RANGE_NOT_SATISFIABLE) {
                val serverTotal = parseContentRangeTotalBytes(response.header("Content-Range"))
                return when (decideRangeNotSatisfiableAction(existingBytes, serverTotal, hasRetriedFromZero)) {
                    Range416Action.FINALIZE_COMPLETE ->
                        finalizeCompletedDownload(record, partFile, existingBytes, exportToDestination)
                    Range416Action.RESTART_FROM_ZERO -> {
                        if (partFile.exists()) partFile.delete()
                        store.updateDownloadStatus(
                            id = record.id,
                            status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                            bytesDownloaded = 0L,
                        )
                        null
                    }
                    Range416Action.FAIL ->
                        throw JellyfinHttpException(code, "Jellyfin download range mismatch (416).")
                }
            }
            validateJellyfinHttpStatus(code, response.isSuccessful)
            val isAppend = code == 206 && record.format.supportsRangeResume && existingBytes > 0L
            val body = checkNotNull(response.body) { "Jellyfin returned an empty download body." }
            val effectiveRecord = resolveEffectiveJellyfinRecord(record, response)
            val totalBytes = resolveJellyfinTotalBytes(isAppend, existingBytes, body.contentLength(), effectiveRecord.totalBytes)
            val startBytes = if (isAppend) existingBytes else 0L
            if (!isAppend && partFile.exists()) partFile.delete()
            val downloaded = streamResponseBody(body, partFile, isAppend, startBytes, totalBytes, effectiveRecord, onProgress)
            return finalizeCompletedDownload(effectiveRecord, partFile, downloaded, exportToDestination)
        }

        private suspend fun streamResponseBody(
            body: okhttp3.ResponseBody,
            partFile: File,
            append: Boolean,
            startBytes: Long,
            totalBytes: Long,
            record: JellyfinOfflineDownloadRecord,
            onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
        ): Long =
            body.byteStream().use { input ->
                BufferedOutputStream(FileOutputStream(partFile, append), STREAM_BUFFER_BYTES).use { output ->
                    val copied = copyStreamLoop(input, output, startBytes, totalBytes, record.id, onProgress)
                    output.flush()
                    copied
                }
            }

        private suspend fun copyStreamLoop(
            input: java.io.InputStream,
            output: java.io.OutputStream,
            startBytes: Long,
            totalBytes: Long,
            downloadId: String,
            onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
            syncStorage: (() -> Unit)? = null,
        ): Long {
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            var totalRead = startBytes
            var windowStartMs = System.currentTimeMillis()
            var windowBytes = 0L
            var bytesSinceLastSync = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                totalRead += read
                windowBytes += read
                bytesSinceLastSync += read
                if (syncStorage != null && bytesSinceLastSync >= SYNC_INTERVAL_BYTES) {
                    output.flush()
                    syncStorage()
                    bytesSinceLastSync = 0L
                }
                val elapsedMs = System.currentTimeMillis() - windowStartMs
                if (elapsedMs >= PROGRESS_EMIT_INTERVAL_MS) {
                    val speed = (windowBytes * 1000L) / elapsedMs.coerceAtLeast(1L)
                    store.updateDownloadProgress(downloadId, totalRead, totalBytes, speed)
                    onProgress?.invoke(JellyfinDownloadProgressUpdate(downloadId, totalRead, totalBytes, speed))
                    windowStartMs = System.currentTimeMillis()
                    windowBytes = 0L
                }
            }
            return totalRead
        }

        private suspend fun finalizeCompletedDownload(
            record: JellyfinOfflineDownloadRecord,
            partFile: File,
            finalBytes: Long,
            exportToDestination: suspend (partFile: File, record: JellyfinOfflineDownloadRecord) -> String,
        ): JellyfinOfflineDownloadRecord {
            val exportedUri = exportToDestination(partFile, record)
            if (partFile.exists()) {
                partFile.delete()
            }
            val updatedTotal = if (finalBytes > 0L) finalBytes else record.totalBytes
            val existing = store.getDownload(record.id) ?: record
            store.upsertDownload(
                existing.copy(
                    fileName = record.fileName,
                    status = JellyfinOfflineDownloadStatus.COMPLETED,
                    errorMessage = null,
                    documentUri = exportedUri,
                    bytesDownloaded = finalBytes,
                    totalBytes = updatedTotal,
                    speedBytesPerSec = 0L,
                ),
            )
            return store.getDownload(record.id)
                ?: record.copy(
                    status = JellyfinOfflineDownloadStatus.COMPLETED,
                    documentUri = exportedUri,
                    bytesDownloaded = finalBytes,
                )
        }

        companion object {
            const val HTTP_RANGE_NOT_SATISFIABLE = 416
            const val STREAM_BUFFER_BYTES = 256 * 1024
            const val SAF_WRITE_BUFFER_BYTES = 512 * 1024
            const val SYNC_INTERVAL_BYTES = 16L * 1024L * 1024L
            const val PROGRESS_EMIT_INTERVAL_MS = 500L
            const val MIN_FREE_SPACE_BUFFER_BYTES = 64L * 1024L * 1024L
        }
    }

internal fun buildJellyfinDownloadRequest(
    record: JellyfinOfflineDownloadRecord,
    existingBytes: Long,
    authHeader: String?,
): Request {
    val builder = Request.Builder().url(record.downloadUrl)
    if (!authHeader.isNullOrBlank()) {
        builder.header("Authorization", authHeader)
    }
    if (record.format.supportsRangeResume && existingBytes > 0L) {
        builder.header("Range", "bytes=$existingBytes-")
    }
    return builder.build()
}

internal fun resolveEffectiveJellyfinRecord(
    record: JellyfinOfflineDownloadRecord,
    response: Response,
): JellyfinOfflineDownloadRecord {
    if (record.format != JellyfinDownloadFormat.ORIGINAL) return record
    val currentExt = record.fileName.substringAfterLast('.', record.format.fileExtension)
    val resolvedExt =
        JellyfinDownloadUrlBuilder.resolveOriginalExtension(
            contentType = response.header("Content-Type"),
            contentDisposition = response.header("Content-Disposition"),
            fallback = currentExt,
        )
    if (resolvedExt.equals(currentExt, ignoreCase = true)) return record
    return record.copy(fileName = JellyfinDownloadUrlBuilder.replaceExtension(record.fileName, resolvedExt))
}

internal fun validateJellyfinHttpStatus(
    code: Int,
    isSuccessful: Boolean,
) {
    val message =
        when {
            code == 401 -> "Jellyfin session expired (401). Please sign in again."
            code == 403 -> "Download forbidden by Jellyfin server (403)."
            !isSuccessful -> "Jellyfin download failed with HTTP $code."
            else -> null
        }
    if (message != null) {
        throw JellyfinHttpException(code, message)
    }
}

internal fun resolveJellyfinTotalBytes(
    isAppend: Boolean,
    existingBytes: Long,
    contentLength: Long,
    fallbackTotal: Long,
): Long =
    when {
        isAppend && contentLength > 0L -> existingBytes + contentLength
        contentLength > 0L -> contentLength
        else -> fallbackTotal
    }
