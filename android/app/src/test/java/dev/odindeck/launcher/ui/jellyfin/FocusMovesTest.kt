package dev.odindeck.launcher.ui.jellyfin

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusMovesTest {
    @Test
    fun `a filter that changes by typing leaves the focus in the search box`() {
        val moves = FocusMoves("all")
        assertEquals(0, moves.after("all", isTyping = false))
        assertEquals(0, moves.after("filtered", isTyping = true))
        // Also once typing has ended: nothing has changed since.
        assertEquals(0, moves.after("filtered", isTyping = false))
    }

    @Test
    fun `any other change moves the focus once`() {
        val moves = FocusMoves("movies")
        assertEquals(1, moves.after("shows", isTyping = false))
        assertEquals(1, moves.after("shows", isTyping = false))
    }
}
