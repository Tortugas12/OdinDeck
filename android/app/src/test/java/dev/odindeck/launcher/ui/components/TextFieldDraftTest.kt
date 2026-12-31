package dev.odindeck.launcher.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TextFieldDraftTest {
    @Test
    fun `a late answer does not swallow newer letters`() {
        val draft = TextFieldDraft("")
        draft.type("H")
        draft.type("Ha")
        draft.onOwnerValue("H")
        assertEquals("Ha", draft.text)
        draft.type(draft.text + "r")
        draft.onOwnerValue("Ha")
        assertEquals("Har", draft.text)
    }

    @Test
    fun `a change from outside counts at once`() {
        val draft = TextFieldDraft("")
        draft.type("Har")
        draft.onOwnerValue("")
        assertEquals("", draft.text)
    }

    @Test
    fun `the owner has the last word once typing pauses`() {
        val draft = TextFieldDraft("199")
        draft.type("199x")
        draft.settle("199")
        assertEquals("199", draft.text)
        draft.onOwnerValue("199x")
        assertEquals("199x", draft.text)
    }
}
