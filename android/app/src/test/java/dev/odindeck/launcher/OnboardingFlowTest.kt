package dev.odindeck.launcher

import dev.odindeck.launcher.ui.onboarding.OnboardingFlowReducer
import dev.odindeck.launcher.ui.onboarding.OnboardingStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingFlowTest {
    @Test
    fun `six-step OOBE transitions forward and backward cleanly`() {
        assertEquals(6, OnboardingFlowReducer.steps.size)
        var step = OnboardingStep.WELCOME_CONTROLS
        assertFalse(OnboardingFlowReducer.canGoBack(step))
        assertFalse(OnboardingFlowReducer.isFinalStep(step))

        repeat(5) {
            step = OnboardingFlowReducer.nextStep(step)
        }
        assertEquals(OnboardingStep.CONTROLS_TOUR, step)
        assertTrue(OnboardingFlowReducer.isFinalStep(step))
        assertTrue(OnboardingFlowReducer.canGoBack(step))
        assertEquals(1.0f, OnboardingFlowReducer.progressFraction(step), 0.001f)

        // Clamps at ends
        assertEquals(OnboardingStep.CONTROLS_TOUR, OnboardingFlowReducer.nextStep(step))
        assertEquals(OnboardingStep.CONNECTED_SERVICES, OnboardingFlowReducer.previousStep(step))
        assertEquals(OnboardingStep.WELCOME_CONTROLS, OnboardingFlowReducer.previousStep(OnboardingStep.WELCOME_CONTROLS))
    }
}
