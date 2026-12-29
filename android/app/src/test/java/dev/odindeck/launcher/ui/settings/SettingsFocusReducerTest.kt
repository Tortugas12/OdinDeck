package dev.odindeck.launcher.ui.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SettingsFocusReducerTest {
    @Test
    fun `starts on category rail with requested, normalized legacy, or default STORAGE section`() {
        val defaultState = SettingsFocusReducer.initial()
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, defaultState.zone)
        assertEquals("STORAGE", defaultState.selectedCategoryName)
        assertNull(defaultState.editingFieldKey)
        assertFalse(defaultState.focusFirstDetailControl)

        assertEquals("ROMM", SettingsFocusReducer.initial("ROMM_BIOS").selectedCategoryName)
        assertEquals("SCRAPERS", SettingsFocusReducer.initial("SCRAPERS_RA").selectedCategoryName)
        assertEquals("EXTERNAL_PLUGINS", SettingsFocusReducer.initial("PLUGINS").selectedCategoryName)

        val customState = SettingsFocusReducer.initial("PC_STREAMING")
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, customState.zone)
        assertEquals("STREAMING_SERVICES", customState.selectedCategoryName)
        assertFalse(customState.focusFirstDetailControl)
    }

    @Test
    fun `preview focus updates category without leaving category rail`() {
        val initial = SettingsFocusReducer.initial("ROMM")
        val previewed = SettingsFocusReducer.onCategoryPreviewFocused(initial, "APPEARANCE")
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, previewed.zone)
        assertEquals("APPEARANCE", previewed.selectedCategoryName)
        assertNull(previewed.editingFieldKey)
        assertFalse(previewed.focusFirstDetailControl)
    }

    @Test
    fun `enforces exact 3-level back hierarchy from text edit to detail pane to category rail to exit`() {
        val rail = SettingsFocusReducer.initial("ROMM")
        val detail = SettingsFocusReducer.onCategoryActivated(rail, "ROMM")
        assertEquals(SettingsFocusZone.DETAIL_PANE, detail.zone)
        assertTrue(detail.focusFirstDetailControl)

        val editing = SettingsFocusReducer.onEnterTextEdit(detail, "romm_url")
        assertEquals(SettingsFocusZone.DETAIL_PANE, editing.zone)
        assertEquals("romm_url", editing.editingFieldKey)
        assertFalse(editing.focusFirstDetailControl)

        // Level 1 Back: closes keyboard and deselects field, stays in DETAIL_PANE
        val back1 = SettingsFocusReducer.onBack(editing)
        assertEquals(SettingsBackOutcome.CLOSED_KEYBOARD_AND_DESELECTED_FIELD, back1.outcome)
        assertEquals(SettingsFocusZone.DETAIL_PANE, back1.state.zone)
        assertNull(back1.state.editingFieldKey)
        assertFalse(back1.state.focusFirstDetailControl)

        // Level 2 Back: returns focus to CATEGORY_RAIL keeping selected category
        val back2 = SettingsFocusReducer.onBack(back1.state)
        assertEquals(SettingsBackOutcome.RETURNED_TO_CATEGORY_RAIL, back2.outcome)
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, back2.state.zone)
        assertEquals("ROMM", back2.state.selectedCategoryName)
        assertFalse(back2.state.focusFirstDetailControl)

        // Level 3 Back: exits Settings
        val back3 = SettingsFocusReducer.onBack(back2.state)
        assertEquals(SettingsBackOutcome.EXIT_SETTINGS, back3.outcome)
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, back3.state.zone)
    }

    @Test
    fun `cycling category via L1 R1 clears active text edit and preserves focus zone`() {
        val editing =
            SettingsFocusReducer.onEnterTextEdit(
                SettingsFocusReducer.onCategoryActivated(SettingsFocusReducer.initial("ROMM"), "ROMM"),
                "romm_token",
            )
        val cycled = SettingsFocusReducer.onCategoryCycled(editing, "TAILSCALE")
        assertEquals("TAILSCALE", cycled.selectedCategoryName)
        assertEquals(SettingsFocusZone.DETAIL_PANE, cycled.zone)
        assertNull(cycled.editingFieldKey)
        assertTrue(cycled.focusFirstDetailControl)

        val railCycled = SettingsFocusReducer.onCategoryCycled(SettingsFocusReducer.initial("ROMM"), "APPEARANCE")
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, railCycled.zone)
        assertFalse(railCycled.focusFirstDetailControl)
    }

    @Test
    fun `detail control focus enters detail pane without hijacking focus to first control`() {
        val rail = SettingsFocusReducer.initial("APPEARANCE")
        val tappedDetail = SettingsFocusReducer.onDetailControlFocused(rail, "APPEARANCE")
        assertEquals(SettingsFocusZone.DETAIL_PANE, tappedDetail.zone)
        assertEquals("APPEARANCE", tappedDetail.selectedCategoryName)
        assertFalse(tappedDetail.focusFirstDetailControl)

        val activated = SettingsFocusReducer.onCategoryActivated(rail, "APPEARANCE")
        assertTrue(activated.focusFirstDetailControl)
        val consumed = SettingsFocusReducer.consumeDetailFirstFocusRequest(activated)
        assertEquals(SettingsFocusZone.DETAIL_PANE, consumed.zone)
        assertFalse(consumed.focusFirstDetailControl)
    }
}
