package dev.odindeck.launcher

import android.content.SharedPreferences
import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.EncryptedSecretStore
import dev.odindeck.launcher.data.download.ArchiveExtractor
import dev.odindeck.launcher.data.download.Range416Action
import dev.odindeck.launcher.data.download.checkArchiveLimits
import dev.odindeck.launcher.data.download.decideRangeNotSatisfiableAction
import dev.odindeck.launcher.data.download.parseContentRangeTotalBytes
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinHttpException
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.data.jellyfin.offline.MAX_JELLYFIN_TRANSIENT_RETRIES
import dev.odindeck.launcher.data.jellyfin.offline.copyPartFileAndCleanup
import dev.odindeck.launcher.data.jellyfin.offline.isTransientJellyfinDownloadError
import dev.odindeck.launcher.data.jellyfin.offline.shouldRescheduleJellyfinDownloadJob
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class Rev90AuditRemediationTest {
    @Test
    fun `tls permissive trust is scoped strictly to LAN local and Tailscale hosts`() {
        assertTrue(TlsHelper.shouldTrustSelfSignedPeer("192.168.1.42"))
        assertTrue(TlsHelper.shouldTrustSelfSignedPeer("10.0.0.5"))
        assertTrue(TlsHelper.shouldTrustSelfSignedPeer("100.80.12.34"))
        assertTrue(TlsHelper.shouldTrustSelfSignedPeer("nas.local"))
        assertTrue(TlsHelper.shouldTrustSelfSignedPeer("localhost"))

        assertFalse(TlsHelper.shouldTrustSelfSignedPeer("example.com"))
        assertFalse(TlsHelper.shouldTrustSelfSignedPeer("api.github.com"))
        assertFalse(TlsHelper.shouldTrustSelfSignedPeer(""))
        assertFalse(TlsHelper.shouldTrustSelfSignedPeer(null))
    }

    @Test
    fun `tls redirect guard blocks HTTPS redirects from LAN to non-LAN hosts`() {
        assertTrue(
            TlsHelper.isDisallowedLanRedirect(
                fromHost = "192.168.1.10",
                toScheme = "https",
                toHost = "evil.example.com",
            ),
        )
        assertFalse(
            TlsHelper.isDisallowedLanRedirect(
                fromHost = "192.168.1.10",
                toScheme = "https",
                toHost = "192.168.1.20",
            ),
        )
        assertFalse(
            TlsHelper.isDisallowedLanRedirect(
                fromHost = "192.168.1.10",
                toScheme = "http",
                toHost = "public.example.com",
            ),
        )
    }

    @Test
    fun `jellyfin 416 handling finalizes only when byte count matches server total and retries once otherwise`() {
        val exactTotal = parseContentRangeTotalBytes("bytes */1024")
        assertEquals(1024L, exactTotal)
        assertEquals(
            Range416Action.FINALIZE_COMPLETE,
            decideRangeNotSatisfiableAction(existingOffset = 1024L, serverTotalBytes = exactTotal, hasRetriedFromZero = false),
        )
        assertEquals(
            Range416Action.RESTART_FROM_ZERO,
            decideRangeNotSatisfiableAction(existingOffset = 512L, serverTotalBytes = exactTotal, hasRetriedFromZero = false),
        )
        assertEquals(
            Range416Action.FAIL,
            decideRangeNotSatisfiableAction(existingOffset = 512L, serverTotalBytes = exactTotal, hasRetriedFromZero = true),
        )
    }

    @Test
    fun `transient jellyfin errors reschedule within bounded retry limit`() {
        assertTrue(isTransientJellyfinDownloadError(SocketTimeoutException("timeout")))
        assertTrue(isTransientJellyfinDownloadError(IOException("reset")))
        assertTrue(isTransientJellyfinDownloadError(JellyfinHttpException(503, "unavailable")))
        assertTrue(isTransientJellyfinDownloadError(JellyfinHttpException(429, "rate limited")))

        assertFalse(isTransientJellyfinDownloadError(JellyfinHttpException(401, "unauthorized")))
        assertFalse(isTransientJellyfinDownloadError(JellyfinHttpException(403, "forbidden")))
        assertFalse(isTransientJellyfinDownloadError(JellyfinHttpException(404, "not found")))
        assertFalse(isTransientJellyfinDownloadError(JellyfinHttpException(416, "range")))
        assertFalse(isTransientJellyfinDownloadError(SSLHandshakeException("untrusted")))

        assertTrue(
            shouldRescheduleJellyfinDownloadJob(
                isFailure = true,
                currentStatus = JellyfinOfflineDownloadStatus.QUEUED,
                attemptCount = 0,
            ),
        )
        assertFalse(
            shouldRescheduleJellyfinDownloadJob(
                isFailure = true,
                currentStatus = JellyfinOfflineDownloadStatus.QUEUED,
                attemptCount = MAX_JELLYFIN_TRANSIENT_RETRIES,
            ),
        )
        assertFalse(
            shouldRescheduleJellyfinDownloadJob(
                isFailure = true,
                currentStatus = JellyfinOfflineDownloadStatus.FAILED,
                attemptCount = 0,
            ),
        )
    }

    @Test
    fun `copyPartFileAndCleanup removes source part file after verified copy`(
        @TempDir tempDir: File,
    ) {
        val partFile = File(tempDir, "movie.mkv.part").apply { writeText("0123456789abcdef") }
        val targetFile = File(tempDir, "final/movie.mkv").apply { parentFile?.mkdirs() }

        assertTrue(copyPartFileAndCleanup(partFile, targetFile))
        assertTrue(targetFile.exists())
        assertEquals("0123456789abcdef", targetFile.readText())
        assertFalse(partFile.exists())
    }

    @Test
    fun `secret store retries once without deleting encrypted prefs on keystore glitch`() {
        val deletedNames = mutableListOf<String>()
        var attempts = 0
        val store =
            EncryptedSecretStore(
                prefsFactory = {
                    attempts += 1
                    error("Keystore temporarily unavailable")
                },
                deletePrefs = { name -> deletedNames.add(name) },
            )

        store.put("token", "abc")
        assertEquals("abc", store.get("token"))
        assertEquals(2, attempts)
        assertTrue(store.isUsingEphemeralFallback)
        assertFalse(deletedNames.contains("odindeck_secure_prefs"))
    }

    @Test
    fun `secret store succeeds on second attempt without deleting encrypted prefs`() {
        val deletedNames = mutableListOf<String>()
        var attempts = 0
        val fakePrefs = FakeSharedPreferences(mutableMapOf("k" to "v"))
        val store =
            EncryptedSecretStore(
                prefsFactory = {
                    attempts += 1
                    if (attempts == 1) error("transient")
                    fakePrefs
                },
                deletePrefs = { name -> deletedNames.add(name) },
            )

        assertEquals("v", store.get("k"))
        assertEquals(2, attempts)
        assertFalse(store.isUsingEphemeralFallback)
        assertFalse(deletedNames.contains("odindeck_secure_prefs"))
    }

    private class FakeSharedPreferences(
        private val data: MutableMap<String, String?>,
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(
            key: String?,
            defValue: String?,
        ): String? = data[key] ?: defValue

        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getInt(
            key: String?,
            defValue: Int,
        ): Int = defValue

        override fun getLong(
            key: String?,
            defValue: Long,
        ): Long = defValue

        override fun getFloat(
            key: String?,
            defValue: Float,
        ): Float = defValue

        override fun getBoolean(
            key: String?,
            defValue: Boolean,
        ): Boolean = defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException()

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    @Test
    fun `archive extractor enforces entry count size and compression ratio limits`() {
        checkArchiveLimits(entryCount = 10, totalBytesWritten = 1024L, archiveCompressedBytes = 512L)

        assertThrows(SecurityException::class.java) {
            checkArchiveLimits(
                entryCount = ArchiveExtractor.MAX_ARCHIVE_ENTRIES + 1,
                totalBytesWritten = 0L,
                archiveCompressedBytes = 100L,
            )
        }
        assertThrows(SecurityException::class.java) {
            checkArchiveLimits(
                entryCount = 1,
                totalBytesWritten = ArchiveExtractor.MAX_TOTAL_UNCOMPRESSED_BYTES + 1L,
                archiveCompressedBytes = 100_000_000L,
            )
        }
        assertThrows(SecurityException::class.java) {
            checkArchiveLimits(
                entryCount = 1,
                totalBytesWritten = ArchiveExtractor.RATIO_CHECK_MIN_BYTES + 1L,
                archiveCompressedBytes = 1_000L,
            )
        }
    }
}
