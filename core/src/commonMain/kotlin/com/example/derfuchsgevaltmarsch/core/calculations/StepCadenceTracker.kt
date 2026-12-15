package com.example.derfuchsgevaltmarsch.core.calculations

import kotlin.math.exp
import kotlin.math.roundToLong

/**
 * Pure JVM pause-safe step counter, live cadence (SPM), and stride length tracker shared by
 * Phone (`PhoneRuckTrackingService`) and Wear OS (`RuckTrackingService`).
 *
 * - Prefers hardware cumulative `Sensor.TYPE_STEP_COUNTER` (low-power, accurate) with automatic
 *   re-baselining after every manual/auto pause so paused steps are never counted.
 * - Falls back seamlessly to `Sensor.TYPE_STEP_DETECTOR` events when `TYPE_STEP_COUNTER` has not
 *   emitted a reading on the device.
 * - Computes smooth live cadence over a rolling 15-second window with a gentle 3.5-second EMA
 *   to damp hardware batching jitter, and decays cleanly to `0.0` when stopped (`> 6s` with no new steps).
 */
class StepCadenceTracker(
    private val cadenceWindowMillis: Long = DEFAULT_CADENCE_WINDOW_MS,
    private val staleCadenceTimeoutMillis: Long = DEFAULT_STALE_TIMEOUT_MS,
) {
    private var hasHardwareStepCounter: Boolean = false
    private var baselineCounterValue: Double = Double.NaN
    private var rebaselineOnNextCounterEvent: Boolean = true
    private var accumulatedSteps: Long = 0L
    private var lastStepEventTimestampMs: Long = 0L
    private var smoothedCadenceSpm: Double = 0.0
    private var lastCadenceEvalMs: Long = 0L

    // Rolling window of (timestampMs, cumulativeRuckSteps)
    private val stepHistory = ArrayDeque<Pair<Long, Long>>()

    val totalSteps: Long
        get() = accumulatedSteps

    fun reset() {
        hasHardwareStepCounter = false
        baselineCounterValue = Double.NaN
        rebaselineOnNextCounterEvent = true
        accumulatedSteps = 0L
        lastStepEventTimestampMs = 0L
        smoothedCadenceSpm = 0.0
        lastCadenceEvalMs = 0L
        stepHistory.clear()
    }

    /**
     * Call when starting active recording or resuming from pause so steps taken before start
     * or while paused are excluded from the workout total.
     */
    fun markRebaselineOnNextReading() {
        rebaselineOnNextCounterEvent = true
        stepHistory.clear()
        lastStepEventTimestampMs = 0L
        smoothedCadenceSpm = 0.0
        lastCadenceEvalMs = 0L
    }

    /**
     * Records a cumulative hardware reading from `Sensor.TYPE_STEP_COUNTER`.
     * Only invoke while the workout is actively `TRACKING`.
     */
    fun recordHardwareStepCounter(cumulativeSinceReboot: Double, timestampMillis: Long) {
        if (!cumulativeSinceReboot.isFinite() || cumulativeSinceReboot < 0.0) return
        hasHardwareStepCounter = true

        if (rebaselineOnNextCounterEvent || baselineCounterValue.isNaN()) {
            baselineCounterValue = cumulativeSinceReboot
            rebaselineOnNextCounterEvent = false
            stepHistory.addLast(timestampMillis to accumulatedSteps)
            return
        }

        val deltaDouble = cumulativeSinceReboot - baselineCounterValue
        if (deltaDouble < 0.0) {
            // Sensor reset / reboot during session: re-anchor cleanly without losing accumulated steps
            baselineCounterValue = cumulativeSinceReboot
            return
        }

        val deltaSteps = deltaDouble.roundToLong()
        if (deltaSteps > 0L) {
            // Guard against implausible single-event jumps (> 500 steps in one hardware batch)
            val clampedDelta = deltaSteps.coerceAtMost(MAX_SINGLE_BATCH_STEPS)
            accumulatedSteps += clampedDelta
            baselineCounterValue = cumulativeSinceReboot
            lastStepEventTimestampMs = timestampMillis
            appendHistory(timestampMillis, accumulatedSteps)
        }
    }

    /**
     * Records a single step impulse from `Sensor.TYPE_STEP_DETECTOR`.
     * Ignored automatically if `TYPE_STEP_COUNTER` is already active on the device so steps
     * are never double-counted.
     */
    fun recordStepDetectorEvent(timestampMillis: Long) {
        if (hasHardwareStepCounter) return
        accumulatedSteps += 1L
        lastStepEventTimestampMs = timestampMillis
        appendHistory(timestampMillis, accumulatedSteps)
    }

    /**
     * Computes gently smoothed live cadence in steps per minute (SPM) at [nowMillis] over the
     * rolling window.
     */
    fun currentCadenceSpm(nowMillis: Long): Double {
        pruneHistory(nowMillis)
        if (lastStepEventTimestampMs <= 0L || (nowMillis - lastStepEventTimestampMs) > staleCadenceTimeoutMillis) {
            smoothedCadenceSpm = 0.0
            lastCadenceEvalMs = nowMillis
            return 0.0
        }
        val first = stepHistory.firstOrNull() ?: return 0.0
        val last = stepHistory.lastOrNull() ?: return 0.0
        val stepDelta = (last.second - first.second).coerceAtLeast(0L)
        if (stepDelta <= 0L) {
            smoothedCadenceSpm = 0.0
            lastCadenceEvalMs = nowMillis
            return 0.0
        }

        val elapsedMs = (nowMillis - first.first).coerceAtLeast(MIN_CADENCE_SPAN_MS)
        val rawSpm = (stepDelta.toDouble() / (elapsedMs.toDouble() / 60_000.0))
            .coerceIn(0.0, MAX_PLAUSIBLE_CADENCE_SPM)

        val dtSec = if (lastCadenceEvalMs > 0L && nowMillis > lastCadenceEvalMs) {
            ((nowMillis - lastCadenceEvalMs) / 1000.0).coerceIn(0.2, 10.0)
        } else {
            1.0
        }
        lastCadenceEvalMs = nowMillis

        smoothedCadenceSpm = if (smoothedCadenceSpm <= 1.0) {
            rawSpm
        } else {
            val alpha = (1.0 - exp(-dtSec / CADENCE_EMA_TAU_SECONDS)).coerceIn(0.14, 0.55)
            (alpha * rawSpm) + ((1.0 - alpha) * smoothedCadenceSpm)
        }
        return smoothedCadenceSpm.coerceIn(0.0, MAX_PLAUSIBLE_CADENCE_SPM)
    }

    fun averageCadenceSpm(activeDurationSeconds: Long): Double {
        if (accumulatedSteps <= 0L || activeDurationSeconds <= 0L) return 0.0
        return (accumulatedSteps.toDouble() / (activeDurationSeconds.toDouble() / 60.0))
            .coerceIn(0.0, MAX_PLAUSIBLE_CADENCE_SPM)
    }

    fun averageStrideLengthMeters(totalDistanceMeters: Double): Double {
        if (accumulatedSteps <= 0L || !totalDistanceMeters.isFinite() || totalDistanceMeters <= 0.0) {
            return 0.0
        }
        return (totalDistanceMeters / accumulatedSteps.toDouble()).coerceIn(0.2, 2.5)
    }

    private fun appendHistory(timestampMillis: Long, steps: Long) {
        if (stepHistory.isEmpty()) {
            // Seed anchor slightly earlier if this is the very first step after start/resume
            stepHistory.addLast((timestampMillis - 1_000L) to (steps - 1L).coerceAtLeast(0L))
        }
        stepHistory.addLast(timestampMillis to steps)
        pruneHistory(timestampMillis)
    }

    private fun pruneHistory(nowMillis: Long) {
        val cutoff = nowMillis - cadenceWindowMillis
        while (stepHistory.size > 2 && stepHistory.first().first < cutoff) {
            stepHistory.removeFirst()
        }
    }

    companion object {
        const val DEFAULT_CADENCE_WINDOW_MS = 15_000L
        const val DEFAULT_STALE_TIMEOUT_MS = 6_000L
        const val MIN_CADENCE_SPAN_MS = 3_000L
        const val MAX_SINGLE_BATCH_STEPS = 500L
        const val MAX_PLAUSIBLE_CADENCE_SPM = 240.0
        const val CADENCE_EMA_TAU_SECONDS = 3.5
    }
}
