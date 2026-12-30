package dev.odindeck.launcher.data.update

import dev.odindeck.launcher.core.network.ErrorUnwrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface UpdateCheckResult {
    data class UpToDate(
        val currentVersion: String,
        val etag: String? = null,
    ) : UpdateCheckResult

    data class UpdateAvailable(
        val latestTag: String,
        val releaseUrl: String,
        val releaseNotes: String,
        val etag: String? = null,
    ) : UpdateCheckResult

    data class Error(
        val message: String,
    ) : UpdateCheckResult
}

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

object AppUpdateChecker {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseSemVerParts(raw: String): List<Int> {
        val cleaned =
            raw
                .trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore("-")
                .substringBefore("+")
        return cleaned
            .split(".")
            .mapNotNull { it.toIntOrNull() }
            .ifEmpty { listOf(0) }
    }

    fun isNewerVersion(
        currentVersion: String,
        candidateTag: String,
    ): Boolean {
        val cur = parseSemVerParts(currentVersion)
        val cand = parseSemVerParts(candidateTag)
        val maxLen = maxOf(cur.size, cand.size)
        for (i in 0 until maxLen) {
            val c = cur.getOrElse(i) { 0 }
            val n = cand.getOrElse(i) { 0 }
            if (n != c) return n > c
        }
        return false
    }

    suspend fun checkLatestRelease(
        client: OkHttpClient,
        currentVersion: String,
        owner: String,
        repo: String,
        previousEtag: String? = null,
    ): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            if (owner.isBlank() || repo.isBlank()) {
                return@withContext UpdateCheckResult.UpToDate(currentVersion, previousEtag)
            }
            runCatching {
                val reqBuilder =
                    Request
                        .Builder()
                        .url("https://api.github.com/repos/$owner/$repo/releases/latest")
                        .header("Accept", "application/vnd.github+json")
                if (!previousEtag.isNullOrBlank()) {
                    reqBuilder.header("If-None-Match", previousEtag)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val newEtag = resp.header("ETag") ?: previousEtag
                    if (resp.code == 304) {
                        return@withContext UpdateCheckResult.UpToDate(currentVersion, newEtag)
                    }
                    if (!resp.isSuccessful) {
                        return@withContext UpdateCheckResult.Error("GitHub returned HTTP ${resp.code}")
                    }
                    val body = resp.body.string()
                    val dto = json.decodeFromString(GitHubReleaseDto.serializer(), body)
                    if (dto.draft || dto.tagName.isBlank() || !isNewerVersion(currentVersion, dto.tagName)) {
                        UpdateCheckResult.UpToDate(currentVersion, newEtag)
                    } else {
                        UpdateCheckResult.UpdateAvailable(
                            latestTag = dto.tagName,
                            releaseUrl = dto.htmlUrl,
                            releaseNotes = dto.body.take(400),
                            etag = newEtag,
                        )
                    }
                }
            }.getOrElse { err ->
                UpdateCheckResult.Error(ErrorUnwrapper.unwrap(err).message)
            }
        }
}
