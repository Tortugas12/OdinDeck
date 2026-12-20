package dev.odindeck.launcher.core.storage

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.BuildConfig
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ShizukuFileServiceClient
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val bindLock = Any()

        @Volatile
        private var boundService: IShizukuFileService? = null

        fun exists(path: String): Boolean =
            runCatching {
                ensureService()?.exists(path) == true
            }.getOrDefault(false)

        fun lastModified(path: String): Long =
            runCatching {
                ensureService()?.lastModified(path) ?: 0L
            }.getOrDefault(0L)

        fun readBytes(path: String): ByteArray? =
            runCatching {
                val pfd = ensureService()?.openRead(path) ?: return null
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
            }.getOrNull()

        fun writeBytesAtomically(
            path: String,
            bytes: ByteArray,
        ): Boolean {
            val service = ensureService() ?: return false
            val tmp = File(context.cacheDir, "shizuku_tx_${System.nanoTime()}.tmp")
            var pfd: ParcelFileDescriptor? = null
            return try {
                runCatching {
                    tmp.parentFile?.mkdirs()
                    tmp.writeBytes(bytes)
                    pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                    service.writeFromFdAtomically(path, pfd)
                }.getOrDefault(false)
            } finally {
                runCatching { pfd?.close() }
                runCatching { tmp.delete() }
            }
        }

        fun deleteRecursively(path: String): Boolean =
            runCatching {
                ensureService()?.deleteRecursively(path) == true
            }.getOrDefault(false)

        fun queryResumedActivities(): String = runCatching { ensureService()?.queryResumedActivities().orEmpty() }.getOrDefault("")

        fun queryImeStatus(): String = runCatching { ensureService()?.queryImeStatus().orEmpty() }.getOrDefault("")

        fun forceStopPackage(packageName: String): Boolean =
            runCatching { ensureService()?.forceStopPackage(packageName) == true }.getOrDefault(false)

        private fun ensureService(): IShizukuFileService? {
            val existing = boundService?.takeIf { it.asBinder().isBinderAlive }
            if (existing != null) return existing
            val isMainThread = runCatching { Looper.getMainLooper()?.isCurrentThread == true }.getOrDefault(false)
            if (isMainThread) return null

            return synchronized(bindLock) {
                val current = boundService?.takeIf { it.asBinder().isBinderAlive }
                if (current != null) return@synchronized current

                val latch = CountDownLatch(1)
                val args =
                    Shizuku
                        .UserServiceArgs(
                            ComponentName(context.packageName, ShizukuFileUserService::class.java.name),
                        ).daemon(false)
                        .processNameSuffix("shizuku_fs")
                        .debuggable(BuildConfig.DEBUG)
                        .version(BuildConfig.VERSION_CODE)

                val connection =
                    object : ServiceConnection {
                        override fun onServiceConnected(
                            name: ComponentName?,
                            service: IBinder?,
                        ) {
                            boundService = service?.let { IShizukuFileService.Stub.asInterface(it) }
                            latch.countDown()
                        }

                        override fun onServiceDisconnected(name: ComponentName?) {
                            boundService = null
                        }
                    }

                val bound =
                    runCatching {
                        Shizuku.bindUserService(args, connection)
                        true
                    }.getOrDefault(false)
                if (!bound) return@synchronized null

                runCatching { latch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
                boundService?.takeIf { it.asBinder().isBinderAlive }
            }
        }
    }

internal fun ShizukuAdapter.deleteRecursively(path: String): Boolean = if (!isAvailable()) false else fileClient.deleteRecursively(path)

private const val BIND_TIMEOUT_MS = 3_000L
