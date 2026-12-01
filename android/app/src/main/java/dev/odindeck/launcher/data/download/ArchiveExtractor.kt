package dev.odindeck.launcher.data.download

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.BufferedInputStream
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
 * zip-slip path-traversal validation.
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
        ): List<File> {
            if (!destinationDir.exists()) {
                destinationDir.mkdirs()
            }
            val lower = archiveFile.name.lowercase()
            return when {
                lower.endsWith(".zip") -> extractZip(archiveFile, destinationDir)
                lower.endsWith(".7z") -> extractSevenZ(archiveFile, destinationDir)
                else -> listOf(archiveFile)
            }
        }

        private fun extractZip(
            archiveFile: File,
            destinationDir: File,
        ): List<File> {
            val extracted = mutableListOf<File>()
            val destCanonical = destinationDir.canonicalPath + File.separator
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    writeZipEntry(zis, entry, destinationDir, destCanonical)?.let(extracted::add)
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
        ): File? {
            val outFile = validateEntryPath(destinationDir, destCanonical, entry.name)
            if (entry.isDirectory) {
                outFile.mkdirs()
                return null
            }
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos -> zis.copyTo(fos, bufferSize = BUFFER_SIZE) }
            return outFile
        }

        private fun extractSevenZ(
            archiveFile: File,
            destinationDir: File,
        ): List<File> {
            val extracted = mutableListOf<File>()
            val destCanonical = destinationDir.canonicalPath + File.separator
            val buffer = ByteArray(BUFFER_SIZE)
            SevenZFile.builder().setFile(archiveFile).get().use { sevenZ ->
                var entry = sevenZ.nextEntry
                while (entry != null) {
                    writeSevenZEntry(sevenZ, entry, destinationDir, destCanonical, buffer)?.let(extracted::add)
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
            buffer: ByteArray,
        ): File? {
            val outFile = validateEntryPath(destinationDir, destCanonical, entry.name)
            if (entry.isDirectory) {
                outFile.mkdirs()
                return null
            }
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                var read = sevenZ.read(buffer)
                while (read > 0) {
                    fos.write(buffer, 0, read)
                    read = sevenZ.read(buffer)
                }
            }
            return outFile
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
        }
    }
