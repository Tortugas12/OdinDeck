package dev.odindeck.launcher

import dev.odindeck.launcher.data.drivers.extractZipBounded
import dev.odindeck.launcher.data.drivers.isSafeDriverTargetPath
import dev.odindeck.launcher.data.drivers.resolveSafeChildFile
import dev.odindeck.launcher.data.drivers.sanitizeDriverFileName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Rev44SecurityHardeningTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `sanitizeDriverFileName and resolveSafeChildFile prevent directory traversal`() {
        assertEquals("evil.zip", sanitizeDriverFileName("../../evil.zip"))
        assertEquals("driver.zip", sanitizeDriverFileName("../../.."))
        assertEquals("hidden.zip", sanitizeDriverFileName("...hidden.zip"))

        val parentDir = File(tempDir, "gpu_driver_dl").apply { mkdirs() }
        val resolved = resolveSafeChildFile(parentDir, "../../evil.zip")
        assertTrue(resolved.canonicalPath.startsWith(parentDir.canonicalPath + File.separator))
        assertEquals("evil.zip", resolved.name)
    }

    @Test
    fun `extractZipBounded rejects zip-slip entries`() {
        val zipFile = File(tempDir, "slip.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.so"))
            zos.write(ByteArray(32) { 1 })
            zos.closeEntry()
        }
        val destDir = File(tempDir, "out_slip").apply { mkdirs() }

        assertThrows(SecurityException::class.java) {
            extractZipBounded(zipFile, destDir)
        }
        assertFalse(File(tempDir, "evil.so").exists())
    }

    @Test
    fun `extractZipBounded rejects archives exceeding maxTotalBytes`() {
        val zipFile = File(tempDir, "bomb.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("libvulkan_turnip.so"))
            zos.write(ByteArray(2048) { 0x5A })
            zos.closeEntry()
        }
        val destDir = File(tempDir, "out_bomb").apply { mkdirs() }

        val err =
            assertThrows(IllegalStateException::class.java) {
                extractZipBounded(zipFile, destDir, maxTotalBytes = 1024L)
            }
        assertTrue(err.message.orEmpty().contains("150 MB safety limit"))
        assertFalse(File(destDir, "libvulkan_turnip.so").exists())
    }

    @Test
    fun `extractZipBounded extracts valid driver archive within limit`() {
        val zipFile = File(tempDir, "valid.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("meta.json"))
            zos.write("""{"name":"turnip"}""".toByteArray())
            zos.closeEntry()
        }
        val destDir = File(tempDir, "out_valid").apply { mkdirs() }

        val extracted = extractZipBounded(zipFile, destDir, maxTotalBytes = 4096L)
        assertEquals(1, extracted.size)
        assertEquals("meta.json", extracted.first().first)
        assertTrue(extracted.first().second.exists())
    }

    @Test
    fun `isSafeDriverTargetPath rejects traversal and shell injection`() {
        assertFalse(isSafeDriverTargetPath("/storage/emulated/0/Android/data/../../etc/passwd"))
        assertFalse(isSafeDriverTargetPath("/storage/emulated/0/Android/data/pkg; rm -rf /"))
        assertFalse(isSafeDriverTargetPath("/storage/emulated/0/Android/data/\$(id)/driver"))
        assertFalse(isSafeDriverTargetPath("/data/system/users"))
        assertTrue(
            isSafeDriverTargetPath(
                "/storage/emulated/0/Android/data/org.yuzu.yuzu_emu/files/gpu_drivers/turnip_v25",
            ),
        )
    }

    @Test
    fun `SecretStore source does not contain plaintext odindeck_secure_fallback`() {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/launcher/core/storage/SecretStore.kt"),
                File("android/app/src/main/java/dev/odindeck/launcher/core/storage/SecretStore.kt"),
            )
        val sourceFile = candidates.firstOrNull { it.exists() } ?: error("SecretStore.kt not found")
        val content = sourceFile.readText()
        assertFalse(content.contains("odindeck_secure_fallback"))
        assertFalse(content.contains("getSharedPreferences("))
    }
}
