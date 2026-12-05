package dev.odindeck.plugin.viturebeast

data class GlanceDownConfig(
    val enabled: Boolean = true,
    val triggerPitchDeg: Float = -22f,
    val releaseHysteresisDeg: Float = 8f,
    val debounceMs: Long = 250L,
)

data class GlanceDownTransition(
    val isTransparent: Boolean,
    val changed: Boolean,
    val baselineUpdated: Boolean = false,
)

internal fun shortestAngleDeltaDeg(
    currentDeg: Float,
    baselineDeg: Float,
): Float {
    var delta = (currentDeg - baselineDeg) % FULL_CIRCLE_DEG
    if (delta > HALF_CIRCLE_DEG) delta -= FULL_CIRCLE_DEG
    if (delta < -HALF_CIRCLE_DEG) delta += FULL_CIRCLE_DEG
    return delta
}

private const val FULL_CIRCLE_DEG = 360f
private const val HALF_CIRCLE_DEG = 180f

/** Pure IMU pitch hysteresis + debounce state machine; active only in Anchor mode relative to anchor baseline pitch. */
class GlanceDownTintController(
    private var config: GlanceDownConfig = GlanceDownConfig(),
    initialAnchorActive: Boolean = true,
) {
    private var anchorActive: Boolean = initialAnchorActive
    private var baselinePitchDeg: Float = 0f
    private var pendingBaselineCapture: Boolean = false
    private var isTransparent: Boolean = false
    private var pendingTarget: Boolean? = null
    private var pendingSinceMs: Long = 0L

    fun currentBaselinePitchDeg(): Float = baselinePitchDeg

    fun updateConfig(newConfig: GlanceDownConfig): GlanceDownTransition {
        config = newConfig
        if (!newConfig.enabled) {
            val changed = isTransparent
            isTransparent = false
            pendingTarget = null
            return GlanceDownTransition(isTransparent = false, changed = changed)
        }
        return GlanceDownTransition(isTransparent = isTransparent, changed = false)
    }

    fun setAnchorModeActive(
        active: Boolean,
        currentPitchDeg: Float? = null,
        hasImuSample: Boolean = true,
    ): GlanceDownTransition {
        val wasActive = anchorActive
        anchorActive = active
        if (active && !wasActive) {
            if (hasImuSample && currentPitchDeg != null) {
                baselinePitchDeg = currentPitchDeg
                pendingBaselineCapture = false
            } else {
                pendingBaselineCapture = true
            }
            pendingTarget = null
            return GlanceDownTransition(isTransparent = isTransparent, changed = false, baselineUpdated = true)
        }
        if (!active) {
            pendingBaselineCapture = false
            val changed = isTransparent
            isTransparent = false
            pendingTarget = null
            return GlanceDownTransition(isTransparent = false, changed = changed)
        }
        return GlanceDownTransition(isTransparent = isTransparent, changed = false)
    }

    fun recenter(currentPitchDeg: Float): GlanceDownTransition {
        baselinePitchDeg = currentPitchDeg
        pendingBaselineCapture = false
        pendingTarget = null
        val changed = isTransparent
        isTransparent = false
        return GlanceDownTransition(isTransparent = false, changed = changed, baselineUpdated = true)
    }

    fun onPitchSample(
        pitchDegrees: Float,
        nowMs: Long,
    ): GlanceDownTransition {
        if (!config.enabled || !anchorActive) return GlanceDownTransition(isTransparent = false, changed = false)
        var baselineUpdated = false
        if (pendingBaselineCapture) {
            baselinePitchDeg = pitchDegrees
            pendingBaselineCapture = false
            baselineUpdated = true
        }
        val relativePitch = shortestAngleDeltaDeg(pitchDegrees, baselinePitchDeg)
        val releaseThreshold = config.triggerPitchDeg + config.releaseHysteresisDeg
        val desired =
            when {
                !isTransparent && relativePitch <= config.triggerPitchDeg -> true
                isTransparent && relativePitch >= releaseThreshold -> false
                else -> isTransparent
            }
        if (desired == isTransparent) {
            pendingTarget = null
            return GlanceDownTransition(isTransparent = isTransparent, changed = false, baselineUpdated = baselineUpdated)
        }
        if (pendingTarget != desired) {
            pendingTarget = desired
            pendingSinceMs = nowMs
            return GlanceDownTransition(isTransparent = isTransparent, changed = false, baselineUpdated = baselineUpdated)
        }
        return if (nowMs - pendingSinceMs >= config.debounceMs) {
            isTransparent = desired
            pendingTarget = null
            GlanceDownTransition(isTransparent = isTransparent, changed = true, baselineUpdated = baselineUpdated)
        } else {
            GlanceDownTransition(isTransparent = isTransparent, changed = false, baselineUpdated = baselineUpdated)
        }
    }
}
