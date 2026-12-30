package dev.odindeck.launcher.data.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveDownloadJobsTest {
    private val jobs = ActiveDownloadJobs()
    private val log = mutableListOf<String>()

    private fun TestScope.run(
        name: String,
        letGo: CompletableDeferred<Unit>? = null,
        work: suspend () -> Unit = { awaitCancellation() },
    ) = jobs.start(backgroundScope, "game", { CancellationException("restarted") }, onNeverRan = { log += "$name never ran" }) {
        log += "$name started"
        try {
            work()
        } finally {
            withContext(NonCancellable) { letGo?.await() }
            log += "$name ended, latest=${jobs.finish("game", currentCoroutineContext()[Job])}"
        }
    }

    @Test
    fun `a second start waits for the first to let go and then takes over`() =
        runTest {
            val letGo = CompletableDeferred<Unit>()
            run("first", letGo)
            runCurrent()
            run("second", work = {})
            runCurrent()
            assertEquals(listOf("first started"), log)

            letGo.complete(Unit)
            runCurrent()
            assertEquals(listOf("first started", "first ended, latest=false", "second started", "second ended, latest=true"), log)
        }

    @Test
    fun `a start after a stop still waits for the stopped run`() =
        runTest {
            val letGo = CompletableDeferred<Unit>()
            run("first", letGo)
            runCurrent()
            jobs.stop("game", CancellationException("stopped"))
            run("second", work = {})
            runCurrent()
            assertEquals(listOf("first started"), log)

            letGo.complete(Unit)
            runCurrent()
            assertEquals("second ended, latest=true", log.last())
        }

    @Test
    fun `a stopped run with no successor still looks after the queue`() =
        runTest {
            run("only")
            runCurrent()
            jobs.stop(null, CancellationException("stopped"))
            runCurrent()
            assertEquals(listOf("only started", "only ended, latest=true"), log)
        }

    @Test
    fun `a run stopped before it began is let go so the download can start again`() =
        runTest {
            run("early")
            jobs.stop("game", CancellationException("Android stopped the job"))
            runCurrent()
            assertEquals(listOf("early never ran"), log)
            assertFalse(jobs.isRunning("game"))

            run("again", work = {})
            runCurrent()
            assertEquals("again ended, latest=true", log.last())
        }

    @Test
    fun `a run started while the service closes is let go too`() =
        runTest {
            val closed = CoroutineScope(Job().apply { cancel() })
            jobs.start(closed, "game", { CancellationException("restarted") }, onNeverRan = { log += "never ran" }) { log += "ran" }
            assertEquals(listOf("never ran"), log)
            assertFalse(jobs.isRunning("game"))
        }

    @Test
    fun `a run replaced before it began does not count as lost`() =
        runTest {
            val letGo = CompletableDeferred<Unit>()
            run("first", letGo)
            runCurrent()
            run("second")
            runCurrent()
            run("third", work = {})
            runCurrent()
            letGo.complete(Unit)
            runCurrent()
            assertEquals(listOf("first started", "first ended, latest=false", "third started", "third ended, latest=true"), log)
        }
}
