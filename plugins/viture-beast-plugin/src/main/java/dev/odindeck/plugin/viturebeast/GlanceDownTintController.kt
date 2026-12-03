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
)

/** Pure IMU pitch hysteresis + debounce state machine; no Android dependencies. */
class GlanceDownTintController(
    private var config: GlanceDownConfig = GlanceDownConfig(),
) {
    private var isTransparent: Boolean = false
    private var pendingTarget: Boolean? = null
    private var pendingSinceMs: Long = 0L

    fun updateConfig(newConfig: GlanceDownConfig) {
        config = newConfig
        if (!newConfig.enabled) {
            isTransparent = false
            pendingTarget = null
        }
    }

    fun onPitchSample(
        pitchDegrees: Float,
        nowMs: Long,
    ): GlanceDownTransition {
        if (!config.enabled) return GlanceDownTransition(isTransparent = false, changed = false)
        val releaseThreshold = config.triggerPitchDeg + config.releaseHysteresisDeg
        val desired =
            when {
                !isTransparent && pitchDegrees <= config.triggerPitchDeg -> true
                isTransparent && pitchDegrees >= releaseThreshold -> false
                else -> isTransparent
            }
        if (desired == isTransparent) {
            pendingTarget = null
            return GlanceDownTransition(isTransparent = isTransparent, changed = false)
        }
        if (pendingTarget != desired) {
            pendingTarget = desired
            pendingSinceMs = nowMs
            return GlanceDownTransition(isTransparent = isTransparent, changed = false)
        }
        return if (nowMs - pendingSinceMs >= config.debounceMs) {
            isTransparent = desired
            pendingTarget = null
            GlanceDownTransition(isTransparent = isTransparent, changed = true)
        } else {
            GlanceDownTransition(isTransparent = isTransparent, changed = false)
        }
    }
}
