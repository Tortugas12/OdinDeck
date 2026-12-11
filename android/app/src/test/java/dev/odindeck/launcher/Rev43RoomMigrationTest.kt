package dev.odindeck.launcher

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class Rev43RoomMigrationTest {
    @Test
    fun `MIGRATION_2_3 has version 2 to 3 and executes all 6 index statements`() {
        assertEquals(2, OdinDeckDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, OdinDeckDatabase.MIGRATION_2_3.endVersion)

        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        OdinDeckDatabase.MIGRATION_2_3.migrate(db)

        val expectedStatements =
            listOf(
                "CREATE INDEX IF NOT EXISTS `index_games_isHidden_sortTitle` ON `games` (`isHidden`, `sortTitle`)",
                "CREATE INDEX IF NOT EXISTS `index_games_platformId_sortTitle` ON `games` (`platformId`, `sortTitle`)",
                "CREATE INDEX IF NOT EXISTS `index_games_platformId_isInstalled` ON `games` (`platformId`, `isInstalled`)",
                "CREATE INDEX IF NOT EXISTS `index_games_isHidden_isFavorite_sortTitle` " +
                    "ON `games` (`isHidden`, `isFavorite`, `sortTitle`)",
                "CREATE INDEX IF NOT EXISTS `index_games_isHidden_lastPlayedAt` ON `games` (`isHidden`, `lastPlayedAt`)",
                "CREATE INDEX IF NOT EXISTS `index_games_raGameId` ON `games` (`raGameId`)",
            )

        expectedStatements.forEach { sql ->
            verify(exactly = 1) { db.execSQL(sql) }
        }
    }

    @Test
    fun `exported schema 3 json exists with version 3 and all 6 new game indices`() {
        val schemaRelative = "schemas/dev.odindeck.launcher.data.db.OdinDeckDatabase/3.json"
        val schemaFile =
            listOf(
                File(schemaRelative),
                File("android/app/$schemaRelative"),
                File("app/$schemaRelative"),
            ).firstOrNull { it.exists() }
                ?: error("Expected exported Room schema at $schemaRelative")

        val json = schemaFile.readText()
        assertTrue(json.contains("\"version\": 3"), "Schema JSON must declare version 3")

        val expectedIndices =
            listOf(
                "index_games_isHidden_sortTitle",
                "index_games_platformId_sortTitle",
                "index_games_platformId_isInstalled",
                "index_games_isHidden_isFavorite_sortTitle",
                "index_games_isHidden_lastPlayedAt",
                "index_games_raGameId",
            )

        expectedIndices.forEach { indexName ->
            assertTrue(json.contains(indexName), "Schema 3.json missing index $indexName")
        }
    }
}
