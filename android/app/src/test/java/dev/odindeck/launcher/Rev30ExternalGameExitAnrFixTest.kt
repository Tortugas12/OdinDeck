package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.EXTERNAL_GAME_EXIT_MISS_THRESHOLD
import dev.odindeck.launcher.core.display.EXTERNAL_GAME_WATCHER_GRACE_MS
import dev.odindeck.launcher.core.display.EXTERNAL_GAME_WATCHER_POLL_MS
import dev.odindeck.launcher.core.display.shouldEndExternalGameOnConsecutiveMisses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev30ExternalGameExitAnrFixTest {
    private fun isPackageVisibleInWindowDump(
        dumpOutput: String,
        packageName: String,
    ): Boolean {
        if (dumpOutput.isBlank() || packageName.isBlank()) return true
        return dumpOutput.contains(packageName, ignoreCase = false)
    }

    @Test
    fun `isPackageVisibleInWindowDump detects running vs exited emulator and fails safe on blank dump`() {
        val activeDump =
            """
            Display #0: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity}
            Display #18: ActivityRecord{def u0 com.armsx2.app/.MainActivity}
            """.trimIndent()
        val exitedDump =
            """
            Display #0: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity}
            """.trimIndent()

        assertTrue(isPackageVisibleInWindowDump(activeDump, "com.armsx2.app"))
        assertFalse(isPackageVisibleInWindowDump(exitedDump, "com.armsx2.app"))
        assertTrue(isPackageVisibleInWindowDump("", "com.armsx2.app"))
        assertTrue(isPackageVisibleInWindowDump("   ", "com.armsx2.app"))
        assertTrue(isPackageVisibleInWindowDump(exitedDump, ""))
    }

    @Test
    fun `shouldEndExternalGameOnConsecutiveMisses requires threshold misses and preserves timing defaults`() {
        assertEquals(3_000L, EXTERNAL_GAME_WATCHER_GRACE_MS)
        assertEquals(350L, EXTERNAL_GAME_WATCHER_POLL_MS)
        assertEquals(2, EXTERNAL_GAME_EXIT_MISS_THRESHOLD)
        assertFalse(shouldEndExternalGameOnConsecutiveMisses(0))
        assertFalse(shouldEndExternalGameOnConsecutiveMisses(1))
        assertTrue(shouldEndExternalGameOnConsecutiveMisses(2))
        assertTrue(shouldEndExternalGameOnConsecutiveMisses(3))
    }

    @Test
    fun `isHostActivityOnExternalDisplay flags only matching external display ids`() {
        assertTrue(isHostActivityOnExternalDisplay(hostDisplayId = 18, externalDisplayId = 18))
        assertFalse(isHostActivityOnExternalDisplay(hostDisplayId = 0, externalDisplayId = 18))
        assertFalse(isHostActivityOnExternalDisplay(hostDisplayId = 0, externalDisplayId = null))
    }
}
