package dev.odindeck.launcher.ui.theme

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CancellationException

/**
 * Ends the edge stretch of a list even when its fling is cut short.
 *
 * Compose 1.13 releases a stretched edge only after the fling has run to its end. A D-pad press or
 * another touch that takes over the scroll right after the finger lifts cancels the fling, so the
 * edge stays pulled and the screen is drawn again on every frame until the user leaves it.
 */
internal data class ReleasingOverscrollFactory(
    private val delegate: OverscrollFactory,
) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = ReleasingOverscrollEffect(delegate.createOverscrollEffect())
}

internal class ReleasingOverscrollEffect(
    private val delegate: OverscrollEffect,
) : OverscrollEffect by delegate {
    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        try {
            delegate.applyToFling(velocity, performFling)
        } catch (e: CancellationException) {
            // A fling without speed lets go of the edge and never suspends.
            delegate.applyToFling(Velocity.Zero) { it }
            throw e
        }
    }
}
