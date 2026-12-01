package dev.odindeck.launcher.data.saves

import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Maintains rolling local save snapshots (keeping the latest 3 snapshots per ROM)
 * before every save download overwrite or upload, plus MD5 hashing.
 */
@Singleton
class SaveBackupManager
    @Inject
    constructor() {
        fun createRollingBackup(
            backupsRootDir: File,
            romId: Long,
            fileName: String,
            bytes: ByteArray,
            timestampMs: Long = System.currentTimeMillis(),
            maxSnapshots: Int = DEFAULT_MAX_SNAPSHOTS,
        ): File {
            val romBackupDir = File(backupsRootDir, romId.toString()).apply { mkdirs() }
            val snapshotDir = File(romBackupDir, timestampMs.toString()).apply { mkdirs() }
            val safeName = File(fileName).name.ifBlank { "save.bin" }
            val backupFile = File(snapshotDir, safeName)
            backupFile.writeBytes(bytes)

            pruneOldSnapshots(romBackupDir, maxSnapshots)
            return backupFile
        }

        fun listSnapshots(
            backupsRootDir: File,
            romId: Long,
        ): List<File> {
            val romBackupDir = File(backupsRootDir, romId.toString())
            if (!romBackupDir.exists() || !romBackupDir.isDirectory) return emptyList()
            return romBackupDir
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory }
                .sortedByDescending { it.name.toLongOrNull() ?: it.lastModified() }
        }

        fun md5Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("MD5").digest(bytes)
            return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        }

        private fun pruneOldSnapshots(
            romBackupDir: File,
            maxSnapshots: Int,
        ) {
            val snapshots =
                romBackupDir
                    .listFiles()
                    .orEmpty()
                    .filter { it.isDirectory }
                    .sortedByDescending { it.name.toLongOrNull() ?: it.lastModified() }

            if (snapshots.size > maxSnapshots) {
                snapshots.drop(maxSnapshots).forEach { it.deleteRecursively() }
            }
        }

        companion object {
            const val DEFAULT_MAX_SNAPSHOTS = 3
        }
    }
