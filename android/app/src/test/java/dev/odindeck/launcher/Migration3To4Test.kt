package dev.odindeck.launcher

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class Migration3To4Test {
    @Test
    fun `MIGRATION_3_4 has version 3 to 4 and adds extended metadata columns and new tables`() {
        assertEquals(3, OdinDeckDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, OdinDeckDatabase.MIGRATION_3_4.endVersion)

        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        OdinDeckDatabase.MIGRATION_3_4.migrate(db)

        val expectedColumns =
            listOf(
                "ALTER TABLE games ADD COLUMN developer TEXT",
                "ALTER TABLE games ADD COLUMN publisher TEXT",
                "ALTER TABLE games ADD COLUMN releaseYear INTEGER",
                "ALTER TABLE games ADD COLUMN genres TEXT",
                "ALTER TABLE games ADD COLUMN rating REAL",
                "ALTER TABLE games ADD COLUMN clearLogoUrl TEXT",
                "ALTER TABLE games ADD COLUMN screenshotUrlsJson TEXT",
                "ALTER TABLE games ADD COLUMN videoPreviewUrl TEXT",
            )
        expectedColumns.forEach { sql ->
            verify(exactly = 1) { db.execSQL(sql) }
        }
        verify(exactly = 1) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_sessions_gameId` ON `play_sessions` (`gameId`)")
        }
        verify(exactly = 1) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_sessions_startedAtMs` ON `play_sessions` (`startedAtMs`)")
        }
        verify(exactly = 1) {
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_rom_roots_treeUri` ON `rom_roots` (`treeUri`)")
        }
    }

    @Test
    fun `exported schema 4 json exists with version 4 and new tables`() {
        val schemaRelative = "schemas/dev.odindeck.launcher.data.db.OdinDeckDatabase/4.json"
        val schemaFile =
            listOf(
                File(schemaRelative),
                File("android/app/$schemaRelative"),
                File("app/$schemaRelative"),
            ).firstOrNull { it.exists() }
                ?: error("Expected exported Room schema at $schemaRelative")

        val json = schemaFile.readText()
        assertTrue(json.contains("\"version\": 4"), "Schema JSON must declare version 4")
        assertTrue(json.contains("\"tableName\": \"play_sessions\""), "Schema 4.json missing play_sessions")
        assertTrue(json.contains("\"tableName\": \"rom_roots\""), "Schema 4.json missing rom_roots")
        assertTrue(json.contains("\"columnName\": \"clearLogoUrl\""), "Schema 4.json missing clearLogoUrl")
    }

    @Test
    fun `MIGRATION_4_5 adds the hand-edited markers and matches the exported schema`() {
        assertEquals(4, OdinDeckDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, OdinDeckDatabase.MIGRATION_4_5.endVersion)
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        OdinDeckDatabase.MIGRATION_4_5.migrate(db)
        val schema = File("schemas/dev.odindeck.launcher.data.db.OdinDeckDatabase/5.json").readText()
        listOf("titleEdited", "summaryEdited").forEach { column ->
            verify(exactly = 1) { db.execSQL("ALTER TABLE games ADD COLUMN $column INTEGER NOT NULL DEFAULT 0") }
            assertTrue(schema.contains("\"columnName\": \"$column\""))
        }
    }

    @Test
    fun `MIGRATION_5_6 adds edited details and waiting play time and matches the exported schema`() {
        assertEquals(5, OdinDeckDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, OdinDeckDatabase.MIGRATION_5_6.endVersion)
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        OdinDeckDatabase.MIGRATION_5_6.migrate(db)
        val schema = File("schemas/dev.odindeck.launcher.data.db.OdinDeckDatabase/6.json").readText()
        verify(exactly = 1) { db.execSQL("ALTER TABLE games ADD COLUMN editedDetails TEXT NOT NULL DEFAULT ''") }
        verify(exactly = 1) { db.execSQL(match { it.contains("CREATE TABLE IF NOT EXISTS `pending_play_sessions`") }) }
        assertTrue(schema.contains("\"columnName\": \"editedDetails\""))
        assertTrue(schema.contains("\"tableName\": \"pending_play_sessions\""))
    }
}
