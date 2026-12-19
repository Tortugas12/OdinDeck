package dev.odindeck.launcher.core.storage

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

private const val DUMPSYS_TIMEOUT_MS = 2_000L
private const val MAX_RESUMED_DUMP_BYTES = 8 * 1024
private val SAFE_PKG_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
private val PROTECTED_SHIZUKU_PREFIXES = listOf("dev.odindeck.", "com.odin.")
private val PROTECTED_SHIZUKU_EXACT_PACKAGES = setOf("android", "com.android.systemui", "com.android.settings")

/**
 * Remote Shizuku UserService executing file I/O in Shizuku's privileged uid=2000 (shell) process.
 * Uses [ParcelFileDescriptor] streaming so multi-megabyte GPU driver `.so` files and emulator saves
 * bypass Android Binder's 1 MB transaction buffer limit.
 */
@Keep
class ShizukuFileUserService() : IShizukuFileService.Stub() {
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exists(path: String): Boolean = runCatching { File(path).exists() }.getOrDefault(false)

    override fun lastModified(path: String): Long = runCatching { File(path).lastModified() }.getOrDefault(0L)

    override fun openRead(path: String): ParcelFileDescriptor? =
        runCatching {
            val file = File(path)
            if (file.exists() && file.isFile && file.canRead()) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                null
            }
        }.getOrNull()

    override fun writeFromFdAtomically(
        destPath: String,
        inputFd: ParcelFileDescriptor?,
    ): Boolean {
        val pfd = inputFd ?: return false
        return runCatching {
            val target = File(destPath)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.odindeck.tmp")
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                tmp.outputStream().buffered().use { output ->
                    input.copyTo(output)
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    override fun deleteRecursively(path: String): Boolean =
        runCatching {
            val target = File(path)
            if (target.exists()) target.deleteRecursively() else true
        }.getOrDefault(false)

    override fun queryResumedActivities(): String =
        runCatching {
            val process = ProcessBuilder("dumpsys", "activity", "activities").redirectErrorStream(true).start()
            try {
                val output = StringBuilder()
                process.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.contains("ResumedActivity") || line.contains("topResumedActivity")) {
                            if (output.length + line.length + 1 > MAX_RESUMED_DUMP_BYTES) break
                            if (output.isNotEmpty()) output.append('\n')
                            output.append(line)
                        }
                    }
                }
                process.waitFor(DUMPSYS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                output.toString()
            } finally {
                process.destroyForcibly()
            }
        }.getOrDefault("")

    override fun queryImeStatus(): String =
        runCatching {
            val process = ProcessBuilder("dumpsys", "input_method").redirectErrorStream(true).start()
            try {
                val output = StringBuilder()
                process.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.contains("mInputShown=") || line.contains("isInputViewShown=")) {
                            if (output.length + line.length + 1 > MAX_RESUMED_DUMP_BYTES) break
                            if (output.isNotEmpty()) output.append('\n')
                            output.append(line)
                        }
                    }
                }
                process.waitFor(DUMPSYS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                output.toString()
            } finally {
                process.destroyForcibly()
            }
        }.getOrDefault("")

    override fun forceStopPackage(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        val isProtected =
            pkg in PROTECTED_SHIZUKU_EXACT_PACKAGES ||
                PROTECTED_SHIZUKU_PREFIXES.any { pkg.startsWith(it) }
        if (!SAFE_PKG_REGEX.matches(pkg) || isProtected) return false
        return runCatching {
            val process = ProcessBuilder("am", "force-stop", pkg).redirectErrorStream(true).start()
            try {
                process.waitFor(DUMPSYS_TIMEOUT_MS, TimeUnit.MILLISECONDS) && process.exitValue() == 0
            } finally {
                process.destroyForcibly()
            }
        }.getOrDefault(false)
    }
}
