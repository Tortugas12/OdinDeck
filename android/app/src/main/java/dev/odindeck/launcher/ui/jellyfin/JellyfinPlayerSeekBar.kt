package dev.odindeck.launcher.ui.jellyfin

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens

internal const val DIRECT_SEEK_PILL_DURATION_MS = 1_400L

data class JellyfinScrubState(
    val isGrabbed: Boolean = false,
    val previewPositionMs: Long = 0L,
    val originPositionMs: Long = 0L,
)

internal enum class DirectSeekKeyAction {
    TOGGLE_PLAY_PAUSE,
    SEEK_BACK,
    SEEK_FORWARD,
    SHOW_HUD,
    PASS_THROUGH,
}

internal fun resolveScrubStepMs(
    durationMs: Long,
    repeatCount: Int,
): Long {
    val baseStep =
        if (durationMs > 0L) {
            (durationMs / 60L).coerceIn(5_000L, 15_000L)
        } else {
            10_000L
        }
    return when {
        repeatCount >= 12 -> 60_000L
        repeatCount >= 5 -> 30_000L
        else -> baseStep
    }
}

internal fun beginScrub(currentPositionMs: Long): JellyfinScrubState {
    val safePos = currentPositionMs.coerceAtLeast(0L)
    return JellyfinScrubState(
        isGrabbed = true,
        previewPositionMs = safePos,
        originPositionMs = safePos,
    )
}

internal fun stepScrub(
    state: JellyfinScrubState,
    direction: Int,
    durationMs: Long,
    repeatCount: Int,
): JellyfinScrubState {
    if (!state.isGrabbed || direction == 0) return state
    val stepMs = resolveScrubStepMs(durationMs = durationMs, repeatCount = repeatCount)
    val sign = if (direction > 0) 1L else -1L
    val maxPos = durationMs.coerceAtLeast(0L)
    val nextPos = (state.previewPositionMs + sign * stepMs).coerceIn(0L, maxPos)
    return state.copy(previewPositionMs = nextPos)
}

internal fun cancelScrub(state: JellyfinScrubState): JellyfinScrubState =
    JellyfinScrubState(
        isGrabbed = false,
        previewPositionMs = state.originPositionMs,
        originPositionMs = state.originPositionMs,
    )

internal fun formatDirectSeekPillLabel(
    deltaMs: Long,
    targetPositionMs: Long,
): String {
    val seconds = deltaMs / 1_000L
    val deltaLabel = if (seconds >= 0L) "+${seconds}s" else "${seconds}s"
    return "$deltaLabel · ${JellyfinPlayerLogic.formatTimeMs(targetPositionMs.coerceAtLeast(0L))}"
}

internal fun computeDirectSeekTargetMs(
    positionMs: Long,
    durationMs: Long,
    deltaMs: Long,
): Long {
    val safeDuration = durationMs.coerceAtLeast(0L)
    return if (safeDuration > 0L) {
        (positionMs + deltaMs).coerceIn(0L, safeDuration)
    } else {
        (positionMs + deltaMs).coerceAtLeast(0L)
    }
}

internal val HIDDEN_HUD_HANDLED_KEY_CODES: Set<Int> =
    setOf(
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
    )

internal fun resolveHiddenHudKeyAction(
    keyCode: Int,
    isDown: Boolean,
    repeatCount: Int,
): DirectSeekKeyAction {
    if (!isDown) return DirectSeekKeyAction.PASS_THROUGH
    return when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
            if (repeatCount == 0) DirectSeekKeyAction.TOGGLE_PLAY_PAUSE else DirectSeekKeyAction.PASS_THROUGH
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        ->
            if (repeatCount == 0) DirectSeekKeyAction.SHOW_HUD else DirectSeekKeyAction.PASS_THROUGH
        else -> DirectSeekKeyAction.PASS_THROUGH
    }
}

@Composable
fun JellyfinPlayerSeekBar(
    durationMs: Long,
    positionMs: Long,
    scrubState: JellyfinScrubState,
    onScrubStateChange: (JellyfinScrubState) -> Unit,
    onSeekTo: (Long) -> Unit,
    onBumpHud: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val clampedPos = positionMs.coerceIn(0L, safeDuration)
    val displayedPos = if (scrubState.isGrabbed) scrubState.previewPositionMs.coerceIn(0L, safeDuration) else clampedPos
    val remaining = (durationMs - displayedPos).coerceAtLeast(0L)
    var isFocused by remember { mutableStateOf(false) }
    val containerColor =
        when {
            scrubState.isGrabbed -> ConsoleGlassTokens.selectedPillSurfaceColor()
            isFocused -> ConsoleGlassTokens.pillSurfaceColor().copy(alpha = 0.52f)
            else -> Color.Transparent
        }
    val border =
        when {
            scrubState.isGrabbed -> BorderStroke(2.dp, ConsoleGlassTokens.elevatedBorderBrush())
            isFocused -> BorderStroke(1.5.dp, ConsoleGlassTokens.borderBrush())
            else -> null
        }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = border,
        modifier =
            modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    if (!focusState.isFocused && scrubState.isGrabbed) {
                        onScrubStateChange(cancelScrub(scrubState))
                    }
                }.onPreviewKeyEvent { keyEvent ->
                    handleSeekBarKeyEvent(
                        native = keyEvent.nativeKeyEvent,
                        clampedPos = clampedPos,
                        durationMs = safeDuration,
                        scrubState = scrubState,
                        onScrubStateChange = onScrubStateChange,
                        onSeekTo = onSeekTo,
                        onBumpHud = onBumpHud,
                    )
                }.focusable(),
    ) {
        SeekBarTrackColumn(
            displayedPos = displayedPos,
            remaining = remaining,
            safeDuration = safeDuration,
            isGrabbed = scrubState.isGrabbed,
            onSeekTo = onSeekTo,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBarTrackColumn(
    displayedPos: Long,
    remaining: Long,
    safeDuration: Long,
    isGrabbed: Boolean,
    onSeekTo: (Long) -> Unit,
) {
    val sliderState =
        remember(safeDuration) {
            SliderState(
                value = displayedPos.toFloat() / safeDuration.toFloat(),
                trackRange = 0f..1f,
            )
        }
    LaunchedEffect(displayedPos, safeDuration, sliderState.isDragging) {
        if (!sliderState.isDragging) {
            sliderState.value = displayedPos.toFloat() / safeDuration.toFloat()
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (isGrabbed) {
            val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
            val confirmGlyph =
                dev.odindeck.launcher.ui.components
                    .resolveHintButtonLabel("CONFIRM", swapNintendo)
            val backGlyph =
                dev.odindeck.launcher.ui.components
                    .resolveHintButtonLabel("BACK", swapNintendo)
            Text(
                text = stringResource(R.string.ui_scrubbing_seek_jump_cancel, confirmGlyph, backGlyph),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = JellyfinPlayerLogic.formatTimeMs(displayedPos),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
            Slider(
                state = sliderState,
                onValueChange = { fraction -> sliderState.value = fraction },
                onValueChangeFinished = { onSeekTo((sliderState.value * safeDuration).toLong()) },
                colors =
                    SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                    ),
                modifier = Modifier.weight(1f).focusProperties { canFocus = false },
            )
            Text(
                text = "-${JellyfinPlayerLogic.formatTimeMs(remaining)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
        }
    }
}

@Composable
fun JellyfinDirectSeekPill(
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = ConsoleGlassTokens.PillShape,
        color = ConsoleGlassTokens.popupSurfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}

private val CONFIRM_KEY_CODES: Set<Int> =
    setOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER)

private val CANCEL_KEY_CODES: Set<Int> =
    setOf(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)

private fun handleSeekBarKeyEvent(
    native: KeyEvent,
    clampedPos: Long,
    durationMs: Long,
    scrubState: JellyfinScrubState,
    onScrubStateChange: (JellyfinScrubState) -> Unit,
    onSeekTo: (Long) -> Unit,
    onBumpHud: () -> Unit,
): Boolean {
    val isDown = native.action == KeyEvent.ACTION_DOWN
    if (!isDown && native.action != KeyEvent.ACTION_UP) return false
    val firstDown = isDown && native.repeatCount == 0
    if (!scrubState.isGrabbed) {
        if (native.keyCode !in CONFIRM_KEY_CODES) return false
        if (firstDown) {
            onScrubStateChange(beginScrub(clampedPos))
            onBumpHud()
        }
        return true
    }
    return handleGrabbedSeekBarKey(
        native = native,
        isDown = isDown,
        firstDown = firstDown,
        durationMs = durationMs,
        scrubState = scrubState,
        onScrubStateChange = onScrubStateChange,
        onSeekTo = onSeekTo,
        onBumpHud = onBumpHud,
    )
}

private fun handleGrabbedSeekBarKey(
    native: KeyEvent,
    isDown: Boolean,
    firstDown: Boolean,
    durationMs: Long,
    scrubState: JellyfinScrubState,
    onScrubStateChange: (JellyfinScrubState) -> Unit,
    onSeekTo: (Long) -> Unit,
    onBumpHud: () -> Unit,
): Boolean =
    when (native.keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (isDown) {
                val direction = if (native.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                onScrubStateChange(stepScrub(scrubState, direction, durationMs, native.repeatCount))
                onBumpHud()
            }
            true
        }
        in CONFIRM_KEY_CODES -> {
            if (firstDown) {
                onSeekTo(scrubState.previewPositionMs)
                onScrubStateChange(JellyfinScrubState())
                onBumpHud()
            }
            true
        }
        in CANCEL_KEY_CODES -> {
            if (firstDown) {
                onScrubStateChange(cancelScrub(scrubState))
                onBumpHud()
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
        else -> false
    }
