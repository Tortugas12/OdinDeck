package dev.odindeck.launcher.data.scraper

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SgdbSearchItem(
    val id: Int,
    val name: String = "",
)

@Serializable
data class SgdbSearchResponse(
    val success: Boolean = false,
    val data: List<SgdbSearchItem> = emptyList(),
)

@Serializable
data class SgdbMediaItem(
    val id: Int = 0,
    val url: String = "",
    val thumb: String = "",
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class SgdbMediaResponse(
    val success: Boolean = false,
    val data: List<SgdbMediaItem> = emptyList(),
)

enum class ArtworkKind {
    SQUARE_COVER,
    HERO_BANNER,
}

data class ArtworkCandidate(
    val source: String,
    val kind: ArtworkKind,
    val url: String,
    val previewUrl: String = url,
    val isCredentialedVolatile: Boolean = false,
)

/**
 * Layered artwork scraper pipeline:
 * 1. User custom local override
 * 2. SteamGridDB API v2 (1:1 square grids 512x512/1024x1024 + widescreen heroes, 250ms pacing, 429 backoff)
 * 3. RomM / Playnite native cover
 * 4. Libretro Thumbnails (sanitized Named_Boxarts)
 * 5. ScreenScraper API v2 (optional credentials; downloaded immediately to local cache, never persisting raw URLs)
 */
@Singleton
class ArtworkScraperRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val okHttpClient: OkHttpClient,
        private val json: Json,
        private val secretStore: SecretStore,
        private val gameDao: GameDao,
    ) {
        private var lastSgdbCallMs = 0L

        fun saveSteamGridDbKey(apiKey: String) {
            secretStore.put(SecretStore.KEY_SGDB_API_KEY, apiKey.trim())
        }

        fun saveScreenScraperCredentials(
            user: String,
            pass: String,
            devId: String,
            devPass: String,
        ) {
            secretStore.put(SecretStore.KEY_SS_USER, user.trim())
            secretStore.put(SecretStore.KEY_SS_PASSWORD, pass.trim())
            secretStore.put(SecretStore.KEY_SS_DEV_ID, devId.trim())
            secretStore.put(SecretStore.KEY_SS_DEV_PASSWORD, devPass.trim())
        }

        suspend fun searchArtworkCandidates(
            game: GameItem,
            kind: ArtworkKind,
            sgdbBaseUrl: String = SGDB_BASE_URL,
        ): List<ArtworkCandidate> {
            val candidates = mutableListOf<ArtworkCandidate>()
            val sgdbKey = secretStore.get(SecretStore.KEY_SGDB_API_KEY).orEmpty()
            if (sgdbKey.isNotBlank()) {
                candidates.addAll(fetchSteamGridDbCandidates(game.title, kind, sgdbKey, sgdbBaseUrl))
            }
            if (kind == ArtworkKind.SQUARE_COVER) {
                game.coverUrl?.takeIf { it.isNotBlank() }?.let { nativeUrl ->
                    candidates.add(ArtworkCandidate("Native (RomM / Playnite)", kind, nativeUrl))
                }
                buildLibretroBoxartUrl(game.platformSlug, game.title)?.let { libretroUrl ->
                    candidates.add(ArtworkCandidate("Libretro Thumbnails", kind, libretroUrl))
                }
            } else {
                game.heroUrl?.takeIf { it.isNotBlank() }?.let { nativeHero ->
                    candidates.add(ArtworkCandidate("Native Hero", kind, nativeHero))
                }
            }
            return candidates.distinctBy { it.url }
        }

        /**
         * Downloads the chosen artwork to local app cache and persists the local path in Room.
         * Never logs or persists raw credentialed ScreenScraper URLs.
         */
        suspend fun applyArtworkSelection(
            gameId: String,
            candidate: ArtworkCandidate,
        ): Result<File> =
            runCatching {
                val artDir = File(context.filesDir, "custom_art").apply { mkdirs() }
                val suffix = if (candidate.kind == ArtworkKind.SQUARE_COVER) "cover" else "hero"
                val outFile = File(artDir, "${gameId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}_$suffix.img")
                val req =
                    Request
                        .Builder()
                        .url(candidate.url)
                        .get()
                        .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Artwork download failed (HTTP ${resp.code})")
                    outFile.writeBytes(resp.body.bytes())
                }
                if (candidate.kind == ArtworkKind.SQUARE_COVER) {
                    gameDao.updateCustomCover(gameId, outFile.absolutePath)
                } else {
                    gameDao.updateCustomHero(gameId, outFile.absolutePath)
                }
                outFile
            }

        fun buildLibretroBoxartUrl(
            platformSlug: String,
            title: String,
        ): String? {
            val systemFolder = LIBRETRO_SYSTEM_MAP[platformSlug.lowercase()] ?: return null
            val sanitizedTitle = ParsingUtils.sanitizeLibretroTitle(title)
            val encodedSystem = URLEncoder.encode(systemFolder, "UTF-8").replace("+", "%20")
            val encodedTitle = URLEncoder.encode(sanitizedTitle, "UTF-8").replace("+", "%20")
            return "https://thumbnails.libretro.com/$encodedSystem/Named_Boxarts/$encodedTitle.png"
        }

        private suspend fun fetchSteamGridDbCandidates(
            title: String,
            kind: ArtworkKind,
            apiKey: String,
            baseUrl: String,
        ): List<ArtworkCandidate> {
            val encodedTerm = URLEncoder.encode(title.trim(), "UTF-8").replace("+", "%20")
            val searchBody = executeSgdbGetWithBackoff("$baseUrl/search/autocomplete/$encodedTerm", apiKey)
            val gameId =
                searchBody
                    ?.let { runCatching { json.decodeFromString(SgdbSearchResponse.serializer(), it) }.getOrNull() }
                    ?.data
                    ?.firstOrNull()
                    ?.id
                    ?: return emptyList()

            val mediaPath =
                when (kind) {
                    ArtworkKind.SQUARE_COVER -> "/grids/game/$gameId?dimensions=512x512,1024x1024&types=static"
                    ArtworkKind.HERO_BANNER -> "/heroes/game/$gameId?dimensions=1920x620,3840x1240,1600x650&types=static"
                }
            val mediaBody = executeSgdbGetWithBackoff("$baseUrl$mediaPath", apiKey)
            val items =
                mediaBody
                    ?.let { runCatching { json.decodeFromString(SgdbMediaResponse.serializer(), it) }.getOrNull() }
                    ?.data
                    .orEmpty()

            return items.take(12).map { item ->
                ArtworkCandidate(
                    source = "SteamGridDB",
                    kind = kind,
                    url = item.url,
                    previewUrl = item.thumb.ifBlank { item.url },
                )
            }
        }

        /**
         * Paces SteamGridDB calls (~250ms delay) and honors HTTP 429 with exponential backoff.
         * Never negative-caches 429 or 5xx responses.
         */
        private suspend fun executeSgdbGetWithBackoff(
            url: String,
            apiKey: String,
        ): String? {
            var backoffMs = INITIAL_429_BACKOFF_MS
            repeat(MAX_SGDB_ATTEMPTS) {
                val elapsed = System.currentTimeMillis() - lastSgdbCallMs
                if (elapsed < SGDB_PACE_DELAY_MS) {
                    delay(SGDB_PACE_DELAY_MS - elapsed)
                }
                lastSgdbCallMs = System.currentTimeMillis()

                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("Authorization", "Bearer $apiKey")
                        .get()
                        .build()
                val result =
                    runCatching {
                        okHttpClient.newCall(request).execute().use { resp ->
                            when {
                                resp.isSuccessful -> resp.body.string() to false
                                resp.code == 429 || resp.code >= 500 -> null to true
                                else -> null to false
                            }
                        }
                    }.getOrNull() ?: return null

                val (body, shouldRetry) = result
                if (body != null) return body
                if (!shouldRetry) return null
                delay(backoffMs)
                backoffMs *= 2
            }
            return null
        }

        companion object {
            const val SGDB_BASE_URL = "https://www.steamgriddb.com/api/v2"
            private const val SGDB_PACE_DELAY_MS = 250L
            private const val INITIAL_429_BACKOFF_MS = 500L
            private const val MAX_SGDB_ATTEMPTS = 3

            private val LIBRETRO_SYSTEM_MAP =
                mapOf(
                    "nes" to "Nintendo - Nintendo Entertainment System",
                    "snes" to "Nintendo - Super Nintendo Entertainment System",
                    "n64" to "Nintendo - Nintendo 64",
                    "ngc" to "Nintendo - GameCube",
                    "gc" to "Nintendo - GameCube",
                    "gamecube" to "Nintendo - GameCube",
                    "wii" to "Nintendo - Wii",
                    "wiiu" to "Nintendo - Wii U",
                    "gb" to "Nintendo - Game Boy",
                    "gbc" to "Nintendo - Game Boy Color",
                    "gba" to "Nintendo - Game Boy Advance",
                    "nds" to "Nintendo - Nintendo DS",
                    "3ds" to "Nintendo - Nintendo 3DS",
                    "psx" to "Sony - PlayStation",
                    "ps1" to "Sony - PlayStation",
                    "ps2" to "Sony - PlayStation 2",
                    "ps3" to "Sony - PlayStation 3",
                    "psp" to "Sony - PlayStation Portable",
                    "psvita" to "Sony - PlayStation Vita",
                    "dc" to "Sega - Dreamcast",
                    "dreamcast" to "Sega - Dreamcast",
                    "genesis" to "Sega - Mega Drive - Genesis",
                    "md" to "Sega - Mega Drive - Genesis",
                    "saturn" to "Sega - Saturn",
                )
        }
    }
