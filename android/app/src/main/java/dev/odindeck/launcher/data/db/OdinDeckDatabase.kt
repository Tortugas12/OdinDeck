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
    ],
    version = 3,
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
    }
}
