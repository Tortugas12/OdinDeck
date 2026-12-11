package dev.odindeck.launcher

import android.app.Activity
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.view.KeyEvent
import android.view.MotionEvent
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.ExternalMainHost
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.plugin.IOdinDeckPlugin
import dev.odindeck.plugin.IOdinDeckPluginCallback
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class Rev43DisplayLifecycleAndInputTest {
    @Test
    fun externalMainHostForwardsInputToAttachedActivityAndClearsOnDetach() {
        val context = mockk<Context>(relaxed = true)
        val sessionBus = CompanionSessionBus()
        val host = ExternalMainHost(context, sessionBus)
        val activity =
            mockk<Activity>(relaxed = true).apply {
                every { isFinishing } returns false
                every { isDestroyed } returns false
                every { dispatchKeyEvent(any()) } returns true
                every { dispatchGenericMotionEvent(any()) } returns true
            }
        val keyEvent = mockk<KeyEvent>(relaxed = true)
        val motionEvent = mockk<MotionEvent>(relaxed = true)

        assertFalse(host.isShowing())
        host.onActivityAttached(displayId = 2, activity = activity)

        assertTrue(host.isShowing())
        assertTrue(sessionBus.state.value.isExternalMainActivityShowing)
        assertTrue(host.dispatchKeyEvent(keyEvent))
        assertTrue(host.dispatchMotionEvent(motionEvent))
        verify(exactly = 1) { activity.dispatchKeyEvent(keyEvent) }
        verify(exactly = 1) { activity.dispatchGenericMotionEvent(motionEvent) }

        host.onActivityDetached(displayId = 2, activity = activity)

        assertFalse(host.isShowing())
        assertFalse(sessionBus.state.value.isExternalMainActivityShowing)
        assertFalse(host.dispatchKeyEvent(keyEvent))
        assertFalse(host.dispatchMotionEvent(motionEvent))
    }

    @Test
    fun externalMainHostClearFactoryAndStopResetStateAndReferences() {
        val context = mockk<Context>(relaxed = true)
        val sessionBus = CompanionSessionBus()
        val host = ExternalMainHost(context, sessionBus)
        val activity =
            mockk<Activity>(relaxed = true).apply {
                every { isFinishing } returns false
                every { isDestroyed } returns false
            }

        host.registerFactory { _, _ -> error("factory should not be invoked") }
        host.onActivityAttached(displayId = 3, activity = activity)
        assertTrue(host.isShowing())
        assertTrue(sessionBus.state.value.isExternalMainActivityShowing)

        host.clearFactory()
        host.stop()

        val factoryField = ExternalMainHost::class.java.getDeclaredField("factory").apply { isAccessible = true }
        val activityRefField =
            ExternalMainHost::class.java.getDeclaredField("activeActivityRef").apply { isAccessible = true }
        assertNull(factoryField.get(host))
        assertNull(activityRefField.get(host))
        assertFalse(host.isShowing())
        assertFalse(sessionBus.state.value.isExternalMainActivityShowing)
        assertFalse(sessionBus.state.value.isExternalMainPresentationShowing)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun externalPluginBridgeUnbindRemovesCallbackEntry() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val context = mockk<Context>(relaxed = true)
            val themePackRepository = mockk<ThemePackRepository>(relaxed = true)
            val bridge = ExternalPluginBridge(context, themePackRepository)
            val pkg = "dev.odindeck.plugin.viture"

            val callbacksField = ExternalPluginBridge::class.java.getDeclaredField("callbacks").apply { isAccessible = true }
            val connectionsField =
                ExternalPluginBridge::class.java.getDeclaredField("connections").apply { isAccessible = true }
            val callbackForMethod =
                ExternalPluginBridge::class.java.getDeclaredMethod("callbackFor", String::class.java).apply {
                    isAccessible = true
                }
            val unbindMethod =
                ExternalPluginBridge::class.java.getDeclaredMethod("unbind", String::class.java).apply {
                    isAccessible = true
                }

            @Suppress("UNCHECKED_CAST")
            val callbacksMap = callbacksField.get(bridge) as MutableMap<String, IOdinDeckPluginCallback.Stub>

            @Suppress("UNCHECKED_CAST")
            val connectionsMap = connectionsField.get(bridge) as MutableMap<String, Any>

            val connClass = ExternalPluginBridge::class.java.declaredClasses.first { it.simpleName == "PluginConnection" }
            val connCtor =
                connClass
                    .getDeclaredConstructor(ServiceConnection::class.java, IOdinDeckPlugin::class.java)
                    .apply { isAccessible = true }

            val binderInterface = mockk<IOdinDeckPlugin>(relaxed = true)
            val rawBinder =
                mockk<IBinder>(relaxed = true).apply {
                    every { isBinderAlive } returns true
                }
            every { binderInterface.asBinder() } returns rawBinder
            val serviceConn = mockk<ServiceConnection>(relaxed = true)

            repeat(3) {
                val stub = callbackForMethod.invoke(bridge, pkg) as IOdinDeckPluginCallback.Stub
                assertEquals(1, callbacksMap.size)
                connectionsMap[pkg] = connCtor.newInstance(serviceConn, binderInterface)

                unbindMethod.invoke(bridge, pkg)

                assertFalse(callbacksMap.containsKey(pkg))
                assertEquals(0, callbacksMap.size)
                verify { binderInterface.unregisterCallback(stub) }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainActivitySourceDoesNotAddFlagNotFocusable() {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/launcher/MainActivity.kt"),
                File("android/app/src/main/java/dev/odindeck/launcher/MainActivity.kt"),
            )
        val sourceFile = candidates.firstOrNull { it.exists() }
        assertTrue(sourceFile != null, "MainActivity.kt should be resolvable from test working directory")
        val source = sourceFile!!.readText()
        val addFlagsNotFocusableRegex = Regex("""window\.addFlags\s*\([^)]*FLAG_NOT_FOCUSABLE""", RegexOption.DOT_MATCHES_ALL)
        assertFalse(
            addFlagsNotFocusableRegex.containsMatchIn(source),
            "MainActivity.kt must never add FLAG_NOT_FOCUSABLE on Display 0",
        )
        assertFalse(
            source.contains("window.decorView.clearFocus()"),
            "MainActivity.kt must never clear decorView focus on Display 0 (prevents 5s InputDispatcher ANR)",
        )
        val onWindowFocusBody =
            Regex("""override fun onWindowFocusChanged\(hasFocus: Boolean\)\s*\{.*?\n\s{4}\}""", RegexOption.DOT_MATCHES_ALL)
                .find(source)
                ?.value
                .orEmpty()
        assertTrue(onWindowFocusBody.isNotEmpty(), "onWindowFocusChanged should exist in MainActivity.kt")
        assertFalse(
            onWindowFocusBody.contains("refocusActiveMainDisplay()"),
            "onWindowFocusChanged must not call refocusActiveMainDisplay() to avoid focus ping-pong ANRs",
        )
    }

    @Test
    fun externalRefocusThrottleRejectsRepeatsAndRapidBursts() {
        assertFalse(shouldThrottleExternalRefocus(nowMs = 1_000L, lastRefocusMs = 0L, repeatCount = 0))
        assertTrue(shouldThrottleExternalRefocus(nowMs = 1_200L, lastRefocusMs = 1_000L, repeatCount = 0))
        assertTrue(shouldThrottleExternalRefocus(nowMs = 1_499L, lastRefocusMs = 1_000L, repeatCount = 0))
        assertFalse(shouldThrottleExternalRefocus(nowMs = 1_500L, lastRefocusMs = 1_000L, repeatCount = 0))
        assertTrue(shouldThrottleExternalRefocus(nowMs = 5_000L, lastRefocusMs = 1_000L, repeatCount = 1))
    }
}
