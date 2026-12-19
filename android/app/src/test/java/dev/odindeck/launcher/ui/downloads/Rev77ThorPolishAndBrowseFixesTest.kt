package dev.odindeck.launcher.ui.downloads

import dev.odindeck.launcher.core.display.parseImeShownFromDumpsys
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.data.jellyfin.offline.estimateTranscodedBytes
import dev.odindeck.launcher.ui.jellyfin.resolveFormatSizeLabel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev77ThorPolishAndBrowseFixesTest {
    @Test
    fun `estimateTranscodedBytes calculates sizes for 1080p 720p original and zero runtime`() {
        val oneHourMs = 3_600_000L
        assertEquals(0L, estimateTranscodedBytes(oneHourMs, JellyfinDownloadFormat.ORIGINAL))
        assertEquals(3_600_000_000L, estimateTranscodedBytes(oneHourMs, JellyfinDownloadFormat.MP4_1080P))
        assertEquals(1_800_000_000L, estimateTranscodedBytes(oneHourMs, JellyfinDownloadFormat.MP4_720P))
        assertEquals(0L, estimateTranscodedBytes(0L, JellyfinDownloadFormat.MP4_1080P))
        assertEquals(0L, estimateTranscodedBytes(-500L, JellyfinDownloadFormat.MP4_720P))
    }

    @Test
    fun `resolveFormatSizeLabel formats exact original size and estimated transcode sizes`() {
        val oneHourMs = 3_600_000L
        val exactTwoGb = 2L * 1024L * 1024L * 1024L
        assertEquals(
            "2.00 GB",
            resolveFormatSizeLabel(JellyfinDownloadFormat.ORIGINAL, exactTwoGb, oneHourMs),
        )
        assertNull(resolveFormatSizeLabel(JellyfinDownloadFormat.ORIGINAL, null, oneHourMs))
        assertEquals(
            "~3.35 GB est.",
            resolveFormatSizeLabel(JellyfinDownloadFormat.MP4_1080P, exactTwoGb, oneHourMs),
        )
        assertEquals(
            "~1.68 GB est.",
            resolveFormatSizeLabel(JellyfinDownloadFormat.MP4_720P, exactTwoGb, oneHourMs),
        )
        assertNull(resolveFormatSizeLabel(JellyfinDownloadFormat.MP4_1080P, exactTwoGb, 0L))
    }

    @Test
    fun `progressFraction handles totalBytes estimatedTotalBytes capped at 99 percent indeterminate and completed`() {
        val exactProgress =
            JellyfinOfflineDownloadRecord(
                id = "1",
                itemId = "item1",
                title = "Exact",
                bytesDownloaded = 500L,
                totalBytes = 1000L,
                estimatedTotalBytes = 2000L,
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
            )
        assertEquals(0.5f, exactProgress.progressFraction, 0.0001f)

        val estimatedMid =
            JellyfinOfflineDownloadRecord(
                id = "2",
                itemId = "item2",
                title = "Est Mid",
                bytesDownloaded = 250L,
                totalBytes = 0L,
                estimatedTotalBytes = 1000L,
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
            )
        assertEquals(0.25f, estimatedMid.progressFraction, 0.0001f)

        val estimatedOverrun =
            JellyfinOfflineDownloadRecord(
                id = "3",
                itemId = "item3",
                title = "Est Over",
                bytesDownloaded = 1500L,
                totalBytes = 0L,
                estimatedTotalBytes = 1000L,
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
            )
        assertEquals(0.99f, estimatedOverrun.progressFraction, 0.0001f)

        val indeterminate =
            JellyfinOfflineDownloadRecord(
                id = "4",
                itemId = "item4",
                title = "Unknown",
                bytesDownloaded = 250L,
                totalBytes = 0L,
                estimatedTotalBytes = 0L,
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
            )
        assertEquals(0f, indeterminate.progressFraction, 0.0001f)

        val completed =
            estimatedOverrun.copy(status = JellyfinOfflineDownloadStatus.COMPLETED)
        assertEquals(1f, completed.progressFraction, 0.0001f)
    }

    @Test
    fun `parseImeShownFromDumpsys detects visible IME and fails open to false`() {
        assertTrue(parseImeShownFromDumpsys("  mInputShown=true mIsInputViewShown=true"))
        assertTrue(parseImeShownFromDumpsys("  isInputViewShown=true"))
        assertFalse(parseImeShownFromDumpsys("  mInputShown=false isInputViewShown=false"))
        assertFalse(parseImeShownFromDumpsys(""))
        assertFalse(parseImeShownFromDumpsys("dumpsys: error reading service"))
    }

    @Test
    fun `DownloadsSubTab removes TRASH and preserves ROMM QBITTORRENT BROWSE JELLYFIN`() {
        assertEquals(
            listOf(
                DownloadsSubTab.ROMM,
                DownloadsSubTab.QBITTORRENT,
                DownloadsSubTab.BROWSE,
                DownloadsSubTab.JELLYFIN,
            ),
            DownloadsSubTab.entries,
        )
        assertEquals(
            listOf(DownloadsSubTab.ROMM, DownloadsSubTab.QBITTORRENT, DownloadsSubTab.BROWSE, DownloadsSubTab.JELLYFIN),
            resolveVisibleDownloadsSubTabs(isRedumpConfigured = true, showJellyfin = true),
        )
        assertEquals(
            listOf(DownloadsSubTab.ROMM, DownloadsSubTab.JELLYFIN),
            resolveVisibleDownloadsSubTabs(isRedumpConfigured = false, showJellyfin = true),
        )
        assertEquals(
            listOf(DownloadsSubTab.ROMM),
            resolveVisibleDownloadsSubTabs(isRedumpConfigured = false, showJellyfin = false),
        )
    }

    @Test
    fun `BROWSE_STATUS_OPTIONS removes imported In Library pill`() {
        assertFalse(BROWSE_STATUS_OPTIONS.any { it.first == "imported" })
        assertFalse(BROWSE_STATUS_OPTIONS.any { it.second.equals("In Library", ignoreCase = true) })
        assertEquals(
            listOf("" to "All", "available" to "Available", "queued" to "Queued"),
            BROWSE_STATUS_OPTIONS,
        )
    }
}
