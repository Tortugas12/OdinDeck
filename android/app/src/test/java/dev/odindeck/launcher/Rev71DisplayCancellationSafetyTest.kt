package dev.odindeck.launcher

import android.content.Context
import android.hardware.usb.UsbManager
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.model.runCatchingCancellable
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev71DisplayCancellationSafetyTest {
    @Test
    fun `runCatchingCancellable rethrows CancellationException`() {
        val expected = CancellationException("cancelled")
        val thrown =
            assertThrows(CancellationException::class.java) {
                runCatchingCancellable<Unit> { throw expected }
            }
        assertSame(expected, thrown)
    }

    @Test
    fun `runCatchingCancellable catches IllegalStateException and returns Result failure`() {
        val expected = IllegalStateException("display unavailable")
        val result = runCatchingCancellable<String> { throw expected }
        assertTrue(result.isFailure)
        assertSame(expected, result.exceptionOrNull())
    }

    @Test
    fun `UsbDisplayDetector queryAttachedUsbVidPids returns emptySet when deviceList throws`() {
        val usbManager = mockk<UsbManager>()
        val context = mockk<Context>()
        every { context.getSystemService(UsbManager::class.java) } returns usbManager
        every { usbManager.deviceList } throws SecurityException("usb access denied")

        val result = UsbDisplayDetector.queryAttachedUsbVidPids(context)
        assertEquals(emptySet<Pair<Int, Int>>(), result)
    }
}
