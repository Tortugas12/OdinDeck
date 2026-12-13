package dev.odindeck.launcher

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.ui.BackEffect
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.jellyfin.MediaFilterState
import dev.odindeck.launcher.ui.jellyfin.MediaSortMode
import dev.odindeck.launcher.ui.jellyfin.MediaTypeFilter
import dev.odindeck.launcher.ui.jellyfin.MediaWatchFilter
import dev.odindeck.launcher.ui.jellyfin.applyMediaFilters
import dev.odindeck.launcher.ui.jellyfin.buildActiveMediaFilterSummary
import dev.odindeck.launcher.ui.jellyfin.extractMediaGenres
import dev.odindeck.launcher.ui.resolveHintBarLayout
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev53MediaFilterTest {
    private val sampleItems =
        listOf(
            JellyfinMediaItem(
                id = "m1",
                title = "Zeta Horizon",
                type = JellyfinMediaType.MOVIE,
                overview = "Deep space exploration.",
                genres = listOf("Sci-Fi", "Adventure"),
                year = 2021,
                communityRating = 8.4f,
                resumePositionMs = 0L,
                isPlayed = false,
            ),
            JellyfinMediaItem(
                id = "s1",
                title = "Alpha Protocol",
                type = JellyfinMediaType.SERIES,
                seriesName = "Chronicles of Dawn",
                overview = "Espionage thriller.",
                genres = listOf("Thriller", "Drama"),
                year = 2024,
                communityRating = 9.1f,
                resumePositionMs = 120_000L,
                isPlayed = false,
            ),
            JellyfinMediaItem(
                id = "m2",
                title = "Beta Retro",
                type = JellyfinMediaType.MOVIE,
                overview = "Arcade documentary.",
                genres = listOf("Documentary", "sci-fi"),
                year = 2019,
                communityRating = 7.2f,
                resumePositionMs = 0L,
                isPlayed = true,
            ),
        )

    @Test
    fun applyMediaFiltersMatchesQueryAcrossTitleSeriesOverviewAndGenre() {
        val byTitle = applyMediaFilters(sampleItems, MediaFilterState(query = "zeta"))
        assertEquals(listOf("m1"), byTitle.map { it.id })

        val bySeries = applyMediaFilters(sampleItems, MediaFilterState(query = "dawn"))
        assertEquals(listOf("s1"), bySeries.map { it.id })

        val byOverview = applyMediaFilters(sampleItems, MediaFilterState(query = "arcade"))
        assertEquals(listOf("m2"), byOverview.map { it.id })

        val byGenre = applyMediaFilters(sampleItems, MediaFilterState(query = "thriller"))
        assertEquals(listOf("s1"), byGenre.map { it.id })
    }

    @Test
    fun applyMediaFiltersFiltersByWatchStatusTypeAndGenre() {
        val unwatched = applyMediaFilters(sampleItems, MediaFilterState(watchFilter = MediaWatchFilter.UNWATCHED))
        assertEquals(listOf("m1"), unwatched.map { it.id })

        val inProgress = applyMediaFilters(sampleItems, MediaFilterState(watchFilter = MediaWatchFilter.IN_PROGRESS))
        assertEquals(listOf("s1"), inProgress.map { it.id })

        val watched = applyMediaFilters(sampleItems, MediaFilterState(watchFilter = MediaWatchFilter.WATCHED))
        assertEquals(listOf("m2"), watched.map { it.id })

        val moviesOnly = applyMediaFilters(sampleItems, MediaFilterState(typeFilter = MediaTypeFilter.MOVIES))
        assertEquals(listOf("m2", "m1"), moviesOnly.map { it.id })

        val showsOnly = applyMediaFilters(sampleItems, MediaFilterState(typeFilter = MediaTypeFilter.TV_SHOWS))
        assertEquals(listOf("s1"), showsOnly.map { it.id })

        val sciFi = applyMediaFilters(sampleItems, MediaFilterState(selectedGenre = "Sci-Fi"))
        assertEquals(listOf("m2", "m1"), sciFi.map { it.id })
    }

    @Test
    fun applyMediaFiltersSortsByTitleYearRatingAndRecentlyAdded() {
        val byTitle = applyMediaFilters(sampleItems, MediaFilterState(sortMode = MediaSortMode.TITLE_ASC))
        assertEquals(listOf("s1", "m2", "m1"), byTitle.map { it.id })

        val byYear = applyMediaFilters(sampleItems, MediaFilterState(sortMode = MediaSortMode.YEAR_DESC))
        assertEquals(listOf("s1", "m1", "m2"), byYear.map { it.id })

        val byRating = applyMediaFilters(sampleItems, MediaFilterState(sortMode = MediaSortMode.RATING_DESC))
        assertEquals(listOf("s1", "m1", "m2"), byRating.map { it.id })

        val recentlyAdded = applyMediaFilters(sampleItems, MediaFilterState(sortMode = MediaSortMode.RECENTLY_ADDED))
        assertEquals(listOf("m1", "s1", "m2"), recentlyAdded.map { it.id })
    }

    @Test
    fun extractMediaGenresDeduplicatesAndSortsAlphabetically() {
        val items =
            listOf(
                sampleItems[0].copy(genres = listOf(" Sci-Fi ", "", "Adventure")),
                sampleItems[1].copy(genres = listOf("Thriller", "Adventure")),
            )
        assertEquals(listOf("Adventure", "Sci-Fi", "Thriller"), extractMediaGenres(items))
    }

    @Test
    fun mediaTabSupportsFilterBarAndBackClosesFilterBeforeLeavingTab() {
        val nav = ConsoleNavState(activeTab = ConsoleTab.MEDIA)
        assertTrue(nav.supportsFilterBar)
        assertFalse(nav.showFilterBar)

        val opened = ConsoleNavReducer.toggleFilterBar(nav)
        assertTrue(opened.showFilterBar)

        val backResult = ConsoleNavReducer.onBack(opened, hasModalOpen = false)
        assertEquals(BackEffect.CLOSED_FILTER, backResult.effect)
        assertFalse(backResult.state.showFilterBar)
        assertEquals(ConsoleTab.MEDIA, backResult.state.activeTab)
    }

    @Test
    fun resolveHintBarLayoutOnMediaTabIncludesFilterAndCloseFilterWhenOpen() {
        val closedNav = ConsoleNavState(activeTab = ConsoleTab.MEDIA, showFilterBar = false)
        val closedLayout = resolveHintBarLayout(closedNav, SettingsFocusState(), filterEditingFieldKey = null)
        assertTrue(closedLayout.contextual.any { it.button == "Y" && it.label == "Filter" && it.action == GamepadAction.FILTER_BAR })
        assertFalse(closedLayout.contextual.any { it.button == "BACK" && it.label == "Close Filter" })

        val openNav = ConsoleNavState(activeTab = ConsoleTab.MEDIA, showFilterBar = true)
        val openLayout = resolveHintBarLayout(openNav, SettingsFocusState(), filterEditingFieldKey = null)
        assertTrue(openLayout.contextual.any { it.button == "BACK" && it.label == "Close Filter" && it.action == GamepadAction.BACK })
        assertTrue(openLayout.contextual.any { it.button == "Y" && it.label == "Filter" && it.action == GamepadAction.FILTER_BAR })
    }

    @Test
    fun buildActiveMediaFilterSummaryReflectsActiveFields() {
        val state =
            MediaFilterState(
                query = "dune",
                watchFilter = MediaWatchFilter.UNWATCHED,
                sortMode = MediaSortMode.RATING_DESC,
                typeFilter = MediaTypeFilter.MOVIES,
                selectedGenre = "Sci-Fi",
            )
        assertTrue(state.isActive)
        assertEquals(2, state.advancedFilterCount)
        assertEquals(
            listOf("\"dune\"", "Unwatched", "Sort: Rating", "Movies", "Sci-Fi"),
            buildActiveMediaFilterSummary(state),
        )
    }
}
