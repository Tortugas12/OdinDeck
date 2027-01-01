package dev.odindeck.launcher

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real SQL: details fetched from a scraper must leave alone what the user typed. */
@RunWith(AndroidJUnit4::class)
class ScrapedMetadataMergeTest {
    private val db =
        Room
            .inMemoryDatabaseBuilder(
                InstrumentationRegistry.getInstrumentation().targetContext,
                OdinDeckDatabase::class.java,
            ).build()

    @After
    fun close() = db.close()

    private suspend fun mergeInto(editedDetails: String): GameEntity {
        db.gameDao().upsertAll(
            listOf(
                GameEntity(
                    id = "g1",
                    remoteId = "1",
                    platformId = "snes",
                    platformSlug = "snes",
                    sourceType = "ROMM",
                    title = "Game",
                    sortTitle = "game",
                    developer = "Mine",
                    publisher = "Mine",
                    releaseYear = 1991,
                    genres = "Mine",
                    editedDetails = editedDetails,
                ),
            ),
        )
        db.gameDao().mergeScrapedMetadata(
            gameId = "g1",
            developer = "Fetched",
            publisher = "Fetched",
            releaseYear = 2005,
            genres = "Fetched",
            rating = 4.5f,
            clearLogoUrl = null,
            screenshotUrlsJson = null,
            videoPreviewUrl = null,
            summary = "Fetched",
            updatedAt = 2L,
        )
        return checkNotNull(db.gameDao().getById("g1"))
    }

    @Test
    fun detailsTypedByTheUserStay() =
        runBlocking {
            val game = mergeInto("developer,publisher,releaseYear,genres")
            assertEquals(listOf("Mine", "Mine", 1991, "Mine"), listOf(game.developer, game.publisher, game.releaseYear, game.genres))
            assertEquals("Fetched", game.summary)
        }

    @Test
    fun onlyTheEditedDetailStays() =
        runBlocking {
            val game = mergeInto("publisher")
            assertEquals(listOf("Fetched", "Mine", 2005, "Fetched"), listOf(game.developer, game.publisher, game.releaseYear, game.genres))
        }
}
