package dev.odindeck.launcher.ui.input

import androidx.compose.ui.Modifier
import dev.odindeck.launcher.ui.components.dispatchMediaTransportOrWake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class Rev56FocusFixTest {
    @Test
    fun `blockFocusEntry false returns Modifier unchanged without focusGroup`() {
        val base = Modifier
        assertSame(base, base.blockFocusEntry(false))
    }

    @Test
    fun `blockFocusEntry true wraps Modifier with focus barrier`() {
        val base = Modifier
        assertNotSame(base, base.blockFocusEntry(true))
    }

    @Test
    fun `mainStageFocusBarrier tracks focus without blocking when no modal is open`() {
        val base = Modifier
        val unblocked = base.mainStageFocusBarrier(hasModalOpen = false, onMainStageFocusChanged = {})
        val blocked = base.mainStageFocusBarrier(hasModalOpen = true, onMainStageFocusChanged = {})
        assertNotSame(base, unblocked)
        assertNotSame(unblocked, blocked)
    }

    @Test
    fun `dispatchMediaTransportOrWake routes active session to session action`() {
        var sessionCalls = 0
        var wakeCalls = 0
        dispatchMediaTransportOrWake(
            hasSession = true,
            onSessionAction = { sessionCalls += 1 },
            onWakeFallback = { wakeCalls += 1 },
        )
        assertEquals(1, sessionCalls)
        assertEquals(0, wakeCalls)
    }

    @Test
    fun `dispatchMediaTransportOrWake routes idle transport click to wake fallback`() {
        var sessionCalls = 0
        var wakeCalls = 0
        dispatchMediaTransportOrWake(
            hasSession = false,
            onSessionAction = { sessionCalls += 1 },
            onWakeFallback = { wakeCalls += 1 },
        )
        assertEquals(0, sessionCalls)
        assertEquals(1, wakeCalls)
    }
}
