package dev.odindeck.launcher.ui.input

import android.view.KeyEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KeyDispatchHelperTest {
    @Test
    fun `confirm button remaps symmetrically to DPAD_CENTER on both DOWN and UP`() {
        // Xbox layout: A confirms
        assertEquals(
            KeyDispatchDecision.RemapToDpadCenter,
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.RemapToDpadCenter,
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP, 0, swapNintendoButtons = false),
        )

        // Nintendo layout: B confirms
        assertEquals(
            KeyDispatchDecision.RemapToDpadCenter,
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = true),
        )
        assertEquals(
            KeyDispatchDecision.RemapToDpadCenter,
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP, 0, swapNintendoButtons = true),
        )
    }

    @Test
    fun `back button consumes both DOWN and UP and emits only once on fresh DOWN`() {
        // Xbox layout: B is Back
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = false),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN, 1, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = false),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP, 0, swapNintendoButtons = false),
        )

        // Nintendo layout: A is Back
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = true),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = false),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP, 0, swapNintendoButtons = true),
        )

        // Escape also consumes cleanly
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_ESCAPE, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = false),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_ESCAPE, KeyEvent.ACTION_UP, 0, swapNintendoButtons = false),
        )
    }

    @Test
    fun `shoulder, quick action, filter, app drawer, quick menu, and home buttons consume DOWN and UP symmetrically`() {
        val mapping =
            listOf(
                KeyEvent.KEYCODE_BUTTON_X to GamepadAction.QUICK_ACTIONS,
                KeyEvent.KEYCODE_BUTTON_Y to GamepadAction.FILTER_BAR,
                KeyEvent.KEYCODE_BUTTON_L2 to GamepadAction.FILTER_BAR,
                KeyEvent.KEYCODE_BUTTON_L1 to GamepadAction.PREV_TAB,
                KeyEvent.KEYCODE_BUTTON_R1 to GamepadAction.NEXT_TAB,
                KeyEvent.KEYCODE_BUTTON_R2 to GamepadAction.GLOBAL_SEARCH,
                KeyEvent.KEYCODE_SEARCH to GamepadAction.GLOBAL_SEARCH,
                KeyEvent.KEYCODE_BUTTON_SELECT to GamepadAction.SETTINGS_DRAWER,
                KeyEvent.KEYCODE_BUTTON_START to GamepadAction.QUICK_MENU,
                KeyEvent.KEYCODE_BUTTON_THUMBL to GamepadAction.APP_DRAWER,
                KeyEvent.KEYCODE_BUTTON_THUMBR to GamepadAction.MEDIA_OVERLAY,
                KeyEvent.KEYCODE_BUTTON_MODE to GamepadAction.GO_HOME,
                KeyEvent.KEYCODE_BACK to GamepadAction.RECENTER_XR_ANCHOR,
            )
        mapping.forEach { (keyCode, expected) ->
            assertEquals(
                KeyDispatchDecision.EmitAndConsume(expected, shouldEmit = true),
                KeyDispatchHelper.decide(keyCode, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
            )
            assertEquals(
                KeyDispatchDecision.EmitAndConsume(expected, shouldEmit = false),
                KeyDispatchHelper.decide(keyCode, KeyEvent.ACTION_DOWN, 2, swapNintendoButtons = false),
            )
            assertEquals(
                KeyDispatchDecision.EmitAndConsume(expected, shouldEmit = false),
                KeyDispatchHelper.decide(keyCode, KeyEvent.ACTION_UP, 0, swapNintendoButtons = false),
            )
        }
    }

    @Test
    fun `dpad, enter, and volume keys pass through untouched`() {
        val passThroughKeys =
            listOf(
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
            )
        passThroughKeys.forEach { keyCode ->
            assertEquals(
                KeyDispatchDecision.PassThrough,
                KeyDispatchHelper.decide(keyCode, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
            )
            assertEquals(
                KeyDispatchDecision.PassThrough,
                KeyDispatchHelper.decide(keyCode, KeyEvent.ACTION_UP, 0, swapNintendoButtons = false),
            )
        }
    }

    @Test
    fun `focus memory store records focus and scroll and falls back to index 0 cleanly`() {
        val store = FocusMemoryStore()
        val ids = listOf("g1", "g2", "g3")

        // First visit -> index 0
        assertEquals(0, store.resolveTargetIndex("system:ps2", ids))
        assertEquals(-1, store.resolveTargetIndex("system:ps2", emptyList()))

        // Record focus on g2 and scroll position
        store.recordFocus("system:ps2", "g2")
        store.recordScroll("system:ps2", index = 5, offset = 42)
        assertEquals(1, store.resolveTargetIndex("system:ps2", ids))
        assertEquals(5, store.get("system:ps2")?.firstVisibleItemIndex)
        assertEquals(42, store.get("system:ps2")?.firstVisibleItemScrollOffset)

        // If previously focused item is filtered out -> falls back to index 0
        assertEquals(0, store.resolveTargetIndex("system:ps2", listOf("g1", "g3")))
    }

    @Test
    fun `ctrl plus K emits GLOBAL_SEARCH while plain K passes through`() {
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.GLOBAL_SEARCH, shouldEmit = true),
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_K,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = false,
                isCtrlPressed = true,
            ),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.GLOBAL_SEARCH, shouldEmit = false),
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_K,
                action = KeyEvent.ACTION_UP,
                repeatCount = 0,
                swapNintendoButtons = false,
                isCtrlPressed = true,
            ),
        )
        assertEquals(
            KeyDispatchDecision.PassThrough,
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_K,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = false,
                isCtrlPressed = false,
            ),
        )
    }
}
