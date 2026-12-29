package dev.odindeck.launcher

import dev.odindeck.launcher.data.update.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {
    @Test
    fun `semver comparison detects newer releases across v-prefixes and multi-digit minor versions`() {
        assertEquals(listOf(1, 10, 2), AppUpdateChecker.parseSemVerParts("v1.10.2-beta"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.9.0", "v1.10.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.5.0", "1.5.1"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.5.0", "v1.5.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("2.0.0", "v1.9.9"))
    }
}
