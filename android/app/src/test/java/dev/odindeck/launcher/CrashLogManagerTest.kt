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

    @Test
    fun `exported reports leave out addresses, tokens, and paths but keep the stack trace`() {
        val report =
            """
            java.io.IOException: failed http://nas.lan:8080/api/roms?token=abc123 with Bearer eyJ.x-y
            Caused by: java.net.ConnectException: Failed to connect to nas.lan/192.168.1.20:8080
            Caused by: java.net.UnknownHostException: Unable to resolve host "nas.lan": No address
            Caused by: java.io.FileNotFoundException: /storage/emulated/0/ROMs/My Game.zip: open failed
            Caught content://com.android.externalstorage.documents/tree/primary%3AROMs and password=hunter2
                at dev.odindeck.launcher.data.romm.RommSyncRepository.sync(RommSyncRepository.kt:42)
            """.trimIndent()
        val shown = CrashLogManager.redact(report)
        listOf("nas.lan", "192.168", "abc123", "eyJ", "My Game", "ROMs", "hunter2").forEach { secret ->
            assertTrue("$secret in $shown", secret !in shown)
        }
        assertTrue("at dev.odindeck.launcher.data.romm.RommSyncRepository.sync(RommSyncRepository.kt:42)" in shown)
        assertTrue("java.net.ConnectException: Failed to connect to <address>" in shown)
    }
}
