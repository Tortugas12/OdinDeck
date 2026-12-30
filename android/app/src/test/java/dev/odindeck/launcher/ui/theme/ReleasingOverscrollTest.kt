package dev.odindeck.launcher.ui.theme

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReleasingOverscrollTest {
    /** Releases the edge only after the fling, as Compose does. */
    private class PulledEdge : OverscrollEffect {
        override var isInProgress = true
        val flings = mutableListOf<Velocity>()

        override fun applyToScroll(
            delta: Offset,
            source: NestedScrollSource,
            performScroll: (Offset) -> Offset,
        ): Offset = performScroll(delta)

        override suspend fun applyToFling(
            velocity: Velocity,
            performFling: suspend (Velocity) -> Velocity,
        ) {
            flings += velocity
            performFling(velocity)
            isInProgress = false
        }
    }

    @Test
    fun `a cancelled fling still releases the edge`() =
        runTest {
            val edge = PulledEdge()
            val effect = ReleasingOverscrollEffect(edge)
            val fling = launch(start = CoroutineStart.UNDISPATCHED) { effect.applyToFling(Velocity(0f, 900f)) { awaitCancellation() } }
            assertTrue(effect.isInProgress)

            fling.cancelAndJoin()

            assertTrue(fling.isCancelled)
            assertFalse(effect.isInProgress)
        }

    @Test
    fun `a finished fling is passed on once`() =
        runTest {
            val edge = PulledEdge()
            ReleasingOverscrollEffect(edge).applyToFling(Velocity(0f, 900f)) { it }

            assertEquals(listOf(Velocity(0f, 900f)), edge.flings)
            assertFalse(edge.isInProgress)
        }
}
