package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.shouldFallbackToActivityRefocus
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev28RootOnlyRefocusTest {
    @Test
    fun `skips emulator activity relaunch whenever root display focus succeeds`() {
        assertFalse(shouldFallbackToActivityRefocus(focusedViaRoot = true))
        assertTrue(shouldFallbackToActivityRefocus(focusedViaRoot = false))
    }
}
