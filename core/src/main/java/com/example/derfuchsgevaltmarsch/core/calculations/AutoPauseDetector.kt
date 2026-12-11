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
 *   1. Valid location data has stopped arriving for over [noLocationTimeoutMs] (default 45 s), OR
 *   2. Rolling average speed over the last [lowSpeedWindowMs] (default 30 s) drops below
 *      [lowSpeedThresholdMps] (default 0.35 m/s ≈ 0.78 mph).
 * - Triggers [AutoPauseAction.AUTO_RESUME] automatically once fresh location data is flowing and:
 *   1. Normal resume: rolling average speed over the last [resumeWindowMs] (default 5 s) is
 *      at least [resumeSpeedThresholdMps] (default 0.55 m/s ≈ 1.23 mph), OR
 *   2. Instant strong resume: the last [requiredStrongResumeTicks] (default 2) consecutive ticks
 *      are each at least [strongResumeSpeedMps] (default 0.85 m/s ≈ 1.90 mph).
 */
class AutoPauseDetector(
    private val lowSpeedWindowMs: Long = DEFAULT_LOW_SPEED_WINDOW_MS,
    private val noLocationTimeoutMs: Long = DEFAULT_NO_LOCATION_TIMEOUT_MS,
    private val gpsStaleThresholdMs: Long = DEFAULT_GPS_STALE_THRESHOLD_MS,
    private val lowSpeedThresholdMps: Double = DEFAULT_LOW_SPEED_THRESHOLD_MPS,
    private val resumeWindowMs: Long = DEFAULT_RESUME_WINDOW_MS,
    private val resumeSpeedThresholdMps: Double = DEFAULT_RESUME_SPEED_THRESHOLD_MPS,
    private val strongResumeSpeedMps: Double = DEFAULT_STRONG_RESUME_SPEED_MPS,
    private val requiredStrongResumeTicks: Int = DEFAULT_REQUIRED_STRONG_RESUME_TICKS,
    private val minResumeWindowSamples: Int = DEFAULT_MIN_RESUME_WINDOW_SAMPLES,
) {
    private val activeSpeedWindow = ArrayDeque<Pair<Long, Double>>()
    private val resumeSpeedWindow = ArrayDeque<Pair<Long, Double>>()

    private var activeWindowStartedAtMs: Long? = null
    private var lowSpeedSinceMillis: Long? = null
    private var noLocationSinceMillis: Long? = null
    private var pausedAtMillis: Long? = null
    private var idleReason: AutoPauseReason = AutoPauseReason.NONE
    private var autoPaused: Boolean = false
    private var consecutiveStrongTicks: Int = 0

    val isAutoPaused: Boolean get() = autoPaused
    val currentReason: AutoPauseReason get() = if (autoPaused) idleReason else AutoPauseReason.NONE

    fun reset() {
        activeSpeedWindow.clear()
        resumeSpeedWindow.clear()
        activeWindowStartedAtMs = null
        lowSpeedSinceMillis = null
        noLocationSinceMillis = null
        pausedAtMillis = null
        idleReason = AutoPauseReason.NONE
        autoPaused = false
        consecutiveStrongTicks = 0
    }

    /**
     * Call when the user manually resumes or starts tracking so auto-pause windows start fresh.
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
        val safeSpeedMps = if (currentSpeedMps.isFinite() && currentSpeedMps >= 0.0) currentSpeedMps else 0.0

        if (!autoPaused) {
            consecutiveStrongTicks = 0
            resumeSpeedWindow.clear()

            if (!hasFreshLocation) {
                val since = noLocationSinceMillis ?: nowMillis.also { noLocationSinceMillis = it }
                val noLocMs = (nowMillis - since).coerceAtLeast(0L)
                if (noLocMs > noLocationTimeoutMs) {
                    autoPaused = true
                    pausedAtMillis = nowMillis
                    idleReason = AutoPauseReason.NO_LOCATION_DATA
                    activeSpeedWindow.clear()
                    activeWindowStartedAtMs = null
                    lowSpeedSinceMillis = null
                    return AutoPauseEvaluation(
                        action = AutoPauseAction.AUTO_PAUSE,
                        isAutoPaused = true,
                        reason = AutoPauseReason.NO_LOCATION_DATA,
                        idleSeconds = noLocMs / 1000L,
                    )
                }
                return AutoPauseEvaluation(
                    action = AutoPauseAction.NO_CHANGE,
                    isAutoPaused = false,
                    reason = AutoPauseReason.NONE,
                    idleSeconds = noLocMs / 1000L,
                )
            }

            // Fresh GPS is available
            noLocationSinceMillis = null
            if (activeWindowStartedAtMs == null) {
                activeWindowStartedAtMs = nowMillis
            }

            activeSpeedWindow.addLast(nowMillis to safeSpeedMps)
            val activeCutoff = nowMillis - lowSpeedWindowMs
            while (activeSpeedWindow.isNotEmpty() && activeSpeedWindow.first().first <= activeCutoff) {
                activeSpeedWindow.removeFirst()
            }

            if (safeSpeedMps < lowSpeedThresholdMps) {
                if (lowSpeedSinceMillis == null) lowSpeedSinceMillis = nowMillis
            } else {
                lowSpeedSinceMillis = null
            }

            val windowElapsedMs = (nowMillis - (activeWindowStartedAtMs ?: nowMillis)).coerceAtLeast(0L)
            if (windowElapsedMs >= lowSpeedWindowMs && activeSpeedWindow.isNotEmpty()) {
                val avgSpeed30s = activeSpeedWindow.sumOf { it.second } / activeSpeedWindow.size
                if (avgSpeed30s < lowSpeedThresholdMps) {
                    val idleSec = lowSpeedSinceMillis?.let { ((nowMillis - it).coerceAtLeast(0L)) / 1000L }
                        ?: (lowSpeedWindowMs / 1000L)
                    autoPaused = true
                    pausedAtMillis = nowMillis
                    idleReason = AutoPauseReason.LOW_SPEED
                    activeSpeedWindow.clear()
                    activeWindowStartedAtMs = null
                    return AutoPauseEvaluation(
                        action = AutoPauseAction.AUTO_PAUSE,
                        isAutoPaused = true,
                        reason = AutoPauseReason.LOW_SPEED,
                        idleSeconds = idleSec,
                    )
                }
            }

            val idleSec = lowSpeedSinceMillis?.let { ((nowMillis - it).coerceAtLeast(0L)) / 1000L } ?: 0L
            return AutoPauseEvaluation(
                action = AutoPauseAction.NO_CHANGE,
                isAutoPaused = false,
                reason = AutoPauseReason.NONE,
                idleSeconds = idleSec,
            )
        }

        // Currently auto-paused: evaluate instant strong resume (2 ticks >= 0.85 m/s)
        // and normal resume (last 5 seconds average speed >= 0.55 m/s).
        if (hasFreshLocation) {
            resumeSpeedWindow.addLast(nowMillis to safeSpeedMps)
            val resumeCutoff = nowMillis - resumeWindowMs
            while (resumeSpeedWindow.isNotEmpty() && resumeSpeedWindow.first().first <= resumeCutoff) {
                resumeSpeedWindow.removeFirst()
            }

            if (safeSpeedMps >= strongResumeSpeedMps) {
                consecutiveStrongTicks += 1
            } else {
                consecutiveStrongTicks = 0
            }

            val strongResumeTriggered = consecutiveStrongTicks >= requiredStrongResumeTicks
            val hasFullResumeWindow = resumeSpeedWindow.size >= minResumeWindowSamples ||
                (resumeSpeedWindow.size >= 2 && (nowMillis - resumeSpeedWindow.first().first) >= resumeWindowMs - 1_000L)
            val normalResumeTriggered = hasFullResumeWindow &&
                (resumeSpeedWindow.sumOf { it.second } / resumeSpeedWindow.size) >= resumeSpeedThresholdMps

            if (strongResumeTriggered || normalResumeTriggered) {
                reset()
                return AutoPauseEvaluation(
                    action = AutoPauseAction.AUTO_RESUME,
                    isAutoPaused = false,
                    reason = AutoPauseReason.NONE,
                    idleSeconds = 0L,
                )
            }

            // GPS is back while rucker is still stationary
            idleReason = AutoPauseReason.LOW_SPEED
        } else {
            consecutiveStrongTicks = 0
            resumeSpeedWindow.clear()
            idleReason = AutoPauseReason.NO_LOCATION_DATA
        }

        val elapsedIdleSec = pausedAtMillis?.let { ((nowMillis - it).coerceAtLeast(0L)) / 1000L } ?: 0L
        return AutoPauseEvaluation(
            action = AutoPauseAction.NO_CHANGE,
            isAutoPaused = true,
            reason = idleReason,
            idleSeconds = elapsedIdleSec,
        )
    }

    companion object {
        const val DEFAULT_LOW_SPEED_WINDOW_MS = 30_000L
        const val DEFAULT_NO_LOCATION_TIMEOUT_MS = 45_000L
        const val DEFAULT_GPS_STALE_THRESHOLD_MS = 6_000L
        const val DEFAULT_LOW_SPEED_THRESHOLD_MPS = 0.35 // ~0.78 mph
        const val DEFAULT_RESUME_WINDOW_MS = 5_000L
        const val DEFAULT_RESUME_SPEED_THRESHOLD_MPS = 0.55 // ~1.23 mph
        const val DEFAULT_STRONG_RESUME_SPEED_MPS = 0.85 // ~1.90 mph
        const val DEFAULT_REQUIRED_STRONG_RESUME_TICKS = 2
        const val DEFAULT_MIN_RESUME_WINDOW_SAMPLES = 5
    }
}
