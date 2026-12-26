package com.example.derfuchsgewaltmarsch.core.calculations

import com.example.derfuchsgewaltmarsch.core.platform.PlatformLock
import com.example.derfuchsgewaltmarsch.core.platform.withLock
import kotlin.math.exp

/**
 * Distance-based rolling slope/grade estimator with exponential smoothing, shared across
 * Phone and Wear OS tracking services.
 *
 * Eliminates the "revving" cliff caused by fixed-duration (15 s) windows falling below a
 * hard 10 m distance cutoff during slow, steep climbs:
 * 1. Retains history by horizontal distance traveled (~20 m target span, up to 60 s age cap),
 *    so climbing slowly at 0.45–0.70 m/s still builds a solid slope baseline.
 * 2. Gradually blends confidence between 8 m and 20 m span instead of snapping 0% <-> +20%.
 * 3. Smoothly blends low speeds (0.15–0.35 m/s) and gently decays toward 0% when stationary
 *    instead of binary speed cutoffs.
 * 4. Applies a 5-second time-constant EMA to dampen quantized elevation or GPS distance steps.
 */
class GradeEstimator(
    private val targetSpanMeters: Double = TARGET_SPAN_METERS,
    private val minValidSpanMeters: Double = MIN_VALID_SPAN_METERS,
    private val maxWindowAgeMs: Long = MAX_WINDOW_AGE_MS,
    private val gradeEmaTauSec: Double = GRADE_EMA_TAU_SEC,
    private val stationaryDecayTauSec: Double = STATIONARY_DECAY_TAU_SEC,
) {

    companion object {
        const val TARGET_SPAN_METERS = 20.0
        const val MIN_VALID_SPAN_METERS = 8.0
        const val MAX_WINDOW_AGE_MS = 60_000L
        const val GRADE_EMA_TAU_SEC = 5.0
        const val STATIONARY_DECAY_TAU_SEC = 6.0

        const val FULL_SPEED_THRESHOLD_MPS = 0.35
        const val MIN_MOVING_SPEED_MPS = 0.15
        const val MIN_GRADE_PERCENT = -25.0
        const val MAX_GRADE_PERCENT = 35.0
    }

    private data class GradePoint(
        val timestampMs: Long,
        val distanceMeters: Double,
        val elevationMeters: Double,
    )

    private val lock = PlatformLock()
    private val window = ArrayDeque<GradePoint>()
    private var smoothedGradePercent: Double = 0.0
    private var lastUpdateTimestampMs: Long = 0L

    val currentGradePercent: Double
        get() = lock.withLock { smoothedGradePercent }

    /**
     * Returns `true` once the trailing distance window has accumulated at least [targetSpanMeters]
     * (default 20 m) of continuous movement, providing a matured physical-sensor grade baseline
     * suitable for cross-checking DEM terrain slope on bridges or overpasses.
     */
    val hasReliableSpan: Boolean
        get() = lock.withLock {
            window.size >= 2 &&
                (window.last().distanceMeters - window.first().distanceMeters) >= targetSpanMeters
        }

    fun reset() = lock.withLock {
        window.clear()
        smoothedGradePercent = 0.0
        lastUpdateTimestampMs = 0L
    }

    /**
     * Records the latest cumulative distance, smoothed elevation, and current speed,
     * returning the smoothly filtered grade in percent (clamped to [-25%, +35%]).
     */
    fun update(
        timestampMs: Long,
        totalDistanceMeters: Double,
        elevationMeters: Double,
        currentSpeedMps: Double,
    ): Double = lock.withLock {
        if (!totalDistanceMeters.isFinite() || !elevationMeters.isFinite()) {
            return@withLock smoothedGradePercent
        }
        val safeSpeed = if (currentSpeedMps.isFinite() && currentSpeedMps > 0.0) currentSpeedMps else 0.0
        val dtSec = if (lastUpdateTimestampMs > 0L && timestampMs > lastUpdateTimestampMs) {
            ((timestampMs - lastUpdateTimestampMs) / 1000.0).coerceIn(0.1, 10.0)
        } else {
            1.0
        }
        lastUpdateTimestampMs = timestampMs

        window.addLast(
            GradePoint(
                timestampMs = timestampMs,
                distanceMeters = totalDistanceMeters,
                elevationMeters = elevationMeters,
            ),
        )

        // Trim points older than the max age cap (always keeping at least the newest point)
        while (window.size > 2 && (timestampMs - window.first().timestampMs) > maxWindowAgeMs) {
            window.removeFirst()
        }

        // Trim oldest points only when the next point still provides at least targetSpanMeters
        // of horizontal distance, so slow climbs keep a full distance span instead of collapsing.
        while (window.size > 2) {
            val nextSpan = totalDistanceMeters - window[1].distanceMeters
            if (nextSpan >= targetSpanMeters) {
                window.removeFirst()
            } else {
                break
            }
        }

        val anchor = window.first()
        val spanDist = (totalDistanceMeters - anchor.distanceMeters).coerceAtLeast(0.0)
        val spanEle = elevationMeters - anchor.elevationMeters

        // Stationary or nearly stopped: gently decay smoothed grade toward 0% (no abrupt cliff)
        if (safeSpeed < MIN_MOVING_SPEED_MPS) {
            val decayAlpha = (1.0 - exp(-dtSec / stationaryDecayTauSec)).coerceIn(0.02, 1.0)
            smoothedGradePercent += decayAlpha * (0.0 - smoothedGradePercent)
            if (kotlin.math.abs(smoothedGradePercent) < 0.05) {
                smoothedGradePercent = 0.0
            }
            return@withLock smoothedGradePercent
        }

        // Still building up minimum horizontal distance (e.g., first few steps after start/resume):
        // hold current smoothed grade cleanly rather than snapping to 0%.
        if (spanDist < minValidSpanMeters) {
            return@withLock smoothedGradePercent
        }

        val rawGrade = ((spanEle / spanDist) * 100.0).coerceIn(MIN_GRADE_PERCENT, MAX_GRADE_PERCENT)

        // Smooth speed blend between 0.15 m/s and 0.35 m/s so brief slow dips never snap to 0%
        val speedWeight = (
            (safeSpeed - MIN_MOVING_SPEED_MPS) / (FULL_SPEED_THRESHOLD_MPS - MIN_MOVING_SPEED_MPS)
            ).coerceIn(0.0, 1.0)
        val targetGrade = rawGrade * speedWeight

        // Confidence ramps smoothly from minValidSpanMeters (8 m) up to targetSpanMeters (20 m)
        val spanConfidence = (
            (spanDist - minValidSpanMeters) / (targetSpanMeters - minValidSpanMeters).coerceAtLeast(1.0)
            ).coerceIn(0.35, 1.0)

        val baseAlpha = (1.0 - exp(-dtSec / gradeEmaTauSec)).coerceIn(0.02, 1.0)
        val alpha = (baseAlpha * spanConfidence).coerceIn(0.02, 1.0)
        smoothedGradePercent = (smoothedGradePercent + alpha * (targetGrade - smoothedGradePercent))
            .coerceIn(MIN_GRADE_PERCENT, MAX_GRADE_PERCENT)

        smoothedGradePercent
    }
}

/**
 * Time-constant exponential moving average smoother for live Power Gauge display
 * (analogous to a cycling computer's "3–5s Power" readout).
 *
 * Raw tick-by-tick Pandolf watts still drive cumulative calorie integration so energy
 * accounting stays physically unbiased, while the speedometer gauge displays a calm,
 * responsive smoothed wattage.
 */
class LivePowerSmoother(
    private val tauSeconds: Double = DEFAULT_TAU_SECONDS,
) {

    companion object {
        /**
         * Snappy 1.5 s time constant for the live Power Meter readout so climbs, pace surges,
         * and DEM terrain slope changes feel responsive while still filtering 1 Hz jitter.
         */
        const val DEFAULT_TAU_SECONDS = 1.5
    }

    private val lock = PlatformLock()
    private var smoothedWatts: Double = 0.0
    private var lastTimestampMs: Long = 0L
    private var hasReading: Boolean = false

    val currentSmoothedWatts: Double
        get() = lock.withLock { if (hasReading) smoothedWatts else 0.0 }

    fun reset() = lock.withLock {
        smoothedWatts = 0.0
        lastTimestampMs = 0L
        hasReading = false
    }

    fun update(
        timestampMs: Long,
        rawPowerWatts: Double,
    ): Double = lock.withLock {
        val safeWatts = if (rawPowerWatts.isFinite() && rawPowerWatts > 0.0) rawPowerWatts else 0.0
        if (!hasReading) {
            smoothedWatts = safeWatts
            lastTimestampMs = timestampMs
            hasReading = true
            return@withLock smoothedWatts
        }
        val dtSec = if (timestampMs > lastTimestampMs) {
            ((timestampMs - lastTimestampMs) / 1000.0).coerceIn(0.1, 10.0)
        } else {
            1.0
        }
        lastTimestampMs = timestampMs
        val alpha = (1.0 - exp(-dtSec / tauSeconds)).coerceIn(0.02, 1.0)
        smoothedWatts += alpha * (safeWatts - smoothedWatts)
        smoothedWatts
    }
}
