package dev.odindeck.launcher.data.jellyfin.offline

import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.download.Range416Action
import dev.odindeck.launcher.data.download.decideRangeNotSatisfiableAction
import dev.odindeck.launcher.data.download.parseContentRangeTotalBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

internal data class DirectSafContext(
    val record: JellyfinOfflineDownloadRecord,
    val okHttpClient: OkHttpClient,
    val authHeader: String?,
    val destination: JellyfinDirectSafDestination,
    val freeSpaceBytesProvider: () -> Long,
    val onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
)

private data class DirectSafAttemptState(
    val parentDocId: String,
    val existingUri: String?,
    val existingName: String?,
    val existingBytes: Long,
    val hasRetriedFromZero: Boolean,
)

internal class JellyfinDirectSafDownloader(
    private val store: JellyfinOfflineStore,
    private val safHelper: SafDirectoryHelper,
    private val activeSafDocumentUris: ConcurrentHashMap<String, String>,
    private val copyStreamLoop: suspend (
        input: InputStream,
        output: OutputStream,
        startBytes: Long,
        totalBytes: Long,
        downloadId: String,
        onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
        syncStorage: (() -> Unit)?,
    ) -> Long,
) {
    suspend fun execute(ctx: DirectSafContext): Result<JellyfinOfflineDownloadRecord> {
        var currentSafUri: String? = null
        var existingBytes = 0L
        return try {
            val parentDocId =
                safHelper.findOrCreateSubfolderPath(ctx.destination.treeUri, ctx.destination.subFolderPath)
                    ?: error("Could not resolve destination folder in selected SAF storage.")
            val existingEntry = findExistingSafEntry(ctx.record, ctx.destination, parentDocId)
            existingBytes = existingEntry?.sizeBytes?.coerceAtLeast(0L) ?: 0L
            if (existingEntry != null) {
                currentSafUri = existingEntry.uri
                activeSafDocumentUris[ctx.record.id] = existingEntry.uri
            }

            if (!hasEnoughSpaceForInitialCheck(ctx, existingBytes)) {
                val message = "Not enough storage space on selected Local Video Folder to download ${ctx.record.title}."
                store.updateDownloadStatus(ctx.record.id, JellyfinOfflineDownloadStatus.FAILED, errorMessage = message)
                return Result.failure(IllegalStateException(message))
            }

            store.updateDownloadStatus(
                id = ctx.record.id,
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                documentUri = currentSafUri,
                bytesDownloaded = existingBytes,
            )

            val state =
                DirectSafAttemptState(
                    parentDocId = parentDocId,
                    existingUri = currentSafUri,
                    existingName = existingEntry?.name,
                    existingBytes = existingBytes,
                    hasRetriedFromZero = false,
                )
            val completed =
                executeAttempt(ctx, state) { uri ->
                    currentSafUri = uri
                    activeSafDocumentUris[ctx.record.id] = uri
                }
            Result.success(completed)
        } catch (ce: CancellationException) {
            cleanupOnCancellation(ctx.record.id, currentSafUri)
            throw ce
        } catch (err: Exception) {
            handleFailure(ctx.record.id, currentSafUri, existingBytes, err)
            Result.failure(err)
        } finally {
            activeSafDocumentUris.remove(ctx.record.id)
        }
    }

    private fun findExistingSafEntry(
        record: JellyfinOfflineDownloadRecord,
        destination: JellyfinDirectSafDestination,
        parentDocId: String,
    ): SafEntry? {
        if (record.documentUri.isNullOrBlank()) return null
        return safHelper.listChildren(destination.treeUri, parentDocId).firstOrNull { entry ->
            !entry.isDirectory &&
                (entry.uri == record.documentUri || entry.name.equals(record.fileName, ignoreCase = true))
        }
    }

    private fun hasEnoughSpaceForInitialCheck(
        ctx: DirectSafContext,
        existingBytes: Long,
    ): Boolean {
        val estimatedNeeded =
            (ctx.record.totalBytes - existingBytes).coerceAtLeast(JellyfinDownloadEngine.MIN_FREE_SPACE_BUFFER_BYTES)
        val availableBytes = runCatchingCancellable { ctx.freeSpaceBytesProvider() }.getOrDefault(Long.MAX_VALUE)
        return availableBytes >= estimatedNeeded
    }

    private suspend fun cleanupOnCancellation(
        downloadId: String,
        currentSafUri: String?,
    ) {
        withContext(NonCancellable) {
            val currentStatus = store.getDownload(downloadId)?.status
            if (currentStatus == JellyfinOfflineDownloadStatus.CANCELLED && currentSafUri != null) {
                safHelper.deleteDocument(currentSafUri)
            }
        }
    }

    private suspend fun handleFailure(
        downloadId: String,
        currentSafUri: String?,
        existingBytes: Long,
        err: Exception,
    ) {
        val msg = ErrorUnwrapper.unwrap(err).message
        val targetStatus =
            if (isTransientJellyfinDownloadError(err)) {
                JellyfinOfflineDownloadStatus.QUEUED
            } else {
                JellyfinOfflineDownloadStatus.FAILED
            }
        val persistedBytes = store.getDownload(downloadId)?.bytesDownloaded ?: existingBytes
        val shouldDeleteSaf =
            currentSafUri != null &&
                (targetStatus == JellyfinOfflineDownloadStatus.FAILED || (existingBytes == 0L && persistedBytes == 0L))
        if (shouldDeleteSaf) {
            safHelper.deleteDocument(currentSafUri)
        }
        store.updateDownloadStatus(
            id = downloadId,
            status = targetStatus,
            bytesDownloaded = if (shouldDeleteSaf) 0L else persistedBytes,
            errorMessage = msg,
            clearDocumentUri = shouldDeleteSaf,
        )
    }

    private suspend fun executeAttempt(
        ctx: DirectSafContext,
        state: DirectSafAttemptState,
        onSafUriResolved: (String) -> Unit,
    ): JellyfinOfflineDownloadRecord {
        val request = buildJellyfinDownloadRequest(ctx.record, state.existingBytes, ctx.authHeader)
        var restartFromZero = false
        val completed =
            ctx.okHttpClient.newCall(request).execute().use { response ->
                if (response.code == JellyfinDownloadEngine.HTTP_RANGE_NOT_SATISFIABLE) {
                    val outcome = handleRangeNotSatisfiable(ctx.record, response, state)
                    restartFromZero = outcome == null
                    outcome
                } else {
                    handleSuccessResponse(ctx, response, state, onSafUriResolved)
                }
            }
        if (completed != null) return completed
        check(restartFromZero) { "Unexpected empty direct-to-SAF download outcome." }
        return executeAttempt(
            ctx = ctx,
            state =
                state.copy(
                    existingUri = null,
                    existingName = null,
                    existingBytes = 0L,
                    hasRetriedFromZero = true,
                ),
            onSafUriResolved = onSafUriResolved,
        )
    }

    private suspend fun handleRangeNotSatisfiable(
        record: JellyfinOfflineDownloadRecord,
        response: Response,
        state: DirectSafAttemptState,
    ): JellyfinOfflineDownloadRecord? {
        val serverTotal = parseContentRangeTotalBytes(response.header("Content-Range"))
        return when (decideRangeNotSatisfiableAction(state.existingBytes, serverTotal, state.hasRetriedFromZero)) {
            Range416Action.FINALIZE_COMPLETE -> {
                val finalUri = state.existingUri ?: error("Missing SAF document URI for completed download.")
                finalizeDirectSafDownload(record, finalUri, state.existingBytes)
            }
            Range416Action.RESTART_FROM_ZERO -> {
                if (!state.existingUri.isNullOrBlank()) {
                    safHelper.deleteDocument(state.existingUri)
                }
                store.updateDownloadStatus(
                    id = record.id,
                    status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                    bytesDownloaded = 0L,
                    clearDocumentUri = true,
                )
                null
            }
            Range416Action.FAIL ->
                throw JellyfinHttpException(response.code, "Jellyfin download range mismatch (416).")
        }
    }

    private suspend fun handleSuccessResponse(
        ctx: DirectSafContext,
        response: Response,
        state: DirectSafAttemptState,
        onSafUriResolved: (String) -> Unit,
    ): JellyfinOfflineDownloadRecord {
        validateJellyfinHttpStatus(response.code, response.isSuccessful)
        val isAppend = response.code == 206 && state.existingBytes > 0L && !state.existingUri.isNullOrBlank()
        val body = checkNotNull(response.body) { "Jellyfin returned an empty download body." }
        val effectiveRecord = resolveEffectiveJellyfinRecord(ctx.record, response)
        val startBytes = if (isAppend) state.existingBytes else 0L
        val totalBytes =
            resolveJellyfinTotalBytes(isAppend, state.existingBytes, body.contentLength(), effectiveRecord.totalBytes)

        ensureSpaceForRemainingBytes(ctx.freeSpaceBytesProvider, totalBytes, startBytes, effectiveRecord.title)

        val (targetSafUri, canReuseExisting) =
            resolveTargetSafDocument(ctx.destination, state, effectiveRecord, isAppend)
        onSafUriResolved(targetSafUri)
        store.updateDownloadStatus(
            id = effectiveRecord.id,
            status = JellyfinOfflineDownloadStatus.DOWNLOADING,
            documentUri = targetSafUri,
            bytesDownloaded = startBytes,
            totalBytes = totalBytes,
        )

        val openMode = if (canReuseExisting) "wa" else "w"
        val downloaded =
            streamResponseBodyToSaf(
                body = body,
                documentUriString = targetSafUri,
                openMode = openMode,
                startBytes = startBytes,
                totalBytes = totalBytes,
                record = effectiveRecord,
                onProgress = ctx.onProgress,
            )
        return finalizeDirectSafDownload(effectiveRecord, targetSafUri, downloaded)
    }

    private fun ensureSpaceForRemainingBytes(
        freeSpaceBytesProvider: () -> Long,
        totalBytes: Long,
        startBytes: Long,
        title: String,
    ) {
        if (totalBytes <= startBytes) return
        val neededBytes = (totalBytes - startBytes) + JellyfinDownloadEngine.MIN_FREE_SPACE_BUFFER_BYTES
        val availableBytes = runCatchingCancellable { freeSpaceBytesProvider() }.getOrDefault(Long.MAX_VALUE)
        if (availableBytes < neededBytes) {
            error("Not enough storage space on selected Local Video Folder to download $title.")
        }
    }

    private fun resolveTargetSafDocument(
        destination: JellyfinDirectSafDestination,
        state: DirectSafAttemptState,
        effectiveRecord: JellyfinOfflineDownloadRecord,
        isAppend: Boolean,
    ): Pair<String, Boolean> {
        val existingUri = state.existingUri
        val nameMatches =
            state.existingName == null || state.existingName.equals(effectiveRecord.fileName, ignoreCase = true)
        if (isAppend && !existingUri.isNullOrBlank() && nameMatches) {
            return existingUri to true
        }
        if (!existingUri.isNullOrBlank()) {
            safHelper.deleteDocument(existingUri)
        }
        val created =
            safHelper.openOrCreateChildDocument(
                treeUri = destination.treeUri,
                parentDocumentId = state.parentDocId,
                fileName = effectiveRecord.fileName,
                mimeType = "video/*",
                reuseExisting = false,
            ) ?: error("Could not create '${effectiveRecord.fileName}' in selected SAF folder.")
        return created.uri to false
    }

    private suspend fun streamResponseBodyToSaf(
        body: ResponseBody,
        documentUriString: String,
        openMode: String,
        startBytes: Long,
        totalBytes: Long,
        record: JellyfinOfflineDownloadRecord,
        onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
    ): Long =
        body.byteStream().use { input ->
            val uri = Uri.parse(documentUriString)
            val pfd = safHelper.openFileDescriptor(uri, openMode)
            val hasValidPfd = pfd != null && runCatching { pfd.fileDescriptor?.valid() == true }.getOrDefault(false)
            if (hasValidPfd) {
                streamWithPfd(input, checkNotNull(pfd), startBytes, totalBytes, record.id, onProgress)
            } else {
                streamWithOutputStream(input, uri, openMode, startBytes, totalBytes, record, onProgress)
            }
        }

    private suspend fun streamWithPfd(
        input: InputStream,
        pfd: ParcelFileDescriptor,
        startBytes: Long,
        totalBytes: Long,
        downloadId: String,
        onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
    ): Long {
        val syncStorage = { runCatching { pfd.fileDescriptor.sync() }.let {} }
        return BufferedOutputStream(
            ParcelFileDescriptor.AutoCloseOutputStream(pfd),
            JellyfinDownloadEngine.SAF_WRITE_BUFFER_BYTES,
        ).use { output ->
            val copied = copyStreamLoop(input, output, startBytes, totalBytes, downloadId, onProgress, syncStorage)
            output.flush()
            syncStorage()
            copied
        }
    }

    private suspend fun streamWithOutputStream(
        input: InputStream,
        uri: Uri,
        openMode: String,
        startBytes: Long,
        totalBytes: Long,
        record: JellyfinOfflineDownloadRecord,
        onProgress: ((JellyfinDownloadProgressUpdate) -> Unit)?,
    ): Long {
        val rawOutput =
            safHelper.openOutputStream(uri, openMode)
                ?: error("Failed opening SAF output stream for '${record.fileName}'.")
        return BufferedOutputStream(rawOutput, JellyfinDownloadEngine.SAF_WRITE_BUFFER_BYTES).use { output ->
            val copied = copyStreamLoop(input, output, startBytes, totalBytes, record.id, onProgress, null)
            output.flush()
            copied
        }
    }

    private suspend fun finalizeDirectSafDownload(
        record: JellyfinOfflineDownloadRecord,
        documentUri: String,
        finalBytes: Long,
    ): JellyfinOfflineDownloadRecord {
        val updatedTotal = if (finalBytes > 0L) finalBytes else record.totalBytes
        val existing = store.getDownload(record.id) ?: record
        store.upsertDownload(
            existing.copy(
                fileName = record.fileName,
                status = JellyfinOfflineDownloadStatus.COMPLETED,
                errorMessage = null,
                documentUri = documentUri,
                bytesDownloaded = finalBytes,
                totalBytes = updatedTotal,
                speedBytesPerSec = 0L,
            ),
        )
        return store.getDownload(record.id)
            ?: record.copy(
                status = JellyfinOfflineDownloadStatus.COMPLETED,
                documentUri = documentUri,
                bytesDownloaded = finalBytes,
            )
    }
}
