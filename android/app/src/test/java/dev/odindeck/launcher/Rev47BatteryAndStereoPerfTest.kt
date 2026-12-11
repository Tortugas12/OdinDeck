package dev.odindeck.launcher

import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.data.pc.CachedBridgeSession
import dev.odindeck.launcher.data.pc.PlayniteActionResponse
import dev.odindeck.launcher.data.pc.PlayniteBridgeApi
import dev.odindeck.launcher.data.pc.PlayniteGameDto
import dev.odindeck.launcher.data.pc.PlayniteHealthDto
import dev.odindeck.launcher.data.pc.PlayniteHotkeyRequest
import dev.odindeck.launcher.data.pc.PlayniteMouseClickRequest
import dev.odindeck.launcher.data.pc.PlayniteMouseMoveRequest
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.createSbsPlaneBuckets
import dev.odindeck.launcher.ui.companion.populateSbsPlaneBuckets
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.Response

class Rev47BatteryAndStereoPerfTest {
    @Test
    fun `SbsDepthPlane buckets cover all entries and reuse list instances across rebuilds`() {
        val buckets = createSbsPlaneBuckets<Pair<String, SbsDepthPlane>>()
        assertEquals(SbsDepthPlane.entries.size, buckets.size)

        val initialRefs = buckets.map { it }
        val firstFrame =
            SbsDepthPlane.entries.map { plane -> "node_${plane.name}" to plane }
        populateSbsPlaneBuckets(buckets, firstFrame) { it.second }

        SbsDepthPlane.entries.forEach { plane ->
            assertEquals(1, buckets[plane.ordinal].size)
            assertEquals("node_${plane.name}", buckets[plane.ordinal][0].first)
        }

        val secondFrame =
            listOf(
                "overlay_a" to SbsDepthPlane.OVERLAY,
                "overlay_b" to SbsDepthPlane.OVERLAY,
                "hud" to SbsDepthPlane.HUD_ANCHOR,
            )
        populateSbsPlaneBuckets(buckets, secondFrame) { it.second }

        assertEquals(0, buckets[SbsDepthPlane.BACKDROP.ordinal].size)
        assertEquals(1, buckets[SbsDepthPlane.HUD_ANCHOR.ordinal].size)
        assertEquals(2, buckets[SbsDepthPlane.OVERLAY.ordinal].size)
        SbsDepthPlane.entries.forEach { plane ->
            assertSame(initialRefs[plane.ordinal], buckets[plane.ordinal])
        }
    }

    @Test
    fun `PlatformCanonicalizer canonicalSlug preserves canonical mappings with hoisted regex`() {
        assertEquals("snes", PlatformCanonicalizer.canonicalSlug("Super_Famicom"))
        assertEquals("snes", PlatformCanonicalizer.canonicalSlug("Super Nintendo"))
        assertEquals("n64", PlatformCanonicalizer.canonicalSlug("Nintendo-64"))
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("canonical_GameCube"))
        assertEquals("gba", PlatformCanonicalizer.canonicalSlug("local_game_boy_advance"))
        assertEquals("psx", PlatformCanonicalizer.canonicalSlug("PlayStation"))
        assertEquals("pc_streaming", PlatformCanonicalizer.canonicalSlug("pc-streaming"))
        assertEquals("genesis", PlatformCanonicalizer.canonicalSlug("Sega_Genesis"))
    }

    @Test
    fun `CachedBridgeSession reuses resolved endpoint and API across trackpad bursts`() =
        runTest {
            val session = CachedBridgeSession()
            var resolveCount = 0
            var createApiCount = 0
            var moveCount = 0
            val fakeApi =
                object : PlayniteBridgeApi {
                    override suspend fun getHealth(auth: String): Response<PlayniteHealthDto> = Response.success(PlayniteHealthDto())

                    override suspend fun getGames(auth: String): Response<List<PlayniteGameDto>> = Response.success(emptyList())

                    override suspend fun triggerInstall(
                        auth: String,
                        gameId: String,
                    ): Response<PlayniteActionResponse> = Response.success(PlayniteActionResponse())

                    override suspend fun triggerLaunch(
                        auth: String,
                        gameId: String,
                    ): Response<PlayniteActionResponse> = Response.success(PlayniteActionResponse())

                    override suspend fun sendMouseMove(
                        auth: String,
                        body: PlayniteMouseMoveRequest,
                    ): Response<PlayniteActionResponse> {
                        moveCount++
                        return Response.success(PlayniteActionResponse(ok = true))
                    }

                    override suspend fun sendMouseClick(
                        auth: String,
                        body: PlayniteMouseClickRequest,
                    ): Response<PlayniteActionResponse> = Response.success(PlayniteActionResponse(ok = true))

                    override suspend fun sendHotkey(
                        auth: String,
                        body: PlayniteHotkeyRequest,
                    ): Response<PlayniteActionResponse> = Response.success(PlayniteActionResponse(ok = true))
                }

            repeat(10) { idx ->
                val result =
                    session.executeInput(
                        resolveFresh = {
                            resolveCount++
                            listOf("http://192.168.1.50:47995") to "secret-token"
                        },
                        createApi = {
                            createApiCount++
                            fakeApi
                        },
                        executeAcross = { candidates, block -> runCatching { block(candidates.first()) } },
                    ) { api, bearer ->
                        api.sendMouseMove(bearer, PlayniteMouseMoveRequest(idx, idx))
                    }
                assertTrue(result.isSuccess)
            }

            assertEquals(10, moveCount)
            assertEquals(1, resolveCount)
            assertEquals(1, createApiCount)

            session.invalidate()
            val afterInvalidate =
                session.executeInput(
                    resolveFresh = {
                        resolveCount++
                        listOf("http://192.168.1.50:47995") to "secret-token-2"
                    },
                    createApi = {
                        createApiCount++
                        fakeApi
                    },
                    executeAcross = { candidates, block -> runCatching { block(candidates.first()) } },
                ) { api, bearer ->
                    api.sendMouseMove(bearer, PlayniteMouseMoveRequest(1, 2))
                }
            assertTrue(afterInvalidate.isSuccess)
            assertEquals(2, resolveCount)
            assertEquals(2, createApiCount)
        }
}
