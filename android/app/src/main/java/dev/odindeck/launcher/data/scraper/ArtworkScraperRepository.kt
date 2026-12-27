package dev.odindeck.launcher.data.scraper

import android.content.Context
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.theme.LauncherPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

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

@Immutable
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

@Immutable
data class ScraperConnectionStatus(
    val provider: String,
    val isConfigured: Boolean,
    val isConnected: Boolean,
    val detail: String,
)

@Immutable
data class LibraryScrapeProgress(
    val isRunning: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val currentTitle: String = "",
    val updatedCount: Int = 0,
    val failedCount: Int = 0,
    val scopeLabel: String = "",
)

/**
 * 4-source layered artwork scraper pipeline:
 * 1. SteamGridDB API v2 (1:1 square grids + widescreen heroes, 250ms pacing, 429 backoff)
 * 2. ScreenScraper API v2 (credentialed volatile URLs downloaded immediately to local cache)
 * 3. IGDB API v4 via Twitch OAuth2 client credentials
 * 4. RomM / Playnite native artwork + 29-system Libretro Thumbnails (zero-key fallback)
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
        @Volatile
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
        ): List<ArtworkCandidate> =
            withContext(Dispatchers.IO) {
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
                candidates.distinctBy { it.url }
            }

        /**
         * Downloads the chosen artwork to local app cache and persists only the local file path in Room.
         * Never logs or persists raw credentialed ScreenScraper URLs.
         */
        suspend fun applyArtworkSelection(
            gameId: String,
            candidate: ArtworkCandidate,
        ): Result<File> =
            withContext(Dispatchers.IO) {
                runCatchingCancellable {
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
            }

        suspend fun autoScrapeGame(
            game: GameItem,
            enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
            endpoints: ScraperEndpoints = ScraperEndpoints(),
        ): Pair<Boolean, Boolean> =
            withContext(Dispatchers.IO) {
                val coverOk = applyFirstValidCandidate(game, ArtworkKind.SQUARE_COVER, enabledScraperIds, endpoints)
                val heroOk = applyFirstValidCandidate(game, ArtworkKind.HERO_BANNER, enabledScraperIds, endpoints)
                if (SCRAPER_SCREENSCRAPER in enabledScraperIds) {
                    scrapeAndMergeExtendedMetadata(game, endpoints)
                }
                coverOk to heroOk
            }

        suspend fun scrapeAndMergeExtendedMetadata(
            game: GameItem,
            endpoints: ScraperEndpoints = ScraperEndpoints(),
        ): Boolean =
            withContext(Dispatchers.IO) {
                val creds = loadScreenScraperCredentials()
                if (!creds.isComplete) return@withContext false
                val meta =
                    ScreenScraperProvider.fetchMetadata(
                        okHttpClient = okHttpClient,
                        json = json,
                        platformSlug = game.platformSlug,
                        title = game.title,
                        creds = creds,
                        baseUrl = endpoints.screenScraperBaseUrl,
                    ) ?: return@withContext false
                val screenshotsJson =
                    meta.screenshotUrls
                        .takeIf { it.isNotEmpty() }
                        ?.let { json.encodeToString(it) }
                gameDao.mergeScrapedMetadata(
                    gameId = game.id,
                    developer = meta.developer,
                    publisher = meta.publisher,
                    releaseYear = meta.releaseYear,
                    genres = meta.genres,
                    rating = meta.rating,
                    clearLogoUrl = meta.clearLogoUrl,
                    screenshotUrlsJson = screenshotsJson,
                    videoPreviewUrl = meta.videoPreviewUrl,
                    summary = meta.summary,
                    updatedAt = System.currentTimeMillis(),
                )
                true
            }

        suspend fun verifySteamGridDb(
            apiKey: String? = null,
            baseUrl: String = SGDB_BASE_URL,
        ): ScraperConnectionStatus {
            val key = (apiKey ?: secretStore.get(SecretStore.KEY_SGDB_API_KEY)).orEmpty().trim()
            if (key.isBlank()) {
                return ScraperConnectionStatus("SteamGridDB", isConfigured = false, isConnected = false, detail = "Not configured")
            }
            val request =
                Request
                    .Builder()
                    .url("${baseUrl.trimEnd('/')}/search/autocomplete/zelda")
                    .header("Authorization", "Bearer $key")
                    .get()
                    .build()
            return runCatching {
                okHttpClient.newCall(request).execute().use { resp ->
                    when {
                        resp.isSuccessful -> {
                            val parsed =
                                runCatching {
                                    json.decodeFromString(SgdbSearchResponse.serializer(), resp.body.string())
                                }.getOrNull()
                            if (parsed?.success == true) {
                                ScraperConnectionStatus("SteamGridDB", true, true, "Connected")
                            } else {
                                ScraperConnectionStatus("SteamGridDB", true, false, "Unexpected SteamGridDB response")
                            }
                        }
                        resp.code == 401 || resp.code == 403 ->
                            ScraperConnectionStatus("SteamGridDB", true, false, "Invalid SteamGridDB API key")
                        else ->
                            ScraperConnectionStatus("SteamGridDB", true, false, ErrorUnwrapper.mapHttpCode(resp.code).message)
                    }
                }
            }.getOrElse { err ->
                ScraperConnectionStatus("SteamGridDB", true, false, ErrorUnwrapper.unwrap(err).message)
            }
        }

        suspend fun verifyScreenScraper(
            creds: ScreenScraperCredentials? = null,
            baseUrl: String = ScraperEndpoints.SCREENSCRAPER_BASE_URL,
        ): ScraperConnectionStatus {
            val effective = creds ?: loadScreenScraperCredentials()
            if (!effective.isComplete) {
                return ScraperConnectionStatus("ScreenScraper", isConfigured = false, isConnected = false, detail = "Not configured")
            }
            val query =
                listOf(
                    "devid" to effective.devId,
                    "devpassword" to effective.devPassword,
                    "softname" to "OdinDeck",
                    "output" to "json",
                    "ssid" to effective.user,
                    "sspassword" to effective.password,
                ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
            val request =
                Request
                    .Builder()
                    .url("${baseUrl.trimEnd('/')}/ssuserInfos.php?$query")
                    .get()
                    .build()
            return runCatching {
                okHttpClient.newCall(request).execute().use { resp ->
                    when {
                        resp.isSuccessful ->
                            ScraperConnectionStatus("ScreenScraper", true, true, "Connected (${effective.user})")
                        resp.code == 401 || resp.code == 403 ->
                            ScraperConnectionStatus("ScreenScraper", true, false, "Invalid ScreenScraper credentials")
                        else ->
                            ScraperConnectionStatus("ScreenScraper", true, false, ErrorUnwrapper.mapHttpCode(resp.code).message)
                    }
                }
            }.getOrElse { err ->
                ScraperConnectionStatus("ScreenScraper", true, false, ErrorUnwrapper.unwrap(err).message)
            }
        }

        suspend fun verifyIgdb(
            creds: IgdbCredentials? = null,
            twitchTokenUrl: String = ScraperEndpoints.TWITCH_TOKEN_URL,
        ): ScraperConnectionStatus {
            val effective = creds ?: loadIgdbCredentials()
            if (!effective.isComplete) {
                return ScraperConnectionStatus("IGDB", isConfigured = false, isConnected = false, detail = "Not configured")
            }
            val query =
                "client_id=${URLEncoder.encode(effective.clientId, "UTF-8")}" +
                    "&client_secret=${URLEncoder.encode(effective.clientSecret, "UTF-8")}" +
                    "&grant_type=client_credentials"
            val request =
                Request
                    .Builder()
                    .url("$twitchTokenUrl?$query")
                    .post("".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()
            return runCatching {
                okHttpClient.newCall(request).execute().use { resp ->
                    when {
                        resp.isSuccessful -> {
                            val obj = runCatching { json.parseToJsonElement(resp.body.string()).jsonObject }.getOrNull()
                            val tokenVal = obj?.get("access_token")?.jsonPrimitive?.contentOrNull
                            val hasToken = !tokenVal.isNullOrBlank()
                            if (hasToken) {
                                ScraperConnectionStatus("IGDB", true, true, "Connected")
                            } else {
                                ScraperConnectionStatus("IGDB", true, false, "Invalid IGDB / Twitch credentials")
                            }
                        }
                        resp.code == 400 || resp.code == 401 || resp.code == 403 ->
                            ScraperConnectionStatus("IGDB", true, false, "Invalid IGDB / Twitch credentials")
                        else ->
                            ScraperConnectionStatus("IGDB", true, false, ErrorUnwrapper.mapHttpCode(resp.code).message)
                    }
                }
            }.getOrElse { err ->
                ScraperConnectionStatus("IGDB", true, false, ErrorUnwrapper.unwrap(err).message)
            }
        }

        suspend fun scrapeLibrary(
            games: List<GameItem>,
            forceAll: Boolean,
            enabledScraperIds: Set<String> = LauncherPreferences.DEFAULT_ENABLED_SCRAPERS,
            onProgress: (LibraryScrapeProgress) -> Unit = {},
            endpoints: ScraperEndpoints = ScraperEndpoints(),
            paceDelayMs: Long = BATCH_PACE_DELAY_MS,
        ): BatchScrapeSummary {
            val visible = games.filter { !it.isHidden }
            val targets =
                if (forceAll) {
                    visible
                } else {
                    visible.filter { g ->
                        g.customCoverPath.isNullOrBlank() || g.effectiveCover.isNullOrBlank() || g.effectiveHero.isNullOrBlank()
                    }
                }
            var updatedCount = 0
            var failedCount = 0
            targets.forEachIndexed { index, game ->
                coroutineContext.ensureActive()
                onProgress(
                    LibraryScrapeProgress(
                        isRunning = true,
                        current = index + 1,
                        total = targets.size,
                        currentTitle = game.title,
                        updatedCount = updatedCount,
                        failedCount = failedCount,
                    ),
                )
                if (index > 0 && paceDelayMs > 0L) delay(paceDelayMs)
                coroutineContext.ensureActive()
                val needCover = forceAll || game.customCoverPath.isNullOrBlank() || game.effectiveCover.isNullOrBlank()
                val needHero = forceAll || game.effectiveHero.isNullOrBlank()
                val coverOk =
                    if (needCover) {
                        applyFirstValidCandidate(game, ArtworkKind.SQUARE_COVER, enabledScraperIds, endpoints)
                    } else {
                        false
                    }
                val heroOk =
                    if (needHero) {
                        applyFirstValidCandidate(game, ArtworkKind.HERO_BANNER, enabledScraperIds, endpoints)
                    } else {
                        false
                    }
                if (coverOk || heroOk) updatedCount += 1 else failedCount += 1
            }
            onProgress(
                LibraryScrapeProgress(
                    isRunning = false,
                    current = targets.size,
                    total = targets.size,
                    currentTitle = "",
                    updatedCount = updatedCount,
                    failedCount = failedCount,
                ),
            )
            return BatchScrapeSummary(
                totalChecked = targets.size,
                updatedCount = updatedCount,
                failedCount = failedCount,
            )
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
                coroutineContext.ensureActive()
                onProgress(index + 1, targets.size, game.title)
                if (index > 0 && paceDelayMs > 0L) delay(paceDelayMs)
                coroutineContext.ensureActive()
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
