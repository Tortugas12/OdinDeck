package dev.odindeck.launcher.data.jellyfin

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface JellyfinApi {
    @GET("System/Info/Public")
    suspend fun getPublicSystemInfo(): Response<JellyfinPublicSystemInfoDto>

    @POST("Users/AuthenticateByName")
    suspend fun authenticateByName(
        @Body request: JellyfinAuthByNameRequest,
    ): Response<JellyfinAuthResponseDto>

    @POST("QuickConnect/Initiate")
    suspend fun initiateQuickConnect(): Response<JellyfinQuickConnectStateDto>

    @GET("QuickConnect/Connect")
    suspend fun checkQuickConnect(
        @Query("secret") secret: String,
    ): Response<JellyfinQuickConnectStateDto>

    @POST("Users/AuthenticateWithQuickConnect")
    suspend fun authenticateWithQuickConnect(
        @Body request: JellyfinQuickConnectAuthRequest,
    ): Response<JellyfinAuthResponseDto>

    @GET("Users/{userId}/Views")
    suspend fun getUserViews(
        @Path("userId") userId: String,
    ): Response<JellyfinItemsResponseDto>

    @GET("Users/{userId}/Items/Resume")
    suspend fun getResumeItems(
        @Path("userId") userId: String,
        @Query("Limit") limit: Int = 20,
        @Query("MediaTypes") mediaTypes: String = "Video",
        @Query("Fields") fields: String = RESUME_FIELDS,
    ): Response<JellyfinItemsResponseDto>

    @GET("Shows/NextUp")
    suspend fun getNextUp(
        @Query("UserId") userId: String,
        @Query("Limit") limit: Int = 20,
        @Query("Fields") fields: String = NEXT_UP_FIELDS,
    ): Response<JellyfinItemsResponseDto>

    @GET("Users/{userId}/Items")
    suspend fun getItems(
        @Path("userId") userId: String,
        @Query("IncludeItemTypes") includeItemTypes: String? = null,
        @Query("Recursive") recursive: Boolean = true,
        @Query("SortBy") sortBy: String = "SortName",
        @Query("SortOrder") sortOrder: String = "Ascending",
        @Query("StartIndex") startIndex: Int = 0,
        @Query("Limit") limit: Int = 100,
        @Query("SearchTerm") searchTerm: String? = null,
        @Query("Fields") fields: String = ITEM_FIELDS,
    ): Response<JellyfinItemsResponseDto>

    @GET("Users/{userId}/Items/{itemId}")
    suspend fun getItem(
        @Path("userId") userId: String,
        @Path("itemId") itemId: String,
    ): Response<JellyfinItemDto>

    @GET("Shows/{seriesId}/Seasons")
    suspend fun getSeasons(
        @Path("seriesId") seriesId: String,
        @Query("UserId") userId: String,
        @Query("Fields") fields: String = SEASON_FIELDS,
    ): Response<JellyfinItemsResponseDto>

    @GET("Shows/{seriesId}/Episodes")
    suspend fun getEpisodes(
        @Path("seriesId") seriesId: String,
        @Query("UserId") userId: String,
        @Query("SeasonId") seasonId: String? = null,
        @Query("Fields") fields: String = EPISODE_FIELDS,
    ): Response<JellyfinItemsResponseDto>

    @POST("Items/{itemId}/PlaybackInfo")
    suspend fun getPlaybackInfo(
        @Path("itemId") itemId: String,
        @Query("UserId") userId: String,
        @Body request: JellyfinPlaybackInfoRequestDto = JellyfinPlaybackInfoRequestDto(),
    ): Response<JellyfinPlaybackInfoResponseDto>

    @GET("MediaSegments/{itemId}")
    suspend fun getMediaSegments(
        @Path("itemId") itemId: String,
    ): Response<JellyfinMediaSegmentsResponseDto>

    @POST("Sessions/Playing")
    suspend fun reportPlaybackStart(
        @Body body: JellyfinPlaybackStartDto,
    ): Response<Unit>

    @POST("Sessions/Playing/Progress")
    suspend fun reportPlaybackProgress(
        @Body body: JellyfinPlaybackProgressDto,
    ): Response<Unit>

    @POST("Sessions/Playing/Stopped")
    suspend fun reportPlaybackStopped(
        @Body body: JellyfinPlaybackStopDto,
    ): Response<Unit>

    @POST("Users/{userId}/PlayedItems/{itemId}")
    suspend fun markPlayed(
        @Path("userId") userId: String,
        @Path("itemId") itemId: String,
    ): Response<JellyfinUserDataDto>

    @DELETE("Users/{userId}/PlayedItems/{itemId}")
    suspend fun markUnplayed(
        @Path("userId") userId: String,
        @Path("itemId") itemId: String,
    ): Response<JellyfinUserDataDto>

    companion object {
        const val RESUME_FIELDS = "Overview,Genres,RunTimeTicks,UserData,SeriesName,ParentIndexNumber,IndexNumber"
        const val NEXT_UP_FIELDS = "Overview,RunTimeTicks,UserData,SeriesName,ParentIndexNumber,IndexNumber"
        const val ITEM_FIELDS = "Overview,Genres,RunTimeTicks,UserData,ProductionYear,CommunityRating,MediaSources,ProviderIds"
        const val SEASON_FIELDS = "Overview,UserData"
        const val EPISODE_FIELDS = "Overview,RunTimeTicks,UserData,SeriesName,ParentIndexNumber,IndexNumber,MediaSources"
    }
}
