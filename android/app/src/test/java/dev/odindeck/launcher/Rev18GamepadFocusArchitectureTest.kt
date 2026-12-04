package dev.odindeck.launcher

import dev.odindeck.launcher.ui.input.isAnalogStickDeflected
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusZone
import dev.odindeck.launcher.ui.settings.shouldRequestRailFocus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev18GamepadFocusArchitectureTest {
    @Test
    fun `isAnalogStickDeflected ignores centered or deadzone jitter and detects 0_5 threshold deflections`() {
        assertFalse(isAnalogStickDeflected(axisX = 0f, axisY = 0f, hatX = 0f, hatY = 0f))
        assertFalse(isAnalogStickDeflected(axisX = 0.49f, axisY = -0.49f, hatX = 0.49f, hatY = -0.49f))

        assertTrue(isAnalogStickDeflected(axisX = 0.5f, axisY = 0f, hatX = 0f, hatY = 0f))
        assertTrue(isAnalogStickDeflected(axisX = -0.5f, axisY = 0f, hatX = 0f, hatY = 0f))
        assertTrue(isAnalogStickDeflected(axisX = 0f, axisY = 0.75f, hatX = 0f, hatY = 0f))
        assertTrue(isAnalogStickDeflected(axisX = 0f, axisY = -0.75f, hatX = 0f, hatY = 0f))
        assertTrue(isAnalogStickDeflected(axisX = 0f, axisY = 0f, hatX = 1f, hatY = 0f))
        assertTrue(isAnalogStickDeflected(axisX = 0f, axisY = 0f, hatX = -1f, hatY = 0f))
        assertTrue(isAnalogStickDeflected(axisX = 0f, axisY = 0f, hatX = 0f, hatY = 1f))
        assertTrue(isAnalogStickDeflected(axisX = 0f, axisY = 0f, hatX = 0f, hatY = -1f))
    }

    @Test
    fun `shouldRequestRailFocus handles initial entry, back, epoch restore, L1 R1, and avoids scroll fight`() {
        // Initial entry into Settings rail
        assertTrue(
            shouldRequestRailFocus(
                previousZone = null,
                currentZone = SettingsFocusZone.CATEGORY_RAIL,
                previousStageEpoch = 0,
                currentStageEpoch = 0,
                railItemAlreadyFocused = false,
            ),
        )
        // Returning via Back from DETAIL_PANE
        assertTrue(
            shouldRequestRailFocus(
                previousZone = SettingsFocusZone.DETAIL_PANE,
                currentZone = SettingsFocusZone.CATEGORY_RAIL,
                previousStageEpoch = 1,
                currentStageEpoch = 1,
                railItemAlreadyFocused = false,
            ),
        )
        // Overlay/drawer closed while in CATEGORY_RAIL (epoch bump)
        assertTrue(
            shouldRequestRailFocus(
                previousZone = SettingsFocusZone.CATEGORY_RAIL,
                currentZone = SettingsFocusZone.CATEGORY_RAIL,
                previousStageEpoch = 1,
                currentStageEpoch = 2,
                railItemAlreadyFocused = true,
            ),
        )
        // L1/R1 cycling in CATEGORY_RAIL selects an unfocused category
        assertTrue(
            shouldRequestRailFocus(
                previousZone = SettingsFocusZone.CATEGORY_RAIL,
                currentZone = SettingsFocusZone.CATEGORY_RAIL,
                previousStageEpoch = 2,
                currentStageEpoch = 2,
                railItemAlreadyFocused = false,
            ),
        )
        // Normal Up/Down D-pad navigation when the newly focused rail item already holds focus
        assertFalse(
            shouldRequestRailFocus(
                previousZone = SettingsFocusZone.CATEGORY_RAIL,
                currentZone = SettingsFocusZone.CATEGORY_RAIL,
                previousStageEpoch = 2,
                currentStageEpoch = 2,
                railItemAlreadyFocused = true,
            ),
        )
        // Never steal focus back to rail while user is inside DETAIL_PANE
        assertFalse(
            shouldRequestRailFocus(
                previousZone = SettingsFocusZone.CATEGORY_RAIL,
                currentZone = SettingsFocusZone.DETAIL_PANE,
                previousStageEpoch = 2,
                currentStageEpoch = 3,
                railItemAlreadyFocused = false,
            ),
        )
    }

    @Test
    fun `onCategoryCycled requests first detail control only when inside DETAIL_PANE`() {
        val detailState = SettingsFocusReducer.onCategoryActivated(SettingsFocusReducer.initial("PLUGINS"), "PLUGINS")
        val cycledInDetail = SettingsFocusReducer.onCategoryCycled(detailState, "ROMM")
        assertEquals(SettingsFocusZone.DETAIL_PANE, cycledInDetail.zone)
        assertEquals("ROMM", cycledInDetail.selectedCategoryName)
        assertTrue(cycledInDetail.focusFirstDetailControl)

        val railState = SettingsFocusReducer.initial("PLUGINS")
        val cycledInRail = SettingsFocusReducer.onCategoryCycled(railState, "ROMM")
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, cycledInRail.zone)
        assertEquals("ROMM", cycledInRail.selectedCategoryName)
        assertFalse(cycledInRail.focusFirstDetailControl)
    }
}
