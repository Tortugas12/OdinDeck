package dev.odindeck.launcher.data.jellyfin.offline

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.download.Range416Action
import dev.odindeck.launcher.data.download.decideRangeNotSatisfiableAction
import dev.odindeck.launcher.data.download.parseContentRangeTotalBytes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
 * - ORIGINAL format supports HTTP Range byte-range pause/resume.
 * - Transcoded MP4 formats always start from 0% when retried.
 * - Never leaks auth tokens into URLs or logs; caller provides OkHttpClient with MediaBrowser Token header.
 */
@Singleton
class JellyfinDownloadEngine
    @Inject
    constructor(
        private val store: JellyfinOfflineStore,
    ) {
        suspend fun executeDownload(
            record: JellyfinOfflineDownloadRecord,
            okHttpClient: OkHttpClient,
            authHeader: String?,
            freeSpaceBytesProvider: () -> Long,
            exportToDestination: suspend (partFile: File, record: JellyfinOfflineDownloadRecord) -> String,
            onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)? = null,
        ): Result<JellyfinOfflineDownloadRecord> {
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
                val msg = err.message ?: "Download failed."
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
            val request = buildRequest(record, existingBytes, authHeader)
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
            if (existing.partFilePath.isNotBlank()) {
                runCatchingCancellable { File(existing.partFilePath).delete() }
            }
            store.updateDownloadStatus(id, JellyfinOfflineDownloadStatus.CANCELLED, bytesDownloaded = 0L)
        }

        private fun buildRequest(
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
            validateHttpStatus(code, response.isSuccessful)
            val isAppend = code == 206 && record.format.supportsRangeResume && existingBytes > 0L
            val body = checkNotNull(response.body) { "Jellyfin returned an empty download body." }
            val effectiveRecord = resolveEffectiveRecord(record, response)
            val totalBytes = resolveTotalBytes(isAppend, existingBytes, body.contentLength(), effectiveRecord.totalBytes)
            val startBytes = if (isAppend) existingBytes else 0L
            if (!isAppend && partFile.exists()) partFile.delete()
            val downloaded = streamResponseBody(body, partFile, isAppend, startBytes, totalBytes, effectiveRecord, onProgress)
            return finalizeCompletedDownload(effectiveRecord, partFile, downloaded, exportToDestination)
        }

        private fun resolveEffectiveRecord(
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

        private fun validateHttpStatus(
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

        private fun resolveTotalBytes(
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
                FileOutputStream(partFile, append).use { output ->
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
        ): Long {
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            var totalRead = startBytes
            var windowStartMs = System.currentTimeMillis()
            var windowBytes = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                totalRead += read
                windowBytes += read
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
            const val STREAM_BUFFER_BYTES = 64 * 1024
            const val PROGRESS_EMIT_INTERVAL_MS = 400L
            const val MIN_FREE_SPACE_BUFFER_BYTES = 64L * 1024L * 1024L
        }
    }
