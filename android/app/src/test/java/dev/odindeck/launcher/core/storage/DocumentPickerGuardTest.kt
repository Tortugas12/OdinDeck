package dev.odindeck.launcher.core.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DocumentPickerGuardTest {
    @Test
    fun `blocks duplicate launches while in-flight and within cooldown window`() {
        var nowMs = 1_000L
        val guard = DocumentPickerGuard(cooldownMs = 500L, uptimeClockMs = { nowMs })

        assertTrue(guard.tryAcquire("rom_folder"))
        assertTrue(guard.isInFlight)
        assertEquals("rom_folder", guard.currentTag)

        // Duplicate while in flight is rejected even after cooldown elapses
        nowMs = 2_000L
        assertFalse(guard.tryAcquire("bios_folder"))
        assertEquals("rom_folder", guard.currentTag)

        // Result clears in-flight and starts cooldown from result timestamp
        val delta = guard.onResult("rom_folder")
        assertEquals(1_000L, delta)
        assertFalse(guard.isInFlight)
        assertNull(guard.currentTag)

        // Within 500ms cooldown after result -> rejected
        nowMs = 2_499L
        assertFalse(guard.tryAcquire("bios_folder"))

        // At/after 500ms cooldown -> allowed
        nowMs = 2_500L
        assertTrue(guard.tryAcquire("bios_folder"))
    }

    @Test
    fun `onHostResumed clears stale in-flight guard after grace window`() {
        var nowMs = 1_000L
        val guard = DocumentPickerGuard(cooldownMs = 500L, uptimeClockMs = { nowMs })

        assertTrue(guard.tryAcquire("themes_folder"))
        nowMs = 1_800L
        assertFalse(guard.onHostResumed(graceWindowMs = 1_500L))
        assertTrue(guard.isInFlight)

        nowMs = 2_600L
        assertTrue(guard.onHostResumed(graceWindowMs = 1_500L))
        assertFalse(guard.isInFlight)
    }
}
