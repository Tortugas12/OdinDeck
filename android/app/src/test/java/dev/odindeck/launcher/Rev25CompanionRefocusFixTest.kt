package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.POST_LAUNCH_REFOCUS_STEP_DELAYS_MS
import dev.odindeck.launcher.core.display.buildRootRefocusCommand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class Rev25CompanionRefocusFixTest {
    @Test
    fun `post-launch refocus schedule uses staggered delays covering cold starts`() {
        assertEquals(listOf(700L, 800L), POST_LAUNCH_REFOCUS_STEP_DELAYS_MS)
        assertEquals(1_500L, POST_LAUNCH_REFOCUS_STEP_DELAYS_MS.sum())
    }

    @Test
    fun `buildRootRefocusCommand produces safe am start command for valid components`() {
        val cmd = buildRootRefocusCommand(2, "com.limelight.noir/com.limelight.Game")
        assertEquals(
            "am start --display 2 --activity-reorder-to-front --activity-single-top -n com.limelight.noir/com.limelight.Game",
            cmd,
        )
    }

    @Test
    fun `buildRootRefocusCommand rejects negative display ids, missing slashes, and unsafe shell chars`() {
        assertNull(buildRootRefocusCommand(-1, "com.retroarch/.browser.retroactivity.RetroActivityFuture"))
        assertNull(buildRootRefocusCommand(2, null))
        assertNull(buildRootRefocusCommand(2, "com.retroarch"))
        assertNull(buildRootRefocusCommand(2, "com.evil/.Main; rm -rf /"))
    }
}
