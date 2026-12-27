package dev.odindeck.launcher

import dev.odindeck.launcher.core.diagnostics.CrashLogManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `rolling crash reports keep at most 5 newest files and build redacted diagnostic bundle`() {
        val dir = tempFolder.newFolder("diagnostics")
        for (i in 1..7) {
            CrashLogManager.recordCrash(
                diagnosticsDir = dir,
                threadName = "main",
                throwable = IllegalStateException("Crash #$i"),
                nowMs = 1_000_000L + i * 1_000L,
            )
        }
        val reports = CrashLogManager.listCrashReports(dir)
        assertEquals(5, reports.size)

        val bundle =
            CrashLogManager.buildDiagnosticBundle(
                diagnosticsDir = dir,
                appVersion = "1.5.0",
                deviceSummary = "AYN Odin 3 (API 35)",
                enabledPlugins = setOf("romm", "jellyfin"),
            )
        assertTrue(bundle.contains("Secrets Redacted"))
        assertTrue(bundle.contains("1.5.0"))
        assertTrue(bundle.contains("AYN Odin 3"))
        assertTrue(bundle.contains("Crash #7"))
        assertTrue(bundle.contains("Crash #3"))
    }
}
