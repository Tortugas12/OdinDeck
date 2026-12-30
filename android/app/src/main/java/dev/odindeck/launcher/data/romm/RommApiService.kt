package dev.odindeck.launcher.data.romm

import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface RommApiService {
    @GET("api/users/me")
    suspend fun getMe(
        @Header("Authorization") authHeader: String,
    ): Response<RommUserDto>

    @POST("api/client-tokens/exchange")
    suspend fun exchangePairingCode(
        @Body request: TokenExchangeRequest,
    ): Response<TokenExchangeResponse>

    @GET("api/platforms")
    suspend fun getPlatforms(
        @Header("Authorization") authHeader: String,
    ): Response<List<RommPlatformDto>>

    @GET("api/roms")
    suspend fun getRoms(
        @Header("Authorization") authHeader: String,
        @Query("platform_ids") platformId: Long,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
        @Query("with_provider_metadata") withProviderMetadata: Boolean = false,
        @Query("with_files") withFiles: Boolean = false,
    ): Response<RommPageDto>

    @GET("api/roms/{id}")
    suspend fun getRomDetail(
        @Header("Authorization") authHeader: String,
        @Path("id") romId: Long,
    ): Response<RommRomDto>

    @POST("api/devices")
    suspend fun registerDevice(
        @Header("Authorization") authHeader: String,
        @Body request: RegisterDeviceRequest,
    ): Response<RegisterDeviceResponse>

    @POST("api/sync/negotiate")
    suspend fun negotiateSync(
        @Header("Authorization") authHeader: String,
        @Body request: NegotiateSyncRequest,
    ): Response<NegotiateSyncResponse>

    @Multipart
    @POST("api/saves")
    suspend fun uploadSave(
        @Header("Authorization") authHeader: String,
        @Query("rom_id") romId: Long,
        @Query("slot") slot: String,
        @Query("device_id") deviceId: String,
        @Query("session_id") sessionId: String,
        @Query("content_hash") contentHash: String,
        @Query("overwrite") overwrite: Boolean = false,
        @Query("autocleanup") autoCleanup: Boolean = true,
        @Query("autocleanup_limit") autoCleanupLimit: Int = 10,
        @Part saveFile: MultipartBody.Part,
    ): Response<SaveUploadResponse>

    @GET("api/saves")
    suspend fun getSaves(
        @Header("Authorization") authHeader: String,
        @Query("rom_id") romId: Long,
        @Query("slot") slot: String,
        @Query("device_id") deviceId: String,
    ): Response<List<RommSaveDto>>

    @Streaming
    @GET("api/saves/{saveId}/content")
    suspend fun downloadSaveContent(
        @Header("Authorization") authHeader: String,
        @Path("saveId") saveId: Long,
        @Query("device_id") deviceId: String,
        @Query("session_id") sessionId: String,
        @Query("optimistic") optimistic: Boolean = false,
    ): Response<ResponseBody>

    @POST("api/saves/{saveId}/downloaded")
    suspend fun acknowledgeSaveDownloaded(
        @Header("Authorization") authHeader: String,
        @Path("saveId") saveId: Long,
        @Query("device_id") deviceId: String,
        @Query("session_id") sessionId: String,
    ): Response<Unit>

    @POST("api/sync/sessions/{sessionId}/complete")
    suspend fun completeSyncSession(
        @Header("Authorization") authHeader: String,
        @Path("sessionId") sessionId: String,
        @Body request: CompleteSyncSessionRequest,
    ): Response<Unit>

    @GET("api/firmware")
    suspend fun getFirmware(
        @Header("Authorization") authHeader: String,
        @Query("platform_id") platformId: Long? = null,
    ): Response<List<RommFirmwareDto>>

    @Streaming
    @GET("api/firmware/{id}/content/{fileName}")
    suspend fun downloadFirmwareContent(
        @Header("Authorization") authHeader: String,
        @Path("id") firmwareId: Long,
        @Path(value = "fileName", encoded = true) encodedFileName: String,
    ): Response<ResponseBody>
}
