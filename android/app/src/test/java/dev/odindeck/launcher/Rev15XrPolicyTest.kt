package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.Launch3dResolution
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.XrLaunchPolicy
import dev.odindeck.launcher.data.pc.ApolloAppDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev15XrPolicyTest {
    private fun display(
        name: String,
        w: Int,
        h: Int,
    ) = DisplayDescriptor(2, name, w, h, 60f, 0, null, null)

    private val beast = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1221)

    @Test
    fun `beast detected by usb vid pid or name`() {
        assertEquals(ExternalDisplayKind.VITURE_BEAST, UsbDisplayDetector.detectExternalDisplayKind(display("X", 1920, 1080), beast))
        assertEquals(
            ExternalDisplayKind.VITURE_BEAST,
            UsbDisplayDetector.detectExternalDisplayKind(display("VITURE Beast", 3840, 1080), emptySet()),
        )
    }

    @Test
    fun `tv detected by name token or 16 9 and monitor otherwise`() {
        assertEquals(ExternalDisplayKind.TV_COUCH, UsbDisplayDetector.detectExternalDisplayKind(display("LG TV", 1280, 720), emptySet()))
        assertEquals(ExternalDisplayKind.TV_COUCH, UsbDisplayDetector.detectExternalDisplayKind(display("Panel", 3840, 2160), emptySet()))
        assertEquals(
            ExternalDisplayKind.MONITOR,
            UsbDisplayDetector.detectExternalDisplayKind(display("Dell", 2560, 1440 + 400), emptySet()),
        )
    }

    @Test
    fun `3d capability defaults and user overrides`() {
        assertTrue(XrLaunchPolicy.isGame3dCapable("3ds", "g", emptySet()))
        assertTrue(XrLaunchPolicy.isGame3dCapable("vb", "g", emptySet()))
        assertFalse(XrLaunchPolicy.isGame3dCapable("snes", "g", emptySet()))
        assertTrue(XrLaunchPolicy.isGame3dCapable("snes", "g", setOf("g")))
    }

    @Test
    fun `3d launch resolution covers every branch`() {
        val r = { xr: Boolean, cap: Boolean, always: Set<String>, never: Set<String> ->
            XrLaunchPolicy.resolve3dLaunchAction(xr, cap, "g", always, never)
        }
        assertEquals(Launch3dResolution.LAUNCH_2D, r(false, true, emptySet(), emptySet()))
        assertEquals(Launch3dResolution.LAUNCH_2D, r(true, false, emptySet(), emptySet()))
        assertEquals(Launch3dResolution.LAUNCH_3D_SBS, r(true, true, setOf("g"), emptySet()))
        assertEquals(Launch3dResolution.LAUNCH_2D, r(true, true, emptySet(), setOf("g")))
        assertEquals(Launch3dResolution.PROMPT_USER, r(true, true, emptySet(), emptySet()))
    }

    @Test
    fun `ultrawide uuid prefers configured then auto matches`() {
        val apps = listOf(ApolloAppDto("u1", "Desktop"), ApolloAppDto("u2", "Viture 32:9"))
        assertEquals("cfg", XrLaunchPolicy.resolveApolloUltraWideUuid(" cfg ", apps))
        assertEquals("u2", XrLaunchPolicy.resolveApolloUltraWideUuid("", apps))
        assertNull(XrLaunchPolicy.resolveApolloUltraWideUuid("", apps.take(1)))
    }
}
