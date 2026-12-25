package dev.odindeck.launcher.data.jellyfin.offline

import android.net.Uri
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File

class Wave2JellyfinParityTest {
    @TempDir
    lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers {
            val raw = firstArg<String>()
            mockk<Uri>(relaxed = true).also { every { it.toString() } returns raw }
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
    }

    @Test
    fun `JellyfinOfflineStore throttles index json disk writes to 5s while keeping StateFlow live`() =
        runTest {
            var now = 10_000L
            val storeDir = File(tempDir, "throttled_store")
            val store = JellyfinOfflineStore(storeDir, clock = { now })
            val rec =
                JellyfinOfflineDownloadRecord(
                    id = "dl-throttle",
                    itemId = "item-1",
                    title = "Big Movie",
                    format = JellyfinDownloadFormat.ORIGINAL,
                    fileName = "Big_Movie.mkv",
                    totalBytes = 10_000L,
                    createdAt = now,
                )
            store.upsertDownload(rec)

            // First progress tick at t=10_500 persists to disk
            now = 10_500L
            store.updateDownloadProgress("dl-throttle", 1_000L, 10_000L, 2_000L)
            assertEquals(1_000L, store.getDownload("dl-throttle")?.bytesDownloaded)
            assertEquals(1_000L, JellyfinOfflineStore(storeDir).getDownload("dl-throttle")?.bytesDownloaded)

            // Subsequent 500ms ticks within the 5s window update StateFlow immediately without disk writes
            now = 11_000L
            store.updateDownloadProgress("dl-throttle", 2_000L, 10_000L, 2_000L)
            now = 14_500L
            store.updateDownloadProgress("dl-throttle", 8_000L, 10_000L, 2_000L)
            assertEquals(8_000L, store.getDownload("dl-throttle")?.bytesDownloaded)
            // On-disk index.json still reflects the t=10_500 checkpoint
            assertEquals(1_000L, JellyfinOfflineStore(storeDir).getDownload("dl-throttle")?.bytesDownloaded)

            // Once 5,000ms have elapsed (t=15_500), disk persistence runs
            now = 15_500L
            store.updateDownloadProgress("dl-throttle", 9_000L, 10_000L, 2_000L)
            assertEquals(9_000L, JellyfinOfflineStore(storeDir).getDownload("dl-throttle")?.bytesDownloaded)

            // Status transitions always flush immediately regardless of 5s window
            now = 15_600L
            store.updateDownloadStatus("dl-throttle", JellyfinOfflineDownloadStatus.PAUSED, bytesDownloaded = 9_500L)
            val reloaded = JellyfinOfflineStore(storeDir).getDownload("dl-throttle")
            assertEquals(JellyfinOfflineDownloadStatus.PAUSED, reloaded?.status)
            assertEquals(9_500L, reloaded?.bytesDownloaded)
        }

    @Test
    fun `ORIGINAL download streams directly to SAF without internal partFile staging or export copy`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val store = JellyfinOfflineStore(File(tempDir, "direct_saf_store"))
                val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
                val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/SD%3AMovies")
                val createdDocUri =
                    "content://com.android.externalstorage.documents/tree/SD%3AMovies/" +
                        "document/SD%3AMovies%2FInterstellar.mp4"
                val capturedBytes = ByteArrayOutputStream()

                every { safHelper.findOrCreateSubfolderPath(treeUri, null) } returns "SD:Movies"
                every {
                    safHelper.openOrCreateChildDocument(
                        treeUri = treeUri,
                        parentDocumentId = "SD:Movies",
                        fileName = "Interstellar.mp4",
                        mimeType = "video/*",
                        reuseExisting = false,
                    )
                } returns SafEntry("doc-1", createdDocUri, "Interstellar.mp4", "video/*", 0L, 0L)
                every { safHelper.openFileDescriptor(any(), "w") } returns null
                every { safHelper.openOutputStream(any(), "w") } returns capturedBytes

                val engine = JellyfinDownloadEngine(store, safHelper)
                val partFile = File(tempDir, "should_not_exist.mkv.part")
                val record =
                    JellyfinOfflineDownloadRecord(
                        id = "dl-direct",
                        itemId = "jf-direct",
                        title = "Interstellar",
                        format = JellyfinDownloadFormat.ORIGINAL,
                        downloadUrl = server.url("/Items/jf-direct/Download").toString(),
                        fileName = "Interstellar.mkv",
                        partFilePath = partFile.absolutePath,
                    )
                store.upsertDownload(record)

                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "video/mp4")
                        .setBody("direct-to-saf-video-payload"),
                )

                var exportCalled = false
                val result =
                    engine.executeDownload(
                        record = record,
                        okHttpClient = OkHttpClient(),
                        authHeader = "MediaBrowser Token=\"tok\"",
                        freeSpaceBytesProvider = { 10L * 1024L * 1024L * 1024L },
                        exportToDestination = { _, _ ->
                            exportCalled = true
                            error("exportToDestination should not be called for direct-to-SAF ORIGINAL")
                        },
                        directSafDestination = JellyfinDirectSafDestination(treeUri = treeUri, subFolderPath = null),
                    )

                assertTrue(result.isSuccess)
                assertFalse(exportCalled)
                assertFalse(partFile.exists())
                assertEquals("direct-to-saf-video-payload", capturedBytes.toString(Charsets.UTF_8.name()))
                val saved = store.getDownload("dl-direct")
                assertEquals(JellyfinOfflineDownloadStatus.COMPLETED, saved?.status)
                assertEquals("Interstellar.mp4", saved?.fileName)
                assertEquals(createdDocUri, saved?.documentUri)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `direct-to-SAF rejects insufficient space after Content-Length and cancelAndCleanup deletes partial SAF orphan`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val store = JellyfinOfflineStore(File(tempDir, "saf_space_store"))
                val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
                val treeUri = Uri.parse("content://tree/videos")
                every { safHelper.findOrCreateSubfolderPath(treeUri, "Show/Season 01") } returns "doc-season"

                val engine = JellyfinDownloadEngine(store, safHelper)
                val rec =
                    JellyfinOfflineDownloadRecord(
                        id = "dl-nospace",
                        itemId = "jf-nospace",
                        title = "Huge Episode",
                        format = JellyfinDownloadFormat.ORIGINAL,
                        downloadUrl = server.url("/Items/jf-nospace/Download").toString(),
                        fileName = "Episode.mkv",
                        totalBytes = 0L,
                    )
                store.upsertDownload(rec)

                // Content-Length is 200 MB, free space is only 100 MB (passes initial 64 MB check, fails post-header check)
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("x")
                        .setHeader("Content-Length", (200L * 1024L * 1024L).toString()),
                )

                val failResult =
                    engine.executeDownload(
                        record = rec,
                        okHttpClient = OkHttpClient(),
                        authHeader = null,
                        freeSpaceBytesProvider = { 100L * 1024L * 1024L },
                        exportToDestination = { _, _ -> "" },
                        directSafDestination = JellyfinDirectSafDestination(treeUri = treeUri, subFolderPath = "Show/Season 01"),
                    )
                assertTrue(failResult.isFailure)
                assertEquals(JellyfinOfflineDownloadStatus.FAILED, store.getDownload("dl-nospace")?.status)
                verify(exactly = 0) { safHelper.openOrCreateChildDocument(any(), any(), any(), any(), any()) }

                // Cancel deletes partial SAF document and clears documentUri
                val partialUri = "content://tree/videos/doc/partial.mkv"
                store.upsertDownload(
                    rec.copy(
                        id = "dl-partial",
                        status = JellyfinOfflineDownloadStatus.PAUSED,
                        documentUri = partialUri,
                        bytesDownloaded = 1024L,
                    ),
                )
                engine.cancelAndCleanup("dl-partial")
                verify(exactly = 1) { safHelper.deleteDocument(partialUri) }
                val cancelled = store.getDownload("dl-partial")
                assertEquals(JellyfinOfflineDownloadStatus.CANCELLED, cancelled?.status)
                assertNull(cancelled?.documentUri)

                // Completed download is protected from cancelAndCleanup deletion
                val completedUri = "content://tree/videos/doc/done.mkv"
                store.upsertDownload(
                    rec.copy(
                        id = "dl-done",
                        status = JellyfinOfflineDownloadStatus.COMPLETED,
                        documentUri = completedUri,
                        bytesDownloaded = 2048L,
                    ),
                )
                engine.cancelAndCleanup("dl-done")
                verify(exactly = 0) { safHelper.deleteDocument(completedUri) }
                assertEquals(JellyfinOfflineDownloadStatus.COMPLETED, store.getDownload("dl-done")?.status)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `selectJellyfinDownloadsToStart enforces single-active concurrency cap in FIFO order`() {
        val r1 =
            JellyfinOfflineDownloadRecord(
                id = "d1",
                itemId = "i1",
                title = "Movie 1",
                status = JellyfinOfflineDownloadStatus.QUEUED,
                createdAt = 100L,
            )
        val r2 =
            JellyfinOfflineDownloadRecord(
                id = "d2",
                itemId = "i2",
                title = "Movie 2",
                status = JellyfinOfflineDownloadStatus.QUEUED,
                createdAt = 200L,
            )
        val r3 =
            JellyfinOfflineDownloadRecord(
                id = "d3",
                itemId = "i3",
                title = "Movie 3",
                status = JellyfinOfflineDownloadStatus.PAUSED,
                createdAt = 50L,
            )

        // With 0 active, starts only the oldest QUEUED download (d1), skipping PAUSED (d3)
        val firstBatch = selectJellyfinDownloadsToStart(listOf(r2, r1, r3))
        assertEquals(listOf("d1"), firstBatch.map { it.id })

        // While d1 is active, starts 0 additional downloads
        val whileActive = selectJellyfinDownloadsToStart(listOf(r2, r1, r3), activeIds = setOf("d1"))
        assertTrue(whileActive.isEmpty())

        // If d1 enters transient retry backoff, d2 can start
        val duringBackoff = selectJellyfinDownloadsToStart(listOf(r2, r1, r3), backoffIds = setOf("d1"))
        assertEquals(listOf("d2"), duringBackoff.map { it.id })
    }
}
