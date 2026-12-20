package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadQueueManager
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineStore
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanResult
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanStatus
import dev.odindeck.launcher.data.jellyfin.offline.LocalMediaFolderKind
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoScanner
import dev.odindeck.launcher.data.jellyfin.offline.resolveDownloadFolderUri
import dev.odindeck.launcher.data.jellyfin.offline.resolveTvSubfolderPath
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.downloads.shouldRestoreSubTabHeaderFocus
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class Rev81UnifiedMediaAndFocusTest {
    @Test
    fun `MediaSubTab exposes only Discover, Movies, and TV Shows without LOCAL`() {
        val names = MediaSubTab.entries.map { it.name }
        assertEquals(listOf("DISCOVER", "MOVIES", "TV_SHOWS"), names)
        assertEquals(MediaSubTab.DISCOVER, resolveInitialMediaSubTab(isConnected = true))
        assertEquals(MediaSubTab.MOVIES, resolveInitialMediaSubTab(isConnected = false))
    }

    @Test
    fun `movie merge deduplicates by Jellyfin ID first then normalized title and year`() {
        val streaming =
            listOf(
                JellyfinMediaItem(id = "jf-1", title = "Dune", type = JellyfinMediaType.MOVIE, year = 2021),
                JellyfinMediaItem(id = "jf-2", title = "Arrival", type = JellyfinMediaType.MOVIE, year = 2016),
                JellyfinMediaItem(id = "jf-3", title = "Dune", type = JellyfinMediaType.MOVIE, year = 1984),
            )
        val local =
            listOf(
                LocalVideoFile(
                    id = "jf:dl-1",
                    title = "Completely Different Title",
                    uri = "content://movies/1",
                    fileName = "dune_dl.mkv",
                    mimeType = "video/x-matroska",
                    sizeBytes = 1_000L,
                    isFromJellyfin = true,
                    jellyfinItemId = "jf-1",
                    folderKind = LocalMediaFolderKind.MOVIE,
                ),
                LocalVideoFile(
                    id = "local:2",
                    title = "Arrival (2016) 1080p",
                    uri = "content://movies/2",
                    fileName = "Arrival.2016.1080p.BluRay.x264.mkv",
                    mimeType = "video/x-matroska",
                    sizeBytes = 2_000L,
                    folderKind = LocalMediaFolderKind.MOVIE,
                ),
                LocalVideoFile(
                    id = "local:3",
                    title = "Home Video",
                    uri = "content://movies/3",
                    fileName = "Home_Video.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 500L,
                    folderKind = LocalMediaFolderKind.MOVIE,
                ),
            )
        val catalog = buildUnifiedMediaCatalog(streaming, emptyList(), local)
        assertEquals(4, catalog.movies.size)

        val dune2021 = catalog.movies.single { it.item.id == "jf-1" }
        assertTrue(dune2021.isStreaming)
        assertTrue(dune2021.isLocal)

        val arrival = catalog.movies.single { it.item.id == "jf-2" }
        assertTrue(arrival.isStreaming)
        assertTrue(arrival.isLocal)

        val dune1984 = catalog.movies.single { it.item.id == "jf-3" }
        assertTrue(dune1984.isStreaming)
        assertFalse(dune1984.isLocal)

        val homeVideo = catalog.movies.single { !it.isStreaming }
        assertTrue(homeVideo.isLocal)
        assertEquals("Home Video", homeVideo.item.title)
    }

    @Test
    fun `TV episode parser handles SxxExx, 1x02, and subfolder fallback`() {
        val standard = parseLocalEpisodeMetadata("Breaking.Bad.S01E02.Cat's.in.the.Bag.1080p.mkv")
        assertEquals("Breaking Bad", standard?.seriesName)
        assertEquals(1, standard?.seasonNumber)
        assertEquals(2, standard?.episodeNumber)

        val xFormat = parseLocalEpisodeMetadata("Severance_1x04_The_You_You_Are.mp4")
        assertEquals("Severance", xFormat?.seriesName)
        assertEquals(1, xFormat?.seasonNumber)
        assertEquals(4, xFormat?.episodeNumber)

        val folderFallback = parseLocalEpisodeMetadata("S02E05.mkv", relativeFolderPath = "Andor/Season 02")
        assertEquals("Andor", folderFallback?.seriesName)
        assertEquals(2, folderFallback?.seasonNumber)
        assertEquals(5, folderFallback?.episodeNumber)
        assertEquals("Episode 5", folderFallback?.episodeTitle)
    }

    @Test
    fun `TV show merge groups local episodes under streaming or synthetic show card`() {
        val streamingShows =
            listOf(
                JellyfinMediaItem(id = "show-1", title = "Andor", type = JellyfinMediaType.SERIES, year = 2022),
            )
        val localVideos =
            listOf(
                LocalVideoFile(
                    id = "local:andor-1",
                    title = "S01E01",
                    uri = "content://tv/andor/1",
                    fileName = "S01E01.mkv",
                    mimeType = "video/x-matroska",
                    sizeBytes = 100L,
                    relativeFolderPath = "Andor/Season 01",
                    folderKind = LocalMediaFolderKind.TV,
                ),
                LocalVideoFile(
                    id = "local:indie-1",
                    title = "MiniShow S01E02",
                    uri = "content://tv/mini/2",
                    fileName = "MiniShow.S01E02.Pilot.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 200L,
                    folderKind = LocalMediaFolderKind.TV,
                ),
            )
        val catalog = buildUnifiedMediaCatalog(emptyList(), streamingShows, localVideos)
        assertEquals(2, catalog.tvShows.size)

        val andor = catalog.tvShows.single { it.item.id == "show-1" }
        assertTrue(andor.isStreaming)
        assertTrue(andor.isLocal)
        assertEquals(1, andor.localEpisodes.size)

        val miniShow = catalog.tvShows.single { !it.isStreaming }
        assertEquals("MiniShow", miniShow.item.title)
        assertTrue(miniShow.isLocal)
        assertEquals(1, miniShow.localEpisodes.size)
    }

    @Test
    fun `Media Detail action button matrix matches rev_81 rules`() {
        val streamOnly = resolveMediaDetailActions(isStreaming = true, isLocal = false, isPlayable = true, 0L, 0L)
        assertTrue(streamOnly.showStreamButton)
        assertEquals("Stream", streamOnly.streamLabel)
        assertFalse(streamOnly.showPlayLocalButton)
        assertTrue(streamOnly.showDownloadOfflineButton)
        assertNull(streamOnly.deleteLocalLabel)

        val streamResume = resolveMediaDetailActions(isStreaming = true, isLocal = false, isPlayable = true, 5000L, 0L)
        assertEquals("Resume Stream", streamResume.streamLabel)

        val localOnly = resolveMediaDetailActions(isStreaming = false, isLocal = true, isPlayable = true, 0L, 12000L)
        assertFalse(localOnly.showStreamButton)
        assertTrue(localOnly.showPlayLocalButton)
        assertEquals("Resume Local", localOnly.localLabel)
        assertFalse(localOnly.showDownloadOfflineButton)
        assertEquals("Delete Local File", localOnly.deleteLocalLabel)

        val both = resolveMediaDetailActions(isStreaming = true, isLocal = true, isPlayable = true, 1000L, 2000L)
        assertTrue(both.showStreamButton)
        assertEquals("Resume Stream", both.streamLabel)
        assertTrue(both.showPlayLocalButton)
        assertEquals("Resume Local", both.localLabel)
        assertFalse(both.showDownloadOfflineButton)
        assertEquals("Delete Local Copy", both.deleteLocalLabel)
    }

    @Test
    fun `All Streaming Local filter pill filters unified items cleanly`() {
        val items =
            listOf(
                UnifiedMediaItem(
                    JellyfinMediaItem(id = "s", title = "StreamOnly", type = JellyfinMediaType.MOVIE),
                    isStreaming = true,
                    isLocal = false,
                ),
                UnifiedMediaItem(
                    JellyfinMediaItem(id = "l", title = "LocalOnly", type = JellyfinMediaType.MOVIE),
                    isStreaming = false,
                    isLocal = true,
                ),
                UnifiedMediaItem(
                    JellyfinMediaItem(id = "b", title = "Both", type = JellyfinMediaType.MOVIE),
                    isStreaming = true,
                    isLocal = true,
                ),
            )
        assertEquals(3, applyUnifiedMediaFilters(items, MediaFilterState(sourceFilter = MediaSourceFilter.ALL)).size)
        assertEquals(
            setOf("s", "b"),
            applyUnifiedMediaFilters(items, MediaFilterState(sourceFilter = MediaSourceFilter.STREAMING)).map { it.item.id }.toSet(),
        )
        assertEquals(
            setOf("l", "b"),
            applyUnifiedMediaFilters(items, MediaFilterState(sourceFilter = MediaSourceFilter.LOCAL)).map { it.item.id }.toSet(),
        )
    }

    @Test
    fun `download folder routing separates Movies and TV with legacy fallback and focus gate`() {
        val movieRec = JellyfinOfflineDownloadRecord(id = "m1", itemId = "im1", title = "Movie", mediaType = "MOVIE")
        val tvRec =
            JellyfinOfflineDownloadRecord(
                id = "t1",
                itemId = "it1",
                title = "Pilot",
                mediaType = "EPISODE",
                seriesName = "Andor",
                seasonNumber = 1,
            )
        assertEquals("content://movies", resolveDownloadFolderUri(movieRec, "content://movies", "content://tv", "content://legacy"))
        assertEquals("content://tv", resolveDownloadFolderUri(tvRec, "content://movies", "content://tv", "content://legacy"))
        assertEquals("content://legacy", resolveDownloadFolderUri(tvRec, "content://movies", null, "content://legacy"))
        assertEquals("Andor/Season 01", resolveTvSubfolderPath(tvRec))
        assertNull(resolveTvSubfolderPath(movieRec))

        assertTrue(shouldRestoreSubTabHeaderFocus(shouldFocusHeader = true, isHeaderRequesterMounted = true))
        assertFalse(shouldRestoreSubTabHeaderFocus(shouldFocusHeader = true, isHeaderRequesterMounted = false))
        assertFalse(shouldRestoreSubTabHeaderFocus(shouldFocusHeader = false, isHeaderRequesterMounted = true))
    }

    @Test
    fun `formatLocalFileSize formats bytes, KB, MB, and GB cleanly`() {
        assertEquals("Unknown size", formatLocalFileSize(0L))
        assertEquals("512 B", formatLocalFileSize(512L))
        assertEquals("2 KB", formatLocalFileSize(2048L))
        assertEquals("1.5 MB", formatLocalFileSize((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", formatLocalFileSize(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun `deleteLocalVideo only removes download record and reports success when file deletion succeeds`(
        @TempDir tempDir: File,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = JellyfinOfflineStore(File(tempDir, "store_ok"))
        val queueManager = mockk<JellyfinDownloadQueueManager>(relaxed = true)
        val scanner = mockk<LocalVideoScanner>()
        val themeRepo = mockk<ThemePackRepository>(relaxed = true)
        every { themeRepo.observePreferences() } returns MutableStateFlow(LauncherPreferences(jellyfinMoviesFolderUri = "content://movies"))
        every { scanner.scanFolders(any(), any(), any()) } returns
            LocalFolderScanResult(LocalFolderScanStatus.OK, emptyList(), "Movies")
        every { scanner.deleteLocalFile("content://movies/dune.mkv") } returns true

        val vm =
            JellyfinDownloadsViewModel(
                store = store,
                queueManager = queueManager,
                scanner = scanner,
                themeRepository = themeRepo,
                jellyfinRepository = mockk<JellyfinRepository>(relaxed = true),
                playbackStore = JellyfinPlaybackSessionStore(),
                ioDispatcher = dispatcher,
            )
        advanceUntilIdle()

        val video =
            LocalVideoFile(
                id = "jf:dl-42",
                title = "Dune",
                uri = "content://movies/dune.mkv",
                fileName = "dune.mkv",
                mimeType = "video/x-matroska",
                sizeBytes = 1024L,
                isFromJellyfin = true,
                jellyfinItemId = "jf-42",
            )
        vm.deleteLocalVideo(video)
        advanceUntilIdle()

        coVerify(exactly = 1) { queueManager.removeDownload("dl-42") }
        assertEquals("Deleted local file: dune.mkv", vm.uiState.value.actionMessage)
        assertNull(vm.uiState.value.actionError)
    }

    @Test
    fun `deleteLocalVideo reports failure and preserves download record when deleteLocalFile returns false or throws`(
        @TempDir tempDir: File,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = JellyfinOfflineStore(File(tempDir, "store_fail"))
        val queueManager = mockk<JellyfinDownloadQueueManager>(relaxed = true)
        val scanner = mockk<LocalVideoScanner>()
        val themeRepo = mockk<ThemePackRepository>(relaxed = true)
        every { themeRepo.observePreferences() } returns MutableStateFlow(LauncherPreferences(jellyfinMoviesFolderUri = "content://movies"))
        every { scanner.scanFolders(any(), any(), any()) } returns
            LocalFolderScanResult(LocalFolderScanStatus.OK, emptyList(), "Movies")
        every { scanner.deleteLocalFile("content://movies/false.mkv") } returns false
        every { scanner.deleteLocalFile("content://movies/throws.mkv") } throws IOException("SAF denied")

        val vm =
            JellyfinDownloadsViewModel(
                store = store,
                queueManager = queueManager,
                scanner = scanner,
                themeRepository = themeRepo,
                jellyfinRepository = mockk<JellyfinRepository>(relaxed = true),
                playbackStore = JellyfinPlaybackSessionStore(),
                ioDispatcher = dispatcher,
            )
        advanceUntilIdle()

        val falseVideo =
            LocalVideoFile(
                id = "jf:dl-false",
                title = "False Movie",
                uri = "content://movies/false.mkv",
                fileName = "false.mkv",
                mimeType = "video/x-matroska",
                sizeBytes = 1024L,
                isFromJellyfin = true,
                jellyfinItemId = "jf-false",
            )
        vm.deleteLocalVideo(falseVideo)
        advanceUntilIdle()

        coVerify(exactly = 0) { queueManager.removeDownload("dl-false") }
        assertNull(vm.uiState.value.actionMessage)
        assertEquals("Could not delete local file: false.mkv", vm.uiState.value.actionError)

        val throwsVideo =
            LocalVideoFile(
                id = "jf:dl-throws",
                title = "Throws Movie",
                uri = "content://movies/throws.mkv",
                fileName = "throws.mkv",
                mimeType = "video/x-matroska",
                sizeBytes = 1024L,
                isFromJellyfin = true,
                jellyfinItemId = "jf-throws",
            )
        vm.deleteLocalVideo(throwsVideo)
        advanceUntilIdle()

        coVerify(exactly = 0) { queueManager.removeDownload("dl-throws") }
        assertNull(vm.uiState.value.actionMessage)
        assertEquals("Could not delete local file: throws.mkv", vm.uiState.value.actionError)
    }
}
