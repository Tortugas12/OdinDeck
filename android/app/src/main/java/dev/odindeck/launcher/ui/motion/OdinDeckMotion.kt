package dev.odindeck.launcher.ui.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 120Hz-tuned spring physics and directional transitions for OdinDeck's flagship console feel.
 */
object OdinDeckMotion {
    const val TAB_TRANSITION_MS = 240
    const val DETAIL_TRANSITION_MS = 220

    val focusScaleSpring =
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )

    val focusElevationSpring =
        spring<Dp>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )

    val tabIndicatorSpring =
        spring<Dp>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        )

    fun tabEnter(forward: Boolean = true): EnterTransition {
        val offsetSign = if (forward) 1 else -1
        return slideInHorizontally(
            animationSpec = tween(TAB_TRANSITION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { fullWidth -> offsetSign * (fullWidth / 12) },
        ) + fadeIn(animationSpec = tween(TAB_TRANSITION_MS, easing = FastOutSlowInEasing))
    }

    fun tabExit(forward: Boolean = true): ExitTransition {
        val offsetSign = if (forward) -1 else 1
        return slideOutHorizontally(
            animationSpec = tween(TAB_TRANSITION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { fullWidth -> offsetSign * (fullWidth / 14) },
        ) + fadeOut(animationSpec = tween(TAB_TRANSITION_MS / 2))
    }

    fun detailEnter(): EnterTransition =
        scaleIn(
            initialScale = 0.96f,
            animationSpec = tween(DETAIL_TRANSITION_MS, easing = FastOutSlowInEasing),
        ) + fadeIn(animationSpec = tween(DETAIL_TRANSITION_MS))

    fun detailExit(): ExitTransition =
        scaleOut(
            targetScale = 0.97f,
            animationSpec = tween(DETAIL_TRANSITION_MS, easing = FastOutSlowInEasing),
        ) + fadeOut(animationSpec = tween(DETAIL_TRANSITION_MS / 2))
}

fun Modifier.consoleFocusRing(
    isFocused: Boolean,
    cornerRadius: Dp,
    primaryColor: Color,
    secondaryColor: Color,
): Modifier =
    if (isFocused) {
        this.border(
            width = 2.5.dp,
            brush = Brush.linearGradient(listOf(primaryColor, secondaryColor)),
            shape = RoundedCornerShape(cornerRadius),
        )
    } else {
        this
    }

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.consoleClickable(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
): Modifier =
    this
        .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.22f)),
            onClick = onClick,
            onLongClick = onLongClick,
        )
