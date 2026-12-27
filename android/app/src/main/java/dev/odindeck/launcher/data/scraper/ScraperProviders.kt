package dev.odindeck.launcher.data.scraper

import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

data class ScraperEndpoints(
    val sgdbBaseUrl: String = ArtworkScraperRepository.SGDB_BASE_URL,
    val screenScraperBaseUrl: String = SCREENSCRAPER_BASE_URL,
    val twitchTokenUrl: String = TWITCH_TOKEN_URL,
    val igdbBaseUrl: String = IGDB_BASE_URL,
) {
    companion object {
        const val SCREENSCRAPER_BASE_URL = "https://api.screenscraper.fr/api2"
        const val TWITCH_TOKEN_URL = "https://id.twitch.tv/oauth2/token"
        const val IGDB_BASE_URL = "https://api.igdb.com/v4"
    }
}

data class ScreenScraperCredentials(
    val user: String,
    val password: String,
    val devId: String,
    val devPassword: String,
) {
    val isComplete: Boolean
        get() = user.isNotBlank() && password.isNotBlank() && devId.isNotBlank() && devPassword.isNotBlank()
}

data class IgdbCredentials(
    val clientId: String,
    val clientSecret: String,
) {
    val isComplete: Boolean
        get() = clientId.isNotBlank() && clientSecret.isNotBlank()
}

data class ScrapedGameMetadata(
    val developer: String? = null,
    val publisher: String? = null,
    val releaseYear: Int? = null,
    val genres: String? = null,
    val rating: Float? = null,
    val clearLogoUrl: String? = null,
    val screenshotUrls: List<String> = emptyList(),
    val videoPreviewUrl: String? = null,
    val summary: String? = null,
) {
    val hasAnyData: Boolean
        get() =
            !developer.isNullOrBlank() ||
                !publisher.isNullOrBlank() ||
                releaseYear != null ||
                !genres.isNullOrBlank() ||
                rating != null ||
                !clearLogoUrl.isNullOrBlank() ||
                screenshotUrls.isNotEmpty() ||
                !videoPreviewUrl.isNullOrBlank() ||
                !summary.isNullOrBlank()
}

internal object LibretroThumbnailCatalog {
    val SYSTEM_MAP: Map<String, String> =
        mapOf(
            "nes" to "Nintendo - Nintendo Entertainment System",
            "snes" to "Nintendo - Super Nintendo Entertainment System",
            "n64" to "Nintendo - Nintendo 64",
            "ngc" to "Nintendo - GameCube",
            "wii" to "Nintendo - Wii",
            "wiiu" to "Nintendo - Wii U",
            "switch" to "Nintendo - Nintendo Switch",
            "gb" to "Nintendo - Game Boy",
            "gbc" to "Nintendo - Game Boy Color",
            "gba" to "Nintendo - Game Boy Advance",
            "nds" to "Nintendo - Nintendo DS",
            "3ds" to "Nintendo - Nintendo 3DS",
            "psx" to "Sony - PlayStation",
            "ps2" to "Sony - PlayStation 2",
            "ps3" to "Sony - PlayStation 3",
            "psp" to "Sony - PlayStation Portable",
            "psvita" to "Sony - PlayStation Vita",
            "xbox" to "Microsoft - Xbox",
            "xbox360" to "Microsoft - Xbox 360",
            "genesis" to "Sega - Mega Drive - Genesis",
            "sms" to "Sega - Master System - Mark III",
            "gg" to "Sega - Game Gear",
            "saturn" to "Sega - Saturn",
            "dreamcast" to "Sega - Dreamcast",
            "pc" to "DOS",
            "pc_streaming" to "DOS",
            "arcade" to "MAME",
            "pce" to "NEC - PC Engine - TurboGrafx 16",
            "atari2600" to "Atari - 2600",
        )

    fun buildCandidates(
        platformSlug: String,
        title: String,
        kind: ArtworkKind,
    ): List<ArtworkCandidate> {
        val canonical = PlatformCanonicalizer.canonicalSlug(platformSlug)
        val systemFolder = SYSTEM_MAP[canonical] ?: return emptyList()
        val sanitizedTitle = ParsingUtils.sanitizeLibretroTitle(title)
        if (sanitizedTitle.isBlank()) return emptyList()
        val encodedSystem = encodePathSegment(systemFolder)
        val encodedTitle = encodePathSegment(sanitizedTitle)
        return when (kind) {
            ArtworkKind.SQUARE_COVER ->
                listOf(
                    ArtworkCandidate(
                        source = "Libretro",
                        kind = kind,
                        url = "https://thumbnails.libretro.com/$encodedSystem/Named_Boxarts/$encodedTitle.png",
                    ),
                )
            ArtworkKind.HERO_BANNER ->
                listOf(
                    ArtworkCandidate(
                        source = "Libretro",
                        kind = kind,
                        url = "https://thumbnails.libretro.com/$encodedSystem/Named_Titles/$encodedTitle.png",
                    ),
                    ArtworkCandidate(
                        source = "Libretro",
                        kind = kind,
                        url = "https://thumbnails.libretro.com/$encodedSystem/Named_Snaps/$encodedTitle.png",
                    ),
                )
        }
    }

    private fun encodePathSegment(segment: String): String = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
}

internal object ScreenScraperProvider {
    private val SYSTEM_IDS: Map<String, Int> =
        mapOf(
            "nes" to 3,
            "snes" to 4,
            "n64" to 14,
            "ngc" to 13,
            "wii" to 16,
            "wiiu" to 18,
            "switch" to 225,
            "gb" to 9,
            "gbc" to 10,
            "gba" to 12,
            "nds" to 15,
            "3ds" to 17,
            "psx" to 57,
            "ps2" to 58,
            "ps3" to 59,
            "psp" to 61,
            "psvita" to 62,
            "xbox" to 32,
            "xbox360" to 33,
            "genesis" to 1,
            "sms" to 2,
            "gg" to 21,
            "saturn" to 22,
            "dreamcast" to 23,
            "pc" to 135,
            "pc_streaming" to 135,
            "arcade" to 75,
            "pce" to 31,
            "atari2600" to 26,
        )

    private val REGION_PRIORITY = listOf("us", "wor", "eu", "jp", "ss")

    fun fetchCandidates(
        okHttpClient: OkHttpClient,
        json: Json,
        platformSlug: String,
        title: String,
        kind: ArtworkKind,
        creds: ScreenScraperCredentials,
        baseUrl: String,
    ): List<ArtworkCandidate> {
        if (!creds.isComplete) return emptyList()
        val systemId = SYSTEM_IDS[PlatformCanonicalizer.canonicalSlug(platformSlug)] ?: return emptyList()
        val cleanBase = baseUrl.trimEnd('/')
        val query =
            listOf(
                "devid" to creds.devId,
                "devpassword" to creds.devPassword,
                "softname" to "OdinDeck",
                "output" to "json",
                "ssid" to creds.user,
                "sspassword" to creds.password,
                "systemeid" to systemId.toString(),
                "romnom" to title.trim(),
            ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

        val request =
            Request
                .Builder()
                .url("$cleanBase/jeuInfos.php?$query")
                .get()
                .build()
        val body =
            runCatching {
                okHttpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) resp.body.string() else null
                }
            }.getOrNull() ?: return emptyList()

        return parseMediaCandidates(json, body, kind)
    }

    internal fun parseMediaCandidates(
        json: Json,
        rawJson: String,
        kind: ArtworkKind,
    ): List<ArtworkCandidate> {
        val medias =
            runCatching {
                val root = json.parseToJsonElement(rawJson).jsonObject
                root["response"]
                    ?.jsonObject
                    ?.get("jeu")
                    ?.jsonObject
                    ?.get("medias")
                    ?.jsonArray
            }.getOrNull() ?: return emptyList()

        val desiredTypes =
            when (kind) {
                ArtworkKind.SQUARE_COVER -> listOf("box-2D", "box-2D-front", "ss")
                ArtworkKind.HERO_BANNER -> listOf("fanart", "screenmarquee", "ss")
            }

        val results = mutableListOf<ArtworkCandidate>()
        for (mediaType in desiredTypes) {
            val matching =
                medias
                    .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    .filter { it["type"]?.jsonPrimitive?.contentOrNull.equals(mediaType, ignoreCase = true) }
                    .sortedBy { obj ->
                        val region =
                            obj["region"]
                                ?.jsonPrimitive
                                ?.contentOrNull
                                ?.lowercase()
                                .orEmpty()
                        val idx = REGION_PRIORITY.indexOf(region)
                        if (idx >= 0) idx else REGION_PRIORITY.size
                    }
            for (item in matching.take(2)) {
                val url = item["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                results.add(
                    ArtworkCandidate(
                        source = "ScreenScraper",
                        kind = kind,
                        url = url,
                        previewUrl = url,
                        isCredentialedVolatile = true,
                    ),
                )
            }
        }
        return results.distinctBy { it.url }.take(6)
    }

    fun fetchMetadata(
        okHttpClient: OkHttpClient,
        json: Json,
        platformSlug: String,
        title: String,
        creds: ScreenScraperCredentials,
        baseUrl: String,
    ): ScrapedGameMetadata? {
        if (!creds.isComplete) return null
        val systemId = SYSTEM_IDS[PlatformCanonicalizer.canonicalSlug(platformSlug)] ?: return null
        val cleanBase = baseUrl.trimEnd('/')
        val query =
            listOf(
                "devid" to creds.devId,
                "devpassword" to creds.devPassword,
                "softname" to "OdinDeck",
                "output" to "json",
                "ssid" to creds.user,
                "sspassword" to creds.password,
                "systemeid" to systemId.toString(),
                "romnom" to title.trim(),
            ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

        val request =
            Request
                .Builder()
                .url("$cleanBase/jeuInfos.php?$query")
                .get()
                .build()
        val body =
            runCatching {
                okHttpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) resp.body.string() else null
                }
            }.getOrNull() ?: return null

        return parseMetadata(json, body)
    }

    internal fun parseMetadata(
        json: Json,
        rawJson: String,
    ): ScrapedGameMetadata? {
        val jeu =
            runCatching {
                json
                    .parseToJsonElement(rawJson)
                    .jsonObject["response"]
                    ?.jsonObject
                    ?.get("jeu")
                    ?.jsonObject
            }.getOrNull() ?: return null

        val developer =
            jeu["developpeur"]
                ?.jsonObject
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() }
        val publisher =
            jeu["editeur"]
                ?.jsonObject
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() }
        val releaseYear = extractReleaseYear(jeu["dates"])
        val genres = extractGenres(jeu["genres"])
        val rating =
            jeu["note"]
                ?.jsonObject
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.toFloatOrNull()
                ?.let { raw -> if (raw > 5f) (raw / 4f).coerceIn(0f, 5f) else raw.coerceIn(0f, 5f) }
        val summary = extractLocalizedText(jeu["synopsis"])
        val medias = jeu["medias"]?.let { runCatching { it.jsonArray }.getOrNull() }
        val clearLogo = findPreferredMediaUrl(medias, listOf("wheel-hd", "wheel"))
        val videoPreview = findPreferredMediaUrl(medias, listOf("video-normalized", "video"))
        val screenshots = findAllMediaUrls(medias, listOf("ss", "sstitle", "fanart"), limit = 6)

        val result =
            ScrapedGameMetadata(
                developer = developer,
                publisher = publisher,
                releaseYear = releaseYear,
                genres = genres,
                rating = rating,
                clearLogoUrl = clearLogo,
                screenshotUrls = screenshots,
                videoPreviewUrl = videoPreview,
                summary = summary,
            )
        return result.takeIf { it.hasAnyData }
    }

    private fun extractReleaseYear(datesElement: kotlinx.serialization.json.JsonElement?): Int? {
        val arr = datesElement?.let { runCatching { it.jsonArray }.getOrNull() } ?: return null
        val sorted =
            arr
                .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .sortedBy { obj ->
                    val region =
                        obj["region"]
                            ?.jsonPrimitive
                            ?.contentOrNull
                            ?.lowercase()
                            .orEmpty()
                    val idx = REGION_PRIORITY.indexOf(region)
                    if (idx >= 0) idx else REGION_PRIORITY.size
                }
        val text =
            sorted
                .firstOrNull()
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty()
        return Regex("\\b(19|20)\\d{2}\\b").find(text)?.value?.toIntOrNull()
    }

    private fun extractGenres(genresElement: kotlinx.serialization.json.JsonElement?): String? {
        val arr = genresElement?.let { runCatching { it.jsonArray }.getOrNull() } ?: return null
        val names =
            arr.mapNotNull { entry ->
                val noms = runCatching { entry.jsonObject["noms"]?.jsonArray }.getOrNull() ?: return@mapNotNull null
                val en =
                    noms
                        .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                        .firstOrNull { it["langue"]?.jsonPrimitive?.contentOrNull.equals("en", ignoreCase = true) }
                        ?: noms.firstOrNull()?.let { runCatching { it.jsonObject }.getOrNull() }
                en
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
            }
        return names
            .distinct()
            .take(3)
            .joinToString(", ")
            .takeIf { it.isNotBlank() }
    }

    private fun extractLocalizedText(element: kotlinx.serialization.json.JsonElement?): String? {
        val arr = element?.let { runCatching { it.jsonArray }.getOrNull() } ?: return null
        val objects = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        val en = objects.firstOrNull { it["langue"]?.jsonPrimitive?.contentOrNull.equals("en", ignoreCase = true) }
        return (en ?: objects.firstOrNull())
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
    }

    private fun findPreferredMediaUrl(
        medias: JsonArray?,
        types: List<String>,
    ): String? {
        if (medias == null) return null
        for (mediaType in types) {
            val match =
                medias
                    .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    .filter { it["type"]?.jsonPrimitive?.contentOrNull.equals(mediaType, ignoreCase = true) }
                    .sortedBy { obj ->
                        val region =
                            obj["region"]
                                ?.jsonPrimitive
                                ?.contentOrNull
                                ?.lowercase()
                                .orEmpty()
                        val idx = REGION_PRIORITY.indexOf(region)
                        if (idx >= 0) idx else REGION_PRIORITY.size
                    }.firstOrNull()
            val url =
                match
                    ?.get("url")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
            if (url != null) return url
        }
        return null
    }

    private fun findAllMediaUrls(
        medias: JsonArray?,
        types: List<String>,
        limit: Int,
    ): List<String> {
        if (medias == null) return emptyList()
        val urls = mutableListOf<String>()
        for (mediaType in types) {
            medias
                .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .filter { it["type"]?.jsonPrimitive?.contentOrNull.equals(mediaType, ignoreCase = true) }
                .mapNotNull { it["url"]?.jsonPrimitive?.contentOrNull?.takeIf { u -> u.isNotBlank() } }
                .forEach { urls.add(it) }
        }
        return urls.distinct().take(limit)
    }
}

internal class IgdbProvider(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    private val tokenLock = Any()
    private var cachedClientId: String? = null
    private var cachedAccessToken: String? = null
    private var tokenExpiresAtMs: Long = 0L

    fun fetchCandidates(
        title: String,
        kind: ArtworkKind,
        creds: IgdbCredentials,
        twitchTokenUrl: String,
        igdbBaseUrl: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ArtworkCandidate> {
        if (!creds.isComplete) return emptyList()
        val token = getOrRefreshBearerToken(creds, twitchTokenUrl, nowMs) ?: return emptyList()
        val escapedTitle = title.trim().replace("\\", "\\\\").replace("\"", "\\\"")
        val queryBody =
            "search \"$escapedTitle\"; " +
                "fields name,cover.image_id,artworks.image_id,screenshots.image_id; " +
                "where version_parent = null; limit 5;"
        val req =
            Request
                .Builder()
                .url("${igdbBaseUrl.trimEnd('/')}/games")
                .header("Client-ID", creds.clientId)
                .header("Authorization", "Bearer $token")
                .post(queryBody.toRequestBody("text/plain".toMediaType()))
                .build()
        val body =
            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body.string() else null
                }
            }.getOrNull() ?: return emptyList()

        return parseGamesResponse(body, kind)
    }

    private fun getOrRefreshBearerToken(
        creds: IgdbCredentials,
        twitchTokenUrl: String,
        nowMs: Long,
    ): String? {
        val cached =
            synchronized(tokenLock) {
                val existing = cachedAccessToken
                if (existing != null && cachedClientId == creds.clientId && nowMs < tokenExpiresAtMs - TOKEN_SAFETY_MARGIN_MS) {
                    existing
                } else {
                    null
                }
            }
        if (cached != null) return cached
        val query =
            "client_id=${URLEncoder.encode(creds.clientId, "UTF-8")}" +
                "&client_secret=${URLEncoder.encode(creds.clientSecret, "UTF-8")}" +
                "&grant_type=client_credentials"
        val req =
            Request
                .Builder()
                .url("$twitchTokenUrl?$query")
                .post("".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build()
        val tokenPair =
            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val obj = json.parseToJsonElement(resp.body.string()).jsonObject
                    val access = obj["access_token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@use null
                    val expiresInSec = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: DEFAULT_TOKEN_TTL_SECONDS
                    access to expiresInSec
                }
            }.getOrNull() ?: return null

        return synchronized(tokenLock) {
            val existing = cachedAccessToken
            if (existing != null && cachedClientId == creds.clientId && nowMs < tokenExpiresAtMs - TOKEN_SAFETY_MARGIN_MS) {
                existing
            } else {
                cachedClientId = creds.clientId
                cachedAccessToken = tokenPair.first
                tokenExpiresAtMs = nowMs + (tokenPair.second * 1000L)
                tokenPair.first
            }
        }
    }

    private fun parseGamesResponse(
        rawJson: String,
        kind: ArtworkKind,
    ): List<ArtworkCandidate> {
        val games =
            runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return emptyList()
        val results = mutableListOf<ArtworkCandidate>()
        for (element in games) {
            val gameObj = runCatching { element.jsonObject }.getOrNull() ?: continue
            if (kind == ArtworkKind.SQUARE_COVER) {
                extractCoverCandidate(gameObj)?.let(results::add)
            } else {
                results.addAll(extractHeroCandidates(gameObj))
            }
        }
        return results.distinctBy { it.url }.take(8)
    }

    private fun extractCoverCandidate(gameObj: JsonObject): ArtworkCandidate? {
        val imageId =
            gameObj["cover"]
                ?.let { runCatching { it.jsonObject }.getOrNull() }
                ?.get("image_id")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: return null
        val url = "https://images.igdb.com/igdb/image/upload/t_cover_big/$imageId.jpg"
        return ArtworkCandidate(source = "IGDB", kind = ArtworkKind.SQUARE_COVER, url = url)
    }

    private fun extractHeroCandidates(gameObj: JsonObject): List<ArtworkCandidate> {
        val imageIds = mutableListOf<String>()
        collectImageIds(gameObj["artworks"], imageIds)
        collectImageIds(gameObj["screenshots"], imageIds)
        return imageIds.take(4).map { imageId ->
            val url = "https://images.igdb.com/igdb/image/upload/t_screenshot_big/$imageId.jpg"
            ArtworkCandidate(source = "IGDB", kind = ArtworkKind.HERO_BANNER, url = url)
        }
    }

    private fun collectImageIds(
        element: kotlinx.serialization.json.JsonElement?,
        out: MutableList<String>,
    ) {
        val arr: JsonArray = element?.let { runCatching { it.jsonArray }.getOrNull() } ?: return
        for (item in arr) {
            val id =
                runCatching { item.jsonObject["image_id"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            if (!id.isNullOrBlank()) out.add(id)
        }
    }

    companion object {
        private const val TOKEN_SAFETY_MARGIN_MS = 60_000L
        private const val DEFAULT_TOKEN_TTL_SECONDS = 3_600L
    }
}
