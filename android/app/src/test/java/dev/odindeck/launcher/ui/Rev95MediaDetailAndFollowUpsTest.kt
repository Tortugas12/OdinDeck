package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.display.CompanionMediaInspectorState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinRetryTracker
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinStorageFallbackNotice
import dev.odindeck.launcher.data.jellyfin.offline.MAX_JELLYFIN_TRANSIENT_RETRIES
import dev.odindeck.launcher.data.jellyfin.offline.RetryCountStore
import dev.odindeck.launcher.data.jellyfin.offline.shouldRescheduleJellyfinDownloadJob
import dev.odindeck.launcher.ui.companion.buildCompanionMediaDisplaySummary
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.jellyfin.buildMediaDetailSubtitle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev95MediaDetailAndFollowUpsTest {
    private val sampleMovie =
        JellyfinMediaItem(
            id = "movie-cars",
            title = "Cars",
            type = JellyfinMediaType.MOVIE,
            year = 2006,
            runtimeMs = 116 * 60_000L,
            communityRating = 7.0f,
            genres = listOf("Adventure", "Animation", "Comedy"),
            overview = "Lightning McQueen gets detoured in Radiator Springs.",
            primaryImageUrl = "https://img/cars-poster.jpg",
            backdropImageUrl = "https://img/cars-backdrop.jpg",
        )

    private val sampleSeries =
        JellyfinMediaItem(
            id = "series-1",
            title = "Severance",
            type = JellyfinMediaType.SERIES,
            year = 2022,
            communityRating = 8.7f,
            genres = listOf("Drama", "Sci-Fi"),
            overview = "Office workers undergo a surgical procedure.",
            backdropImageUrl = "https://img/sev-backdrop.jpg",
        )

    private val sampleEpisode =
        JellyfinMediaItem(
            id = "ep-1",
            title = "Good News About Hell",
            type = JellyfinMediaType.EPISODE,
            seriesName = "Severance",
            seasonNumber = 1,
            episodeNumber = 1,
            runtimeMs = 57 * 60_000L,
            overview = "Mark leads a team of office workers.",
            backdropImageUrl = "https://img/sev-s1e1.jpg",
        )

    private val sampleGame =
        GameItem(
            id = "game-1",
            remoteId = "rem-1",
            title = "007: Quantum of Solace",
            sortTitle = "007",
            platformId = "ps2",
            platformSlug = "ps2",
            sourceType = SourceType.LOCAL_ROM,
            isInstalled = false,
        )

    @Test
    fun `top nav bar is hidden when media detail is open and shown again on exit`() {
        val mediaTabNav = ConsoleNavState(activeTab = ConsoleTab.MEDIA)

        assertTrue(HostNavCoordinator.shouldShowShellHud(mediaTabNav, HostModalState()))
        assertFalse(HostNavCoordinator.shouldShowShellHud(mediaTabNav, HostModalState(hasMediaDetailOpen = true)))
    }

    @Test
    fun `back and recenter xr anchor exit media detail cleanly`() {
        val mediaTabNav = ConsoleNavState(activeTab = ConsoleTab.MEDIA)
        val detailOpen = HostModalState(hasMediaDetailOpen = true)
        var backCalls = 0
        var recenterCalls = 0

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.RECENTER_XR_ANCHOR,
            navState = mediaTabNav,
            focusState = HostFocusState(),
            modalState = detailOpen,
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCalls += 1 },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCalls += 1 },
        )
        assertEquals(1, backCalls)
        assertEquals(0, recenterCalls)

        var dismissedModal = false
        var feedbackFired = false
        HostNavCoordinator.dispatchBack(
            state =
                ShellUiState(
                    navState = mediaTabNav,
                    isSyncing = false,
                    activeDownloadCount = 0,
                    swapNintendoButtons = false,
                    activeBanner = null,
                    activeConflict = null,
                    modalState = detailOpen,
                    settingsFocusState =
                        dev.odindeck.launcher.ui.settings.SettingsFocusReducer
                            .initial(),
                    filterEditingFieldKey = null,
                ),
            onClearFilterEdit = {},
            onUpdateSettingsFocus = {},
            onDismissModal = { dismissedModal = true },
            onApplyNav = {},
            onBackFeedback = { feedbackFired = true },
        )
        assertTrue(dismissedModal)
        assertTrue(feedbackFired)
    }

    @Test
    fun `dismiss peel order preserves media detail until blocking dialogs drawers and inner dialogs close`() {
        val stacked =
            HostModalState(
                assignCollectionsGame = sampleGame,
                activeDrawer = ActiveDrawer.APPS,
                hasMediaDetailDialogOpen = true,
                hasMediaDetailOpen = true,
            )

        val step1 = HostNavCoordinator.dismissTopModalLayer(stacked)
        assertNull(step1.assignCollectionsGame)
        assertEquals(ActiveDrawer.APPS, step1.activeDrawer)
        assertTrue(step1.hasMediaDetailDialogOpen)
        assertTrue(step1.hasMediaDetailOpen)

        val step2 = HostNavCoordinator.dismissTopModalLayer(step1)
        assertNull(step2.activeDrawer)
        assertTrue(step2.hasMediaDetailDialogOpen)
        assertTrue(step2.hasMediaDetailOpen)

        val step3 = HostNavCoordinator.dismissTopModalLayer(step2)
        assertFalse(step3.hasMediaDetailDialogOpen)
        assertTrue(step3.hasMediaDetailOpen)

        val step4 = HostNavCoordinator.dismissTopModalLayer(step3)
        assertFalse(step4.hasMediaDetailOpen)
        assertTrue(HostNavCoordinator.shouldClearMediaDetailOnDismiss(step3, step4))
    }

    @Test
    fun `companion session bus publishes movie and focused tv episode and clears cleanly`() {
        val bus = CompanionSessionBus()
        assertNull(bus.focusedMedia.value)

        val movieState = CompanionMediaInspectorState(item = sampleMovie, isStreaming = true, isLocal = true)
        bus.updateFocusedMedia(movieState)
        assertEquals(movieState, bus.focusedMedia.value)

        val movieSummary = buildCompanionMediaDisplaySummary(movieState)
        assertEquals("Cars", movieSummary.title)
        assertEquals("Movie · Jellyfin · Local", movieSummary.subtitle)
        assertEquals("https://img/cars-backdrop.jpg", movieSummary.heroImageUrl)
        assertNull(movieSummary.episodeBadge)

        val episodeState =
            CompanionMediaInspectorState(
                item = sampleSeries,
                isStreaming = true,
                isLocal = false,
                focusedEpisode = sampleEpisode,
            )
        bus.updateFocusedMedia(episodeState)
        val epSummary = buildCompanionMediaDisplaySummary(episodeState)
        assertEquals("Good News About Hell", epSummary.title)
        assertEquals("Severance · TV Series · Jellyfin", epSummary.subtitle)
        assertEquals("S1E1", epSummary.episodeBadge)
        assertEquals("https://img/sev-s1e1.jpg", epSummary.heroImageUrl)
        assertEquals("Mark leads a team of office workers.", epSummary.overview)

        bus.updateFocusedMedia(null)
        assertNull(bus.focusedMedia.value)
    }

    @Test
    fun `media detail subtitle matches Movie and TV Series format`() {
        assertEquals("Movie · Jellyfin", buildMediaDetailSubtitle(sampleMovie, isStreaming = true, isLocal = false))
        assertEquals("Movie · Jellyfin · Local", buildMediaDetailSubtitle(sampleMovie, isStreaming = true, isLocal = true))
        assertEquals("TV Series · Jellyfin", buildMediaDetailSubtitle(sampleSeries, isStreaming = true, isLocal = false))
        assertEquals("Movie · Local", buildMediaDetailSubtitle(sampleMovie, isStreaming = false, isLocal = true))
    }

    @Test
    fun `jellyfin retry tracker persists across recreation and fixes off by one retry limit`() {
        val backingMap = mutableMapOf<String, Int>()
        val fakeStore =
            object : RetryCountStore {
                override fun get(downloadId: String): Int = backingMap[downloadId] ?: 0

                override fun put(
                    downloadId: String,
                    count: Int,
                ) {
                    backingMap[downloadId] = count
                }

                override fun remove(downloadId: String) {
                    backingMap.remove(downloadId)
                }
            }

        val trackerA = JellyfinRetryTracker(fakeStore)
        val attempt1 = trackerA.recordFailure("dl-1")
        assertEquals(1, attempt1)
        assertTrue(shouldRescheduleJellyfinDownloadJob(true, JellyfinOfflineDownloadStatus.QUEUED, attempt1))

        // Simulate JobService recreation using the same backing store.
        val trackerB = JellyfinRetryTracker(fakeStore)
        val attempt2 = trackerB.recordFailure("dl-1")
        assertEquals(2, attempt2)
        assertTrue(shouldRescheduleJellyfinDownloadJob(true, JellyfinOfflineDownloadStatus.QUEUED, attempt2))

        val attempt3 = trackerB.recordFailure("dl-1")
        assertEquals(MAX_JELLYFIN_TRANSIENT_RETRIES, attempt3)
        assertFalse(shouldRescheduleJellyfinDownloadJob(true, JellyfinOfflineDownloadStatus.QUEUED, attempt3))

        trackerB.clear("dl-1")
        assertEquals(0, trackerA.currentCount("dl-1"))
    }

    @Test
    fun `fallback notices surface ephemeral secret and saf fallback warnings cleanly`() {
        JellyfinStorageFallbackNotice.clear()
        assertTrue(resolveFallbackNoticeMessages(secretFallbackActive = false, safFallbackWarning = null).isEmpty())

        JellyfinStorageFallbackNotice.report("Cars.mkv", "SAF export failed")
        val safWarning = JellyfinStorageFallbackNotice.warningMessage.value
        assertEquals("Saved Cars.mkv to internal storage (SAF export failed).", safWarning)

        val messages = resolveFallbackNoticeMessages(secretFallbackActive = true, safFallbackWarning = safWarning)
        assertEquals(2, messages.size)
        assertTrue(messages[0].contains("Secure credential storage unavailable"))
        assertEquals(safWarning, messages[1])

        JellyfinStorageFallbackNotice.clear()
        assertNull(JellyfinStorageFallbackNotice.warningMessage.value)
    }
}
