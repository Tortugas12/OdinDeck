package dev.odindeck.launcher.data.seerr

import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap

class SeerrRepositoryTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

    @Test
    fun `discover search detail and request mutations hit expected Seerr v1 endpoints`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val baseUrl = server.url("/").toString().trimEnd('/')
                val auth = SeerrAuthManager(OkHttpClient(), OkHttpClient(), json, MapSecretStore(), MapConfigDao())
                auth.saveCredentials(baseUrl = baseUrl, rawApiKey = "api-key-999", trustSelfSigned = false)
                val repo = SeerrRepository(auth)

                server.enqueue(
                    MockResponse().setBody(
                        """{"page":1,"totalPages":2,"totalResults":20,"results":[{"id":603,"mediaType":"movie",""" +
                            """"title":"The Matrix","releaseDate":"1999-03-30","posterPath":"/mat.jpg",""" +
                            """"voteAverage":8.2,"mediaInfo":{"status":5}}]}""",
                    ),
                )
                val trending = repo.getTrending()
                assertTrue(trending is SeerrRepository.SeerrResult.Success)
                val item = (trending as SeerrRepository.SeerrResult.Success).data.results.first()
                assertEquals(603, item.id)
                assertEquals("The Matrix", item.resolvedTitle)
                assertEquals(1999, item.resolvedYear)
                assertEquals(5, item.mediaInfo?.status)

                server.enqueue(
                    MockResponse().setBody(
                        """{"pageInfo":{"pages":1,"pageSize":20,"results":1,"page":1},"results":[{"id":77,""" +
                            """"status":2,"type":"movie","media":{"tmdbId":603,"mediaType":"movie","status":3,""" +
                            """"downloadStatus":[{"title":"The.Matrix.1999.1080p","size":10000,""" +
                            """"sizeLeft":2500,"status":"downloading","timeLeft":"00:12:00"}]}}]}""",
                    ),
                )
                val enriched = repo.getRequestsEnriched(filter = "processing")
                assertTrue(enriched is SeerrRepository.SeerrResult.Success)
                val req = (enriched as SeerrRepository.SeerrResult.Success).data.first()
                assertEquals(77, req.request.id)
                assertEquals("The Matrix", req.summary?.title)
                assertEquals(
                    2500L,
                    req.request.media
                        ?.downloadStatus
                        ?.first()
                        ?.sizeLeft,
                )

                server.enqueue(MockResponse().setBody("""{"id":88,"status":1,"type":"tv"}"""))
                val created = repo.createTvRequest(tmdbId = 1399, seasons = listOf(1, 2))
                assertTrue(created is SeerrRepository.SeerrResult.Success)
                val postReq = server.takeRequest()
                assertEquals("/api/v1/discover/trending?page=1&language=en", postReq.path)
                server.takeRequest()
                val createHttp = server.takeRequest()
                assertEquals("POST", createHttp.method)
                assertEquals("/api/v1/request", createHttp.path)
                val body = createHttp.body.readUtf8()
                assertTrue(body.contains("\"mediaType\":\"tv\""))
                assertTrue(body.contains("\"mediaId\":1399"))
                assertTrue(body.contains("[1,2]"))

                server.enqueue(MockResponse().setResponseCode(204))
                val del = repo.deleteRequest(88)
                assertTrue(del is SeerrRepository.SeerrResult.Success)
                assertEquals("/api/v1/request/88", server.takeRequest().path)

                server.enqueue(
                    MockResponse().setBody(
                        """{"pageInfo":{"pages":1,"pageSize":30,"results":2,"page":1},"results":[""" +
                            """{"id":90,"status":5,"type":"movie","media":{"tmdbId":693134,"mediaType":"movie","status":5}},""" +
                            """{"id":91,"status":2,"type":"tv","media":{"tmdbId":136315,"mediaType":"tv","status":4,""" +
                            """"downloadStatus":[{"title":"The.Bear.S01E08","size":2000,"sizeLeft":500,"status":"downloading"}]}}]}""",
                    ),
                )
                server.enqueue(
                    MockResponse().setBody(
                        """{"id":136315,"name":"The Bear","firstAirDate":"2022-06-23","mediaInfo":{"status":4,""" +
                            """"downloadStatus":[{"title":"The.Bear.S01E08","size":2000,"sizeLeft":500,"status":"downloading"}]}}""",
                    ),
                )
                val activeDownloads = repo.getActiveDownloadRequests()
                assertTrue(activeDownloads is SeerrRepository.SeerrResult.Success)
                val activeList = (activeDownloads as SeerrRepository.SeerrResult.Success).data
                assertEquals(1, activeList.size)
                assertEquals(91, activeList.first().request.id)
                assertEquals("The Bear", activeList.first().summary?.title)
            } finally {
                server.shutdown()
            }
        }

    private class MapSecretStore : SecretStore {
        private val map = ConcurrentHashMap<String, String>()

        override fun get(key: String): String? = map[key]

        override fun put(
            key: String,
            value: String?,
        ) {
            if (value == null) map.remove(key) else map[key] = value
        }

        override fun remove(key: String) {
            map.remove(key)
        }

        override fun clearAll() {
            map.clear()
        }
    }

    private class MapConfigDao : ServerConfigDao {
        private val store = MutableStateFlow<Map<String, ServerConfigEntity>>(emptyMap())

        override fun observeAll(): Flow<List<ServerConfigEntity>> = store.map { it.values.toList() }

        override fun observeByKey(key: String): Flow<ServerConfigEntity?> = store.map { it[key] }

        override suspend fun getByKey(key: String): ServerConfigEntity? = store.value[key]

        override suspend fun upsert(config: ServerConfigEntity) {
            store.value = store.value + (config.key to config)
        }
    }
}
