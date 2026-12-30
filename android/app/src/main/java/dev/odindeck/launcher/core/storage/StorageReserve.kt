package dev.odindeck.launcher.core.storage

import android.content.Context
import android.os.StatFs
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.RandomAccessFile

/**
 * SQLite can't even open a database when the disk is completely full. The app keeps a few megabytes
 * set aside while there is plenty of space, and gives them back when there is none, so the library
 * still opens and the user can delete something.
 */
object StorageReserve {
    internal const val RESERVE_BYTES = 8L * 1024L * 1024L
    private const val PROBE_BYTES = 2L * 1024L * 1024L
    private const val PLENTY_FREE_BYTES = 256L * 1024L * 1024L
    private const val FILE_NAME = "storage_reserve"

    fun prepare(context: Context) {
        val dir = context.filesDir
        update(dir, hasRoom = canAllocate(dir), freeBytes = StatFs(dir.absolutePath).availableBytes, ::allocate)
    }

    /** False when the disk is so full that opening the database would crash, even after freeing the reserve. */
    fun hasRoomForDatabase(context: Context): Boolean {
        if (canAllocate(context.filesDir)) return true
        prepare(context)
        return canAllocate(context.filesDir)
    }

    internal fun update(
        dir: File,
        hasRoom: Boolean,
        freeBytes: Long,
        allocate: (File, Long) -> Unit,
    ) {
        val reserve = File(dir, FILE_NAME)
        when {
            !hasRoom -> reserve.delete()
            freeBytes > PLENTY_FREE_BYTES && reserve.length() < RESERVE_BYTES ->
                runCatching { allocate(reserve, RESERVE_BYTES) }.onFailure { reserve.delete() }
        }
    }

    /**
     * Tries it for real, because the reported free space can include blocks apps may not use.
     * Only "no space left" counts as full, so that no other problem locks the user out.
     */
    private fun canAllocate(dir: File): Boolean {
        val probe = File(dir, "$FILE_NAME.probe")
        val error = runCatching { allocate(probe, PROBE_BYTES) }.exceptionOrNull()
        probe.delete()
        return generateSequence(error) { it.cause }.none { it is ErrnoException && it.errno == OsConstants.ENOSPC }
    }

    private fun allocate(
        file: File,
        bytes: Long,
    ) {
        RandomAccessFile(file, "rw").use { Os.posix_fallocate(it.fd, 0L, bytes) }
    }
}
