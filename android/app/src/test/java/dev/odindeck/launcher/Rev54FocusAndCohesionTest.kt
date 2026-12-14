package dev.odindeck.launcher

import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.shouldTriggerOverlayFocusRecovery
import dev.odindeck.launcher.ui.jellyfin.MediaFilterState
import dev.odindeck.launcher.ui.jellyfin.MediaWatchFilter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev54FocusAndCohesionTest {
    @Test
    fun `shouldTriggerOverlayFocusRecovery returns true for modal, filter bar, or detail sheet when not in external game`() {
        assertTrue(shouldTriggerOverlayFocusRecovery(hasOverlayOpen = true, isInGameOnExternalDisplay = false))
        assertTrue(
            shouldTriggerOverlayFocusRecovery(
                hasOverlayOpen = false,
                isInGameOnExternalDisplay = false,
                hasFilterBarOpen = true,
            ),
        )
        assertTrue(
            shouldTriggerOverlayFocusRecovery(
                hasOverlayOpen = false,
                isInGameOnExternalDisplay = false,
                hasDetailSheetOpen = true,
            ),
        )
        assertFalse(
            shouldTriggerOverlayFocusRecovery(
                hasOverlayOpen = false,
                isInGameOnExternalDisplay = false,
                hasFilterBarOpen = false,
                hasDetailSheetOpen = false,
            ),
        )
        assertFalse(
            shouldTriggerOverlayFocusRecovery(
                hasOverlayOpen = true,
                isInGameOnExternalDisplay = true,
                hasFilterBarOpen = true,
                hasDetailSheetOpen = true,
            ),
        )
    }

    @Test
    fun `shouldRecoverOverlayFocus only fires when visible, active, epoch positive, and layer lacks focus`() {
        assertTrue(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 1,
                layerHasFocus = false,
            ),
        )
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = false,
                isActiveLayer = true,
                recoveryEpoch = 1,
                layerHasFocus = false,
            ),
        )
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = false,
                recoveryEpoch = 1,
                layerHasFocus = false,
            ),
        )
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 0,
                layerHasFocus = false,
            ),
        )
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 2,
                layerHasFocus = true,
            ),
        )
    }

    @Test
    fun `MediaFilterState nextWatchFilter cycles ALL to UNWATCHED to IN_PROGRESS to WATCHED to ALL`() {
        val all = MediaFilterState(watchFilter = MediaWatchFilter.ALL)
        val unwatched = all.copy(watchFilter = all.nextWatchFilter())
        val inProgress = unwatched.copy(watchFilter = unwatched.nextWatchFilter())
        val watched = inProgress.copy(watchFilter = inProgress.nextWatchFilter())
        val backToAll = watched.copy(watchFilter = watched.nextWatchFilter())

        assertEquals(MediaWatchFilter.UNWATCHED, unwatched.watchFilter)
        assertEquals(MediaWatchFilter.IN_PROGRESS, inProgress.watchFilter)
        assertEquals(MediaWatchFilter.WATCHED, watched.watchFilter)
        assertEquals(MediaWatchFilter.ALL, backToAll.watchFilter)

        assertFalse(all.isActive)
        assertTrue(unwatched.isActive)
        assertTrue(inProgress.isActive)
        assertTrue(watched.isActive)
    }
}
