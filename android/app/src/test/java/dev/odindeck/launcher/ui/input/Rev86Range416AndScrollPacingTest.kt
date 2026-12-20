package dev.odindeck.launcher.ui.input

import android.view.KeyEvent
import dev.odindeck.launcher.data.download.Range416Action
import dev.odindeck.launcher.data.download.decideRangeNotSatisfiableAction
import dev.odindeck.launcher.data.download.parseContentRangeTotalBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev86Range416AndScrollPacingTest {
    @Test
    fun `parseContentRangeTotalBytes parses valid totals and rejects wildcard or malformed headers`() {
        assertEquals(12345L, parseContentRangeTotalBytes("bytes */12345"))
        assertEquals(500L, parseContentRangeTotalBytes("bytes 0-99/500"))
        assertNull(parseContentRangeTotalBytes("bytes */*"))
        assertNull(parseContentRangeTotalBytes("bytes */0"))
        assertNull(parseContentRangeTotalBytes("invalid"))
        assertNull(parseContentRangeTotalBytes(null))
    }

    @Test
    fun `decideRangeNotSatisfiableAction finalizes complete file restarts once on mismatch and never loops`() {
        // Exact match with server total -> finalize cleanly
        assertEquals(
            Range416Action.FINALIZE_COMPLETE,
            decideRangeNotSatisfiableAction(existingOffset = 1024L, serverTotalBytes = 1024L, hasRetriedFromZero = false),
        )
        // Larger or unknown server total with positive offset on first attempt -> restart from zero
        assertEquals(
            Range416Action.RESTART_FROM_ZERO,
            decideRangeNotSatisfiableAction(existingOffset = 2048L, serverTotalBytes = 1024L, hasRetriedFromZero = false),
        )
        assertEquals(
            Range416Action.RESTART_FROM_ZERO,
            decideRangeNotSatisfiableAction(existingOffset = 500L, serverTotalBytes = null, hasRetriedFromZero = false),
        )
        // Already retried once from zero -> FAIL (prevents infinite loop)
        assertEquals(
            Range416Action.FAIL,
            decideRangeNotSatisfiableAction(existingOffset = 500L, serverTotalBytes = null, hasRetriedFromZero = true),
        )
        // Zero offset -> FAIL
        assertEquals(
            Range416Action.FAIL,
            decideRangeNotSatisfiableAction(existingOffset = 0L, serverTotalBytes = 1024L, hasRetriedFromZero = false),
        )
    }

    @Test
    fun `DirectionalRepeatGate passes fresh taps immediately and paces held repeats smoothly`() {
        val gate = DirectionalRepeatGate(minRepeatIntervalMs = 90L)

        // Fresh press always passes
        assertTrue(gate.shouldPass(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 0, eventTimeMs = 100L))
        // Too-fast repeat is dropped
        assertFalse(gate.shouldPass(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 1, eventTimeMs = 140L))
        // Repeat after interval passes
        assertTrue(gate.shouldPass(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 2, eventTimeMs = 195L))
        // Opposite direction passes immediately
        assertTrue(gate.shouldPass(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_DOWN, repeatCount = 1, eventTimeMs = 210L))
        // ACTION_UP passes and resets
        assertTrue(gate.shouldPass(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_UP, repeatCount = 0, eventTimeMs = 220L))
        assertTrue(gate.shouldPass(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_DOWN, repeatCount = 0, eventTimeMs = 230L))
        // Non-directional key always passes
        assertTrue(gate.shouldPass(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, repeatCount = 5, eventTimeMs = 235L))
    }

    @Test
    fun `AnalogDeflectionEdgeTracker emits only on rising edge while held`() {
        val tracker = AnalogDeflectionEdgeTracker()

        assertFalse(tracker.onDeflectionSample(isDeflected = false))
        assertTrue(tracker.onDeflectionSample(isDeflected = true))
        assertFalse(tracker.onDeflectionSample(isDeflected = true))
        assertFalse(tracker.onDeflectionSample(isDeflected = true))
        assertFalse(tracker.onDeflectionSample(isDeflected = false))
        assertTrue(tracker.onDeflectionSample(isDeflected = true))
    }
}
