package dev.odindeck.launcher.data.download

import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

internal const val HTTP_RANGE_NOT_SATISFIABLE = 416
internal const val ROM_STREAM_BUFFER_SIZE = 256 * 1024
internal const val ROM_SAF_WRITE_BUFFER_SIZE = 512 * 1024
internal const val ROM_SYNC_INTERVAL_BYTES = 16L * 1024L * 1024L
internal const val ROM_UI_PROGRESS_INTERVAL_MS = 500L
internal const val ROM_DB_PERSIST_INTERVAL_MS = 2_000L

internal enum class Range416Action {
    FINALIZE_COMPLETE,
    RESTART_FROM_ZERO,
    FAIL,
}

internal interface RomStreamProgressSink {
    fun onBytesTransferred(
        deltaBytes: Long,
        nowMs: Long,
    )

    suspend fun onPersistProgress(
        bytesWritten: Long,
        totalBytes: Long,
        bytesPerSec: Long,
        etag: String?,
        nowMs: Long,
    )

    fun onLiveProgressOnly(
        bytesWritten: Long,
        totalBytes: Long,
        bytesPerSec: Long,
    )
}

internal fun validateRomDownloadResponse(response: Response) {
    if (response.isSuccessful || response.code == 206) return
    val mapped = ErrorUnwrapper.mapHttpCode(response.code)
    if (mapped.isRetryable) {
        throw IOException(mapped.message)
    } else {
        error(mapped.message)
    }
}

internal suspend fun openSafOutputAndStream(
    safHelper: SafDirectoryHelper,
    documentUriString: String,
    openMode: String,
    fileName: String,
    input: InputStream,
    offset: Long,
    totalBytes: Long,
    etag: String?,
    progressSink: RomStreamProgressSink,
): Long {
    val uri = Uri.parse(documentUriString)
    val pfd = safHelper.openFileDescriptor(uri, openMode)
    val hasValidPfd = pfd != null && runCatching { pfd.fileDescriptor?.valid() == true }.getOrDefault(false)
    if (hasValidPfd) {
        val validPfd = checkNotNull(pfd)
        val syncStorage = { runCatching { validPfd.fileDescriptor.sync() }.let {} }
        return BufferedOutputStream(
            ParcelFileDescriptor.AutoCloseOutputStream(validPfd),
            ROM_SAF_WRITE_BUFFER_SIZE,
        ).use { stream ->
            streamToRomOutputStream(
                input = input,
                output = stream,
                offset = offset,
                totalBytes = totalBytes,
                etag = etag,
                progressSink = progressSink,
                syncStorage = syncStorage,
            )
        }
    }
    val output =
        safHelper.openOutputStream(uri, openMode)
            ?: error("Failed opening SAF output stream for '$fileName'.")
    return BufferedOutputStream(output, ROM_SAF_WRITE_BUFFER_SIZE).use { stream ->
        streamToRomOutputStream(
            input = input,
            output = stream,
            offset = offset,
            totalBytes = totalBytes,
            etag = etag,
            progressSink = progressSink,
        )
    }
}

internal suspend fun streamToRomOutputStream(
    input: InputStream,
    output: OutputStream,
    offset: Long,
    totalBytes: Long,
    etag: String?,
    progressSink: RomStreamProgressSink,
    syncStorage: () -> Unit = {},
): Long {
    val buffer = ByteArray(ROM_STREAM_BUFFER_SIZE)
    var bytesWritten = offset
    var bytesSinceLastSync = 0L
    var lastUiEmitTime = 0L
    var lastPersistTime = 0L
    val itemSpeedTracker = PerItemSpeedTracker()

    while (true) {
        currentCoroutineContext().ensureActive()
        val read = input.read(buffer)
        if (read == -1) break
        output.write(buffer, 0, read)
        bytesWritten += read
        bytesSinceLastSync += read
        if (bytesSinceLastSync >= ROM_SYNC_INTERVAL_BYTES) {
            output.flush()
            syncStorage()
            bytesSinceLastSync = 0L
        }

        val now = System.currentTimeMillis()
        progressSink.onBytesTransferred(read.toLong(), now)
        val itemBytesPerSec = itemSpeedTracker.onBytesTransferred(read.toLong(), now)
        val isComplete = totalBytes > 0L && bytesWritten >= totalBytes
        if (now - lastPersistTime >= ROM_DB_PERSIST_INTERVAL_MS || isComplete) {
            lastPersistTime = now
            lastUiEmitTime = now
            progressSink.onPersistProgress(bytesWritten, totalBytes, itemBytesPerSec, etag, now)
        } else if (now - lastUiEmitTime >= ROM_UI_PROGRESS_INTERVAL_MS) {
            lastUiEmitTime = now
            progressSink.onLiveProgressOnly(bytesWritten, totalBytes, itemBytesPerSec)
        }
    }
    output.flush()
    syncStorage()
    return bytesWritten
}

internal suspend fun streamToRomPartFile(
    input: InputStream,
    partFile: File,
    offset: Long,
    totalBytes: Long,
    etag: String?,
    progressSink: RomStreamProgressSink,
) {
    RandomAccessFile(partFile, "rw").use { raf ->
        raf.seek(offset)
        val buffer = ByteArray(ROM_STREAM_BUFFER_SIZE)
        var bytesWritten = offset
        var bytesSinceLastSync = 0L
        var lastUiEmitTime = 0L
        var lastPersistTime = 0L
        val itemSpeedTracker = PerItemSpeedTracker()

        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            raf.write(buffer, 0, read)
            bytesWritten += read
            bytesSinceLastSync += read
            if (bytesSinceLastSync >= ROM_SYNC_INTERVAL_BYTES) {
                runCatching { raf.fd.sync() }
                bytesSinceLastSync = 0L
            }

            val now = System.currentTimeMillis()
            progressSink.onBytesTransferred(read.toLong(), now)
            val itemBytesPerSec = itemSpeedTracker.onBytesTransferred(read.toLong(), now)
            val isComplete = totalBytes > 0L && bytesWritten >= totalBytes
            if (now - lastPersistTime >= ROM_DB_PERSIST_INTERVAL_MS || isComplete) {
                lastPersistTime = now
                lastUiEmitTime = now
                progressSink.onPersistProgress(bytesWritten, totalBytes, itemBytesPerSec, etag, now)
            } else if (now - lastUiEmitTime >= ROM_UI_PROGRESS_INTERVAL_MS) {
                lastUiEmitTime = now
                progressSink.onLiveProgressOnly(bytesWritten, totalBytes, itemBytesPerSec)
            }
        }
        runCatching { raf.fd.sync() }
    }
}

internal fun promoteRomPartFile(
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

internal fun cleanupRomStaging(partFile: File) {
    partFile.delete()
    val parent = partFile.parentFile
    if (parent != null && parent.parentFile?.name == "download_staging") {
        parent.deleteRecursively()
    }
}

internal fun shouldDeleteRomSafOnFailure(
    nextStatus: DownloadStatus,
    existingOffset: Long,
    bytesPersisted: Long,
): Boolean = nextStatus == DownloadStatus.FAILED || (existingOffset == 0L && bytesPersisted == 0L)

internal fun openOrCreateDirectSafRomEntry(
    safHelper: SafDirectoryHelper,
    task: DownloadTaskEntity,
    treeUri: Uri,
): SafEntry =
    safHelper.openOrCreateChildDocument(
        treeUri = treeUri,
        parentDocumentId =
            safHelper.findOrCreateCanonicalSubfolder(treeUri, task.platformSlug)
                ?: error("Could not resolve platform subfolder '${task.platformSlug}' in SAF ROM folder."),
        fileName = task.fileName,
        reuseExisting = true,
    ) ?: error("Could not open or create '${task.fileName}' in SAF ROM folder.")

internal fun hasEnoughDirectSafRomSpace(
    diskSpaceGuard: DiskSpaceGuard,
    task: DownloadTaskEntity,
    treeUri: Uri,
    existingOffset: Long,
): Boolean {
    if (task.totalBytes <= 0L) return true
    val remainingBytes = (task.totalBytes - existingOffset).coerceAtLeast(0L)
    return diskSpaceGuard.checkSpaceForSafTree(treeUri, remainingBytes, willExtractArchive = false).hasEnoughSpace
}

internal fun hasEnoughStagedRomSpace(
    diskSpaceGuard: DiskSpaceGuard,
    task: DownloadTaskEntity,
    partFile: File,
    targetFile: File,
    baseRomTreeUriStr: String?,
    isArchiveToExtract: Boolean,
): Boolean {
    if (task.totalBytes <= 0L) return true
    val existingOffset = if (partFile.exists()) partFile.length() else 0L
    val remainingBytes = (task.totalBytes - existingOffset).coerceAtLeast(0L)
    val stagingCheck =
        diskSpaceGuard.checkSpace(
            directory = targetFile.parentFile ?: targetFile,
            expectedFileSizeBytes = remainingBytes,
            willExtractArchive = isArchiveToExtract,
        )
    if (!stagingCheck.hasEnoughSpace) return false

    if (!baseRomTreeUriStr.isNullOrBlank()) {
        val safCheck =
            diskSpaceGuard.checkSpaceForSafTree(
                treeUri = Uri.parse(baseRomTreeUriStr),
                expectedFileSizeBytes = task.totalBytes,
                willExtractArchive = isArchiveToExtract,
            )
        if (!safCheck.hasEnoughSpace) return false
    }
    return true
}

internal suspend fun commitStagedRomToSafIfConfigured(
    safHelper: SafDirectoryHelper,
    platformSlug: String,
    primaryFile: File,
    extractDir: File?,
    extractedFileCount: Int,
    baseRomTreeUriStr: String?,
): String {
    if (baseRomTreeUriStr.isNullOrBlank()) {
        return primaryFile.absolutePath
    }
    val treeUri = Uri.parse(baseRomTreeUriStr)
    return runInterruptible {
        if (extractDir != null && extractedFileCount > 1) {
            safHelper
                .copyDirectoryToSaf(
                    treeUri = treeUri,
                    platformSlug = platformSlug,
                    gameFolderName = extractDir.name,
                    sourceDir = extractDir,
                    primaryFileName = primaryFile.name,
                ).getOrThrow()
        } else {
            safHelper
                .copyFileToSaf(
                    treeUri = treeUri,
                    subfolderName = platformSlug,
                    sourceFile = primaryFile,
                    targetFileName = primaryFile.name,
                ).getOrThrow()
        }
    }
}

internal suspend fun <T> executeRomUrlFailover(
    candidateUrls: List<String>,
    block: suspend (String) -> T,
): T {
    var lastError: IOException? = null
    for (url in candidateUrls) {
        try {
            return block(url)
        } catch (err: IOException) {
            lastError = err
        }
    }
    if (lastError != null) throw lastError else error("No download URL candidates available.")
}

internal fun resetTelemetryIfIdle(
    liveProgress: Map<String, DownloadProgress>,
    tracker: DownloadTelemetryTracker,
) {
    if (liveProgress.values.none { it.status == DownloadStatus.DOWNLOADING }) {
        tracker.onDownloadIdle(System.currentTimeMillis())
    }
}

internal fun buildDownloadRequest(
    url: String,
    etag: String?,
    offset: Long,
    authHeader: String?,
): Request {
    val builder = Request.Builder().url(url)
    if (!authHeader.isNullOrBlank()) {
        builder.header("Authorization", authHeader)
    }
    if (offset > 0L) {
        builder.header("Range", "bytes=$offset-")
        if (!etag.isNullOrBlank()) {
            builder.header("If-Range", etag)
        }
    }
    return builder.build()
}

internal fun resolveTotalBytes(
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

internal fun parseContentRangeTotalBytes(contentRangeHeader: String?): Long? {
    val raw = contentRangeHeader?.trim().orEmpty()
    if (!raw.startsWith("bytes ", ignoreCase = true)) return null
    val totalPart = raw.substringAfter('/', missingDelimiterValue = "").trim()
    if (totalPart.isEmpty() || totalPart == "*") return null
    return totalPart.toLongOrNull()?.takeIf { it > 0L }
}

internal fun decideRangeNotSatisfiableAction(
    existingOffset: Long,
    serverTotalBytes: Long?,
    hasRetriedFromZero: Boolean,
): Range416Action =
    when {
        serverTotalBytes != null && serverTotalBytes > 0L && existingOffset == serverTotalBytes ->
            Range416Action.FINALIZE_COMPLETE
        existingOffset > 0L && !hasRetriedFromZero ->
            Range416Action.RESTART_FROM_ZERO
        else ->
            Range416Action.FAIL
    }

internal suspend fun resetDownloadTaskOffsetAndEtag(
    downloadTaskDao: DownloadTaskDao,
    task: DownloadTaskEntity,
) {
    downloadTaskDao.updateProgress(
        taskId = task.taskId,
        bytesDownloaded = 0L,
        totalBytes = task.totalBytes,
        etag = null,
        status = DownloadStatus.DOWNLOADING.name,
        updatedAt = System.currentTimeMillis(),
    )
}

/**
 * Independent per-download speed tracker smoothed over a ~1s window so each active card
 * shows its own throughput rather than the aggregate DownloadTelemetryTracker speed.
 */
internal class PerItemSpeedTracker(
    private val sampleWindowMs: Long = PER_ITEM_SPEED_WINDOW_MS,
) {
    private var windowStartMs: Long = 0L
    private var windowBytes: Long = 0L
    private var lastSpeedBytesPerSec: Long = 0L

    fun onBytesTransferred(
        deltaBytes: Long,
        nowMs: Long,
    ): Long {
        if (deltaBytes <= 0L) return lastSpeedBytesPerSec
        if (windowStartMs == 0L) {
            windowStartMs = nowMs
        }
        windowBytes += deltaBytes
        val elapsedMs = nowMs - windowStartMs
        if (elapsedMs >= sampleWindowMs) {
            lastSpeedBytesPerSec = (windowBytes * 1_000L) / elapsedMs.coerceAtLeast(1L)
            windowStartMs = nowMs
            windowBytes = 0L
        }
        return lastSpeedBytesPerSec
    }

    companion object {
        const val PER_ITEM_SPEED_WINDOW_MS = 1_000L
    }
}
