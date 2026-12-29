package dev.odindeck.launcher.ui.discover

import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.seerr.SeerrAuthManager
import dev.odindeck.launcher.data.seerr.SeerrExtraConfig
import dev.odindeck.launcher.data.seerr.SeerrMediaResultDto
import dev.odindeck.launcher.data.seerr.SeerrPagedResponseDto
import dev.odindeck.launcher.data.seerr.SeerrPermission
import dev.odindeck.launcher.data.seerr.SeerrRepository
import dev.odindeck.launcher.data.seerr.SeerrUserDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrDebounceAndGuardTest {
    private val testDispatcher = StandardTestDispatcher()
    private val baseUrl = "http://192.168.1.50:5055"

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildConfiguredMocks(): Pair<SeerrAuthManager, SeerrRepository> {
        val configFlow =
            MutableStateFlow<ServerConfigEntity?>(
                ServerConfigEntity(
                    key = SeerrAuthManager.CONFIG_KEY_SEERR,
                    baseUrl = baseUrl,
                    isEnabled = true,
                ),
            )
        val authManager = mockk<SeerrAuthManager>(relaxed = true)
        val repo = mockk<SeerrRepository>(relaxed = true)
        every { authManager.observeConfig() } returns configFlow
        every { authManager.parseExtraConfig(any()) } returns SeerrExtraConfig()
        every { authManager.getStoredApiKey() } returns "seerr-key"
        coEvery { authManager.verifyCurrentConnection() } returns
            SeerrAuthManager.AuthCheckResult.Authenticated(
                baseUrl = baseUrl,
                user = SeerrUserDto(id = 1, displayName = "Owner", permissions = SeerrPermission.ADMIN),
                serverVersion = "2.5.1",
            )
        return authManager to repo
    }

    @Test
    fun `updateSearch debounces rapid typing and only executes final query`() =
        runTest(testDispatcher) {
            val (authManager, repo) = buildConfiguredMocks()
            val emptyPage = SeerrRepository.SeerrResult.Success(SeerrPagedResponseDto<SeerrMediaResultDto>(), baseUrl)
            coEvery { repo.getTrending(any()) } returns emptyPage
            coEvery { repo.getPopularMovies(any()) } returns emptyPage
            coEvery { repo.getPopularTv(any()) } returns emptyPage
            coEvery { repo.getUpcomingMovies(any()) } returns emptyPage
            coEvery { repo.getUpcomingTv(any()) } returns emptyPage
            coEvery { repo.search(query = any<String>(), page = any<Int>()) } returns
                SeerrRepository.SeerrResult.Success(
                    data =
                        SeerrPagedResponseDto(
                            page = 1,
                            totalPages = 1,
                            totalResults = 1,
                            results = listOf(SeerrMediaResultDto(id = 42, mediaType = "movie", title = "Dune")),
                        ),
                    resolvedBaseUrl = baseUrl,
                )

            val vm = SeerrViewModel(authManager = authManager, repository = repo, ioDispatcher = testDispatcher)
            advanceUntilIdle()

            vm.updateSearch("d")
            advanceTimeBy(100L)
            vm.updateSearch("du")
            advanceTimeBy(100L)
            vm.updateSearch("dune")
            advanceUntilIdle()

            coVerify(exactly = 0) { repo.search("d", any()) }
            coVerify(exactly = 0) { repo.search("du", any()) }
            coVerify(exactly = 1) { repo.search("dune", 1) }
            assertEquals(
                "Dune",
                vm.uiState.value.searchResults
                    .single()
                    .title,
            )
        }

    @Test
    fun `refreshBrowseShelves skips redundant fetches when shelves are already loaded unless forced`() =
        runTest(testDispatcher) {
            val (authManager, repo) = buildConfiguredMocks()
            val populated =
                SeerrRepository.SeerrResult.Success(
                    data =
                        SeerrPagedResponseDto(
                            page = 1,
                            totalPages = 1,
                            totalResults = 1,
                            results = listOf(SeerrMediaResultDto(id = 10, mediaType = "movie", title = "Arrival")),
                        ),
                    resolvedBaseUrl = baseUrl,
                )
            coEvery { repo.getTrending(any()) } returns populated
            coEvery { repo.getPopularMovies(any()) } returns populated
            coEvery { repo.getPopularTv(any()) } returns populated
            coEvery { repo.getUpcomingMovies(any()) } returns populated
            coEvery { repo.getUpcomingTv(any()) } returns populated

            val vm = SeerrViewModel(authManager = authManager, repository = repo, ioDispatcher = testDispatcher)
            advanceUntilIdle()

            vm.refreshBrowseShelves(force = false)
            advanceUntilIdle()
            coVerify(exactly = 1) { repo.getTrending(any()) }

            vm.refreshBrowseShelves(force = false)
            advanceUntilIdle()
            coVerify(exactly = 1) { repo.getTrending(any()) }

            vm.refreshBrowseShelves(force = true)
            advanceUntilIdle()
            coVerify(exactly = 2) { repo.getTrending(any()) }
        }
}
