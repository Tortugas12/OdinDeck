package dev.odindeck.launcher.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlatformEntity::class,
        GameEntity::class,
        DownloadTaskEntity::class,
        SaveSyncStateEntity::class,
        EmulatorOverrideEntity::class,
        ServerConfigEntity::class,
        RetroAchievementEntity::class,
        CollectionEntity::class,
        CollectionGameCrossRef::class,
        PlaySessionEntity::class,
        RomRootEntity::class,
        PendingPlaySessionEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class OdinDeckDatabase : RoomDatabase() {
    abstract fun platformDao(): PlatformDao

    abstract fun gameDao(): GameDao

    abstract fun downloadTaskDao(): DownloadTaskDao

    abstract fun saveSyncDao(): SaveSyncDao

    abstract fun emulatorOverrideDao(): EmulatorOverrideDao

    abstract fun serverConfigDao(): ServerConfigDao

    abstract fun retroAchievementDao(): RetroAchievementDao

    abstract fun collectionDao(): CollectionDao

    abstract fun playSessionDao(): PlaySessionDao

    abstract fun romRootDao(): RomRootDao

    companion object {
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE games ADD COLUMN completionStatus TEXT NOT NULL DEFAULT 'NONE'")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `collections` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `createdAt` INTEGER NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `collection_games` (
                            `collectionId` TEXT NOT NULL,
                            `gameId` TEXT NOT NULL,
                            `addedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`collectionId`, `gameId`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_collection_games_gameId` ON `collection_games` (`gameId`)",
                    )
                }
            }

        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_games_isHidden_sortTitle` ON `games` (`isHidden`, `sortTitle`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_games_platformId_sortTitle` ON `games` (`platformId`, `sortTitle`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_games_platformId_isInstalled` ON `games` (`platformId`, `isInstalled`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_games_isHidden_isFavorite_sortTitle` " +
                            "ON `games` (`isHidden`, `isFavorite`, `sortTitle`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_games_isHidden_lastPlayedAt` ON `games` (`isHidden`, `lastPlayedAt`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_games_raGameId` ON `games` (`raGameId`)",
                    )
                }
            }

        val MIGRATION_3_4: Migration =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE games ADD COLUMN developer TEXT")
                    db.execSQL("ALTER TABLE games ADD COLUMN publisher TEXT")
                    db.execSQL("ALTER TABLE games ADD COLUMN releaseYear INTEGER")
                    db.execSQL("ALTER TABLE games ADD COLUMN genres TEXT")
                    db.execSQL("ALTER TABLE games ADD COLUMN rating REAL")
                    db.execSQL("ALTER TABLE games ADD COLUMN clearLogoUrl TEXT")
                    db.execSQL("ALTER TABLE games ADD COLUMN screenshotUrlsJson TEXT")
                    db.execSQL("ALTER TABLE games ADD COLUMN videoPreviewUrl TEXT")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `play_sessions` (
                            `id` TEXT NOT NULL,
                            `gameId` TEXT NOT NULL,
                            `startedAtMs` INTEGER NOT NULL,
                            `endedAtMs` INTEGER NOT NULL,
                            `activeDurationMs` INTEGER NOT NULL,
                            `source` TEXT NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_play_sessions_gameId` ON `play_sessions` (`gameId`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_play_sessions_startedAtMs` ON `play_sessions` (`startedAtMs`)",
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `rom_roots` (
                            `id` TEXT NOT NULL,
                            `treeUri` TEXT NOT NULL,
                            `label` TEXT NOT NULL,
                            `isPrimary` INTEGER NOT NULL,
                            `lastScannedAtMs` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_rom_roots_treeUri` ON `rom_roots` (`treeUri`)",
                    )
                }
            }

        val MIGRATION_4_5: Migration =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE games ADD COLUMN titleEdited INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE games ADD COLUMN summaryEdited INTEGER NOT NULL DEFAULT 0")
                }
            }

        val MIGRATION_5_6: Migration =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE games ADD COLUMN editedDetails TEXT NOT NULL DEFAULT ''")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `pending_play_sessions` (
                            `id` TEXT NOT NULL,
                            `romId` INTEGER NOT NULL,
                            `startedAt` TEXT NOT NULL,
                            `endedAt` TEXT NOT NULL,
                            `durationSeconds` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                }
            }
    }
}
