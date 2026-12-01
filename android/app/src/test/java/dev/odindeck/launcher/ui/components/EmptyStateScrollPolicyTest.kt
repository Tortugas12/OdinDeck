package dev.odindeck.launcher.ui.components

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EmptyStateScrollPolicyTest {
    @Test
    fun `disables verticalScroll when parent has unbounded height such as LazyColumn`() {
        assertFalse(shouldEnableEmptyStateScroll(hasBoundedHeight = false, scrollable = true))
        assertFalse(shouldEnableEmptyStateScroll(hasBoundedHeight = false, scrollable = false))
    }

    @Test
    fun `enables verticalScroll only when parent has bounded height and scrollable is true`() {
        assertTrue(shouldEnableEmptyStateScroll(hasBoundedHeight = true, scrollable = true))
    }

    @Test
    fun `disables verticalScroll when caller opts out even under bounded height`() {
        assertFalse(shouldEnableEmptyStateScroll(hasBoundedHeight = true, scrollable = false))
    }
}
