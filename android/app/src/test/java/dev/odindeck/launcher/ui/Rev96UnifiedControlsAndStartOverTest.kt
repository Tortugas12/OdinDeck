package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.detail.GamePrimaryAction
import dev.odindeck.launcher.ui.detail.resolveGamePrimaryAction
import dev.odindeck.launcher.ui.detail.resolveManagedLocalRomInfo
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.jellyfin.JellyfinPlayerHudCallbacks
import dev.odindeck.launcher.ui.jellyfin.MediaPrimaryPlayTarget
import dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem
import dev.odindeck.launcher.ui.jellyfin.resolveMediaPrimaryPlayTarget
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class Rev96UnifiedControlsAndStartOverTest {
    private val installedRommGame =
        GameItem(
            id = "romm_1",
            remoteId = "101",
            platformId = "snes",
            title = "Chrono Trigger",
            sortTitle = "chrono trigger",
            platformSlug = "snes",
            sourceType = SourceType.ROMM,
            isInstalled = true,
            localPath = "/tmp/chrono.sfc",
        )

    private val uninstalledRommGame =
        GameItem(
            id = "romm_2",
            remoteId = "102",
            platformId = "snes",
            title = "Super Metroid",
            sortTitle = "super metroid",
            platformSlug = "snes",
            sourceType = SourceType.ROMM,
            isInstalled = false,
            localPath = null,
        )

    @Test
    fun `resolveGamePrimaryAction launches installed games and opens details for uninstalled games`() {
        assertEquals(GamePrimaryAction.LAUNCH, resolveGamePrimaryAction(installedRommGame))
        assertEquals(GamePrimaryAction.OPEN_DETAILS, resolveGamePrimaryAction(uninstalledRommGame))
        val uninstalledPc =
            installedRommGame.copy(id = "pc_1", sourceType = SourceType.PLAYNITE_PC, isInstalled = false, localPath = null)
        assertEquals(GamePrimaryAction.OPEN_DETAILS, resolveGamePrimaryAction(uninstalledPc))
    }

    @Test
    fun `gamepad X on game opens Game Details directly without opening any modal`() {
        var openedGame: GameItem? = null
        var modalUpdated = false
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.QUICK_ACTIONS,
            navState = ConsoleNavState(activeTab = ConsoleTab.ALL_GAMES),
            focusState = HostFocusState(focusedGame = installedRommGame),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = { modalUpdated = true },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onOpenGameDetails = { openedGame = it },
        )
        assertEquals(installedRommGame, openedGame)
        assertTrue(!modalUpdated)
    }

    @Test
    fun `gamepad X on Media tab and Home Continue Watching opens Media Details directly`() {
        val movie = sampleMovie(id = "mov_1", title = "Dune")
        val unified = UnifiedMediaItem(item = movie, isStreaming = true, isLocal = false)
        var openedOnMedia: UnifiedMediaItem? = null
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.QUICK_ACTIONS,
            navState = ConsoleNavState(activeTab = ConsoleTab.MEDIA),
            focusState = HostFocusState(focusedMedia = unified),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onOpenMediaDetails = { openedOnMedia = it },
        )
        assertEquals(unified, openedOnMedia)

        var openedOnHome: UnifiedMediaItem? = null
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.QUICK_ACTIONS,
            navState = ConsoleNavState(activeTab = ConsoleTab.HOME),
            focusState = HostFocusState(focusedGame = installedRommGame, focusedMedia = unified),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onOpenMediaDetails = { openedOnHome = it },
        )
        assertEquals(unified, openedOnHome)
    }

    @Test
    fun `resolveManagedLocalRomInfo shows Delete Local File only for managed existing RomM files`(
        @TempDir tempDir: Path,
    ) {
        val romFile = File(tempDir.toFile(), "chrono_trigger.sfc")
        romFile.writeBytes(ByteArray(2048))

        val existing = installedRommGame.copy(localPath = romFile.absolutePath)
        val info = resolveManagedLocalRomInfo(existing)
        assertNotNull(info)
        assertEquals("chrono_trigger.sfc", info!!.fileName)
        assertEquals(2048L, info.sizeBytes)

        val missing = installedRommGame.copy(localPath = File(tempDir.toFile(), "missing.sfc").absolutePath)
        assertNull(resolveManagedLocalRomInfo(missing))

        val uninstalled = existing.copy(isInstalled = false)
        assertNull(resolveManagedLocalRomInfo(uninstalled))

        val localOnlyScan = existing.copy(sourceType = SourceType.LOCAL_ROM)
        assertNull(resolveManagedLocalRomInfo(localOnlyScan))

        val contentUri = existing.copy(localPath = "content://com.android.externalstorage/document/primary%3ARoms%2Fchrono.sfc")
        val contentInfo = resolveManagedLocalRomInfo(contentUri)
        assertNotNull(contentInfo)
        assertEquals("chrono.sfc", contentInfo!!.fileName)
    }

    @Test
    fun `resolveMediaPrimaryPlayTarget prefers local file and resumes movies`() {
        val movie = sampleMovie(id = "m1", title = "Blade Runner", resumePositionMs = 45_000L)
        val local = sampleLocalVideo(id = "l1", fileName = "blade_runner.mkv", jellyfinItemId = "m1", resumePositionMs = 90_000L)

        val both = UnifiedMediaItem(item = movie, isStreaming = true, isLocal = true, localFile = local)
        val localTarget = resolveMediaPrimaryPlayTarget(both)
        assertTrue(localTarget is MediaPrimaryPlayTarget.PlayLocal)
        assertEquals(local, (localTarget as MediaPrimaryPlayTarget.PlayLocal).file)

        val streamOnly = UnifiedMediaItem(item = movie, isStreaming = true, isLocal = false)
        val streamTarget = resolveMediaPrimaryPlayTarget(streamOnly)
        assertTrue(streamTarget is MediaPrimaryPlayTarget.PlayStream)
        assertEquals(movie, (streamTarget as MediaPrimaryPlayTarget.PlayStream).item)
    }

    @Test
    fun `resolveMediaPrimaryPlayTarget picks in-progress or next unwatched TV episode and falls back when none`() {
        val series =
            JellyfinMediaItem(
                id = "show_1",
                title = "Andor",
                type = JellyfinMediaType.SERIES,
            )
        val ep1 = sampleEpisode("e1", 1, 1, isPlayed = true)
        val ep2 = sampleEpisode("e2", 1, 2, isPlayed = false, resumePositionMs = 120_000L)
        val ep3 = sampleEpisode("e3", 1, 3, isPlayed = false)
        val localEp2 =
            sampleLocalVideo(
                id = "loc_e2",
                fileName = "Andor.S01E02.mkv",
                jellyfinItemId = "e2",
                seasonNumber = 1,
                episodeNumber = 2,
                resumePositionMs = 120_000L,
            )

        // In-progress episode with local copy prefers PlayLocal
        val withLocal =
            UnifiedMediaItem(item = series, isStreaming = true, isLocal = true, localEpisodes = listOf(localEp2))
        val targetLocal = resolveMediaPrimaryPlayTarget(withLocal, listOf(ep1, ep2, ep3))
        assertTrue(targetLocal is MediaPrimaryPlayTarget.PlayLocal)
        assertEquals(localEp2, (targetLocal as MediaPrimaryPlayTarget.PlayLocal).file)

        // Unwatched stream episode when none in-progress
        val streamOnly = UnifiedMediaItem(item = series, isStreaming = true, isLocal = false)
        val targetUnwatched = resolveMediaPrimaryPlayTarget(streamOnly, listOf(ep1, ep2.copy(resumePositionMs = 0L), ep3))
        assertTrue(targetUnwatched is MediaPrimaryPlayTarget.PlayStream)
        assertEquals("e2", (targetUnwatched as MediaPrimaryPlayTarget.PlayStream).item.id)

        // All episodes watched -> fallback to OpenDetails
        val targetAllWatched =
            resolveMediaPrimaryPlayTarget(streamOnly, listOf(ep1, ep2.copy(isPlayed = true), ep3.copy(isPlayed = true)))
        assertTrue(targetAllWatched is MediaPrimaryPlayTarget.OpenDetails)

        // No episodes -> fallback to OpenDetails
        val targetEmpty = resolveMediaPrimaryPlayTarget(streamOnly, emptyList())
        assertTrue(targetEmpty is MediaPrimaryPlayTarget.OpenDetails)
    }

    @Test
    fun `button hints show Play and Details across Home, Library, and Media with dynamic uninstalled label`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val settings = SettingsFocusState()

        val homeInstalled = resolveHintBarLayout(home, settings, null, focusedGameIsInstalled = true).contextual
        assertEquals("Play", homeInstalled.first { it.button == "CONFIRM" }.label)
        assertEquals("Details", homeInstalled.first { it.button == "X" }.label)

        val homeUninstalled = resolveHintBarLayout(home, settings, null, focusedGameIsInstalled = false).contextual
        assertEquals("Details", homeUninstalled.first { it.button == "CONFIRM" }.label)
        assertEquals("Details", homeUninstalled.first { it.button == "X" }.label)

        val library = ConsoleNavReducer.selectTab(home, ConsoleTab.ALL_GAMES)
        val libraryInstalled = resolveHintBarLayout(library, settings, null, focusedGameIsInstalled = true).contextual
        assertEquals("Play", libraryInstalled.first { it.button == "CONFIRM" }.label)
        assertEquals("Details", libraryInstalled.first { it.button == "X" }.label)

        val libraryUninstalled = resolveHintBarLayout(library, settings, null, focusedGameIsInstalled = false).contextual
        assertEquals("Details", libraryUninstalled.first { it.button == "CONFIRM" }.label)

        val media = ConsoleNavReducer.selectTab(home, ConsoleTab.MEDIA)
        val mediaHints = resolveHintBarLayout(media, settings, null).contextual
        assertEquals("Play", mediaHints.first { it.button == "CONFIRM" }.label)
        assertEquals("Details", mediaHints.first { it.button == "X" }.label)
    }

    @Test
    fun `JellyfinPlayerHudCallbacks supports Start Over action`() {
        var startedOver = false
        val callbacks =
            JellyfinPlayerHudCallbacks(
                onTogglePlayPause = {},
                onSeekBy = {},
                onSeekTo = {},
                onStartOver = { startedOver = true },
                onPrevEpisode = {},
                onNextEpisode = {},
                onOpenTrackPicker = {},
                onOpenExternalPlayer = {},
                onRetry = {},
                onExit = {},
            )
        callbacks.onStartOver()
        assertTrue(startedOver)
    }

    private fun sampleMovie(
        id: String,
        title: String,
        resumePositionMs: Long = 0L,
    ) = JellyfinMediaItem(
        id = id,
        title = title,
        type = JellyfinMediaType.MOVIE,
        resumePositionMs = resumePositionMs,
    )

    private fun sampleEpisode(
        id: String,
        season: Int,
        episode: Int,
        isPlayed: Boolean,
        resumePositionMs: Long = 0L,
    ) = JellyfinMediaItem(
        id = id,
        title = "Episode $episode",
        type = JellyfinMediaType.EPISODE,
        seriesId = "show_1",
        seriesName = "Andor",
        seasonNumber = season,
        episodeNumber = episode,
        isPlayed = isPlayed,
        resumePositionMs = resumePositionMs,
    )

    private fun sampleLocalVideo(
        id: String,
        fileName: String,
        jellyfinItemId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        resumePositionMs: Long = 0L,
    ) = LocalVideoFile(
        id = id,
        title = fileName,
        uri = "content://videos/$fileName",
        fileName = fileName,
        mimeType = "video/x-matroska",
        sizeBytes = 1024L * 1024L,
        resumePositionMs = resumePositionMs,
        isPlayed = false,
        jellyfinItemId = jellyfinItemId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )
}
