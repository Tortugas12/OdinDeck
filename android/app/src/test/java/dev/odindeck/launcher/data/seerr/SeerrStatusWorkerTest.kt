package dev.odindeck.launcher.data.seerr

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeerrStatusWorkerTest {
    @Test
    fun `initial seed produces zero notifications`() {
        val current =
            listOf(
                SeerrRequestSnapshot(
                    requestId = 1,
                    title = "Dune: Part Two",
                    requestStatusCode = SeerrRequestStatus.APPROVED.code,
                    mediaStatusCode = SeerrMediaStatus.AVAILABLE.code,
                ),
            )
        val alerts = detectSeerrStatusNotifications(emptyMap(), current, isInitialSeed = true)
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun `detectSeerrStatusNotifications emits alerts when requests become approved or available`() {
        val previous =
            mapOf(
                10 to
                    SeerrRequestSnapshot(
                        requestId = 10,
                        title = "Dune: Part Two",
                        requestStatusCode = SeerrRequestStatus.APPROVED.code,
                        mediaStatusCode = SeerrMediaStatus.PROCESSING.code,
                    ),
                11 to
                    SeerrRequestSnapshot(
                        requestId = 11,
                        title = "Fallout",
                        requestStatusCode = SeerrRequestStatus.PENDING_APPROVAL.code,
                        mediaStatusCode = SeerrMediaStatus.PENDING.code,
                    ),
                12 to
                    SeerrRequestSnapshot(
                        requestId = 12,
                        title = "Already Ready",
                        requestStatusCode = SeerrRequestStatus.APPROVED.code,
                        mediaStatusCode = SeerrMediaStatus.AVAILABLE.code,
                    ),
            )
        val current =
            listOf(
                SeerrRequestSnapshot(
                    requestId = 10,
                    title = "Dune: Part Two",
                    requestStatusCode = SeerrRequestStatus.APPROVED.code,
                    mediaStatusCode = SeerrMediaStatus.AVAILABLE.code,
                ),
                SeerrRequestSnapshot(
                    requestId = 11,
                    title = "Fallout",
                    requestStatusCode = SeerrRequestStatus.APPROVED.code,
                    mediaStatusCode = SeerrMediaStatus.PROCESSING.code,
                ),
                SeerrRequestSnapshot(
                    requestId = 12,
                    title = "Already Ready",
                    requestStatusCode = SeerrRequestStatus.APPROVED.code,
                    mediaStatusCode = SeerrMediaStatus.AVAILABLE.code,
                ),
            )

        val alerts = detectSeerrStatusNotifications(previous, current, isInitialSeed = false)
        assertEquals(2, alerts.size)
        assertEquals("Available", alerts[0].badge)
        assertEquals(10, alerts[0].requestId)
        assertEquals("Approved", alerts[1].badge)
        assertEquals(11, alerts[1].requestId)
    }

    @Test
    fun `SeerrPermission resolves 4K request capabilities`() {
        assertTrue(SeerrPermission.canRequest4kMovie(SeerrPermission.REQUEST_4K))
        assertTrue(SeerrPermission.canRequest4kTv(SeerrPermission.REQUEST_4K))
        assertTrue(SeerrPermission.canRequest4kMovie(SeerrPermission.REQUEST_4K_MOVIE))
        assertTrue(SeerrPermission.canRequest4kTv(SeerrPermission.REQUEST_4K_TV))
        assertTrue(SeerrPermission.canRequest4kMovie(SeerrPermission.ADMIN))
    }
}
