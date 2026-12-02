package dev.odindeck.launcher.core.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.system.Os
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verifies available disk space before starting multi-GB ROM downloads or extractions,
 * enforcing a 15% extraction headroom margin on both internal storage and external SAF volumes.
 */
@Singleton
class DiskSpaceGuard
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        data class StorageCheck(
            val availableBytes: Long,
            val requiredBytes: Long,
            val hasEnoughSpace: Boolean,
        )

        fun availableBytes(directory: File): Long {
            val target =
                generateSequence(directory) { it.parentFile }
                    .firstOrNull { it.exists() } ?: return 0L
            return runCatching {
                StatFs(target.absolutePath).availableBytes
            }.getOrDefault(0L)
        }

        fun availableBytesForSafTree(
            treeUri: Uri,
            fallbackDir: File? = null,
        ): Long {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val volumeBytes = docId?.let { resolveVolumeAvailableBytes(it) } ?: 0L
            if (volumeBytes > 0L) return volumeBytes

            val statvfsBytes = docId?.let { resolveViaFstatvfs(treeUri, it) } ?: 0L
            if (statvfsBytes > 0L) return statvfsBytes

            return fallbackDir?.let { availableBytes(it) } ?: 0L
        }

        fun checkSpace(
            directory: File,
            expectedFileSizeBytes: Long,
            willExtractArchive: Boolean,
        ): StorageCheck =
            checkSpaceForAvailableBytes(
                availableBytes = availableBytes(directory),
                expectedFileSizeBytes = expectedFileSizeBytes,
                willExtractArchive = willExtractArchive,
            )

        fun checkSpaceForSafTree(
            treeUri: Uri,
            expectedFileSizeBytes: Long,
            willExtractArchive: Boolean,
            fallbackDir: File? = null,
        ): StorageCheck =
            checkSpaceForAvailableBytes(
                availableBytes = availableBytesForSafTree(treeUri, fallbackDir),
                expectedFileSizeBytes = expectedFileSizeBytes,
                willExtractArchive = willExtractArchive,
            )

        private fun resolveVolumeAvailableBytes(docId: String): Long {
            val volumeId = docId.substringBefore(':', "").trim()
            if (volumeId.isEmpty()) return 0L

            val volumeDir =
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val storageManager = context.getSystemService(StorageManager::class.java)
                        if (volumeId.equals(PRIMARY_VOLUME_ID, ignoreCase = true)) {
                            storageManager?.primaryStorageVolume?.directory
                        } else {
                            storageManager
                                ?.storageVolumes
                                ?.firstOrNull { it.uuid.equals(volumeId, ignoreCase = true) }
                                ?.directory
                        }
                    } else if (volumeId.equals(PRIMARY_VOLUME_ID, ignoreCase = true)) {
                        context.getExternalFilesDir(null)
                    } else {
                        context
                            .getExternalFilesDirs(null)
                            .firstOrNull { it != null && it.absolutePath.contains(volumeId, ignoreCase = true) }
                    }
                }.getOrNull()

            return volumeDir?.let { availableBytes(it) } ?: 0L
        }

        private fun resolveViaFstatvfs(
            treeUri: Uri,
            docId: String,
        ): Long =
            runCatching {
                val treeDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                context.contentResolver.openFileDescriptor(treeDocUri, "r")?.use { pfd ->
                    val stat = Os.fstatvfs(pfd.fileDescriptor)
                    stat.f_bavail * stat.f_frsize
                } ?: 0L
            }.getOrDefault(0L)

        companion object {
            private const val PRIMARY_VOLUME_ID = "primary"
            private const val DIRECT_MULTIPLIER = 1.15
            private const val EXTRACTION_MULTIPLIER = 2.15
            private const val MIN_FREE_BUFFER_BYTES = 64L * 1024L * 1024L

            fun checkSpaceForAvailableBytes(
                availableBytes: Long,
                expectedFileSizeBytes: Long,
                willExtractArchive: Boolean,
            ): StorageCheck {
                val safeAvailable = availableBytes.coerceAtLeast(0L)
                val safeExpected = expectedFileSizeBytes.coerceAtLeast(0L)
                val multiplier = if (willExtractArchive) EXTRACTION_MULTIPLIER else DIRECT_MULTIPLIER
                val required = (safeExpected * multiplier).toLong().coerceAtLeast(MIN_FREE_BUFFER_BYTES)
                return StorageCheck(
                    availableBytes = safeAvailable,
                    requiredBytes = required,
                    hasEnoughSpace = safeAvailable >= required,
                )
            }
        }
    }
