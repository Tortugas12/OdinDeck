package dev.odindeck.launcher.ui.discover

import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.seerr.SeerrAuthManager
import dev.odindeck.launcher.data.seerr.SeerrDownloadStatusDto
import dev.odindeck.launcher.data.seerr.SeerrEnrichedRequest
import dev.odindeck.launcher.data.seerr.SeerrExtraConfig
import dev.odindeck.launcher.data.seerr.SeerrMediaInfoDto
import dev.odindeck.launcher.data.seerr.SeerrMediaResultDto
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.data.seerr.SeerrMediaSummary
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.data.seerr.SeerrPagedResponseDto
import dev.odindeck.launcher.data.seerr.SeerrPermission
import dev.odindeck.launcher.data.seerr.SeerrRepository
import dev.odindeck.launcher.data.seerr.SeerrRequestDto
import dev.odindeck.launcher.data.seerr.SeerrUserDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrViewModelTest {
    private val baseUrl = "http://192.168.1.50:5055"

    private fun buildMocks(): Pair<SeerrAuthManager, SeerrRepository> {
        val configFlow = MutableStateFlow<ServerConfigEntity?>(null)
        val authManager = mockk<SeerrAuthManager>(relaxed = true)
        val repository = mockk<SeerrRepository>(relaxed = true)
        every { authManager.observeConfig() } returns configFlow
        every { authManager.parseExtraConfig(any()) } returns SeerrExtraConfig()
        every { authManager.getStoredApiKey() } returns "seerr-key"
        coEvery { authManager.probeReachableBaseUrl(any(), any()) } returns baseUrl
        coEvery { authManager.verifyCurrentConnection() } returns
            SeerrAuthManager.AuthCheckResult.Authenticated(
                baseUrl = baseUrl,
                user = SeerrUserDto(id = 1, displayName = "Owner", permissions = SeerrPermission.ADMIN),
                serverVersion = "2.5.1",
            )
        return authManager to repository
    }

    @Test
    fun `saveAndTestConnection browse shelves search and disconnect update state`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val (authManager, repository) = buildMocks()
            val matrixPage =
                SeerrPagedResponseDto(
                    page = 1,
                    totalPages = 1,
                    totalResults = 1,
                    results =
                        listOf(
                            SeerrMediaResultDto(
                                id = 603,
                                mediaType = "movie",
                                title = "The Matrix",
                                releaseDate = "1999-03-30",
                                mediaInfo = SeerrMediaInfoDto(status = 5),
                            ),
                        ),
                )
            coEvery { repository.getTrending(any()) } returns SeerrRepository.SeerrResult.Success(matrixPage, baseUrl)
            coEvery { repository.getPopularMovies(any()) } returns SeerrRepository.SeerrResult.Success(SeerrPagedResponseDto(), baseUrl)
            coEvery { repository.getPopularTv(any()) } returns SeerrRepository.SeerrResult.Success(SeerrPagedResponseDto(), baseUrl)
            coEvery { repository.getUpcomingMovies(any()) } returns SeerrRepository.SeerrResult.Success(SeerrPagedResponseDto(), baseUrl)
            coEvery { repository.getUpcomingTv(any()) } returns SeerrRepository.SeerrResult.Success(SeerrPagedResponseDto(), baseUrl)
            coEvery { repository.search("matrix", 1) } returns SeerrRepository.SeerrResult.Success(matrixPage, baseUrl)

            val vm = SeerrViewModel(authManager, repository, dispatcher)
            vm.saveAndTestConnection(baseUrl, "seerr-key", false, "http://100.64.0.50:5055", "AUTO")
            advanceUntilIdle()

            assertTrue(vm.uiState.value.isConfigured)
            assertTrue(vm.uiState.value.isConnected)
            assertEquals("Owner", vm.uiState.value.username)
            assertEquals("2.5.1", vm.uiState.value.serverVersion)
            assertTrue(vm.uiState.value.permissions.isAdmin)

            vm.refreshBrowseShelves(force = true)
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.trending.size)
            assertEquals(
                SeerrMediaStatus.AVAILABLE,
                vm.uiState.value.trending
                    .first()
                    .mediaStatus,
            )

            vm.updateSearch("matrix")
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.searchResults.size)

            vm.disconnect()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isConfigured)
            assertFalse(vm.uiState.value.isConnected)
        }

    @Test
    fun `refreshActiveDownloads and requestMovie expose Seerr download progress and banner`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val (authManager, repository) = buildMocks()
            val activeDownloadReq =
                SeerrEnrichedRequest(
                    request =
                        SeerrRequestDto(
                            id = 55,
                            status = 2,
                            type = "movie",
                            media =
                                SeerrMediaInfoDto(
                                    tmdbId = 603,
                                    mediaType = "movie",
                                    status = 3,
                                    downloadStatus =
                                        listOf(
                                            SeerrDownloadStatusDto(
                                                title = "The.Matrix.1999.2160p",
                                                size = 20_000L,
                                                sizeLeft = 5_000L,
                                                status = "downloading",
                                                timeLeft = "00:05:10",
                                            ),
                                        ),
                                ),
                        ),
                    summary = SeerrMediaSummary(603, SeerrMediaType.MOVIE, "The Matrix", 1999, "/mat.jpg"),
                )
            val partialTvDownloadReq =
                SeerrEnrichedRequest(
                    request =
                        SeerrRequestDto(
                            id = 57,
                            status = 2,
                            type = "tv",
                            media =
                                SeerrMediaInfoDto(
                                    tmdbId = 136315,
                                    mediaType = "tv",
                                    status = 4,
                                    downloadStatus =
                                        listOf(
                                            SeerrDownloadStatusDto(
                                                title = "The.Bear.S01E08.Braciole.1080p",
                                                size = 4_000L,
                                                sizeLeft = 1_000L,
                                                status = "downloading",
                                                timeLeft = "00:02:15",
                                            ),
                                        ),
                                ),
                        ),
                    summary = SeerrMediaSummary(136315, SeerrMediaType.TV, "The Bear", 2022, "/bear.jpg"),
                )
            coEvery {
                repository.getActiveDownloadRequests(take = any())
            } returns SeerrRepository.SeerrResult.Success(listOf(activeDownloadReq, partialTvDownloadReq), baseUrl)
            coEvery { repository.createMovieRequest(603) } returns
                SeerrRepository.SeerrResult.Success(SeerrRequestDto(id = 56, status = 2, type = "movie"), baseUrl)

            val vm = SeerrViewModel(authManager, repository, dispatcher)
            vm.saveAndTestConnection(baseUrl, "seerr-key", false)
            advanceUntilIdle()

            vm.refreshActiveDownloads()
            advanceUntilIdle()
            assertEquals(2, vm.uiState.value.liveDownloads.size)
            val dl =
                vm.uiState.value.liveDownloads
                    .first()
            assertEquals("The Matrix", dl.title)
            assertEquals(75.0, dl.progressPct ?: 0.0, 0.01)
            val bearDl = vm.uiState.value.liveDownloads[1]
            assertEquals("The Bear", bearDl.title)
            assertEquals(75.0, bearDl.progressPct ?: 0.0, 0.01)

            vm.requestMovie(603, "The Matrix")
            advanceUntilIdle()
            coVerify { repository.createMovieRequest(603) }
            assertEquals("Requested \"The Matrix\" in Seerr.", vm.uiState.value.actionMessage)
            vm.clearActionBanner()
            assertEquals(null, vm.uiState.value.actionMessage)
        }
}
