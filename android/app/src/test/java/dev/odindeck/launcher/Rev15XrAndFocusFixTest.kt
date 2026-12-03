package dev.odindeck.launcher

import dev.odindeck.launcher.core.plugin.ExternalPluginParsing
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.resolveCouchModeScale
import dev.odindeck.launcher.ui.input.FocusMemoryStore
import dev.odindeck.launcher.ui.input.shouldRequestInitialFocus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev15XrAndFocusFixTest {
    @Test
    fun `initial focus is requested only on first enabled pass`() {
        assertTrue(shouldRequestInitialFocus(alreadyAcquired = false, enabled = true))
    }

    @Test
    fun `initial focus is never re-requested once acquired`() {
        assertFalse(shouldRequestInitialFocus(alreadyAcquired = true, enabled = true))
    }

    @Test
    fun `initial focus is not requested while disabled`() {
        assertFalse(shouldRequestInitialFocus(alreadyAcquired = false, enabled = false))
        assertFalse(shouldRequestInitialFocus(alreadyAcquired = true, enabled = false))
    }

    @Test
    fun `home focus memory records spotlight moves without losing scroll`() {
        val store = FocusMemoryStore()
        store.recordFocus("tab:HOME", "hero")
        store.recordScroll("tab:HOME", 2, 40)
        store.recordFocus("tab:HOME", "fav:g2")
        assertEquals("fav:g2", store.lastFocusedId("tab:HOME"))
        assertEquals(2, store.get("tab:HOME")?.firstVisibleItemIndex)
        assertEquals(40, store.get("tab:HOME")?.firstVisibleItemScrollOffset)
    }

    @Test
    fun `external plugin manifest parsing accepts valid and rejects blank`() {
        val ok =
            ExternalPluginParsing.parseManifest(
                """{"id":"x","name":"X","versionName":"1","summary":"s","category":"c","capabilities":[],"future":1}""",
            )
        assertTrue(ok.isSuccess)
        val bad =
            ExternalPluginParsing.parseManifest(
                """{"id":"","name":"X","versionName":"1","summary":"s","category":"c","capabilities":[]}""",
            )
        assertTrue(bad.isFailure)
        assertTrue(ExternalPluginParsing.parseManifest("not json").isFailure)
    }

    @Test
    fun `placeholder manifest falls back to package name and protocol check is strict`() {
        val m = ExternalPluginParsing.placeholderManifest("com.pkg", "", "2.0", null)
        assertEquals("com.pkg", m.id)
        assertEquals("com.pkg", m.name)
        assertTrue(ExternalPluginParsing.isProtocolCompatible(1))
        assertFalse(ExternalPluginParsing.isProtocolCompatible(2))
    }

    @Test
    fun `rev15 preference defaults are safe and external plugins default enabled`() {
        val prefs = LauncherPreferences()
        assertTrue(prefs.externalDisplayAutoRoute)
        assertEquals(-22, prefs.xrGlanceDownTriggerPitchDeg)
        assertEquals(250, prefs.xrGlanceDownDebounceMs)
        assertTrue(prefs.isExternalPluginEnabled("anything"))
        assertFalse(prefs.copy(disabledExternalPluginIds = setOf("a")).isExternalPluginEnabled("a"))
    }

    @Test
    fun `couch mode scaling enlarges fonts and trims columns but clamps at four`() {
        assertEquals(1.18f, resolveCouchModeScale(true, 1f, 6).first, 0.0001f)
        assertEquals(5, resolveCouchModeScale(true, 1f, 6).second)
        assertEquals(4, resolveCouchModeScale(true, 1f, 4).second)
        assertEquals(1f to 6, resolveCouchModeScale(false, 1f, 6))
    }
}
