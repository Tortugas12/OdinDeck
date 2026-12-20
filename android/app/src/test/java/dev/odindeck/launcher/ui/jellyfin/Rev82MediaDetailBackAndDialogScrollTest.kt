package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev82MediaDetailBackAndDialogScrollTest {
    @Test
    fun `shouldScrollFormatDialogToTop returns true only when first option gains focus`() {
        assertTrue(shouldScrollFormatDialogToTop(isFirstOption = true, isFocused = true))
        assertFalse(shouldScrollFormatDialogToTop(isFirstOption = true, isFocused = false))
        assertFalse(shouldScrollFormatDialogToTop(isFirstOption = false, isFocused = true))
        assertFalse(shouldScrollFormatDialogToTop(isFirstOption = false, isFocused = false))
    }

    @Test
    fun `shouldClearMediaDetailOnDismiss detects when dismissTopModalLayer closes media detail`() {
        val openModal = HostModalState(hasMediaDetailOpen = true)
        val dismissed = HostNavCoordinator.dismissTopModalLayer(openModal)
        assertFalse(dismissed.hasMediaDetailOpen)
        assertTrue(HostNavCoordinator.shouldClearMediaDetailOnDismiss(openModal, dismissed))
    }

    @Test
    fun `shouldClearMediaDetailOnDismiss stays false when a higher-priority modal closes first`() {
        val stackedModal = HostModalState(hasMediaDetailOpen = true, showEditMediaSources = true)
        val afterDismiss = HostNavCoordinator.dismissTopModalLayer(stackedModal)
        assertTrue(afterDismiss.hasMediaDetailOpen)
        assertFalse(HostNavCoordinator.shouldClearMediaDetailOnDismiss(stackedModal, afterDismiss))

        val noDetailModal = HostModalState(hasMediaDetailOpen = false)
        assertFalse(HostNavCoordinator.shouldClearMediaDetailOnDismiss(noDetailModal, noDetailModal))
    }
}
