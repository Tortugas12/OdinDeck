package dev.odindeck.launcher.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `letters typed while the field opens leave the cursor behind them`() {
        val draft = TextFieldDraft("10.0")
        assertEquals(TextRange(4), draft.content.selection)
        draft.type(draft.text + ".")
        assertEquals(TextRange(5), draft.content.selection)
    }

    @Test
    fun `a moved cursor is kept until editing ends`() {
        val draft = TextFieldDraft("Harbor")
        assertNull(draft.type(TextFieldValue("Harbor", TextRange(2))) { it })
        assertEquals("Haarbor", draft.type(TextFieldValue("Haarbor", TextRange(3))) { it })
        draft.onOwnerValue("Haarbor")
        assertEquals(TextRange(3), draft.content.selection)
        draft.moveCursorToEnd()
        assertEquals(TextRange(7), draft.content.selection)
    }

    @Test
    fun `letters that are not allowed never show`() {
        val draft = TextFieldDraft("199")
        assertNull(draft.type(TextFieldValue("199x", TextRange(4))) { it.filter(Char::isDigit) })
        assertEquals(TextFieldValue("199", TextRange(3)), draft.content)
    }
}
