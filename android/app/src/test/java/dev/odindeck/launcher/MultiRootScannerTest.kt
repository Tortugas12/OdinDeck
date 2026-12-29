package dev.odindeck.launcher

import dev.odindeck.launcher.data.db.RomRootEntity
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.scraper.ScreenScraperProvider
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class MultiRootScannerTest {
    @Test
    fun `buildEffectiveRootUris combines primary and microSD roots without duplicates`() {
        val roots =
            listOf(
                RomRootEntity(id = "sd", treeUri = "content://sdcard/roms", label = "microSD", isPrimary = false),
                RomRootEntity(id = "int", treeUri = "content://internal/roms", label = "Internal", isPrimary = true),
            )
        val combined =
            LocalRomScanner.buildEffectiveRootUris(
                primaryTreeUri = "content://internal/roms",
                additionalRoots = roots,
            )
        assertEquals(listOf("content://internal/roms", "content://sdcard/roms"), combined)
    }

    @Test
    fun `ScreenScraperProvider parseMetadata extracts rich metadata and media urls`() {
        val raw =
            """
            {
              "response": {
                "jeu": {
                  "developpeur": { "text": "Nintendo EAD" },
                  "editeur": { "text": "Nintendo" },
                  "dates": [
                    { "region": "us", "text": "1991-08-23" }
                  ],
                  "genres": [
                    { "noms": [ { "langue": "en", "text": "Platform" } ] }
                  ],
                  "note": { "text": "18" },
                  "synopsis": [
                    { "langue": "en", "text": "Classic 16-bit Mario adventure." }
                  ],
                  "medias": [
                    { "type": "wheel-hd", "region": "us", "url": "https://cdn.example/logo.png" },
                    { "type": "video-normalized", "region": "wor", "url": "https://cdn.example/preview.mp4" },
                    { "type": "ss", "region": "us", "url": "https://cdn.example/shot1.png" }
                  ]
                }
              }
            }
            """.trimIndent()
        val parsed = ScreenScraperProvider.parseMetadata(Json { ignoreUnknownKeys = true }, raw)
        assertNotNull(parsed)
        assertEquals("Nintendo EAD", parsed!!.developer)
        assertEquals("Nintendo", parsed.publisher)
        assertEquals(1991, parsed.releaseYear)
        assertEquals("Platform", parsed.genres)
        assertEquals(4.5f, parsed.rating)
        assertEquals("https://cdn.example/logo.png", parsed.clearLogoUrl)
        assertEquals("https://cdn.example/preview.mp4", parsed.videoPreviewUrl)
        assertEquals(listOf("https://cdn.example/shot1.png"), parsed.screenshotUrls)
        assertEquals("Classic 16-bit Mario adventure.", parsed.summary)
    }
}
