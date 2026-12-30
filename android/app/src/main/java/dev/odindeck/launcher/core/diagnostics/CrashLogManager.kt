package dev.odindeck.launcher.core.diagnostics

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.atomic.AtomicBoolean

object CrashLogManager {
    private const val DIAGNOSTICS_DIR_NAME = "diagnostics"
    private const val CRASH_FILE_PREFIX = "crash_"
    private const val MAX_ROLLING_CRASHES = 5
    private val installed = AtomicBoolean(false)

    fun diagnosticsDir(context: Context): File = File(context.filesDir, DIAGNOSTICS_DIR_NAME).apply { mkdirs() }

    fun installUncaughtExceptionHandler(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                recordCrash(
                    diagnosticsDir = diagnosticsDir(appContext),
                    threadName = thread.name,
                    throwable = throwable,
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun recordCrash(
        diagnosticsDir: File,
        threadName: String,
        throwable: Throwable,
        nowMs: Long = System.currentTimeMillis(),
    ): File {
        diagnosticsDir.mkdirs()
        val stack =
            StringWriter()
                .also { sw -> throwable.printStackTrace(PrintWriter(sw)) }
                .toString()
        val content =
            buildString {
                appendLine("timestamp_ms=$nowMs")
                appendLine("thread=$threadName")
                appendLine("exception=${throwable.javaClass.name}: ${throwable.message.orEmpty()}")
                appendLine(stack)
            }
        val file = File(diagnosticsDir, "${CRASH_FILE_PREFIX}$nowMs.txt")
        file.writeText(content)
        pruneOldReports(diagnosticsDir)
        return file
    }

    fun listCrashReports(diagnosticsDir: File): List<File> =
        diagnosticsDir
            .listFiles { file -> file.isFile && file.name.startsWith(CRASH_FILE_PREFIX) && file.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            ?: emptyList()

    fun buildDiagnosticBundle(
        diagnosticsDir: File,
        appVersion: String,
        deviceSummary: String = defaultDeviceSummary(),
        enabledPlugins: Set<String> = emptySet(),
    ): String {
        val reports = listCrashReports(diagnosticsDir).take(MAX_ROLLING_CRASHES)
        return buildString {
            appendLine("=== OdinDeck Diagnostic Bundle (Secrets Redacted) ===")
            appendLine("App Version: $appVersion")
            appendLine("Device: $deviceSummary")
            appendLine("Enabled Plugins: ${enabledPlugins.sorted().joinToString(", ").ifBlank { "None" }}")
            appendLine("Crash Reports Captured: ${reports.size}")
            appendLine()
            if (reports.isEmpty()) {
                appendLine("No crash reports recorded.")
            } else {
                reports.forEachIndexed { idx, file ->
                    appendLine("--- Crash Report #${idx + 1} (${file.name}) ---")
                    appendLine(redact(runCatching { file.readText() }.getOrDefault("<unreadable>")))
                    appendLine()
                }
            }
        }
    }

    /** Exception messages can quote server addresses, tokens, and folder or file names. Class and method names stay. */
    internal fun redact(text: String): String = REDACTIONS.fold(text) { current, (pattern, label) -> current.replace(pattern, label) }

    private val REDACTIONS =
        listOf(
            Regex("""\b[a-z][a-z0-9+.-]*://[^\s"'<>)\]]+""", RegexOption.IGNORE_CASE) to "<address>",
            Regex("""(?i)\b(bearer|basic)\s+[a-z0-9._~+/=-]+""") to "<token>",
            Regex("""(?i)\b(token|api[_-]?key|password|passwd|pw|secret|authorization)\b(\s*[=:]\s*|"\s*:\s*")[^\s,;&"]+""") to "<secret>",
            Regex("""(?i)\bhost\s+"[^"]+"""") to "host <address>",
            Regex("""\b[A-Za-z0-9.-]+/(?=\d{1,3}(\.\d{1,3}){3}\b)""") to "",
            Regex("""\b\d{1,3}(\.\d{1,3}){3}(:\d+)?\b""") to "<address>",
            Regex("""(?<![\w.])/(storage|sdcard|data|mnt)/[^\n:;,"')]+""") to "<path>",
        )

    private fun pruneOldReports(diagnosticsDir: File) {
        val reports = listCrashReports(diagnosticsDir)
        reports.drop(MAX_ROLLING_CRASHES).forEach { it.runCatching { delete() } }
    }

    private fun defaultDeviceSummary(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})"
}
