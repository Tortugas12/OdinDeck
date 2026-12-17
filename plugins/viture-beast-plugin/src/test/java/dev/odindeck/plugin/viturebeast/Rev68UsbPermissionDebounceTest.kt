package dev.odindeck.plugin.viturebeast

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class Rev68UsbPermissionDebounceTest {
    @Test
    fun `shouldDeferUsbPermissionRequest returns true when firstSeenWithoutPermissionElapsedMs is non-positive`() {
        assertTrue(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(nowElapsedMs = 5_000L, firstSeenWithoutPermissionElapsedMs = 0L))
        assertTrue(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(nowElapsedMs = 5_000L, firstSeenWithoutPermissionElapsedMs = -1L))
    }

    @Test
    fun `shouldDeferUsbPermissionRequest defers within 2500ms attach window`() {
        val firstSeen = 10_000L
        assertTrue(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(firstSeen, firstSeen))
        assertTrue(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(firstSeen + 1_000L, firstSeen))
        assertTrue(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(firstSeen + 2_499L, firstSeen))
    }

    @Test
    fun `shouldDeferUsbPermissionRequest stops deferring at and after 2500ms`() {
        val firstSeen = 10_000L
        assertFalse(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(firstSeen + 2_500L, firstSeen))
        assertFalse(VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(firstSeen + 5_000L, firstSeen))
    }

    @Test
    fun `NativeVitureSdkAdapter uses shouldDeferUsbPermissionRequest and USB_PERMISSION_ATTACH_DEBOUNCE_MS`() {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/plugin/viturebeast/NativeVitureSdkAdapter.kt"),
                File("plugins/viture-beast-plugin/src/main/java/dev/odindeck/plugin/viturebeast/NativeVitureSdkAdapter.kt"),
            )
        val adapterFile = candidates.firstOrNull { it.exists() }
        assertTrue(adapterFile != null, "Expected NativeVitureSdkAdapter.kt to exist")
        val source = adapterFile!!.readText()
        assertTrue(source.contains("shouldDeferUsbPermissionRequest"))
        assertTrue(source.contains("USB_PERMISSION_ATTACH_DEBOUNCE_MS"))
    }
}
