package dev.odindeck.launcher.data.download

import android.net.Uri
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Games downloaded before a ROM folder was chosen sit in the app's private storage, where no
 * emulator can open them. This moves them into the ROM folder.
 */
@Singleton
class PrivateRomMover
    @Inject
    constructor(
        private val gameDao: GameDao,
        private val safHelper: SafDirectoryHelper,
        private val diskSpaceGuard: DiskSpaceGuard,
        private val themeRepository: ThemePackRepository,
    ) {
        data class Summary(
            val moved: Int,
            val failed: Int,
        )

        private val moveMutex = Mutex()

        suspend fun romFolder(): String? =
            themeRepository
                .observePreferences()
                .first()
                .baseRomTreeUri
                ?.takeIf { it.isNotBlank() }

        fun isPrivate(localPath: String?): Boolean = localPath != null && localPath.startsWith(stagingPrefix())

        /** Moves one game and returns its new location. A game that is not in private storage stays where it is. */
        suspend fun move(gameId: String): Result<String> =
            runCatchingCancellable {
                moveMutex.withLock {
                    val game = checkNotNull(gameDao.getById(gameId)) { "Game not found." }
                    val folder = checkNotNull(romFolder()) { "Choose a ROM folder first." }
                    moveLocked(game, folder)
                }
            }

        /** Moves every game that is still in private storage. Games that can't be moved stay where they are. */
        suspend fun moveAll(): Summary {
            if (romFolder() == null) return Summary(0, 0)
            val results = gameDao.getInstalledUnder(stagingPrefix()).map { move(it.id) }
            return Summary(moved = results.count { it.isSuccess }, failed = results.count { it.isFailure })
        }

        private suspend fun moveLocked(
            game: GameEntity,
            folder: String,
        ): String {
            val path = checkNotNull(game.localPath) { "${game.title} is not installed." }
            if (!isPrivate(path)) return path
            val primary = File(path)
            if (!primary.exists()) {
                gameDao.updateInstallState(game.id, isInstalled = false, localPath = null, updatedAt = System.currentTimeMillis())
                error("The file for ${game.title} is missing. Download it again.")
            }
            val taskDir = File(stagingPrefix() + path.removePrefix(stagingPrefix()).substringBefore('/'))
            // Extracted games keep their own folder: <task>/<game folder>/<files>.
            val extractDir =
                primary.takeIf { it.parentFile != taskDir }?.let {
                    taskDir.resolve(
                        it.relativeTo(taskDir).path.substringBefore('/'),
                    )
                }
            val files = extractDir?.walkTopDown()?.filter { it.isFile }?.toList() ?: listOf(primary)
            val space = diskSpaceGuard.checkSpaceForSafTree(Uri.parse(folder), files.sumOf { it.length() }, willExtractArchive = false)
            check(space.hasEnoughSpace) { "Not enough free space to move ${game.title} to your ROM folder." }
            val newPath =
                commitStagedRomToSafIfConfigured(
                    safHelper = safHelper,
                    platformSlug = game.platformSlug,
                    primaryFile = primary,
                    extractDir = extractDir,
                    extractedFileCount = files.size,
                    baseRomTreeUriStr = folder,
                )
            gameDao.updateInstallState(game.id, isInstalled = true, localPath = newPath, updatedAt = System.currentTimeMillis())
            taskDir.deleteRecursively()
            return newPath
        }

        private fun stagingPrefix(): String = safHelper.stagingRoot().absolutePath + "/"
    }
