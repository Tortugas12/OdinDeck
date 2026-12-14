package dev.odindeck.launcher

import android.content.Context
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.ExternalMainHost
import dev.odindeck.launcher.core.display.reconcileSession3dSbsActive
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavStateStore
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.resolveSbsPlaneDisparityDp
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev59XrAndCompanionBoundaryTest {
    @Test
    fun `XR-12 reconcileSession3dSbsActive enables Full-SBS when no XR plugin is connected`() {
        assertTrue(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = false,
                hasExternalDisplay = true,
                isExternalDisplaySbsWide = true,
                pluginConnected = false,
            ),
        )
        assertFalse(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = false,
                hasExternalDisplay = true,
                isExternalDisplaySbsWide = false,
                pluginConnected = false,
            ),
        )
        assertFalse(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = false,
                hasExternalDisplay = true,
                isExternalDisplaySbsWide = true,
                pluginConnected = true,
            ),
        )
        assertTrue(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = true,
                hasExternalDisplay = true,
                isExternalDisplaySbsWide = true,
                pluginConnected = true,
            ),
        )
    }

    @Test
    fun `XR-13 OVERLAY_SCRIM sits strictly between FOCUSED_GAME and OVERLAY with zero disparity`() {
        assertEquals(7, SbsDepthPlane.entries.size)
        assertTrue(SbsDepthPlane.OVERLAY_SCRIM.ordinal > SbsDepthPlane.FOCUSED_GAME.ordinal)
        assertTrue(SbsDepthPlane.OVERLAY_SCRIM.ordinal < SbsDepthPlane.OVERLAY.ordinal)
        for (step in 0..3) {
            assertEquals(0f, resolveSbsPlaneDisparityDp(SbsDepthPlane.OVERLAY_SCRIM, step))
        }
    }

    @Test
    fun `CMP-03 ConsoleNavStateStore preserves tab and destination stack across Activity handoffs`() {
        val store = ConsoleNavStateStore()
        val initial = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val onSystems = ConsoleNavReducer.selectTab(initial, ConsoleTab.SYSTEMS)
        val inCatalog = ConsoleNavReducer.openSystemCatalog(onSystems, "ps2")
        store.update(inCatalog)

        // Simulated ExternalMainActivity cold-start reads from singleton store
        val restored = store.currentOrNull()
        assertEquals(ConsoleTab.SYSTEMS, restored?.activeTab)
        assertEquals(TabDestination.SystemCatalog("ps2"), restored?.currentDestination)
    }

    @Test
    fun `CMP-05 stale onActivityDetached from old displayId does not clear active external display state`() {
        val bus = CompanionSessionBus()
        val host = ExternalMainHost(mockk<Context>(relaxed = true), bus)

        // Display 4 attaches first
        bus.updateState { it.copy(activeExternalDisplayId = 4) }
        host.onActivityAttached(displayId = 4)
        assertTrue(bus.state.value.isExternalMainActivityShowing)

        // Display 5 swaps in before Display 4 finishes onDestroy()
        bus.updateState { it.copy(activeExternalDisplayId = 5) }
        host.onActivityAttached(displayId = 5)
        assertTrue(bus.state.value.isExternalMainActivityShowing)

        // Stale onDestroy() for Display 4 must be ignored
        host.onActivityDetached(displayId = 4)
        assertTrue(bus.state.value.isExternalMainActivityShowing)

        // Legitimate detach for active Display 5 clears the flag
        host.onActivityDetached(displayId = 5)
        assertFalse(bus.state.value.isExternalMainActivityShowing)
    }
}
