package dev.odindeck.launcher.data.db

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideJson(): Json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            encodeDefaults = true
        }

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): OdinDeckDatabase =
        Room
            .databaseBuilder(
                context,
                OdinDeckDatabase::class.java,
                "odindeck.db",
            ).addMigrations(OdinDeckDatabase.MIGRATION_1_2)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun providePlatformDao(db: OdinDeckDatabase): PlatformDao = db.platformDao()

    @Provides
    fun provideGameDao(db: OdinDeckDatabase): GameDao = db.gameDao()

    @Provides
    fun provideDownloadTaskDao(db: OdinDeckDatabase): DownloadTaskDao = db.downloadTaskDao()

    @Provides
    fun provideSaveSyncDao(db: OdinDeckDatabase): SaveSyncDao = db.saveSyncDao()

    @Provides
    fun provideEmulatorOverrideDao(db: OdinDeckDatabase): EmulatorOverrideDao = db.emulatorOverrideDao()

    @Provides
    fun provideServerConfigDao(db: OdinDeckDatabase): ServerConfigDao = db.serverConfigDao()

    @Provides
    fun provideRetroAchievementDao(db: OdinDeckDatabase): RetroAchievementDao = db.retroAchievementDao()

    @Provides
    fun provideCollectionDao(db: OdinDeckDatabase): CollectionDao = db.collectionDao()
}
