package dev.odindeck.launcher.data.redump

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface RedumpApiService {
    @GET("api/health")
    suspend fun getHealth(): Response<RedumpHealthDto>

    @GET("api/auth/me")
    suspend fun getMe(
        @Header("Authorization") bearer: String,
    ): Response<RedumpUserDto>

    @GET("api/catalogs")
    suspend fun listCatalogs(
        @Header("Authorization") bearer: String,
    ): Response<List<RedumpCatalogDto>>

    @GET("api/catalog/search")
    suspend fun searchCatalog(
        @Header("Authorization") bearer: String,
        @Query("q") query: String = "",
        @Query("system") system: String = "",
        @Query("status") status: String = "",
        @Query("letter") letter: String = "",
        @Query("sort") sort: String = "name_asc",
        @Query("page") page: Int = 1,
        @Query("page_size") pageSize: Int = 30,
    ): Response<RedumpCatalogSearchResponseDto>

    @GET("api/catalog/live-status")
    suspend fun getLiveStatus(
        @Header("Authorization") bearer: String,
    ): Response<RedumpLiveStatusResponseDto>

    @POST("api/catalog/download")
    suspend fun queueDownload(
        @Header("Authorization") bearer: String,
        @Body body: RedumpCatalogDownloadRequest,
    ): Response<RedumpActionResponseDto>

    @POST("api/catalog/cancel")
    suspend fun cancelPriority(
        @Header("Authorization") bearer: String,
        @Body body: RedumpCatalogCancelRequest,
    ): Response<RedumpActionResponseDto>

    @POST("api/catalog/stop-torrent")
    suspend fun stopTorrent(
        @Header("Authorization") bearer: String,
        @Body body: RedumpStopTorrentRequest,
    ): Response<RedumpActionResponseDto>

    @GET("api/trash")
    suspend fun listTrash(
        @Header("Authorization") bearer: String,
    ): Response<List<RedumpTrashItemDto>>

    @POST("api/trash/{trashId}/restore")
    suspend fun restoreTrashItem(
        @Header("Authorization") bearer: String,
        @Path("trashId") trashId: String,
    ): Response<RedumpActionResponseDto>

    @DELETE("api/trash")
    suspend fun emptyTrash(
        @Header("Authorization") bearer: String,
    ): Response<RedumpActionResponseDto>
}
