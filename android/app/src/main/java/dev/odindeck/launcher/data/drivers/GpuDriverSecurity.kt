package dev.odindeck.launcher.data.drivers

import java.io.File
import java.util.zip.ZipInputStream

internal const val MAX_DRIVER_ZIP_BYTES = 150L * 1024L * 1024L
private const val ZIP_STREAM_BUFFER_BYTES = 8 * 1024
private val UNSAFE_FILENAME_CHARS = Regex("[^A-Za-z0-9._-]")
private val SHELL_METACHARS = setOf('\'', '"', ';', '$', '`', '|', '&')
private val DEFAULT_SAFE_DRIVER_ROOTS = listOf("/storage/", "/sdcard/")

internal fun sanitizeDriverFileName(
    raw: String,
    fallback: String = "driver.zip",
): String {
    val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = leaf.replace(UNSAFE_FILENAME_CHARS, "_").trimStart('.')
    return cleaned.ifBlank { fallback }
}

internal fun resolveSafeChildFile(
    parentDir: File,
    fileName: String,
): File {
    val safeName = sanitizeDriverFileName(fileName)
    val candidate = File(parentDir, safeName)
    val parentPrefix = parentDir.canonicalPath + File.separator
    if (!candidate.canonicalPath.startsWith(parentPrefix)) {
        throw SecurityException("Unsafe driver child path: $fileName")
    }
    return candidate
}

internal fun isSafeDriverTargetPath(
    path: String,
    allowedRoots: List<String> = DEFAULT_SAFE_DRIVER_ROOTS,
): Boolean {
    if (path.isBlank() || path.contains("..")) return false
    if (path.any { it.code < 0x20 || it.code == 0x7F || it in SHELL_METACHARS }) return false
    val canonical =
        runCatching { File(path).canonicalPath }
            .getOrNull()
            ?.replace('\\', '/')
            ?.let { normalized ->
                if (path.startsWith("/") && normalized.drop(1).startsWith(":/")) {
                    normalized.substring(2)
                } else {
                    normalized
                }
            } ?: return false
    return allowedRoots.any { root -> canonical.startsWith(root) }
}

internal fun extractZipBounded(
    zipFile: File,
    destDir: File,
    maxTotalBytes: Long = MAX_DRIVER_ZIP_BYTES,
): List<Pair<String, File>> {
    val destPrefix = destDir.canonicalPath + File.separator
    val extracted = mutableListOf<Pair<String, File>>()
    val buffer = ByteArray(ZIP_STREAM_BUFFER_BYTES)
    var totalBytes = 0L

    ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            val normalized = validateZipEntryPath(entry.name, extracted)
            if (!entry.isDirectory && normalized.isNotBlank()) {
                val outFile = resolveSafeZipOutFile(destDir, destPrefix, normalized, entry.name, extracted)
                outFile.parentFile?.mkdirs()
                totalBytes = streamEntryBounded(zis, outFile, buffer, totalBytes, maxTotalBytes, extracted)
                extracted += normalized to outFile
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return extracted
}

private fun validateZipEntryPath(
    rawName: String,
    extracted: List<Pair<String, File>>,
): String {
    val normalized = rawName.replace('\\', '/')
    if (normalized.startsWith("/") || normalized.split('/').any { it == ".." }) {
        cleanupExtracted(extracted)
        throw SecurityException("Zip-slip entry rejected: $rawName")
    }
    return normalized
}

private fun resolveSafeZipOutFile(
    destDir: File,
    destPrefix: String,
    normalized: String,
    rawName: String,
    extracted: List<Pair<String, File>>,
): File {
    val outFile = File(destDir, normalized)
    if (!outFile.canonicalPath.startsWith(destPrefix)) {
        cleanupExtracted(extracted)
        throw SecurityException("Zip entry escapes destination: $rawName")
    }
    return outFile
}

private fun streamEntryBounded(
    zis: ZipInputStream,
    outFile: File,
    buffer: ByteArray,
    initialTotalBytes: Long,
    maxTotalBytes: Long,
    extracted: List<Pair<String, File>>,
): Long {
    var totalBytes = initialTotalBytes
    var exceededLimit = false
    outFile.outputStream().use { out ->
        var read = zis.read(buffer)
        while (read != -1 && !exceededLimit) {
            totalBytes += read
            if (totalBytes > maxTotalBytes) {
                exceededLimit = true
            } else {
                out.write(buffer, 0, read)
                read = zis.read(buffer)
            }
        }
    }
    if (exceededLimit) {
        outFile.delete()
        cleanupExtracted(extracted)
        error("Driver zip exceeds 150 MB safety limit")
    }
    return totalBytes
}

private fun cleanupExtracted(extracted: List<Pair<String, File>>) {
    extracted.forEach { (_, file) -> file.delete() }
}
