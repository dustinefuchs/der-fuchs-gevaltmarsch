package com.example.derfuchsgevaltmarsch.core.calculations

enum class AutoPauseReason {
    NONE,
    NO_LOCATION_DATA,
    LOW_SPEED,
}

enum class AutoPauseAction {
    NO_CHANGE,
    AUTO_PAUSE,
    AUTO_RESUME,
}

data class AutoPauseEvaluation(
    val action: AutoPauseAction,
    val isAutoPaused: Boolean,
    val reason: AutoPauseReason,
    val idleSeconds: Long,
)

/**
 * Pure-JVM stateful auto-pause and auto-resume detector shared by phone and watch tracking.
 *
 * Rules:
 * - Never auto-pauses simply because the phone screen locks or Power Saver is toggled.
 * - Triggers [AutoPauseAction.AUTO_PAUSE] ONLY when:
 *   1. Valid location data has stopped arriving for over [autoPauseTimeoutMs] (default 45 s), OR
 *   2. Rucker speed stays below [lowSpeedThresholdMps] (default 0.35 m/s ≈ 0.78 mph) continuously
 *      for over [autoPauseTimeoutMs] (default 45 s).
 * - Triggers [AutoPauseAction.AUTO_RESUME] automatically once fresh location data is flowing and
 *   rucking movement resumes above [resumeSpeedThresholdMps] (default 0.55 m/s ≈ 1.23 mph).
 */
class AutoPauseDetector(
    private val autoPauseTimeoutMs: Long = DEFAULT_AUTO_PAUSE_TIMEOUT_MS,
    private val gpsStaleThresholdMs: Long = DEFAULT_GPS_STALE_THRESHOLD_MS,
    private val lowSpeedThresholdMps: Double = DEFAULT_LOW_SPEED_THRESHOLD_MPS,
    private val resumeSpeedThresholdMps: Double = DEFAULT_RESUME_SPEED_THRESHOLD_MPS,
    private val strongResumeSpeedMps: Double = DEFAULT_STRONG_RESUME_SPEED_MPS,
    private val requiredResumeTicks: Int = DEFAULT_REQUIRED_RESUME_TICKS,
) {
    private var idleSinceMillis: Long? = null
    private var idleReason: AutoPauseReason = AutoPauseReason.NONE
    private var autoPaused: Boolean = false
    private var consecutiveMovingTicks: Int = 0

    val isAutoPaused: Boolean get() = autoPaused
    val currentReason: AutoPauseReason get() = if (autoPaused) idleReason else AutoPauseReason.NONE

    fun reset() {
        idleSinceMillis = null
        idleReason = AutoPauseReason.NONE
        autoPaused = false
        consecutiveMovingTicks = 0
    }

    /**
     * Call when the user manually resumes or starts tracking so auto-pause timers start fresh.
     */
    fun onManualResume() {
        reset()
    }

    /**
     * Evaluates the current 1 Hz tracking tick.
     *
     * @param nowMillis Current epoch timestamp in ms.
     * @param hasValidGpsFix Whether the filter has obtained a valid fix.
     * @param lastValidGpsTimestampMs Timestamp of the last accepted GPS fix (or 0 if none yet).
     * @param currentSpeedMps Current smoothed speed in m/s.
     * @param trackingStartedAtMs Epoch timestamp when active tracking started (used when no GPS fix has arrived yet).
     */
    fun evaluate(
        nowMillis: Long,
        hasValidGpsFix: Boolean,
        lastValidGpsTimestampMs: Long,
        currentSpeedMps: Double,
        trackingStartedAtMs: Long,
    ): AutoPauseEvaluation {
        val lastGpsRefMs = if (lastValidGpsTimestampMs > 0L) lastValidGpsTimestampMs else trackingStartedAtMs
        val gpsAgeMs = (nowMillis - lastGpsRefMs).coerceAtLeast(0L)
        val hasFreshLocation = hasValidGpsFix && lastValidGpsTimestampMs > 0L && gpsAgeMs <= gpsStaleThresholdMs

        if (!autoPaused) {
            consecutiveMovingTicks = 0
            val currentIdleReason = when {
                !hasFreshLocation -> AutoPauseReason.NO_LOCATION_DATA
                !currentSpeedMps.isFinite() || currentSpeedMps < lowSpeedThresholdMps -> AutoPauseReason.LOW_SPEED
                else -> AutoPauseReason.NONE
            }

            if (currentIdleReason == AutoPauseReason.NONE) {
                idleSinceMillis = null
                idleReason = AutoPauseReason.NONE
                return AutoPauseEvaluation(
                    action = AutoPauseAction.NO_CHANGE,
                    isAutoPaused = false,
                    reason = AutoPauseReason.NONE,
                    idleSeconds = 0L,
                )
            }

            // Track continuous idle window starting from the first idle/stale-GPS tick
            val since = idleSinceMillis ?: nowMillis.also { idleSinceMillis = it }
            idleReason = currentIdleReason
            val idleMs = (nowMillis - since).coerceAtLeast(0L)

            if (idleMs > autoPauseTimeoutMs) {
                autoPaused = true
                return AutoPauseEvaluation(
                    action = AutoPauseAction.AUTO_PAUSE,
                    isAutoPaused = true,
                    reason = idleReason,
                    idleSeconds = idleMs / 1000L,
                )
            }

            return AutoPauseEvaluation(
                action = AutoPauseAction.NO_CHANGE,
                isAutoPaused = false,
                reason = AutoPauseReason.NONE,
                idleSeconds = idleMs / 1000L,
            )
        }

        // Currently auto-paused: check whether fresh location + rucking movement has resumed
        if (hasFreshLocation && currentSpeedMps.isFinite() && currentSpeedMps >= resumeSpeedThresholdMps) {
            consecutiveMovingTicks += 1
            if (currentSpeedMps >= strongResumeSpeedMps || consecutiveMovingTicks >= requiredResumeTicks) {
                autoPaused = false
                idleSinceMillis = null
                idleReason = AutoPauseReason.NONE
                consecutiveMovingTicks = 0
                return AutoPauseEvaluation(
                    action = AutoPauseAction.AUTO_RESUME,
                    isAutoPaused = false,
                    reason = AutoPauseReason.NONE,
                    idleSeconds = 0L,
                )
            }
        } else {
            consecutiveMovingTicks = 0
            // Keep reason accurate if GPS returned while rucker is still standing still
            idleReason = if (!hasFreshLocation) AutoPauseReason.NO_LOCATION_DATA else AutoPauseReason.LOW_SPEED
        }

        val elapsedIdleSec = idleSinceMillis?.let { ((nowMillis - it).coerceAtLeast(0L)) / 1000L } ?: 0L
        return AutoPauseEvaluation(
            action = AutoPauseAction.NO_CHANGE,
            isAutoPaused = true,
            reason = idleReason,
            idleSeconds = elapsedIdleSec,
        )
    }

    companion object {
        const val DEFAULT_AUTO_PAUSE_TIMEOUT_MS = 45_000L
        const val DEFAULT_GPS_STALE_THRESHOLD_MS = 6_000L
        const val DEFAULT_LOW_SPEED_THRESHOLD_MPS = 0.35 // ~0.78 mph
        const val DEFAULT_RESUME_SPEED_THRESHOLD_MPS = 0.55 // ~1.23 mph
        const val DEFAULT_STRONG_RESUME_SPEED_MPS = 0.85 // ~1.90 mph
        const val DEFAULT_REQUIRED_RESUME_TICKS = 2
    }
}
