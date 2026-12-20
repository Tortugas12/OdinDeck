package dev.odindeck.launcher.ui.jellyfin

import android.view.KeyEvent
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadQueueManager
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineStore
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanResult
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanStatus
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoScanner
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class Rev88PlayerFallbackAndSafeRemoveTest {
    @Test
    fun `isPlayerFallbackKeyCode matches D-pad and confirm keys and excludes other buttons`() {
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_DPAD_UP))
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_ENTER))
        assertTrue(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_BUTTON_A))
        assertFalse(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_BUTTON_B))
        assertFalse(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_BUTTON_L1))
        assertFalse(isPlayerFallbackKeyCode(KeyEvent.KEYCODE_BUTTON_R1))
    }

    @Test
    fun `resolvePlayerFallbackKeyAction wakes HUD for all 4 D-pad directions and toggles play on confirm`() {
        assertNull(
            resolvePlayerFallbackKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                showTrackPicker = false,
                playerHasFocus = true,
            ),
        )
        assertNull(
            resolvePlayerFallbackKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_CENTER,
                showTrackPicker = true,
                playerHasFocus = false,
            ),
        )

        assertEquals(
            PlayerFallbackKeyAction.WAKE_HUD,
            resolvePlayerFallbackKeyAction(KeyEvent.KEYCODE_DPAD_UP, showTrackPicker = false, playerHasFocus = false),
        )
        assertEquals(
            PlayerFallbackKeyAction.WAKE_HUD,
            resolvePlayerFallbackKeyAction(KeyEvent.KEYCODE_DPAD_DOWN, showTrackPicker = false, playerHasFocus = false),
        )
        assertEquals(
            PlayerFallbackKeyAction.WAKE_HUD,
            resolvePlayerFallbackKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, showTrackPicker = false, playerHasFocus = false),
        )
        assertEquals(
            PlayerFallbackKeyAction.WAKE_HUD,
            resolvePlayerFallbackKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, showTrackPicker = false, playerHasFocus = false),
        )
        assertEquals(
            PlayerFallbackKeyAction.TOGGLE_PLAY_PAUSE,
            resolvePlayerFallbackKeyAction(KeyEvent.KEYCODE_BUTTON_A, showTrackPicker = false, playerHasFocus = false),
        )
        assertEquals(
            PlayerFallbackKeyAction.TOGGLE_PLAY_PAUSE,
            resolvePlayerFallbackKeyAction(KeyEvent.KEYCODE_DPAD_CENTER, showTrackPicker = false, playerHasFocus = false),
        )
    }

    @Test
    fun `removeDownload and clearFinishedDownloads never delete local SAF video files`(
        @TempDir tempDir: File,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = JellyfinOfflineStore(File(tempDir, "store_safe_remove"))
        store.upsertDownload(
            JellyfinOfflineDownloadRecord(
                id = "dl-done",
                itemId = "jf-done",
                title = "Completed Movie",
                format = JellyfinDownloadFormat.ORIGINAL,
                documentUri = "content://movies/completed.mkv",
                status = JellyfinOfflineDownloadStatus.COMPLETED,
                createdAt = 100L,
                updatedAt = 200L,
            ),
        )
        val queueManager = mockk<JellyfinDownloadQueueManager>(relaxed = true)
        val scanner = mockk<LocalVideoScanner>(relaxed = true)
        val themeRepo = mockk<ThemePackRepository>(relaxed = true)
        every { themeRepo.observePreferences() } returns MutableStateFlow(LauncherPreferences(jellyfinMoviesFolderUri = "content://movies"))
        every { scanner.scanFolders(any(), any(), any()) } returns
            LocalFolderScanResult(
                LocalFolderScanStatus.OK,
                listOf(
                    LocalVideoFile(
                        id = "local:completed",
                        title = "Completed Movie",
                        uri = "content://movies/completed.mkv",
                        fileName = "completed.mkv",
                        mimeType = "video/x-matroska",
                        sizeBytes = 1024L,
                    ),
                ),
                "Movies",
            )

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

        vm.removeDownload("dl-done")
        advanceUntilIdle()
        coVerify(exactly = 1) { queueManager.removeDownload("dl-done", deleteLocalFile = false) }
        verify(exactly = 0) { scanner.deleteLocalFile(any()) }

        vm.clearFinishedDownloads()
        advanceUntilIdle()
        val remaining = store.manifest.value.downloads
        assertTrue(remaining.isEmpty())
        verify(exactly = 0) { scanner.deleteLocalFile(any()) }
        assertEquals(1, vm.uiState.value.localVideos.size)

        // Deleting from Media Detail after the Device Downloads entry was cleared still deletes the file on disk
        every { scanner.deleteLocalFile("content://movies/completed.mkv") } returns true
        val localVideo =
            vm.uiState.value.localVideos
                .single()
        vm.deleteLocalVideo(localVideo)
        advanceUntilIdle()
        verify(exactly = 1) { scanner.deleteLocalFile("content://movies/completed.mkv") }
        assertEquals("Deleted local file: completed.mkv", vm.uiState.value.actionMessage)
        assertNull(vm.uiState.value.actionError)
    }
}
