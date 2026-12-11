package dev.odindeck.launcher.data.drivers

import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class FeedFetchResult(
    val releases: List<GpuDriverRelease>,
    val usedCacheOnly: Boolean = false,
    val rateLimited: Boolean = false,
)

@Singleton
class GpuDriverFeedRepository
    @Inject
    constructor(
        private val okHttpClient: OkHttpClient,
        private val json: Json,
        private val prefsRepo: ThemePackRepository,
        private val matcher: GpuDriverManifestMatcher,
    ) {
        suspend fun getFeeds(): List<GpuDriverFeed> {
            val raw = prefsRepo.observePreferences().first().gpuDriverFeedsJson
            if (raw.isNullOrBlank()) return GpuDriverDefaults.DEFAULT_FEEDS
            return runCatching {
                json.decodeFromString(ListSerializer(GpuDriverFeed.serializer()), raw)
            }.getOrDefault(GpuDriverDefaults.DEFAULT_FEEDS)
        }

        suspend fun saveFeeds(feeds: List<GpuDriverFeed>) {
            val encoded = json.encodeToString(ListSerializer(GpuDriverFeed.serializer()), feeds)
            prefsRepo.updatePreferences { it.copy(gpuDriverFeedsJson = encoded) }
        }

        suspend fun loadActiveManifest(): GpuDriverManifest =
            withContext(Dispatchers.IO) {
                val overrideUrl =
                    prefsRepo
                        .observePreferences()
                        .first()
                        .gpuDriverManifestUrlOverride
                        ?.trim()
                if (!overrideUrl.isNullOrBlank() && isAllowedDriverUrl(overrideUrl)) {
                    val etagMap = readEtagCache().toMutableMap()
                    val entry = etagMap[MANIFEST_CACHE_KEY]
                    val remote = fetchManifestWithEtag(overrideUrl, entry, etagMap)
                    if (remote != null) {
                        writeEtagCache(etagMap)
                        return@withContext remote
                    }
                }
                matcher.loadBundledManifest()
            }

        suspend fun fetchAllReleases(
            hardware: GpuHardwareInfo,
            baseUrl: String = DEFAULT_GITHUB_API_BASE_URL,
        ): FeedFetchResult =
            withContext(Dispatchers.IO) {
                val feeds = getFeeds().filter { it.enabled }
                val manifest = loadActiveManifest()
                val etagMap = readEtagCache().toMutableMap()
                val collected = mutableListOf<GpuDriverRelease>()
                var anyCacheOnly = false
                var anyRateLimited = false

                for (feed in feeds) {
                    val outcome = fetchSingleFeed(feed, baseUrl, etagMap)
                    collected += outcome.releases
                    if (outcome.fromCache) anyCacheOnly = true
                    if (outcome.rateLimited) anyRateLimited = true
                }
                writeEtagCache(etagMap)
                val classified = matcher.classifyAll(collected, hardware, manifest)
                val sorted =
                    classified.sortedWith(
                        compareBy<GpuDriverRelease> { it.compatibility.ordinal }
                            .thenByDescending { it.publishedAt },
                    )
                FeedFetchResult(
                    releases = sorted,
                    usedCacheOnly = anyCacheOnly,
                    rateLimited = anyRateLimited,
                )
            }

        suspend fun downloadDriverZip(
            release: GpuDriverRelease,
            destFile: File,
            allowLoopbackHttp: Boolean = false,
        ): Result<File> =
            withContext(Dispatchers.IO) {
                runCatching {
                    if (!isAllowedDriverUrl(release.downloadUrl, allowLoopbackHttp)) {
                        throw SecurityException("Refusing non-HTTPS driver download URL: ${release.downloadUrl}")
                    }
                    destFile.parentFile?.mkdirs()
                    val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
                    val request = Request.Builder().url(release.downloadUrl).build()
                    okHttpClient.newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "HTTP ${response.code} downloading ${release.assetName}" }
                        val body = checkNotNull(response.body) { "Empty response body for ${release.assetName}" }
                        body.byteStream().use { input ->
                            tmpFile.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                    val expectedSha = release.sha256?.trim()?.takeIf { it.isNotEmpty() }
                    if (expectedSha != null) {
                        val actualSha = computeFileSha256(tmpFile)
                        if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                            tmpFile.delete()
                            throw SecurityException("SHA-256 mismatch for ${release.assetName}")
                        }
                    }
                    if (destFile.exists()) destFile.delete()
                    check(tmpFile.renameTo(destFile)) { "Failed to finalize ${destFile.name}" }
                    destFile
                }
            }

        private fun fetchSingleFeed(
            feed: GpuDriverFeed,
            baseUrl: String,
            etagMap: MutableMap<String, GpuDriverEtagEntry>,
        ): SingleFeedOutcome {
            if (!isValidOwnerRepo(feed.ownerRepo)) {
                return SingleFeedOutcome(emptyList(), fromCache = false, rateLimited = false)
            }
            val cleanBase = baseUrl.trimEnd('/')
            val url = "$cleanBase/repos/${feed.ownerRepo}/releases?per_page=15"
            val existing = etagMap[feed.id]
            val reqBuilder =
                Request
                    .Builder()
                    .url(url)
                    .header("Accept", GITHUB_ACCEPT_HEADER)
            if (!existing?.etag.isNullOrBlank()) {
                reqBuilder.header("If-None-Match", existing.etag)
            }
            return runCatching {
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    when (resp.code) {
                        HTTP_NOT_MODIFIED -> {
                            val cached = parseReleasesJson(feed, existing?.cachedJson.orEmpty())
                            etagMap[feed.id] =
                                (existing ?: GpuDriverEtagEntry(feed.id, ""))
                                    .copy(lastCheckedEpochMs = System.currentTimeMillis())
                            SingleFeedOutcome(cached, fromCache = true, rateLimited = false)
                        }
                        HTTP_OK -> {
                            val bodyStr = resp.body?.string().orEmpty()
                            val etag = resp.header("ETag").orEmpty()
                            etagMap[feed.id] =
                                GpuDriverEtagEntry(
                                    key = feed.id,
                                    etag = etag,
                                    cachedJson = bodyStr,
                                    lastCheckedEpochMs = System.currentTimeMillis(),
                                )
                            SingleFeedOutcome(parseReleasesJson(feed, bodyStr), fromCache = false, rateLimited = false)
                        }
                        HTTP_FORBIDDEN, HTTP_TOO_MANY_REQUESTS -> {
                            val cached = parseReleasesJson(feed, existing?.cachedJson.orEmpty())
                            SingleFeedOutcome(cached, fromCache = true, rateLimited = true)
                        }
                        else -> {
                            val cached = parseReleasesJson(feed, existing?.cachedJson.orEmpty())
                            SingleFeedOutcome(cached, fromCache = cached.isNotEmpty(), rateLimited = false)
                        }
                    }
                }
            }.getOrElse {
                val cached = parseReleasesJson(feed, existing?.cachedJson.orEmpty())
                SingleFeedOutcome(cached, fromCache = cached.isNotEmpty(), rateLimited = false)
            }
        }

        private fun fetchManifestWithEtag(
            url: String,
            existing: GpuDriverEtagEntry?,
            etagMap: MutableMap<String, GpuDriverEtagEntry>,
        ): GpuDriverManifest? {
            val reqBuilder = Request.Builder().url(url)
            if (!existing?.etag.isNullOrBlank()) {
                reqBuilder.header("If-None-Match", existing.etag)
            }
            return runCatching {
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    when (resp.code) {
                        HTTP_NOT_MODIFIED -> matcher.parseManifest(existing?.cachedJson.orEmpty())
                        HTTP_OK -> {
                            val bodyStr = resp.body?.string().orEmpty()
                            val parsed = matcher.parseManifest(bodyStr)
                            if (parsed != null) {
                                etagMap[MANIFEST_CACHE_KEY] =
                                    GpuDriverEtagEntry(
                                        key = MANIFEST_CACHE_KEY,
                                        etag = resp.header("ETag").orEmpty(),
                                        cachedJson = bodyStr,
                                        lastCheckedEpochMs = System.currentTimeMillis(),
                                    )
                            }
                            parsed
                        }
                        else -> matcher.parseManifest(existing?.cachedJson.orEmpty())
                    }
                }
            }.getOrNull()
        }

        private fun parseReleasesJson(
            feed: GpuDriverFeed,
            rawJson: String,
        ): List<GpuDriverRelease> {
            if (rawJson.isBlank()) return emptyList()
            val dtos =
                runCatching {
                    json.decodeFromString(ListSerializer(GitHubReleaseDto.serializer()), rawJson)
                }.getOrDefault(emptyList())
            return dtos.flatMap { dto ->
                dto.assets
                    .filter { it.name.endsWith(".zip", ignoreCase = true) }
                    .map { asset ->
                        GpuDriverRelease(
                            id = "${feed.id}:${dto.tagName}:${asset.name}",
                            feedId = feed.id,
                            feedRepo = feed.ownerRepo,
                            tagName = dto.tagName,
                            title = dto.name.ifBlank { dto.tagName },
                            assetName = asset.name,
                            downloadUrl = asset.browserDownloadUrl,
                            sizeBytes = asset.size,
                            publishedAt = dto.publishedAt,
                            releaseNotes = dto.body.orEmpty(),
                        )
                    }
            }
        }

        private suspend fun readEtagCache(): Map<String, GpuDriverEtagEntry> {
            val raw = prefsRepo.observePreferences().first().gpuDriverEtagCacheJson
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                json.decodeFromString(
                    MapSerializer(String.serializer(), GpuDriverEtagEntry.serializer()),
                    raw,
                )
            }.getOrDefault(emptyMap())
        }

        private suspend fun writeEtagCache(cache: Map<String, GpuDriverEtagEntry>) {
            val encoded =
                json.encodeToString(
                    MapSerializer(String.serializer(), GpuDriverEtagEntry.serializer()),
                    cache,
                )
            prefsRepo.updatePreferences { it.copy(gpuDriverEtagCacheJson = encoded) }
        }

        private data class SingleFeedOutcome(
            val releases: List<GpuDriverRelease>,
            val fromCache: Boolean,
            val rateLimited: Boolean,
        )

        @Serializable
        private data class GitHubReleaseDto(
            @SerialName("tag_name") val tagName: String = "",
            val name: String = "",
            val body: String? = null,
            @SerialName("published_at") val publishedAt: String = "",
            val assets: List<GitHubAssetDto> = emptyList(),
        )

        @Serializable
        private data class GitHubAssetDto(
            val name: String = "",
            val size: Long = 0L,
            @SerialName("browser_download_url") val browserDownloadUrl: String = "",
        )

        companion object {
            const val DEFAULT_GITHUB_API_BASE_URL = "https://api.github.com"
            private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
            private const val MANIFEST_CACHE_KEY = "__manifest__"
            private const val HTTP_OK = 200
            private const val HTTP_NOT_MODIFIED = 304
            private const val HTTP_FORBIDDEN = 403
            private const val HTTP_TOO_MANY_REQUESTS = 429
            private const val SHA_BUFFER_SIZE = 8192
            private val OWNER_REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

            fun isValidOwnerRepo(ownerRepo: String): Boolean = OWNER_REPO_REGEX.matches(ownerRepo.trim())

            fun isAllowedDriverUrl(
                url: String,
                allowLoopbackHttp: Boolean = false,
            ): Boolean {
                val parsed = url.trim().toHttpUrlOrNull() ?: return false
                if (parsed.scheme.equals("https", ignoreCase = true)) return true
                return allowLoopbackHttp &&
                    parsed.scheme.equals("http", ignoreCase = true) &&
                    (parsed.host == "127.0.0.1" || parsed.host.equals("localhost", ignoreCase = true))
            }

            fun computeFileSha256(file: File): String {
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(SHA_BUFFER_SIZE)
                file.inputStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                return digest.digest().joinToString("") { "%02x".format(it) }
            }
        }
    }
