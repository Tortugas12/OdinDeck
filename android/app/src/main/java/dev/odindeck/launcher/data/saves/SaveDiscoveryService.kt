package dev.odindeck.launcher.data.saves

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.db.SaveSyncStateEntity
import dev.odindeck.launcher.data.emulator.EmulatorIntentBuilder
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.emulator.EmulatorSpec
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class DiscoveredSave(
    val emulatorId: String,
    val localFilePath: String,
    val slot: String = SaveSyncEngine.DEFAULT_SLOT,
    val isNewlyDiscovered: Boolean = false,
)

/**
 * Discovers per-game save files from per-game overrides or [EmulatorSpec.defaultSavePaths],
 * lazily bootstraps [SaveSyncStateEntity] rows, and provides local ZIP save export/import
 * for users without a RomM server.
 */
@Singleton
class SaveDiscoveryService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val saveSyncDao: SaveSyncDao,
        private val storageRouter: SaveStorageRouter,
        private val backupManager: SaveBackupManager,
    ) {
        suspend fun discoverSaveForGame(
            game: GameItem,
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
            slot: String = SaveSyncEngine.DEFAULT_SLOT,
        ): DiscoveredSave? {
            val resolvedSlot = slot.ifBlank { SaveSyncEngine.DEFAULT_SLOT }
            val existing = saveSyncDao.getForGameSlot(game.id, resolvedSlot)
            if (existing != null && existing.localFilePath.isNotBlank()) {
                return DiscoveredSave(
                    emulatorId = existing.emulatorId,
                    localFilePath = existing.localFilePath,
                    slot = existing.slot,
                    isNewlyDiscovered = false,
                )
            }

            val resolved = emulatorRegistry.resolveForGame(game.platformSlug, game.id)
            val emulatorId = resolved?.spec?.id ?: game.platformSlug.lowercase()
            val romStem = extractRomStem(game.localPath, game.title)
            val candidateDirs =
                resolveCandidateDirectories(
                    customSaveDir = resolved?.override?.customSaveDir,
                    defaultSavePaths = resolved?.spec?.defaultSavePaths.orEmpty(),
                    platformSlug = game.platformSlug,
                    romLocalPath = game.localPath,
                    retroArchCore =
                        resolved?.override?.retroArchCore
                            ?: resolved?.spec?.defaultCores?.get(game.platformSlug.lowercase()),
                )

            val discoveredPath =
                locateOrSynthesizeSavePath(
                    candidateDirs = candidateDirs,
                    romStem = romStem,
                    gameTitle = game.title,
                    allowRoot = allowRoot,
                    allowShizuku = allowShizuku,
                ) ?: return null

            persistBootstrappedStateIfRomm(game, emulatorId, discoveredPath, resolvedSlot)
            return DiscoveredSave(
                emulatorId = emulatorId,
                localFilePath = discoveredPath,
                slot = resolvedSlot,
                isNewlyDiscovered = true,
            )
        }

        suspend fun setCustomSavePath(
            game: GameItem,
            customSavePath: String,
            slot: String = SaveSyncEngine.DEFAULT_SLOT,
        ): DiscoveredSave {
            val normalizedPath = EmulatorIntentBuilder.resolvePosixPathFromSafUri(customSavePath).trim()
            val resolved = emulatorRegistry.resolveForGame(game.platformSlug, game.id)
            val emulatorId = resolved?.spec?.id ?: game.platformSlug.lowercase()
            val existingOverride = emulatorRegistry.getGameOverride(game.id)
            emulatorRegistry.saveOverride(
                (existingOverride ?: EmulatorOverrideEntity(key = "game:${game.id}", emulatorId = emulatorId))
                    .copy(
                        customSaveDir = normalizedPath,
                        updatedAt = System.currentTimeMillis(),
                    ),
            )
            val resolvedSlot = slot.ifBlank { SaveSyncEngine.DEFAULT_SLOT }
            val filePath =
                if (File(normalizedPath).isDirectory) {
                    val stem = extractRomStem(game.localPath, game.title)
                    findBestSaveFileInDirectory(File(normalizedPath), stem, game.title)?.absolutePath
                        ?: File(normalizedPath, "$stem.srm").absolutePath
                } else {
                    normalizedPath
                }
            persistBootstrappedStateIfRomm(game, emulatorId, filePath, resolvedSlot)
            return DiscoveredSave(
                emulatorId = emulatorId,
                localFilePath = filePath,
                slot = resolvedSlot,
                isNewlyDiscovered = true,
            )
        }

        suspend fun exportLocalSaveZip(
            game: GameItem,
            targetDir: File = defaultLocalBackupDir(game.platformSlug),
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
        ): Result<File> =
            runCatching {
                val discovered =
                    discoverSaveForGame(game, allowRoot, allowShizuku)
                        ?: error("No save file found for ${game.title}.")
                val adapter =
                    storageRouter.resolveAdapter(discovered.localFilePath, allowRoot, allowShizuku)
                        ?: error("Save directory requires Root or Shizuku access.")
                val bytes =
                    adapter.readBytes(discovered.localFilePath)
                        ?: error("Save file does not exist yet at ${discovered.localFilePath}.")
                val saveFileName = File(discovered.localFilePath).name.ifBlank { "${extractRomStem(game.localPath, game.title)}.sav" }
                targetDir.mkdirs()
                val safeTitle = sanitizeFileComponent(game.title).ifBlank { game.id }
                val zipFile = File(targetDir, "${safeTitle}_${System.currentTimeMillis()}.zip")
                ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                    zos.putNextEntry(ZipEntry(saveFileName))
                    zos.write(bytes)
                    zos.closeEntry()
                }
                zipFile
            }

        suspend fun importLocalSaveZip(
            game: GameItem,
            zipFile: File,
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
        ): Result<String> =
            runCatching {
                require(zipFile.exists() && zipFile.isFile) { "Backup ZIP not found: ${zipFile.absolutePath}" }
                val discovered =
                    discoverSaveForGame(game, allowRoot, allowShizuku)
                        ?: error("No target save path resolved for ${game.title}.")
                val adapter =
                    storageRouter.resolveAdapter(discovered.localFilePath, allowRoot, allowShizuku)
                        ?: error("Target save directory requires Root or Shizuku access.")

                val extractedBytes = readFirstSaveEntryFromZip(zipFile) ?: error("Backup ZIP contains no save file.")
                val existingBytes = adapter.readBytes(discovered.localFilePath)
                if (existingBytes != null) {
                    backupManager.createRollingBackup(
                        backupsRootDir = File(context.filesDir, "save_backups"),
                        romId = game.remoteId.toLongOrNull() ?: game.id.hashCode().toLong(),
                        fileName = File(discovered.localFilePath).name,
                        bytes = existingBytes,
                    )
                }
                check(adapter.writeBytesAtomically(discovered.localFilePath, extractedBytes)) {
                    "Failed to write imported save to ${discovered.localFilePath}."
                }
                discovered.localFilePath
            }

        private fun defaultLocalBackupDir(platformSlug: String): File =
            File(context.getExternalFilesDir(null) ?: context.filesDir, "Backups/Saves/${platformSlug.lowercase()}")

        private suspend fun persistBootstrappedStateIfRomm(
            game: GameItem,
            emulatorId: String,
            localFilePath: String,
            slot: String,
        ) {
            if (game.sourceType != SourceType.ROMM) return
            val romId = game.remoteId.toLongOrNull() ?: return
            saveSyncDao.upsert(
                SaveSyncStateEntity(
                    id = "${game.id}:$slot",
                    gameId = game.id,
                    romId = romId,
                    slot = slot,
                    emulatorId = emulatorId,
                    localFilePath = localFilePath,
                    lastStatus = "DISCOVERED",
                ),
            )
        }

        private fun locateOrSynthesizeSavePath(
            candidateDirs: List<String>,
            romStem: String,
            gameTitle: String,
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ): String? {
            for (candidate in candidateDirs) {
                probeCandidateSavePath(candidate, romStem, gameTitle, allowRoot, allowShizuku)?.let { return it }
            }
            val writableDir =
                candidateDirs.firstOrNull { dir ->
                    val f = File(dir)
                    (f.isDirectory && f.canWrite()) ||
                        (storageRouter.isAndroidDataPath(dir) && storageRouter.resolveAdapter(dir, allowRoot, allowShizuku) != null)
                } ?: return null
            return "$writableDir/$romStem.srm"
        }

        private fun probeCandidateSavePath(
            candidate: String,
            romStem: String,
            gameTitle: String,
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ): String? {
            val file = File(candidate)
            if (file.isFile) return file.absolutePath
            if (file.isDirectory && file.canRead()) {
                return findBestSaveFileInDirectory(file, romStem, gameTitle)?.absolutePath
            }
            if (!storageRouter.isAndroidDataPath(candidate)) return null
            val adapter = storageRouter.resolveAdapter(candidate, allowRoot, allowShizuku) ?: return null
            return PRIMARY_SAVE_EXTENSIONS.firstNotNullOfOrNull { ext ->
                val probe = "$candidate/$romStem.$ext"
                probe.takeIf { adapter.exists(it) }
            }
        }

        companion object {
            val SAVE_EXTENSIONS =
                setOf(
                    "srm",
                    "sav",
                    "eep",
                    "fla",
                    "sra",
                    "mpk",
                    "mcd",
                    "mcr",
                    "ps2",
                    "gci",
                    "raw",
                    "dsv",
                    "vmu",
                    "bcr",
                    "bup",
                    "mem",
                    "save",
                    "dat",
                )
            private val PRIMARY_SAVE_EXTENSIONS = listOf("srm", "sav", "dsv", "mcd", "mcr", "eep", "gci")

            internal fun extractRomStem(
                localPath: String?,
                fallbackTitle: String,
            ): String {
                if (!localPath.isNullOrBlank()) {
                    val posix = EmulatorIntentBuilder.resolvePosixPathFromSafUri(localPath)
                    val fileName = File(posix).name
                    if (fileName.isNotBlank()) {
                        return fileName.substringBeforeLast('.').ifBlank { fileName }
                    }
                }
                return sanitizeFileComponent(fallbackTitle).ifBlank { "save" }
            }

            internal fun resolveCandidateDirectories(
                customSaveDir: String?,
                defaultSavePaths: List<String>,
                platformSlug: String,
                romLocalPath: String?,
                retroArchCore: String? = null,
            ): List<String> {
                val results = LinkedHashSet<String>()
                customSaveDir
                    ?.takeIf { it.isNotBlank() }
                    ?.let { results.add(EmulatorIntentBuilder.resolvePosixPathFromSafUri(it).trimEnd('/')) }

                for (raw in defaultSavePaths) {
                    val expanded =
                        raw
                            .replace("{platform}", platformSlug.lowercase())
                            .trimEnd('/')
                    if (expanded.isNotBlank()) {
                        results.add(expanded)
                        if (!retroArchCore.isNullOrBlank()) {
                            results.add("$expanded/$retroArchCore")
                        }
                        results.add("$expanded/${platformSlug.lowercase()}")
                    }
                }

                if (!romLocalPath.isNullOrBlank()) {
                    val posix = EmulatorIntentBuilder.resolvePosixPathFromSafUri(romLocalPath)
                    File(posix)
                        .parentFile
                        ?.absolutePath
                        ?.takeIf { it.isNotBlank() }
                        ?.let { results.add(it) }
                }
                return results.toList()
            }

            internal fun findBestSaveFileInDirectory(
                dir: File,
                romStem: String,
                gameTitle: String,
            ): File? {
                val files =
                    dir
                        .listFiles()
                        .orEmpty()
                        .filter { it.isFile && it.extension.lowercase() in SAVE_EXTENSIONS }
                if (files.isEmpty()) return null

                val normalizedStem = normalizeKey(romStem)
                val normalizedTitle = normalizeKey(gameTitle)
                val exactMatch = files.firstOrNull { normalizeKey(it.nameWithoutExtension) == normalizedStem }
                if (exactMatch != null) return exactMatch

                val prefixMatch =
                    files.firstOrNull { f ->
                        val key = normalizeKey(f.nameWithoutExtension)
                        key.isNotBlank() &&
                            (key.startsWith(normalizedStem) || normalizedStem.startsWith(key) || key == normalizedTitle)
                    }
                return prefixMatch
            }

            internal fun readFirstSaveEntryFromZip(zipFile: File): ByteArray? {
                ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        val isSafe = !entry.isDirectory && !name.contains("..") && !name.startsWith("/") && !name.startsWith("\\")
                        if (isSafe) {
                            return zis.readBytes()
                        }
                        entry = zis.nextEntry
                    }
                }
                return null
            }

            private fun normalizeKey(raw: String): String =
                raw
                    .lowercase()
                    .replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
                    .replace(Regex("""[^a-z0-9]"""), "")

            private fun sanitizeFileComponent(raw: String): String =
                raw
                    .trim()
                    .replace(Regex("""[^a-zA-Z0-9._ -]"""), "_")
                    .replace(Regex("""\s+"""), "_")
                    .take(80)
        }
    }
