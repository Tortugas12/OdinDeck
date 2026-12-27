package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class Rev74InputAndCleanupTest {
    private fun resolveSourceFile(relativeFromApp: String): File {
        val candidates =
            listOf(
                File(relativeFromApp),
                File("android/app/$relativeFromApp"),
            )
        return candidates.firstOrNull { it.exists() } ?: error("$relativeFromApp not found")
    }

    @Test
    fun `KeyDispatchHelper emits GLOBAL_SEARCH on Ctrl+K and passes through bare K`() {
        val ctrlK =
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_K,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = false,
                isCtrlPressed = true,
            )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.GLOBAL_SEARCH, shouldEmit = true),
            ctrlK,
        )

        val bareK =
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_K,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = false,
                isCtrlPressed = false,
            )
        assertEquals(KeyDispatchDecision.PassThrough, bareK)
    }

    @Test
    fun `ExternalMainActivity forwards isCtrlPressed into KeyDispatchHelper decide`() {
        val content =
            resolveSourceFile("src/main/java/dev/odindeck/launcher/ui/companion/ExternalMainActivity.kt").readText()
        assertTrue(content.contains("KeyDispatchHelper.decide("))
        assertTrue(content.contains("isCtrlPressed = event.isCtrlPressed"))
    }

    @Test
    fun `ConsoleDialog intercepts L3+R3 chord to recenter without dismissing while BACK calls onDismiss`() {
        val content =
            resolveSourceFile("src/main/java/dev/odindeck/launcher/ui/components/ConsoleDialog.kt").readText()
        assertTrue(content.contains("thumbstickChord.onKeyEvent("))
        assertTrue(content.contains("recenterXr()"))
        assertTrue(content.contains("GamepadAction.BACK -> onDismiss()"))
    }

    @Test
    fun `dead CompanionYieldedSurface WakeFromYield and wakeFromYield references are removed`() {
        val files =
            listOf(
                "src/main/java/dev/odindeck/launcher/ui/companion/SecondaryDisplayActivity.kt",
                "src/main/java/dev/odindeck/launcher/core/display/CompanionSessionBus.kt",
                "src/main/java/dev/odindeck/launcher/ui/LauncherViewModel.kt",
                "src/main/java/dev/odindeck/launcher/core/display/DisplayOrchestrator.kt",
            )
        for (path in files) {
            val content = resolveSourceFile(path).readText()
            assertFalse(content.contains("CompanionYieldedSurface"), "$path still references CompanionYieldedSurface")
            assertFalse(content.contains("WakeFromYield"), "$path still references WakeFromYield")
            assertFalse(content.contains("wakeFromYield"), "$path still references wakeFromYield")
        }
    }
}
