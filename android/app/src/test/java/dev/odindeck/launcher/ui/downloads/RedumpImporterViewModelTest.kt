package dev.odindeck.launcher.ui.downloads

import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.redump.RedumpActionResponseDto
import dev.odindeck.launcher.data.redump.RedumpAuthManager
import dev.odindeck.launcher.data.redump.RedumpCatalogDto
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.redump.RedumpCatalogSearchResponseDto
import dev.odindeck.launcher.data.redump.RedumpLiveStatusResponseDto
import dev.odindeck.launcher.data.redump.RedumpLiveTorrentDto
import dev.odindeck.launcher.data.redump.RedumpRepository
import dev.odindeck.launcher.data.redump.RedumpTrashItemDto
import dev.odindeck.launcher.data.redump.RedumpUserDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RedumpImporterViewModelTest {
    @Test
    fun `resolveVisibleDownloadsSubTabs hides sub-tabs when unconfigured and omits Trash`() {
        assertEquals(
            listOf(DownloadsSubTab.DEVICE),
            resolveVisibleDownloadsSubTabs(isRedumpActive = false),
        )
        assertEquals(
            listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT),
            resolveVisibleDownloadsSubTabs(isRedumpActive = true),
        )
        assertEquals(
            listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT, DownloadsSubTab.TRASH),
            resolveVisibleDownloadsSubTabs(isRedumpActive = true, canViewTrash = true),
        )
        assertEquals(
            listOf(DownloadsSubTab.DEVICE),
            resolveVisibleDownloadsSubTabs(isRedumpActive = false, canViewTrash = true),
        )
        assertEquals(
            DownloadsSubTab.DEVICE,
            sanitizeSelectedDownloadsSubTab(DownloadsSubTab.QBITTORRENT, listOf(DownloadsSubTab.DEVICE)),
        )
    }

    @Test
    fun `resolveRedumpPermissions maps admin and granular permission flags accurately`() {
        val admin = resolveRedumpPermissions(RedumpUserDto(username = "root", role = "admin"))
        assertTrue(admin.isAdmin)
        assertTrue(admin.canDownload)
        assertTrue(admin.canViewTrash)
        assertTrue(admin.canEmptyTrash)

        val downloader =
            resolveRedumpPermissions(
                RedumpUserDto(username = "dl", role = "user", permissions = mapOf("download_games" to true)),
            )
        assertFalse(downloader.isAdmin)
        assertTrue(downloader.canDownload)
        assertFalse(downloader.canViewTrash)
        assertFalse(downloader.canEmptyTrash)

        val trashViewer =
            resolveRedumpPermissions(
                RedumpUserDto(username = "mod", role = "user", permissions = mapOf("restore_trash" to true)),
            )
        assertFalse(trashViewer.canDownload)
        assertTrue(trashViewer.canViewTrash)
        assertFalse(trashViewer.canEmptyTrash)
    }

    @Test
    fun `mergeLiveQueueItems classifies active importing and seeding items`() {
        val live =
            mapOf(
                "hash_dl" to
                    RedumpLiveTorrentDto(
                        name = "PS2 Pack",
                        progressPct = 42.0,
                        downloadSpeed = 2_000_000,
                        state = "downloading",
                        etaSeconds = 120,
                    ),
                "hash_imp" to RedumpLiveTorrentDto(name = "GC Pack", progressPct = 100.0, downloadSpeed = 0, state = "pausedUP"),
                "hash_seed" to
                    RedumpLiveTorrentDto(
                        name = "PSP Pack",
                        progressPct = 100.0,
                        uploadSpeed = 500_000,
                        state = "uploading",
                        ratio = 1.5,
                        seedingTimeSeconds = 3600,
                    ),
            )
        val queued =
            listOf(
                RedumpCatalogGameDto(
                    catalogId = 10,
                    infoHash = "hash_dl",
                    systemSlug = "ps2",
                    gameGroup = "Burnout 3",
                    fileIndices = listOf(4, 5),
                ),
                RedumpCatalogGameDto(
                    catalogId = 11,
                    infoHash = "hash_imp",
                    systemSlug = "gc",
                    gameGroup = "Metroid Prime",
                    fileIndices = listOf(1),
                ),
            )
        val catalogs =
            listOf(
                RedumpCatalogDto(id = 12, infoHash = "hash_seed", name = "PSP USA Redump", systemSlug = "psp"),
            )

        val merged = mergeLiveQueueItems(live, queued, catalogs)

        assertEquals(3, merged.size)
        assertEquals(RedumpLiveItemKind.ACTIVE_DOWNLOAD, merged[0].kind)
        assertEquals("Burnout 3", merged[0].title)
        assertTrue(merged[0].canCancelPriority)
        assertEquals(RedumpLiveItemKind.IMPORTING, merged[1].kind)
        assertEquals("Metroid Prime", merged[1].title)
        assertEquals(RedumpLiveItemKind.SEEDING, merged[2].kind)
        assertEquals("PSP USA Redump", merged[2].title)
        assertEquals("1h", merged[2].seedTimeText)
    }

    @Test
    fun `saveAndTestConnection populates permissions catalogs and live status`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val configFlow = MutableStateFlow<ServerConfigEntity?>(null)
            val authManager = mockk<RedumpAuthManager>(relaxed = true)
            val repository = mockk<RedumpRepository>(relaxed = true)
            every { authManager.observeConfig() } returns configFlow
            every { authManager.getStoredToken() } returns "ri_token_123"
            coEvery { authManager.probeReachableBaseUrl("http://192.168.1.50:8765", false) } returns "http://192.168.1.50:8765"
            coEvery { authManager.verifyCurrentConnection() } returns
                RedumpAuthManager.AuthCheckResult.Authenticated(
                    baseUrl = "http://192.168.1.50:8765",
                    user = RedumpUserDto(id = 1, username = "admin", role = "admin"),
                )
            coEvery { repository.listCatalogs() } returns
                RedumpRepository.RedumpResult.Success(
                    listOf(
                        RedumpCatalogDto(id = 1, infoHash = "h1", name = "PS2", systemSlug = "ps2"),
                        RedumpCatalogDto(id = 2, infoHash = "h2", name = "GC", systemSlug = "gc"),
                    ),
                    "http://192.168.1.50:8765",
                )

            val vm = RedumpImporterViewModel(authManager, repository, dispatcher)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isConfigured)

            vm.saveAndTestConnection("http://192.168.1.50:8765", "ri_token_123", trustSelfSigned = false)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertTrue(state.isConfigured)
            assertTrue(state.isConnected)
            assertTrue(state.permissions.canDownload)
            assertTrue(state.permissions.canViewTrash)
            assertTrue(state.permissions.canEmptyTrash)
            assertEquals(listOf("gc", "ps2"), state.availableSystems)
            assertEquals(3, state.visibleSubTabs.size)
        }

    @Test
    fun `permission gates block unauthorized mutations and disconnect resets state`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val configFlow =
                MutableStateFlow<ServerConfigEntity?>(
                    ServerConfigEntity(
                        key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                        baseUrl = "http://192.168.1.50:8765",
                        isEnabled = true,
                    ),
                )
            val authManager = mockk<RedumpAuthManager>(relaxed = true)
            val repository = mockk<RedumpRepository>(relaxed = true)
            every { authManager.observeConfig() } returns configFlow
            every { authManager.getStoredToken() } returns "ri_viewer_token"
            every { authManager.getTailscaleUrl(any()) } returns ""
            coEvery { repository.getMe() } returns
                RedumpRepository.RedumpResult.Success(
                    RedumpUserDto(username = "viewer", role = "viewer", permissions = mapOf("restore_trash" to true)),
                    "http://192.168.1.50:8765",
                )
            coEvery { repository.listCatalogs() } returns
                RedumpRepository.RedumpResult.Success(emptyList(), "http://192.168.1.50:8765")
            coEvery { repository.listTrash() } returns
                RedumpRepository.RedumpResult.Success(
                    listOf(RedumpTrashItemDto(id = "t1", displayName = "Game.chd", canRestore = true)),
                    "http://192.168.1.50:8765",
                )
            coEvery { repository.restoreTrashItem("t1") } returns
                RedumpRepository.RedumpResult.Success(RedumpActionResponseDto(), "http://192.168.1.50:8765")
            coEvery { repository.searchCatalog(any(), any(), any(), any(), any(), any(), any()) } returns
                RedumpRepository.RedumpResult.Success(RedumpCatalogSearchResponseDto(), "http://192.168.1.50:8765")
            coEvery { repository.getLiveStatus() } returns
                RedumpRepository.RedumpResult.Success(RedumpLiveStatusResponseDto(), "http://192.168.1.50:8765")

            val vm = RedumpImporterViewModel(authManager, repository, dispatcher)
            advanceUntilIdle()
            vm.refreshSession()
            advanceUntilIdle()

            // Viewer cannot queue downloads or empty trash
            vm.queueGameDownload(RedumpCatalogGameDto(catalogId = 1, gameGroup = "Test", fileIndices = listOf(0)))
            val queueError = vm.uiState.value.actionError ?: ""
            assertTrue(queueError.contains("permission"))
            coVerify(exactly = 0) { repository.queueDownload(any(), any()) }

            vm.emptyTrash()
            val emptyTrashError = vm.uiState.value.actionError ?: ""
            assertTrue(emptyTrashError.contains("permission"))
            coVerify(exactly = 0) { repository.emptyTrash() }

            // Viewer with restore_trash CAN list and restore trash
            vm.refreshTrash()
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.trashItems.size)

            vm.restoreTrashItem("t1")
            advanceUntilIdle()
            coVerify(exactly = 1) { repository.restoreTrashItem("t1") }

            // Disconnect hides sub-tabs and resets permissions
            vm.disconnect()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isConfigured)
            assertFalse(vm.uiState.value.permissions.canViewTrash)
            assertEquals(listOf(DownloadsSubTab.DEVICE), vm.uiState.value.visibleSubTabs)
            assertNull(vm.uiState.value.actionError)
        }
}
