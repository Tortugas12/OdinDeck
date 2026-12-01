package dev.odindeck.launcher.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        PlatformEntity::class,
        GameEntity::class,
        DownloadTaskEntity::class,
        SaveSyncStateEntity::class,
        EmulatorOverrideEntity::class,
        ServerConfigEntity::class,
        RetroAchievementEntity::class,
    ],
    version = 1,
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
}
