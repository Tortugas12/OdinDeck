package dev.odindeck.launcher.ui.jellyfin

import app.cash.turbine.test
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadEngine
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadQueueManager
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadUrlBuilder
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineStore
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanResult
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanStatus
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoScanner
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoScannerFilter
import dev.odindeck.launcher.data.jellyfin.offline.canRunFallbackDownloadOnNetwork
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.downloads.DownloadsSubTab
import dev.odindeck.launcher.ui.downloads.resolveVisibleDownloadsSubTabs
import dev.odindeck.launcher.ui.downloads.sanitizeSelectedDownloadsSubTab
import dev.odindeck.launcher.ui.resolveHintBarLayout
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class Rev76JellyfinOfflineDownloadsTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `downloads sub-tabs support showJellyfin independently of redump`() {
        val jellyfinOnly = resolveVisibleDownloadsSubTabs(isRedumpConfigured = false, canViewTrash = false, showJellyfin = true)
        assertEquals(listOf(DownloadsSubTab.ROMM, DownloadsSubTab.JELLYFIN), jellyfinOnly)
        assertEquals(DownloadsSubTab.JELLYFIN, sanitizeSelectedDownloadsSubTab(DownloadsSubTab.JELLYFIN, jellyfinOnly))

        val hidden = resolveVisibleDownloadsSubTabs(isRedumpConfigured = false, canViewTrash = true, showJellyfin = false)
        assertEquals(listOf(DownloadsSubTab.ROMM), hidden)
        assertEquals(DownloadsSubTab.ROMM, sanitizeSelectedDownloadsSubTab(DownloadsSubTab.JELLYFIN, hidden))

        val all = resolveVisibleDownloadsSubTabs(isRedumpConfigured = true, canViewTrash = true, showJellyfin = true)
        assertEquals(
            listOf(
                DownloadsSubTab.ROMM,
                DownloadsSubTab.QBITTORRENT,
                DownloadsSubTab.BROWSE,
                DownloadsSubTab.TRASH,
                DownloadsSubTab.JELLYFIN,
            ),
            all,
        )
    }

    @Test
    fun `resolveHintBarLayout shows CONFIRM Select when hasJellyfinDownloads is true`() {
        val downloadsNav =
            ConsoleNavState(
                activeTab = ConsoleTab.DOWNLOADS,
                tabStacks = mapOf(ConsoleTab.DOWNLOADS to listOf(TabDestination.Root(ConsoleTab.DOWNLOADS))),
            )
        val layout =
            resolveHintBarLayout(
                navState = downloadsNav,
                settingsFocusState = SettingsFocusReducer.initial(),
                filterEditingFieldKey = null,
                hasDownloads = false,
                hasRedumpImporter = false,
                hasJellyfinDownloads = true,
            )
        assertEquals(1, layout.contextual.size)
        assertEquals("CONFIRM", layout.contextual.first().button)
        assertEquals("Select", layout.contextual.first().label)
    }

    @Test
    fun `PluginRegistry visibleTabs keeps MEDIA visible when hasLocalMediaFolder is true`() {
        val disabledPlugins = setOf(PluginId.ROMM)
        assertFalse(ConsoleTab.MEDIA in PluginRegistry.visibleTabs(disabledPlugins))
        assertTrue(ConsoleTab.MEDIA in PluginRegistry.visibleTabs(disabledPlugins, hasLocalMediaFolder = true))
        assertTrue(ConsoleTab.MEDIA in PluginRegistry.visibleTabs(setOf(PluginId.JELLYFIN), hasLocalMediaFolder = false))
    }

    @Test
    fun `url builder builds Original and transcoded MP4 URLs and sanitizes filenames`() {
        assertEquals(
            "http://nas.local:8096/Items/abc123/Download",
            JellyfinDownloadUrlBuilder.buildUrlForFormat("http://nas.local:8096/", "abc123", JellyfinDownloadFormat.ORIGINAL),
        )
        assertEquals(
            "http://nas.local:8096/Videos/abc123/stream?static=false&videoCodec=h264&audioCodec=aac" +
                "&maxHeight=1080&maxStreamingBitrate=8000000&container=mp4",
            JellyfinDownloadUrlBuilder.buildUrlForFormat("http://nas.local:8096", "abc123", JellyfinDownloadFormat.MP4_1080P),
        )
        assertEquals(
            "http://nas.local:8096/Videos/abc123/stream?static=false&videoCodec=h264&audioCodec=aac" +
                "&maxHeight=720&maxStreamingBitrate=4000000&container=mp4",
            JellyfinDownloadUrlBuilder.buildUrlForFormat("http://nas.local:8096", "abc123", JellyfinDownloadFormat.MP4_720P),
        )
        assertEquals(
            "Show_S01E02_Pilot_720p.mp4",
            JellyfinDownloadUrlBuilder.sanitizeFileName("Pilot", "Show", 1, 2, JellyfinDownloadFormat.MP4_720P),
        )
    }

    @Test
    fun `JellyfinOfflineStore persists manifest atomically and tracks resume and pending sync`() =
        runTest {
            var now = 1000L
            val storeDir = File(tempDir, "store")
            val store = JellyfinOfflineStore(storeDir, clock = { now })

            val record =
                JellyfinOfflineDownloadRecord(
                    id = "dl-1",
                    itemId = "item-1",
                    title = "Interstellar",
                    format = JellyfinDownloadFormat.ORIGINAL,
                    fileName = "Interstellar.mkv",
                    documentUri = "content://tree/doc/1",
                    status = JellyfinOfflineDownloadStatus.COMPLETED,
                    bytesDownloaded = 1024L,
                    totalBytes = 1024L,
                    createdAt = now,
                )
            store.upsertDownload(record)
            now = 2000L
            store.saveLocalResume(itemId = "item-1", positionMs = 95_000L, durationMs = 100_000L, enqueueServerSync = true)

            val reloaded = JellyfinOfflineStore(storeDir)
            assertEquals(1, reloaded.getCompletedDownloads().size)
            val resume = reloaded.getLocalResume("item-1")
            assertNotNull(resume)
            assertEquals(95_000L, resume?.positionMs)
            assertTrue(resume?.isPlayed == true)
            assertEquals(1, reloaded.getPendingSyncItems().size)

            reloaded.markPendingSynced("item-1", syncedUpdatedAt = 2000L)
            assertTrue(reloaded.getPendingSyncItems().isEmpty())
            assertTrue(reloaded.getLocalResume("item-1")?.syncedToServer == true)
            assertEquals(1, reloaded.getCompletedDownloads().size)
        }

    @Test
    fun `JellyfinDownloadEngine supports Range resume with Auth header and handles 401 and free space guard`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val store = JellyfinOfflineStore(File(tempDir, "engine_store"))
                val engine = JellyfinDownloadEngine(store)
                val partFile = File(tempDir, "movie.mkv.part").apply { writeText("hello ") }
                val rec =
                    JellyfinOfflineDownloadRecord(
                        id = "dl-range",
                        itemId = "jf-1",
                        title = "Movie",
                        format = JellyfinDownloadFormat.ORIGINAL,
                        downloadUrl = server.url("/Items/jf-1/Download").toString(),
                        fileName = "movie.mkv",
                        partFilePath = partFile.absolutePath,
                        totalBytes = 11L,
                    )
                store.upsertDownload(rec)

                server.enqueue(MockResponse().setResponseCode(206).setBody("world"))
                val exported = File(tempDir, "exported.mkv")
                val result =
                    engine.executeDownload(
                        record = rec,
                        okHttpClient = OkHttpClient(),
                        authHeader = "MediaBrowser Client=\"OdinDeck\", Token=\"secret\"",
                        freeSpaceBytesProvider = { 1024L * 1024L * 1024L },
                        exportToDestination = { src, _ ->
                            src.copyTo(exported, overwrite = true)
                            exported.toURI().toString()
                        },
                    )
                assertTrue(result.isSuccess)
                assertEquals("hello world", exported.readText())
                assertFalse(partFile.exists())
                val req = server.takeRequest()
                assertEquals("bytes=6-", req.getHeader("Range"))
                assertEquals("MediaBrowser Client=\"OdinDeck\", Token=\"secret\"", req.getHeader("Authorization"))

                // Free-space guard failure
                val lowSpaceResult =
                    engine.executeDownload(
                        record = rec.copy(id = "dl-low", partFilePath = File(tempDir, "low.part").absolutePath),
                        okHttpClient = OkHttpClient(),
                        authHeader = null,
                        freeSpaceBytesProvider = { 1024L },
                        exportToDestination = { _, _ -> "" },
                    )
                assertTrue(lowSpaceResult.isFailure)

                // 401 handling
                server.enqueue(MockResponse().setResponseCode(401))
                val unauthResult =
                    engine.executeDownload(
                        record = rec.copy(id = "dl-401", partFilePath = File(tempDir, "unauth.part").absolutePath),
                        okHttpClient = OkHttpClient(),
                        authHeader = null,
                        freeSpaceBytesProvider = { 1024L * 1024L * 1024L },
                        exportToDestination = { _, _ -> "" },
                    )
                assertTrue(unauthResult.isFailure)
                assertTrue(unauthResult.exceptionOrNull()?.message?.contains("401") == true)

                // Cancel cleanup
                val cancelPart = File(tempDir, "cancel.part").apply { writeText("abc") }
                store.upsertDownload(rec.copy(id = "dl-cancel", partFilePath = cancelPart.absolutePath))
                engine.cancelAndCleanup("dl-cancel")
                assertFalse(cancelPart.exists())
                assertEquals(JellyfinOfflineDownloadStatus.CANCELLED, store.getDownload("dl-cancel")?.status)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `LocalVideoScannerFilter filters video types and deduplicates Jellyfin-tracked files`() {
        assertTrue(LocalVideoScannerFilter.isSupportedVideoFile("movie.mp4", "application/octet-stream"))
        assertTrue(LocalVideoScannerFilter.isSupportedVideoFile("clip.unknown", "video/webm"))
        assertFalse(LocalVideoScannerFilter.isSupportedVideoFile("notes.txt", "text/plain"))
        assertFalse(LocalVideoScannerFilter.isSupportedVideoFile("movie.mp4.part", "video/mp4"))
        assertFalse(LocalVideoScannerFilter.isSupportedVideoFile(".hidden.mp4", "video/mp4"))

        val tracked =
            listOf(
                JellyfinOfflineDownloadRecord(
                    id = "d1",
                    itemId = "jf-99",
                    title = "Tracked Movie",
                    fileName = "Tracked_Movie.mkv",
                    documentUri = "content://tree/1",
                    format = JellyfinDownloadFormat.ORIGINAL,
                    status = JellyfinOfflineDownloadStatus.COMPLETED,
                ),
            )
        val entries =
            listOf(
                SafEntry("1", "content://tree/1", "Tracked_Movie.mkv", "video/x-matroska", 5000L, 100L),
                SafEntry("2", "content://tree/2", "Manual_Drop.mp4", "video/mp4", 3000L, 100L),
                SafEntry("3", "content://tree/3", "readme.txt", "text/plain", 10L, 100L),
            )
        val merged = LocalVideoScannerFilter.mergeLocalVideos(tracked, entries, emptyMap())
        assertEquals(2, merged.size)
        assertTrue(merged[0].isFromJellyfin)
        assertEquals("Tracked Movie", merged[0].title)
        assertFalse(merged[1].isFromJellyfin)
        assertEquals("Manual Drop", merged[1].title)
    }

    @Test
    fun `JellyfinDownloadsViewModel handles wifi-only, enqueue, local playback plan, and pending sync flush`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val store = JellyfinOfflineStore(File(tempDir, "vm_store"))
            val queueManager = mockk<JellyfinDownloadQueueManager>(relaxed = true)
            val scanner = mockk<LocalVideoScanner>()
            val themeRepo = mockk<ThemePackRepository>(relaxed = true)
            val prefsFlow =
                MutableStateFlow(
                    LauncherPreferences(
                        jellyfinDownloadWifiOnly = true,
                        jellyfinLocalFolderUri = "content://tree",
                    ),
                )
            every { themeRepo.observePreferences() } returns prefsFlow
            every { scanner.scanFolder(any()) } returns LocalFolderScanResult(LocalFolderScanStatus.OK, emptyList(), "Videos")

            val jfRepo = mockk<JellyfinRepository>()
            coEvery { jfRepo.reportPlaybackStopped(any(), any()) } returns JellyfinResult.Success(Unit)
            coEvery { jfRepo.setPlayed(any(), any()) } returns JellyfinResult.Success(true)
            val playbackStore = JellyfinPlaybackSessionStore()

            val vm =
                JellyfinDownloadsViewModel(
                    store = store,
                    queueManager = queueManager,
                    scanner = scanner,
                    themeRepository = themeRepo,
                    jellyfinRepository = jfRepo,
                    playbackStore = playbackStore,
                    ioDispatcher = dispatcher,
                )

            vm.uiState.test {
                val initial = awaitItem()
                assertTrue(initial.wifiOnly)
                vm.setWifiOnly(false)
                advanceUntilIdle()
                assertFalse(expectMostRecentItem().wifiOnly)
            }

            val item = JellyfinMediaItem(id = "jf-42", title = "Dune", type = JellyfinMediaType.MOVIE, runtimeMs = 100_000L)
            coEvery { queueManager.enqueueDownload(item, JellyfinDownloadFormat.MP4_1080P) } returns
                Result.success(
                    JellyfinOfflineDownloadRecord(
                        id = "dl-42",
                        itemId = "jf-42",
                        title = "Dune",
                        format = JellyfinDownloadFormat.MP4_1080P,
                    ),
                )
            vm.enqueueDownload(item, JellyfinDownloadFormat.MP4_1080P)
            advanceUntilIdle()
            coVerify { queueManager.enqueueDownload(item, JellyfinDownloadFormat.MP4_1080P) }

            store.saveLocalResume("jf-42", positionMs = 95_000L, durationMs = 100_000L, enqueueServerSync = true)
            vm.flushPendingSyncToServer()
            advanceUntilIdle()
            coVerify { jfRepo.reportPlaybackStopped(any(), 95_000L) }
            coVerify { jfRepo.setPlayed("jf-42", true) }
            assertTrue(store.getPendingSyncItems().isEmpty())

            val plan =
                JellyfinDownloadsViewModel.buildLocalPlaybackPlan(
                    dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile(
                        id = "local:1",
                        title = "Clip",
                        uri = "content://tree/clip.mp4",
                        fileName = "clip.mp4",
                        mimeType = "video/mp4",
                        sizeBytes = 1000L,
                        resumePositionMs = 5000L,
                    ),
                )
            assertTrue(JellyfinDownloadsViewModel.isLocalPlaybackPlan(plan))
            assertEquals(5000L, plan.resumePositionMs)
        }

    @Test
    fun `canRunFallbackDownloadOnNetwork enforces wifi-only and internet gates`() {
        assertTrue(canRunFallbackDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = true, hasInternet = true))
        assertFalse(canRunFallbackDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = false, hasInternet = true))
        assertTrue(canRunFallbackDownloadOnNetwork(wifiOnly = false, isUnmeteredNetwork = false, hasInternet = true))
        assertFalse(canRunFallbackDownloadOnNetwork(wifiOnly = false, isUnmeteredNetwork = true, hasInternet = false))
    }

    @Test
    fun `resolveOriginalExtension prefers disposition then container then contentType then fallback`() {
        assertEquals(
            "mp4",
            JellyfinDownloadUrlBuilder.resolveOriginalExtension(
                container = "mkv",
                contentType = "video/webm",
                contentDisposition = "attachment; filename=\"Movie.mp4\"",
            ),
        )
        assertEquals(
            "mov",
            JellyfinDownloadUrlBuilder.resolveOriginalExtension(
                container = "mov,mp4",
                contentType = "video/x-matroska",
            ),
        )
        assertEquals(
            "avi",
            JellyfinDownloadUrlBuilder.resolveOriginalExtension(
                contentType = "video/x-msvideo; charset=binary",
            ),
        )
        assertEquals(
            "mkv",
            JellyfinDownloadUrlBuilder.resolveOriginalExtension(
                container = "unknownfmt",
                contentType = "application/octet-stream",
            ),
        )
        assertEquals(
            "Dune_2021.mp4",
            JellyfinDownloadUrlBuilder.replaceExtension("Dune_2021.mkv", "mp4"),
        )
    }

    @Test
    fun `JellyfinDownloadEngine updates ORIGINAL file extension from HTTP Content-Type`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val store = JellyfinOfflineStore(File(tempDir, "ext_store"))
                val engine = JellyfinDownloadEngine(store)
                val partFile = File(tempDir, "clip.mkv.part")
                val rec =
                    JellyfinOfflineDownloadRecord(
                        id = "dl-ext",
                        itemId = "jf-ext",
                        title = "Clip",
                        format = JellyfinDownloadFormat.ORIGINAL,
                        downloadUrl = server.url("/Items/jf-ext/Download").toString(),
                        fileName = "Clip.mkv",
                        partFilePath = partFile.absolutePath,
                    )
                store.upsertDownload(rec)
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "video/mp4")
                        .setBody("mp4bytes"),
                )
                var exportedName = ""
                val result =
                    engine.executeDownload(
                        record = rec,
                        okHttpClient = OkHttpClient(),
                        authHeader = null,
                        freeSpaceBytesProvider = { 1024L * 1024L * 1024L },
                        exportToDestination = { _, effective ->
                            exportedName = effective.fileName
                            "content://tree/${effective.fileName}"
                        },
                    )
                assertTrue(result.isSuccess)
                assertEquals("Clip.mp4", exportedName)
                assertEquals("Clip.mp4", store.getDownload("dl-ext")?.fileName)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `mergeLocalVideos preserves both completed downloads when sanitized filenames collide`() {
        val tracked =
            listOf(
                JellyfinOfflineDownloadRecord(
                    id = "d1",
                    itemId = "item-1",
                    title = "Dune (1984)",
                    fileName = "Dune.mkv",
                    documentUri = "content://tree/doc/1",
                    format = JellyfinDownloadFormat.ORIGINAL,
                    status = JellyfinOfflineDownloadStatus.COMPLETED,
                ),
                JellyfinOfflineDownloadRecord(
                    id = "d2",
                    itemId = "item-2",
                    title = "Dune (2021)",
                    fileName = "Dune.mkv",
                    documentUri = "content://tree/doc/2",
                    format = JellyfinDownloadFormat.ORIGINAL,
                    status = JellyfinOfflineDownloadStatus.COMPLETED,
                ),
            )
        val entries =
            listOf(
                SafEntry("1", "CONTENT://TREE/DOC/1/", "Dune.mkv", "video/x-matroska", 5000L, 100L),
                SafEntry("2", "content://tree/doc/2", "Dune.mkv", "video/x-matroska", 9000L, 200L),
            )
        val merged = LocalVideoScannerFilter.mergeLocalVideos(tracked, entries, emptyMap())
        assertEquals(2, merged.size)
        assertEquals(setOf("item-1", "item-2"), merged.mapNotNull { it.jellyfinItemId }.toSet())
    }

    @Test
    fun `flushPendingSyncToServer retains pending entry when server is unreachable offline`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val store = JellyfinOfflineStore(File(tempDir, "offline_sync_store"))
            val queueManager = mockk<JellyfinDownloadQueueManager>(relaxed = true)
            val scanner = mockk<LocalVideoScanner>()
            val themeRepo = mockk<ThemePackRepository>(relaxed = true)
            every { themeRepo.observePreferences() } returns MutableStateFlow(LauncherPreferences())
            every { scanner.scanFolder(any()) } returns LocalFolderScanResult(LocalFolderScanStatus.NO_FOLDER, emptyList(), "")

            val jfRepo = mockk<JellyfinRepository>()
            val offlineError = ErrorUnwrapper.unwrap(IOException("Offline"))
            coEvery { jfRepo.reportPlaybackStopped(any(), any()) } returns JellyfinResult.Error(offlineError)
            val vm =
                JellyfinDownloadsViewModel(
                    store = store,
                    queueManager = queueManager,
                    scanner = scanner,
                    themeRepository = themeRepo,
                    jellyfinRepository = jfRepo,
                    playbackStore = JellyfinPlaybackSessionStore(),
                    ioDispatcher = dispatcher,
                )

            store.saveLocalResume("jf-off", positionMs = 42_000L, durationMs = 100_000L, enqueueServerSync = true)
            vm.flushPendingSyncToServer()
            advanceUntilIdle()
            assertEquals(1, store.getPendingSyncItems().size)
            assertEquals(42_000L, store.getLocalResume("jf-off")?.positionMs)
        }
}
