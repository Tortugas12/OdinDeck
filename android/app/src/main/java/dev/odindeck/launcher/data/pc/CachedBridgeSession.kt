package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import retrofit2.Response

internal data class ResolvedBridgeEndpoint(
    val baseUrl: String,
    val bearerHeader: String,
    val api: PlayniteBridgeApi,
)

/**
 * In-memory cache of the resolved Playnite Bridge endpoint + Retrofit API instance so
 * high-frequency (~42 Hz) Companion PC trackpad events avoid per-event SQLite, DataStore,
 * PackageManager, and Retrofit.Builder overhead while reusing OkHttp's connection pool.
 */
internal class CachedBridgeSession {
    @Volatile
    private var cached: ResolvedBridgeEndpoint? = null

    fun invalidate() {
        cached = null
    }

    suspend fun executeInput(
        resolveFresh: suspend () -> Pair<List<String>, String>?,
        createApi: (String) -> PlayniteBridgeApi,
        executeAcross: suspend (List<String>, suspend (String) -> PlayniteActionResponse) -> Result<PlayniteActionResponse>,
        call: suspend (PlayniteBridgeApi, String) -> Response<PlayniteActionResponse>,
    ): Result<PlayniteActionResponse> {
        val fast = cached
        if (fast != null) {
            val fastAttempt =
                runCatchingCancellable {
                    val resp = call(fast.api, fast.bearerHeader)
                    if (resp.isSuccessful && resp.body() != null) {
                        resp.body()!!
                    } else {
                        error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
                    }
                }
            if (fastAttempt.isSuccess) return fastAttempt
            cached = null
        }
        val (candidates, token) =
            resolveFresh()
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcross(candidates) { baseUrl ->
            val api = createApi(baseUrl)
            val bearer = "Bearer $token"
            val resp = call(api, bearer)
            if (resp.isSuccessful && resp.body() != null) {
                cached = ResolvedBridgeEndpoint(baseUrl = baseUrl, bearerHeader = bearer, api = api)
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }
    }
}
