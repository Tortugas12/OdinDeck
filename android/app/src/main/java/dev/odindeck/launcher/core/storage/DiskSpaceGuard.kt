package dev.odindeck.launcher.core.storage

import android.os.StatFs
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verifies available disk space before starting multi-GB ROM downloads or extractions,
 * enforcing a 15% extraction headroom margin.
 */
@Singleton
class DiskSpaceGuard
    @Inject
    constructor() {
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

        fun checkSpace(
            directory: File,
            expectedFileSizeBytes: Long,
            willExtractArchive: Boolean,
        ): StorageCheck {
            val available = availableBytes(directory)
            val multiplier = if (willExtractArchive) EXTRACTION_MULTIPLIER else DIRECT_MULTIPLIER
            val required = (expectedFileSizeBytes * multiplier).toLong().coerceAtLeast(MIN_FREE_BUFFER_BYTES)
            return StorageCheck(
                availableBytes = available,
                requiredBytes = required,
                hasEnoughSpace = available >= required,
            )
        }

        companion object {
            private const val DIRECT_MULTIPLIER = 1.15
            private const val EXTRACTION_MULTIPLIER = 2.15
            private const val MIN_FREE_BUFFER_BYTES = 64L * 1024L * 1024L
        }
    }
