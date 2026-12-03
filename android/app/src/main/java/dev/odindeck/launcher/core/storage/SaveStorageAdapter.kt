package dev.odindeck.launcher.core.storage

import android.content.pm.PackageManager
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
import com.topjohnwu.superuser.io.SuFileOutputStream
import rikka.shizuku.Shizuku
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class SaveAccessTier {
    DIRECT_POSIX,
    ROOT_LIBSU,
    SHIZUKU,
    LOCKED_UNAVAILABLE,
}

data class SaveStorageDiagnostics(
    val directStorageAvailable: Boolean,
    val rootGranted: Boolean,
    val shizukuAvailable: Boolean,
    val activeLockedTier: SaveAccessTier,
)

interface SaveStorageAdapter {
    val tier: SaveAccessTier

    fun isAvailable(): Boolean

    fun exists(path: String): Boolean

    fun lastModified(path: String): Long

    fun readBytes(path: String): ByteArray?

    fun writeBytesAtomically(
        path: String,
        bytes: ByteArray,
    ): Boolean
}

@Singleton
class DirectFileAdapter
    @Inject
    constructor() : SaveStorageAdapter {
        override val tier: SaveAccessTier = SaveAccessTier.DIRECT_POSIX

        override fun isAvailable(): Boolean = true

        override fun exists(path: String): Boolean = File(path).exists()

        override fun lastModified(path: String): Long = File(path).lastModified()

        override fun readBytes(path: String): ByteArray? =
            runCatching {
                val file = File(path)
                if (file.exists() && file.canRead()) file.readBytes() else null
            }.getOrNull()

        override fun writeBytesAtomically(
            path: String,
            bytes: ByteArray,
        ): Boolean =
            runCatching {
                val target = File(path)
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.odindeck.tmp")
                tmp.writeBytes(bytes)
                if (target.exists()) target.delete()
                val renamed = tmp.renameTo(target)
                if (!renamed) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                true
            }.getOrDefault(false)
    }

@Singleton
class RootLibsuAdapter
    @Inject
    constructor() : SaveStorageAdapter {
        override val tier: SaveAccessTier = SaveAccessTier.ROOT_LIBSU

        override fun isAvailable(): Boolean =
            runCatching {
                Shell.isAppGrantedRoot() == true
            }.getOrDefault(false)

        fun probeRootBlocking(): Boolean =
            runCatching {
                Shell.getShell().isRoot
            }.getOrDefault(false)

        override fun exists(path: String): Boolean =
            runCatching {
                SuFile.open(path).exists()
            }.getOrDefault(false)

        override fun lastModified(path: String): Long =
            runCatching {
                SuFile.open(path).lastModified()
            }.getOrDefault(0L)

        override fun readBytes(path: String): ByteArray? =
            runCatching {
                val suFile = SuFile.open(path)
                if (!suFile.exists()) return null
                SuFileInputStream.open(suFile).use { it.readBytes() }
            }.getOrNull()

        override fun writeBytesAtomically(
            path: String,
            bytes: ByteArray,
        ): Boolean =
            runCatching {
                val suTarget = SuFile.open(path)
                suTarget.parentFile?.mkdirs()
                val suTmp = SuFile.open("$path.odindeck.tmp")
                SuFileOutputStream.open(suTmp).use { it.write(bytes) }
                if (suTarget.exists()) suTarget.delete()
                suTmp.renameTo(suTarget)
            }.getOrDefault(false)
    }

@Singleton
class ShizukuAdapter
    @Inject
    constructor() : SaveStorageAdapter {
        override val tier: SaveAccessTier = SaveAccessTier.SHIZUKU

        override fun isAvailable(): Boolean =
            runCatching {
                Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)

        fun requestShizukuPermission(): Boolean =
            runCatching {
                if (!Shizuku.pingBinder()) {
                    false
                } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                    true
                } else {
                    Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                }
            }.getOrDefault(false)

        override fun exists(path: String): Boolean = File(path).exists()

        override fun lastModified(path: String): Long = File(path).lastModified()

        override fun readBytes(path: String): ByteArray? =
            runCatching {
                if (!isAvailable()) return null
                val file = File(path)
                if (file.exists() && file.canRead()) file.readBytes() else null
            }.getOrNull()

        override fun writeBytesAtomically(
            path: String,
            bytes: ByteArray,
        ): Boolean =
            runCatching {
                if (!isAvailable()) return false
                val target = File(path)
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.odindeck.tmp")
                tmp.writeBytes(bytes)
                if (target.exists()) target.delete()
                tmp.renameTo(target)
            }.getOrDefault(false)
    }

@Singleton
class SaveStorageRouter
    @Inject
    constructor(
        private val directAdapter: DirectFileAdapter,
        private val rootAdapter: RootLibsuAdapter,
        private val shizukuAdapter: ShizukuAdapter,
    ) {
        fun isAndroidDataPath(path: String): Boolean = path.contains("/Android/data/", ignoreCase = true)

        fun resolveAdapter(
            path: String,
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ): SaveStorageAdapter? {
            if (!isAndroidDataPath(path)) return directAdapter
            return when {
                allowRoot && rootAdapter.isAvailable() -> rootAdapter
                allowShizuku && shizukuAdapter.isAvailable() -> shizukuAdapter
                else -> null
            }
        }

        fun diagnostics(
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ): SaveStorageDiagnostics {
            val rootOk = allowRoot && rootAdapter.isAvailable()
            val shizukuOk = allowShizuku && shizukuAdapter.isAvailable()
            val tier =
                when {
                    rootOk -> SaveAccessTier.ROOT_LIBSU
                    shizukuOk -> SaveAccessTier.SHIZUKU
                    else -> SaveAccessTier.LOCKED_UNAVAILABLE
                }
            return SaveStorageDiagnostics(
                directStorageAvailable = directAdapter.isAvailable(),
                rootGranted = rootOk,
                shizukuAvailable = shizukuOk,
                activeLockedTier = tier,
            )
        }

        fun probeRootBlocking(): Boolean = rootAdapter.probeRootBlocking()

        fun requestShizukuPermission(): Boolean = shizukuAdapter.requestShizukuPermission()
    }

private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1001
