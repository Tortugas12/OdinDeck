package dev.odindeck.launcher

import android.content.pm.PackageManager
import dev.odindeck.launcher.core.plugin.isTrustedPluginPackage
import dev.odindeck.launcher.core.plugin.pluginComponentKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev44PluginSecurityTest {
    @Test
    fun `isTrustedPluginPackage returns true when signatures match`() {
        val pm = mockk<PackageManager>()
        every { pm.checkSignatures("dev.odindeck.launcher", "dev.odindeck.plugin.viturebeast") } returns
            PackageManager.SIGNATURE_MATCH

        assertTrue(isTrustedPluginPackage(pm, "dev.odindeck.launcher", "dev.odindeck.plugin.viturebeast"))
    }

    @Test
    fun `isTrustedPluginPackage returns false when signatures do not match`() {
        val pm = mockk<PackageManager>()
        every { pm.checkSignatures("dev.odindeck.launcher", "com.evil.spoofed") } returns
            PackageManager.SIGNATURE_NO_MATCH

        assertFalse(isTrustedPluginPackage(pm, "dev.odindeck.launcher", "com.evil.spoofed"))
    }

    @Test
    fun `isTrustedPluginPackage returns false when PackageManager throws`() {
        val pm = mockk<PackageManager>()
        every { pm.checkSignatures("dev.odindeck.launcher", "com.missing.plugin") } throws
            RuntimeException("Binder failure")

        assertFalse(isTrustedPluginPackage(pm, "dev.odindeck.launcher", "com.missing.plugin"))
    }

    @Test
    fun `pluginComponentKey uniquely distinguishes components with identical package or manifest id`() {
        val first = pluginComponentKey("dev.odindeck.plugin.xr", "dev.odindeck.plugin.xr.PrimaryService")
        val second = pluginComponentKey("dev.odindeck.plugin.xr", "dev.odindeck.plugin.xr.SecondaryService")
        val third = pluginComponentKey("dev.odindeck.plugin.alt", "dev.odindeck.plugin.xr.PrimaryService")

        assertEquals("dev.odindeck.plugin.xr/dev.odindeck.plugin.xr.PrimaryService", first)
        assertNotEquals(first, second)
        assertNotEquals(first, third)
        assertNotEquals(second, third)
    }
}
