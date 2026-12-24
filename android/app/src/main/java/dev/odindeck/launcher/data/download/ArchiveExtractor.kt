package dev.odindeck.launcher.data.download

import kotlinx.coroutines.CancellationException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure JVM streaming archive extractor for .zip and .7z ROM archives with strict
 * zip-slip path-traversal validation and zip-bomb resource ceilings.
 */
@Singleton
class ArchiveExtractor
    @Inject
    constructor() {
        fun isSupportedArchive(fileName: String): Boolean {
            val lower = fileName.lowercase()
            return lower.endsWith(".zip") || lower.endsWith(".7z")
        }

        fun extract(
            archiveFile: File,
            destinationDir: File,
        ): List<File> =
            extract(archiveFile, destinationDir) {
                if (Thread.currentThread().isInterrupted) {
                    throw CancellationException("Archive extraction cancelled")
                }
            }

        fun extract(
            archiveFile: File,
            destinationDir: File,
            checkCancelled: () -> Unit,
        ): List<File> {
            checkCancelled()
            if (!destinationDir.exists()) {
                destinationDir.mkdirs()
            }
            val lower = archiveFile.name.lowercase()
            return when {
                lower.endsWith(".zip") -> extractZip(archiveFile, destinationDir, checkCancelled)
                lower.endsWith(".7z") -> extractSevenZ(archiveFile, destinationDir, checkCancelled)
                else -> listOf(archiveFile)
            }
        }

        private fun extractZip(
            archiveFile: File,
            destinationDir: File,
            checkCancelled: () -> Unit,
        ): List<File> {
            val extracted = mutableListOf<File>()
            val destCanonical = destinationDir.canonicalPath + File.separator
            val archiveBytes = archiveFile.length().coerceAtLeast(1L)
            var entryCount = 0
            var totalBytesWritten = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    checkCancelled()
                    entryCount += 1
                    checkArchiveLimits(entryCount, totalBytesWritten, archiveBytes)
                    val (file, written) =
                        writeZipEntry(
                            zis = zis,
                            entry = entry,
                            destinationDir = destinationDir,
                            destCanonical = destCanonical,
                            currentTotal = totalBytesWritten,
                            archiveBytes = archiveBytes,
                            buffer = buffer,
                            checkCancelled = checkCancelled,
                        )
                    totalBytesWritten = written
                    file?.let(extracted::add)
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            return extracted
        }

        private fun writeZipEntry(
            zis: ZipInputStream,
            entry: ZipEntry,
            destinationDir: File,
            destCanonical: String,
            currentTotal: Long,
            archiveBytes: Long,
            buffer: ByteArray,
            checkCancelled: () -> Unit,
        ): Pair<File?, Long> {
            val outFile = validateEntryPath(destinationDir, destCanonical, entry.name)
            if (entry.isDirectory) {
                outFile.mkdirs()
                return null to currentTotal
            }
            outFile.parentFile?.mkdirs()
            var total = currentTotal
            try {
                BufferedOutputStream(FileOutputStream(outFile), WRITE_BUFFER_SIZE).use { fos ->
                    var read = zis.read(buffer)
                    while (read > 0) {
                        checkCancelled()
                        total += read
                        checkArchiveLimits(entryCount = 0, totalBytesWritten = total, archiveCompressedBytes = archiveBytes)
                        fos.write(buffer, 0, read)
                        read = zis.read(buffer)
                    }
                    fos.flush()
                }
            } catch (e: SecurityException) {
                outFile.delete()
                throw e
            } catch (ce: CancellationException) {
                outFile.delete()
                throw ce
            }
            return outFile to total
        }

        private fun extractSevenZ(
            archiveFile: File,
            destinationDir: File,
            checkCancelled: () -> Unit,
        ): List<File> {
            val extracted = mutableListOf<File>()
            val destCanonical = destinationDir.canonicalPath + File.separator
            val archiveBytes = archiveFile.length().coerceAtLeast(1L)
            var entryCount = 0
            var totalBytesWritten = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            SevenZFile.builder().setFile(archiveFile).get().use { sevenZ ->
                var entry = sevenZ.nextEntry
                while (entry != null) {
                    checkCancelled()
                    entryCount += 1
                    checkArchiveLimits(entryCount, totalBytesWritten, archiveBytes)
                    val (file, written) =
                        writeSevenZEntry(
                            sevenZ = sevenZ,
                            entry = entry,
                            destinationDir = destinationDir,
                            destCanonical = destCanonical,
                            currentTotal = totalBytesWritten,
                            archiveBytes = archiveBytes,
                            buffer = buffer,
                            checkCancelled = checkCancelled,
                        )
                    totalBytesWritten = written
                    file?.let(extracted::add)
                    entry = sevenZ.nextEntry
                }
            }
            return extracted
        }

        private fun writeSevenZEntry(
            sevenZ: SevenZFile,
            entry: SevenZArchiveEntry,
            destinationDir: File,
            destCanonical: String,
            currentTotal: Long,
            archiveBytes: Long,
            buffer: ByteArray,
            checkCancelled: () -> Unit,
        ): Pair<File?, Long> {
            val outFile = validateEntryPath(destinationDir, destCanonical, entry.name)
            if (entry.isDirectory) {
                outFile.mkdirs()
                return null to currentTotal
            }
            outFile.parentFile?.mkdirs()
            var total = currentTotal
            try {
                BufferedOutputStream(FileOutputStream(outFile), WRITE_BUFFER_SIZE).use { fos ->
                    var read = sevenZ.read(buffer)
                    while (read > 0) {
                        checkCancelled()
                        total += read
                        checkArchiveLimits(entryCount = 0, totalBytesWritten = total, archiveCompressedBytes = archiveBytes)
                        fos.write(buffer, 0, read)
                        read = sevenZ.read(buffer)
                    }
                    fos.flush()
                }
            } catch (e: SecurityException) {
                outFile.delete()
                throw e
            } catch (ce: CancellationException) {
                outFile.delete()
                throw ce
            }
            return outFile to total
        }

        @Throws(SecurityException::class, IOException::class)
        private fun validateEntryPath(
            destinationDir: File,
            destCanonicalPrefix: String,
            entryName: String,
        ): File {
            val normalized = entryName.replace('\\', '/')
            val candidate = File(destinationDir, normalized)
            val candidateCanonical = candidate.canonicalPath
            if (!candidateCanonical.startsWith(destCanonicalPrefix) &&
                candidateCanonical != destinationDir.canonicalPath
            ) {
                throw SecurityException("Blocked zip-slip archive entry: $entryName")
            }
            return candidate
        }

        companion object {
            private const val BUFFER_SIZE = 64 * 1024
            private const val WRITE_BUFFER_SIZE = 256 * 1024
            const val MAX_ARCHIVE_ENTRIES = 10_000
            const val MAX_TOTAL_UNCOMPRESSED_BYTES = 16L * 1024L * 1024L * 1024L
            const val MAX_COMPRESSION_RATIO = 200.0
            const val RATIO_CHECK_MIN_BYTES = 10L * 1024L * 1024L
        }
    }

internal fun checkArchiveLimits(
    entryCount: Int,
    totalBytesWritten: Long,
    archiveCompressedBytes: Long,
    maxEntries: Int = ArchiveExtractor.MAX_ARCHIVE_ENTRIES,
    maxTotalBytes: Long = ArchiveExtractor.MAX_TOTAL_UNCOMPRESSED_BYTES,
    maxRatio: Double = ArchiveExtractor.MAX_COMPRESSION_RATIO,
) {
    val ratio =
        if (totalBytesWritten >= ArchiveExtractor.RATIO_CHECK_MIN_BYTES && archiveCompressedBytes > 0L) {
            totalBytesWritten.toDouble() / archiveCompressedBytes.toDouble()
        } else {
            0.0
        }
    val violation =
        when {
            entryCount > maxEntries -> "Blocked archive exceeding max entry count ($maxEntries)."
            totalBytesWritten > maxTotalBytes -> "Blocked archive exceeding max uncompressed size ($maxTotalBytes bytes)."
            ratio > maxRatio -> "Blocked archive with suspicious compression ratio (${ratio.toInt()}x > ${maxRatio.toInt()}x)."
            else -> null
        }
    if (violation != null) {
        throw SecurityException(violation)
    }
}
