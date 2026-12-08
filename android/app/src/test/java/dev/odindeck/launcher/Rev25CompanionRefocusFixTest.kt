package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.POST_LAUNCH_REFOCUS_STEP_DELAYS_MS
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Rev25CompanionRefocusFixTest {
    @Test
    fun `post-launch refocus schedule uses staggered delays covering cold starts`() {
        assertEquals(listOf(700L, 800L), POST_LAUNCH_REFOCUS_STEP_DELAYS_MS)
        assertEquals(1_500L, POST_LAUNCH_REFOCUS_STEP_DELAYS_MS.sum())
    }
}
