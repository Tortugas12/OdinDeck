package dev.odindeck.launcher

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.download.shouldRescheduleDownloadJob
import dev.odindeck.launcher.ui.input.shouldRequestFocusForEpoch
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev16FocusAndReliabilityTest {
    @Test
    fun `shouldRequestFocusForEpoch acquires once per epoch and re-acquires on increment`() {
        assertTrue(shouldRequestFocusForEpoch(acquiredForEpoch = -1, currentEpoch = 0, enabled = true))
        assertFalse(shouldRequestFocusForEpoch(acquiredForEpoch = 0, currentEpoch = 0, enabled = true))
        assertTrue(shouldRequestFocusForEpoch(acquiredForEpoch = 0, currentEpoch = 1, enabled = true))
        assertFalse(shouldRequestFocusForEpoch(acquiredForEpoch = 1, currentEpoch = 1, enabled = true))
    }

    @Test
    fun `shouldRequestFocusForEpoch stays false while disabled`() {
        assertFalse(shouldRequestFocusForEpoch(acquiredForEpoch = -1, currentEpoch = 0, enabled = false))
        assertFalse(shouldRequestFocusForEpoch(acquiredForEpoch = 0, currentEpoch = 1, enabled = false))
    }

    @Test
    fun `shouldRescheduleDownloadJob reschedules only failed QUEUED tasks`() {
        assertTrue(shouldRescheduleDownloadJob(isFailure = true, currentStatus = DownloadStatus.QUEUED.name))
        assertFalse(shouldRescheduleDownloadJob(isFailure = true, currentStatus = DownloadStatus.PAUSED.name))
        assertFalse(shouldRescheduleDownloadJob(isFailure = true, currentStatus = DownloadStatus.FAILED.name))
        assertFalse(shouldRescheduleDownloadJob(isFailure = true, currentStatus = DownloadStatus.COMPLETED.name))
        assertFalse(shouldRescheduleDownloadJob(isFailure = true, currentStatus = null))
        assertFalse(shouldRescheduleDownloadJob(isFailure = false, currentStatus = DownloadStatus.QUEUED.name))
        assertFalse(shouldRescheduleDownloadJob(isFailure = false, currentStatus = DownloadStatus.PAUSED.name))
    }

    @Test
    fun `runCatchingCancellable returns success and catches non-cancellation errors`() {
        val ok = runCatchingCancellable { 42 }
        assertTrue(ok.isSuccess)
        assertEquals(42, ok.getOrNull())

        val err = runCatchingCancellable<Int> { throw IllegalStateException("boom") }
        assertTrue(err.isFailure)
        assertTrue(err.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `runCatchingCancellable always rethrows CancellationException`() {
        assertThrows(CancellationException::class.java) {
            runCatchingCancellable<Unit> {
                throw CancellationException("cancelled")
            }
        }
    }
}
