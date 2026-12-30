package dev.odindeck.launcher.data.download

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The downloads that a job service is working on, one per id. Kept outside the service, which Android can replace
 * with a new one while the last run is still winding down.
 *
 * Android can start the same job again while its last run is still winding down, for example after it killed
 * the app. The new run then takes over: it waits for the old one to let go of the file before it starts.
 * [start] reports a run that was stopped before it began, so that its download is tried again.
 */
internal class ActiveDownloadJobs {
    private val jobs = ConcurrentHashMap<String, Job>()

    fun start(
        scope: CoroutineScope,
        id: String,
        stopCause: () -> CancellationException,
        onNeverRan: () -> Unit,
        block: suspend CoroutineScope.() -> Unit,
    ) {
        val previous = jobs[id]
        val began = AtomicBoolean(false)
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                previous?.cancel(stopCause())
                // The last run may itself still be waiting for the one before it, so wait even if this one is stopped.
                withContext(NonCancellable) { previous?.join() }
                ensureActive()
                began.set(true)
                block()
            }
        jobs[id] = job
        // A run that is stopped before its first step never reaches the block, so nothing in there can tidy up.
        job.invokeOnCompletion { if (!began.get() && jobs.remove(id, job)) onNeverRan() }
        job.start()
    }

    fun isRunning(id: String): Boolean = jobs.containsKey(id)

    /** Called by a run as it ends. False if a newer run has taken over, which then looks after the queue. */
    fun finish(
        id: String,
        job: Job?,
    ): Boolean = job != null && jobs.remove(id, job)

    /** Stops one download, or all of them. Each stays listed until it has really ended. */
    fun stop(
        id: String?,
        cause: CancellationException,
    ) {
        if (id != null) jobs[id]?.cancel(cause) else jobs.values.forEach { it.cancel(cause) }
    }
}
