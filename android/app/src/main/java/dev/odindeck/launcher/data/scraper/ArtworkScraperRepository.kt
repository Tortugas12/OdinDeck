package dev.odindeck.launcher.data.scraper

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.theme.LauncherPreferences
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

data class BatchScrapeSummary(
    val totalChecked: Int,
    val updatedCount: Int,
    val failedCount: Int,
)

/**
 * 4-source layered artwork scraper pipeline:
 * 1. SteamGridDB API v2 (1:1 square grids + widescreen heroes, 250ms pacing, 429 backoff)
 * 2. ScreenScraper API v2 (credentialed volatile URLs downloaded immediately to local cache)
 * 3. IGDB API v4 via Twitch OAuth2 client credentials
 * 4. RomM / Playnite native artwork + 28-system Libretro Thumbnails (zero-key fallback)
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
        private val igdbProvider = IgdbProvider(okHttpClient, json)

        fun saveSteamGridDbKey(apiKey: String) {
            secretStore.put(SecretStore.KEY_SGDB_API_KEY, apiKey.trim())
        }

        fun saveScreenScraperCredentials(
            user: String,
            pass: String,
            devId: String,
            devPass: String,
        ) {
            if (user.isNotBlank()) secretStore.put(SecretStore.KEY_SS_USER, user.trim())
            if (pass.isNotBlank()) secretStore.put(SecretStore.KEY_SS_PASSWORD, pass.trim())
            if (devId.isNotBlank()) secretStore.put(SecretStore.KEY_SS_DEV_ID, devId.trim())
            if (devPass.isNotBlank()) secretStore.put(SecretStore.KEY_SS_DEV_PASSWORD, devPass.trim())
        }

        fun saveIgdbCredentials(
            clientId: String,
            clientSecret: String,
        ) {
            if (clientId.isNotBlank()) secretStore.put(SecretStore.KEY_IGDB_CLIENT_ID, clientId.trim())
            if (clientSecret.isNotBlank()) secretStore.put(SecretStore.KEY_IGDB_CLIENT_SECRET, clientSecret.trim())
        }

        suspend fun searchArtworkCandidates(
            game: GameItem,
            kind: ArtworkKind,
            enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
            endpoints: ScraperEndpoints = ScraperEndpoints(),
            sgdbBaseUrl: String = endpoints.sgdbBaseUrl,
        ): List<ArtworkCandidate> {
            val candidates = mutableListOf<ArtworkCandidate>()
            if (SCRAPER_STEAMGRIDDB in enabledScraperIds) {
                val sgdbKey = secretStore.get(SecretStore.KEY_SGDB_API_KEY).orEmpty()
                if (sgdbKey.isNotBlank()) {
                    candidates.addAll(fetchSteamGridDbCandidates(game.title, kind, sgdbKey, sgdbBaseUrl))
                }
            }
            if (SCRAPER_SCREENSCRAPER in enabledScraperIds) {
                val creds = loadScreenScraperCredentials()
                if (creds.isComplete) {
                    candidates.addAll(
                        ScreenScraperProvider.fetchCandidates(
                            okHttpClient = okHttpClient,
                            json = json,
                            platformSlug = game.platformSlug,
                            title = game.title,
                            kind = kind,
                            creds = creds,
                            baseUrl = endpoints.screenScraperBaseUrl,
                        ),
                    )
                }
            }
            if (SCRAPER_IGDB in enabledScraperIds) {
                val creds = loadIgdbCredentials()
                if (creds.isComplete) {
                    candidates.addAll(
                        igdbProvider.fetchCandidates(
                            title = game.title,
                            kind = kind,
                            creds = creds,
                            twitchTokenUrl = endpoints.twitchTokenUrl,
                            igdbBaseUrl = endpoints.igdbBaseUrl,
                        ),
                    )
                }
            }
            addNativeCandidate(game, kind, candidates)
            if (SCRAPER_LIBRETRO in enabledScraperIds) {
                candidates.addAll(LibretroThumbnailCatalog.buildCandidates(game.platformSlug, game.title, kind))
            }
            return candidates.distinctBy { it.url }
        }

        /**
         * Downloads the chosen artwork to local app cache and persists only the local file path in Room.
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
                    val bytes = resp.body.bytes()
                    require(bytes.isNotEmpty()) { "Artwork response was empty" }
                    outFile.writeBytes(bytes)
                }
                if (candidate.kind == ArtworkKind.SQUARE_COVER) {
                    gameDao.updateCustomCover(gameId, outFile.absolutePath)
                } else {
                    gameDao.updateCustomHero(gameId, outFile.absolutePath)
                }
                outFile
            }

        suspend fun autoScrapeGame(
            game: GameItem,
            enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
            endpoints: ScraperEndpoints = ScraperEndpoints(),
        ): Pair<Boolean, Boolean> {
            val coverOk = applyFirstValidCandidate(game, ArtworkKind.SQUARE_COVER, enabledScraperIds, endpoints)
            val heroOk = applyFirstValidCandidate(game, ArtworkKind.HERO_BANNER, enabledScraperIds, endpoints)
            return coverOk to heroOk
        }

        suspend fun scrapeMissingForPlatform(
            platformSlug: String,
            games: List<GameItem>,
            enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
            onProgress: (current: Int, total: Int, gameTitle: String) -> Unit = { _, _, _ -> },
            endpoints: ScraperEndpoints = ScraperEndpoints(),
            paceDelayMs: Long = BATCH_PACE_DELAY_MS,
        ): BatchScrapeSummary {
            val targetCanonical = PlatformCanonicalizer.canonicalSlug(platformSlug)
            val targets =
                games.filter { g ->
                    PlatformCanonicalizer.canonicalSlug(g.platformSlug) == targetCanonical &&
                        (g.customCoverPath.isNullOrBlank() || g.effectiveCover.isNullOrBlank())
                }
            var updatedCount = 0
            var failedCount = 0
            targets.forEachIndexed { index, game ->
                onProgress(index + 1, targets.size, game.title)
                if (index > 0 && paceDelayMs > 0L) delay(paceDelayMs)
                val coverOk = applyFirstValidCandidate(game, ArtworkKind.SQUARE_COVER, enabledScraperIds, endpoints)
                val heroOk =
                    if (game.effectiveHero.isNullOrBlank()) {
                        applyFirstValidCandidate(game, ArtworkKind.HERO_BANNER, enabledScraperIds, endpoints)
                    } else {
                        false
                    }
                if (coverOk || heroOk) updatedCount += 1 else failedCount += 1
            }
            return BatchScrapeSummary(
                totalChecked = targets.size,
                updatedCount = updatedCount,
                failedCount = failedCount,
            )
        }

        fun buildLibretroBoxartUrl(
            platformSlug: String,
            title: String,
        ): String? = LibretroThumbnailCatalog.buildCandidates(platformSlug, title, ArtworkKind.SQUARE_COVER).firstOrNull()?.url

        fun buildLibretroHeroUrls(
            platformSlug: String,
            title: String,
        ): List<String> = LibretroThumbnailCatalog.buildCandidates(platformSlug, title, ArtworkKind.HERO_BANNER).map { it.url }

        private suspend fun applyFirstValidCandidate(
            game: GameItem,
            kind: ArtworkKind,
            enabledScraperIds: Set<String>,
            endpoints: ScraperEndpoints,
        ): Boolean {
            val candidates = searchArtworkCandidates(game, kind, enabledScraperIds, endpoints)
            for (candidate in candidates) {
                if (applyArtworkSelection(game.id, candidate).isSuccess) return true
            }
            return false
        }

        private fun addNativeCandidate(
            game: GameItem,
            kind: ArtworkKind,
            out: MutableList<ArtworkCandidate>,
        ) {
            if (kind == ArtworkKind.SQUARE_COVER) {
                game.coverUrl?.takeIf { it.isNotBlank() }?.let { nativeUrl ->
                    out.add(ArtworkCandidate("Native", kind, nativeUrl))
                }
            } else {
                game.heroUrl?.takeIf { it.isNotBlank() }?.let { nativeHero ->
                    out.add(ArtworkCandidate("Native", kind, nativeHero))
                }
            }
        }

        private fun loadScreenScraperCredentials(): ScreenScraperCredentials =
            ScreenScraperCredentials(
                user = secretStore.get(SecretStore.KEY_SS_USER).orEmpty(),
                password = secretStore.get(SecretStore.KEY_SS_PASSWORD).orEmpty(),
                devId = secretStore.get(SecretStore.KEY_SS_DEV_ID).orEmpty(),
                devPassword = secretStore.get(SecretStore.KEY_SS_DEV_PASSWORD).orEmpty(),
            )

        private fun loadIgdbCredentials(): IgdbCredentials =
            IgdbCredentials(
                clientId = secretStore.get(SecretStore.KEY_IGDB_CLIENT_ID).orEmpty(),
                clientSecret = secretStore.get(SecretStore.KEY_IGDB_CLIENT_SECRET).orEmpty(),
            )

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
            const val SCRAPER_STEAMGRIDDB = "steamgriddb"
            const val SCRAPER_SCREENSCRAPER = "screenscraper"
            const val SCRAPER_IGDB = "igdb"
            const val SCRAPER_LIBRETRO = "libretro"
            private const val SGDB_PACE_DELAY_MS = 250L
            private const val BATCH_PACE_DELAY_MS = 300L
            private const val INITIAL_429_BACKOFF_MS = 500L
            private const val MAX_SGDB_ATTEMPTS = 3
        }
    }
