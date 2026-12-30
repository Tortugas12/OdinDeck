package dev.odindeck.launcher.data.download

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * The downloads that a job service is working on, one per id. Kept outside the service, which Android can replace
 * with a new one while the last run is still winding down.
 *
 * Android can start the same job again while its last run is still winding down, for example after it killed
 * the app. The new run then takes over: it waits for the old one to let go of the file before it starts.
 */
internal class ActiveDownloadJobs {
    private val jobs = ConcurrentHashMap<String, Job>()

    fun start(
        scope: CoroutineScope,
        id: String,
        stopCause: () -> CancellationException,
        block: suspend CoroutineScope.() -> Unit,
    ) {
        val previous = jobs[id]
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                previous?.cancel(stopCause())
                previous?.join()
                block()
            }
        jobs[id] = job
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
