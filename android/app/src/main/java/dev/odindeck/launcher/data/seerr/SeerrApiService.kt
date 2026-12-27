package dev.odindeck.launcher.data.seerr

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface SeerrApiService {
    @GET("api/v1/status")
    suspend fun getStatus(): Response<SeerrStatusDto>

    @GET("api/v1/auth/me")
    suspend fun getMe(): Response<SeerrUserDto>

    @GET("api/v1/discover/trending")
    suspend fun getTrending(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en",
    ): Response<SeerrPagedResponseDto<SeerrMediaResultDto>>

    @GET("api/v1/discover/movies")
    suspend fun getDiscoverMovies(
        @Query("page") page: Int = 1,
        @Query("sortBy") sortBy: String = "popularity.desc",
        @Query("language") language: String = "en",
    ): Response<SeerrPagedResponseDto<SeerrMediaResultDto>>

    @GET("api/v1/discover/tv")
    suspend fun getDiscoverTv(
        @Query("page") page: Int = 1,
        @Query("sortBy") sortBy: String = "popularity.desc",
        @Query("language") language: String = "en",
    ): Response<SeerrPagedResponseDto<SeerrMediaResultDto>>

    @GET("api/v1/discover/movies/upcoming")
    suspend fun getUpcomingMovies(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en",
    ): Response<SeerrPagedResponseDto<SeerrMediaResultDto>>

    @GET("api/v1/discover/tv/upcoming")
    suspend fun getUpcomingTv(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en",
    ): Response<SeerrPagedResponseDto<SeerrMediaResultDto>>

    @GET("api/v1/search")
    suspend fun search(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en",
    ): Response<SeerrPagedResponseDto<SeerrMediaResultDto>>

    @GET("api/v1/movie/{movieId}")
    suspend fun getMovieDetail(
        @Path("movieId") movieId: Int,
        @Query("language") language: String = "en",
    ): Response<SeerrMovieDetailDto>

    @GET("api/v1/tv/{tvId}")
    suspend fun getTvDetail(
        @Path("tvId") tvId: Int,
        @Query("language") language: String = "en",
    ): Response<SeerrTvDetailDto>

    @GET("api/v1/request")
    suspend fun getRequests(
        @Query("take") take: Int = 30,
        @Query("skip") skip: Int = 0,
        @Query("filter") filter: String = "all",
        @Query("sort") sort: String = "added",
    ): Response<SeerrRequestsPageDto>

    @POST("api/v1/request")
    suspend fun createRequest(
        @Body body: SeerrCreateRequestBody,
    ): Response<SeerrRequestDto>

    @DELETE("api/v1/request/{requestId}")
    suspend fun deleteRequest(
        @Path("requestId") requestId: Int,
    ): Response<Unit>

    @POST("api/v1/request/{requestId}/approve")
    suspend fun approveRequest(
        @Path("requestId") requestId: Int,
    ): Response<SeerrRequestDto>

    @POST("api/v1/request/{requestId}/decline")
    suspend fun declineRequest(
        @Path("requestId") requestId: Int,
    ): Response<SeerrRequestDto>
}
