package dev.odindeck.launcher.ui.downloads

import dev.odindeck.launcher.core.display.ImeCloseEdgeDetector
import dev.odindeck.launcher.core.display.shouldRefocusOnImePollResult
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.ui.BackEffect
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.home.FOCUS_SYNC_LIBRARIES
import dev.odindeck.launcher.ui.home.resolveHomeFocusTarget
import dev.odindeck.launcher.ui.library.resolveLibraryLayoutScrollKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev78UnifiedDownloadsAndFocusTest {
    @Test
    fun `unified device downloads merges and sorts Active then Queued then Paused or Failed then Completed by start order`() {
        val rommCompleted = rommTask("r-done", "Zelda Completed", DownloadStatus.COMPLETED, createdAt = 200L, updatedAt = 500L)
        val rommQueued = rommTask("r-queued", "Metroid Queued", DownloadStatus.QUEUED, createdAt = 100L, updatedAt = 300L)
        val rommActive = rommTask("r-active", "Mario Active", DownloadStatus.DOWNLOADING, createdAt = 300L, updatedAt = 900L)
        val rommFailed = rommTask("r-failed", "F-Zero Failed", DownloadStatus.FAILED, createdAt = 250L, updatedAt = 200L)

        val jfActive = jfRecord("j-active", "Dune Active", JellyfinOfflineDownloadStatus.DOWNLOADING, createdAt = 150L, updatedAt = 400L)
        val jfPaused = jfRecord("j-paused", "Blade Paused", JellyfinOfflineDownloadStatus.PAUSED, createdAt = 120L, updatedAt = 350L)
        val jfQueued = jfRecord("j-queued", "Alien Queued", JellyfinOfflineDownloadStatus.QUEUED, createdAt = 180L, updatedAt = 250L)
        val jfDone = jfRecord("j-done", "Interstellar Done", JellyfinOfflineDownloadStatus.COMPLETED, createdAt = 50L, updatedAt = 600L)

        val merged =
            mergeDeviceDownloads(
                rommTasks = listOf(rommCompleted, rommQueued, rommActive, rommFailed),
                liveProgress = mapOf("r-active" to DownloadProgress("r-active", "g1", 50L, 100L, DownloadStatus.DOWNLOADING)),
                jellyfinDownloads = listOf(jfActive, jfPaused, jfQueued, jfDone),
            )

        assertEquals(
            listOf(
                "jellyfin:j-active",
                "romm:r-active",
                "romm:r-queued",
                "jellyfin:j-queued",
                "jellyfin:j-paused",
                "romm:r-failed",
                "jellyfin:j-done",
                "romm:r-done",
            ),
            merged.map { it.key },
        )
    }

    @Test
    fun `active downloads keep start order across progress ticks changing updatedAt bytes and speed`() {
        val first = rommTask("r1", "Mercenaries", DownloadStatus.DOWNLOADING, createdAt = 1_000L, updatedAt = 1_100L)
        val second = rommTask("r2", "James Bond 007", DownloadStatus.DOWNLOADING, createdAt = 2_000L, updatedAt = 2_100L)
        val third =
            jfRecord(
                id = "j3",
                title = "Dune",
                status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                createdAt = 2_000L,
                updatedAt = 2_200L,
                bytesDownloaded = 100L,
                speedBytesPerSec = 500L,
            )

        val before =
            mergeDeviceDownloads(
                rommTasks = listOf(second, first),
                liveProgress =
                    mapOf(
                        "r1" to DownloadProgress("r1", "g1", 10L, 100L, DownloadStatus.DOWNLOADING, bytesPerSec = 100L),
                        "r2" to DownloadProgress("r2", "g2", 20L, 100L, DownloadStatus.DOWNLOADING, bytesPerSec = 900L),
                    ),
                jellyfinDownloads = listOf(third),
            )

        val after =
            mergeDeviceDownloads(
                rommTasks =
                    listOf(
                        second.copy(bytesDownloaded = 80L, updatedAt = 9_999L),
                        first.copy(bytesDownloaded = 15L, updatedAt = 5_000L),
                    ),
                liveProgress =
                    mapOf(
                        "r1" to DownloadProgress("r1", "g1", 15L, 100L, DownloadStatus.DOWNLOADING, bytesPerSec = 5_000L),
                        "r2" to DownloadProgress("r2", "g2", 80L, 100L, DownloadStatus.DOWNLOADING, bytesPerSec = 10L),
                    ),
                jellyfinDownloads = listOf(third.copy(bytesDownloaded = 90L, speedBytesPerSec = 10_000L, updatedAt = 12_000L)),
            )

        val expectedOrder = listOf("romm:r1", "jellyfin:j3", "romm:r2")
        assertEquals(expectedOrder, before.map { it.key })
        assertEquals(expectedOrder, after.map { it.key })
    }

    @Test
    fun `combineDeviceDownloadTelemetry sums active RomM and Jellyfin speeds and bytes`() {
        val rommTelemetry =
            DownloadTelemetrySnapshot(
                currentBytesPerSec = 10_000L,
                peakBytesPerSec = 12_000L,
                sessionDownloadedBytes = 500_000L,
                speedHistoryBytesPerSec = listOf(8_000L, 10_000L),
            )
        val jfDownloads =
            listOf(
                jfRecord(
                    id = "j1",
                    title = "Active Show",
                    status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                    bytesDownloaded = 200_000L,
                    speedBytesPerSec = 5_000L,
                ),
                jfRecord(
                    id = "j2",
                    title = "Paused Show",
                    status = JellyfinOfflineDownloadStatus.PAUSED,
                    bytesDownloaded = 100_000L,
                    speedBytesPerSec = 9_999L,
                ),
            )

        val combined = combineDeviceDownloadTelemetry(rommTelemetry, jfDownloads)

        assertEquals(15_000L, combined.currentBytesPerSec)
        assertEquals(15_000L, combined.peakBytesPerSec)
        assertEquals(800_000L, combined.sessionDownloadedBytes)
        assertEquals(listOf(8_000L, 10_000L), combined.speedHistoryBytesPerSec)
    }

    @Test
    fun `DownloadsSubTab matrix exposes DEVICE only when unconfigured and hides old ROMM or JELLYFIN tabs`() {
        assertEquals(listOf(DownloadsSubTab.DEVICE), resolveVisibleDownloadsSubTabs(isRedumpConfigured = false))
        assertEquals(
            listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT, DownloadsSubTab.BROWSE),
            resolveVisibleDownloadsSubTabs(isRedumpConfigured = true),
        )
        assertEquals("Device Downloads", DownloadsSubTab.DEVICE.label)
        assertEquals("RomM & Jellyfin • Handheld", DownloadsSubTab.DEVICE.subtitle)
    }

    @Test
    fun `resolveHomeFocusTarget falls back to FOCUS_SYNC_LIBRARIES when hasSpotlight is false`() {
        val target =
            resolveHomeFocusTarget(
                savedId = null,
                hasSpotlight = false,
                favoriteGames = emptyList(),
                favoritePlatforms = emptyList(),
                pinnedApps = emptyList(),
                recentGames = emptyList(),
            )
        assertEquals(FOCUS_SYNC_LIBRARIES, target)
    }

    @Test
    fun `ImeCloseEdgeDetector fires exactly once on true to false edge`() {
        val detector = ImeCloseEdgeDetector(initialVisible = true)
        assertFalse(detector.onSample(true))
        assertFalse(detector.onSample(true))
        assertTrue(detector.onSample(false))
        assertFalse(detector.onSample(false))
        assertFalse(detector.onSample(false))
        assertFalse(detector.onSample(true))
        assertTrue(detector.onSample(false))
    }

    @Test
    fun `shouldRefocusOnImePollResult skips transient failures and preserves prior state`() {
        val detector = ImeCloseEdgeDetector(initialVisible = true)
        assertFalse(shouldRefocusOnImePollResult(detector, Result.failure(IllegalStateException("dumpsys busy"))))
        assertFalse(shouldRefocusOnImePollResult(detector, Result.success(true)))
        assertFalse(shouldRefocusOnImePollResult(detector, Result.failure(RuntimeException("transient binder error"))))
        assertTrue(shouldRefocusOnImePollResult(detector, Result.success(false)))
        assertFalse(shouldRefocusOnImePollResult(detector, Result.success(false)))
    }

    @Test
    fun `resolveLibraryLayoutScrollKey isolates Grid and Single Row scroll keys`() {
        val gridKey = resolveLibraryLayoutScrollKey("tab:ALL_GAMES", isSingleRow = false)
        val rowKey = resolveLibraryLayoutScrollKey("tab:ALL_GAMES", isSingleRow = true)
        assertNotEquals(gridKey, rowKey)
        assertEquals("tab:ALL_GAMES:grid", gridKey)
        assertEquals("tab:ALL_GAMES:single_row", rowKey)

        val systemsGridKey = resolveLibraryLayoutScrollKey("tab:SYSTEMS", isSingleRow = false)
        val systemsRowKey = resolveLibraryLayoutScrollKey("tab:SYSTEMS", isSingleRow = true)
        assertNotEquals(systemsGridKey, systemsRowKey)
    }

    @Test
    fun `ConsoleNavState enables filter bar toggle and back-close on Downloads Browse only`() {
        val downloadsRoot =
            ConsoleNavState(
                activeTab = ConsoleTab.DOWNLOADS,
                tabStacks = mapOf(ConsoleTab.DOWNLOADS to listOf(TabDestination.Root(ConsoleTab.DOWNLOADS))),
                isDownloadsBrowseActive = false,
            )
        assertFalse(downloadsRoot.supportsFilterBar)
        assertFalse(ConsoleNavReducer.toggleFilterBar(downloadsRoot).showFilterBar)

        val browseActive = ConsoleNavReducer.setDownloadsBrowseActive(downloadsRoot, true)
        assertTrue(browseActive.supportsFilterBar)

        val filterOpen = ConsoleNavReducer.toggleFilterBar(browseActive)
        assertTrue(filterOpen.showFilterBar)

        val backResult = ConsoleNavReducer.onBack(filterOpen, hasModalOpen = false)
        assertEquals(BackEffect.CLOSED_FILTER, backResult.effect)
        assertFalse(backResult.state.showFilterBar)

        val leftBrowse = ConsoleNavReducer.setDownloadsBrowseActive(filterOpen, false)
        assertFalse(leftBrowse.isDownloadsBrowseActive)
        assertFalse(leftBrowse.showFilterBar)
    }

    private fun rommTask(
        id: String,
        title: String,
        status: DownloadStatus,
        createdAt: Long = 0L,
        updatedAt: Long = 0L,
    ): DownloadTaskEntity =
        DownloadTaskEntity(
            taskId = id,
            gameId = "game-$id",
            romId = 1L,
            gameTitle = title,
            platformSlug = "snes",
            fileName = "$id.sfc",
            downloadUrl = "https://example.com/$id",
            targetPath = "/roms/snes/$id.sfc",
            partFilePath = "/roms/snes/$id.sfc.part",
            status = status.name,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )

    private fun jfRecord(
        id: String,
        title: String,
        status: JellyfinOfflineDownloadStatus,
        createdAt: Long = 0L,
        updatedAt: Long = 100L,
        bytesDownloaded: Long = 0L,
        speedBytesPerSec: Long = 0L,
    ): JellyfinOfflineDownloadRecord =
        JellyfinOfflineDownloadRecord(
            id = id,
            itemId = "jf-$id",
            title = title,
            format = JellyfinDownloadFormat.MP4_1080P,
            status = status,
            bytesDownloaded = bytesDownloaded,
            speedBytesPerSec = speedBytesPerSec,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
}
