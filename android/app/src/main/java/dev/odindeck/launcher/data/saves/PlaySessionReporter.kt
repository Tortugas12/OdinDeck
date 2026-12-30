package dev.odindeck.launcher.data.saves

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.db.PendingPlaySessionEntity
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.romm.CompleteSyncSessionRequest
import dev.odindeck.launcher.data.romm.PlaySessionReport
import dev.odindeck.launcher.data.romm.RommApiService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps play time on the device until RomM has it, so that playing without a connection still counts. */
internal class PlaySessionReporter(
    private val dao: SaveSyncDao,
) {
    private val lock = Mutex()

    suspend fun remember(report: PlaySessionReport) =
        dao.addPendingPlaySession(
            PendingPlaySessionEntity(
                id = "${report.romId}:${report.startedAt}",
                romId = report.romId,
                startedAt = report.startedAt,
                endedAt = report.endedAt,
                durationSeconds = report.durationSeconds,
            ),
        )

    suspend fun hasWaiting(): Boolean = dao.getPendingPlaySessions().any()

    /** Ends a sync and hands over all waiting play time. The saves are done by now, so if this fails it only waits. */
    suspend fun completeSync(
        service: RommApiService,
        authHeader: String,
        deviceId: String,
        sessionId: String,
    ) = lock.withLock {
        runCatchingCancellable {
            val pending = dao.getPendingPlaySessions()
            val reports = pending.map { PlaySessionReport(it.romId, it.startedAt, it.endedAt, it.durationSeconds) }
            val response = service.completeSyncSession(authHeader, sessionId, CompleteSyncSessionRequest(deviceId, reports))
            // Play time that RomM refuses would be refused every time and hold back the rest.
            if (response.isSuccessful || response.code() in REFUSED_FOR_GOOD) {
                dao.deletePendingPlaySessions(pending.map { it.id })
            }
        }
    }

    private companion object {
        val REFUSED_FOR_GOOD = setOf(400, 422)
    }
}
