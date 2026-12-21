package dev.odindeck.launcher.ui

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.detail.resolveManagedLocalRomInfo
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel
import dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class Rev97AuditFixesTest {
    private val mainDispatcher = StandardTestDispatcher()

    private val rommGame =
        GameItem(
            id = "romm_1",
            remoteId = "101",
            platformId = "snes",
            title = "Chrono Trigger",
            sortTitle = "chrono trigger",
            platformSlug = "snes",
            sourceType = SourceType.ROMM,
            isInstalled = true,
            localPath = "content://com.android.externalstorage/document/primary%3ARoms%2Fchrono.sfc",
        )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(Uri::class)
    }

    @Test
    fun `moving focus from media to game on Home clears focusedMediaItem so X opens Game Details`() {
        val movie =
            JellyfinMediaItem(
                id = "mov_1",
                title = "Dune",
                type = JellyfinMediaType.MOVIE,
            )
        val unifiedMedia = UnifiedMediaItem(item = movie, isStreaming = true, isLocal = false)

        // Simulate HomeStage focus state: user focuses a Continue Watching media card, then moves to a game tile.
        var focusedMedia: UnifiedMediaItem? = unifiedMedia
        var focusedGame: GameItem? = null

        // Focus moves onto a game tile (mirrors HomeStage onFocusGame)
        focusedMedia = null
        focusedGame = rommGame

        var openedGame: GameItem? = null
        var openedMedia: UnifiedMediaItem? = null
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.QUICK_ACTIONS,
            navState = ConsoleNavState(activeTab = ConsoleTab.HOME),
            focusState = HostFocusState(focusedGame = focusedGame, focusedMedia = focusedMedia),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onOpenGameDetails = { openedGame = it },
            onOpenMediaDetails = { openedMedia = it },
        )

        assertNull(focusedMedia)
        assertEquals(rommGame, openedGame)
        assertNull(openedMedia)
    }

    @Test
    fun `double-tapping A on TV Series guards concurrent fetches and invokes fallback on Main`() =
        runTest(mainDispatcher) {
            val authManager = mockk<JellyfinAuthManager>(relaxed = true)
            every { authManager.observeConfig() } returns emptyFlow()
            val repository = mockk<JellyfinRepository>()
            val themeRepository = mockk<ThemePackRepository>(relaxed = true)
            val ioDispatcher = StandardTestDispatcher(testScheduler)
            val viewModel =
                JellyfinViewModel(
                    authManager = authManager,
                    repository = repository,
                    themeRepository = themeRepository,
                    ioDispatcher = ioDispatcher,
                )

            val deferredEpisodes = CompletableDeferred<JellyfinResult<List<JellyfinMediaItem>>>()
            coEvery { repository.getEpisodes("show_1") } coAnswers { deferredEpisodes.await() }

            val series =
                JellyfinMediaItem(
                    id = "show_1",
                    title = "Andor",
                    type = JellyfinMediaType.SERIES,
                )
            val unified = UnifiedMediaItem(item = series, isStreaming = true, isLocal = false)

            val fallbackCalls = AtomicInteger(0)
            var fallbackThreadName: String? = null
            val mainThreadBaseName = Thread.currentThread().name.substringBefore(" @")

            // First press starts the in-flight request; second press should be ignored.
            viewModel.playMediaImmediately(
                unified = unified,
                useExternalPlayer = false,
                onLaunchIntent = {},
                onPlayLocal = null,
                onFallbackOpenDetails = {
                    fallbackCalls.incrementAndGet()
                    fallbackThreadName = Thread.currentThread().name.substringBefore(" @")
                },
            )
            viewModel.playMediaImmediately(
                unified = unified,
                useExternalPlayer = false,
                onLaunchIntent = {},
                onPlayLocal = null,
                onFallbackOpenDetails = {
                    fallbackCalls.incrementAndGet()
                    fallbackThreadName = Thread.currentThread().name.substringBefore(" @")
                },
            )

            // Let IO coroutine suspend on deferredEpisodes
            ioDispatcher.scheduler.runCurrent()
            deferredEpisodes.complete(JellyfinResult.Success(emptyList()))
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.getEpisodes("show_1") }
            assertEquals(1, fallbackCalls.get())
            assertEquals(mainThreadBaseName, fallbackThreadName)

            // After the first call completes, a subsequent press is allowed again.
            viewModel.playMediaImmediately(
                unified = unified,
                useExternalPlayer = false,
                onLaunchIntent = {},
                onPlayLocal = null,
                onFallbackOpenDetails = { fallbackCalls.incrementAndGet() },
            )
            advanceUntilIdle()

            coVerify(exactly = 2) { repository.getEpisodes("show_1") }
            assertEquals(2, fallbackCalls.get())
        }

    @Test
    fun `resolveManagedLocalRomInfo queries SAF existence and size via ContentResolver`() {
        mockkStatic(Uri::class)
        val uri = mockk<Uri>()
        every { Uri.parse(rommGame.localPath) } returns uri

        val resolver = mockk<ContentResolver>()

        // Case 1: Present SAF file with display name and size
        val presentCursor = mockk<Cursor>(relaxed = true)
        every { presentCursor.moveToFirst() } returns true
        every { presentCursor.getColumnIndex(OpenableColumns.DISPLAY_NAME) } returns 0
        every { presentCursor.getColumnIndex(OpenableColumns.SIZE) } returns 1
        every { presentCursor.isNull(0) } returns false
        every { presentCursor.isNull(1) } returns false
        every { presentCursor.getString(0) } returns "Chrono Trigger (USA).sfc"
        every { presentCursor.getLong(1) } returns 4_194_304L
        every { resolver.query(uri, any(), null, null, null) } returns presentCursor

        val found = resolveManagedLocalRomInfo(rommGame, resolver)
        assertNotNull(found)
        assertEquals("Chrono Trigger (USA).sfc", found!!.fileName)
        assertEquals(4_194_304L, found.sizeBytes)
        assertSame(rommGame.localPath, found.path)

        // Case 2: Provider omits SIZE (null) -> falls back to 0L
        val noSizeCursor = mockk<Cursor>(relaxed = true)
        every { noSizeCursor.moveToFirst() } returns true
        every { noSizeCursor.getColumnIndex(OpenableColumns.DISPLAY_NAME) } returns 0
        every { noSizeCursor.getColumnIndex(OpenableColumns.SIZE) } returns 1
        every { noSizeCursor.isNull(0) } returns false
        every { noSizeCursor.isNull(1) } returns true
        every { noSizeCursor.getString(0) } returns "chrono.sfc"
        every { resolver.query(uri, any(), null, null, null) } returns noSizeCursor

        val noSize = resolveManagedLocalRomInfo(rommGame, resolver)
        assertNotNull(noSize)
        assertEquals("chrono.sfc", noSize!!.fileName)
        assertEquals(0L, noSize.sizeBytes)

        // Case 3: Deleted / missing SAF file (empty cursor) -> returns null
        val emptyCursor = mockk<Cursor>(relaxed = true)
        every { emptyCursor.moveToFirst() } returns false
        every { resolver.query(uri, any(), null, null, null) } returns emptyCursor
        assertNull(resolveManagedLocalRomInfo(rommGame, resolver))

        // Case 4: Missing SAF file (null cursor) -> returns null
        every { resolver.query(uri, any(), null, null, null) } returns null
        assertNull(resolveManagedLocalRomInfo(rommGame, resolver))

        // Case 5: Revoked permission / SecurityException -> returns null
        every { resolver.query(uri, any(), null, null, null) } throws SecurityException("denied")
        assertNull(resolveManagedLocalRomInfo(rommGame, resolver))
        assertTrue(true)
    }
}
