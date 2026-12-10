package dev.odindeck.launcher.core.storage

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import java.io.File
import kotlin.system.exitProcess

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
}
