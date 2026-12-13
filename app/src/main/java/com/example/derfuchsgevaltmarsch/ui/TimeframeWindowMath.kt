package com.example.derfuchsgevaltmarsch.ui

import com.example.derfuchsgevaltmarsch.core.models.RuckSample

/**
 * Immutable normalized `[startFraction, endFraction]` range (`0f..1f`) representing
 * the active visible slice of a workout's elapsed timeline.
 */
data class TimeframeWindowRange(
    val startFraction: Float = 0f,
    val endFraction: Float = 1f,
) {
    val spanFraction: Float
        get() = (endFraction - startFraction).coerceAtLeast(0f)

    val isTruncated: Boolean
        get() = startFraction > 0.001f || endFraction < 0.999f

    companion object {
        val FULL = TimeframeWindowRange(0f, 1f)
    }
}

/**
 * Resolved sample indices and summary telemetry for a [TimeframeWindowRange] applied to a
 * concrete list of [RuckSample]s.
 */
data class ResolvedTimeframeWindow(
    val startFraction: Float,
    val endFraction: Float,
    val startIndex: Int,
    val endIndex: Int,
    val isTruncated: Boolean,
    val windowStartSec: Long,
    val windowEndSec: Long,
    val totalDurationSec: Long,
    val windowDistanceMeters: Double,
    val windowElevationGainMeters: Double,
) {
    val windowDurationSec: Long
        get() = (windowEndSec - windowStartSec).coerceAtLeast(0L)
}

/**
 * Pure interaction and slice math for the Workout Details Sliding Timeframe Box so
 * left/right trimming, center-box sliding, discrete cursor mapping, and window telemetry
 * are deterministic and unit-testable.
 */
object TimeframeWindowMath {
    const val MIN_WINDOW_SPAN: Float = 0.04f

    fun normalize(
        range: TimeframeWindowRange,
        minSpan: Float = MIN_WINDOW_SPAN,
    ): TimeframeWindowRange {
        val safeMinSpan = minSpan.coerceIn(0.01f, 1f)
        var start = range.startFraction.coerceIn(0f, 1f)
        var end = range.endFraction.coerceIn(0f, 1f)
        if (end < start) {
            val mid = (start + end) / 2f
            start = (mid - safeMinSpan / 2f).coerceIn(0f, 1f - safeMinSpan)
            end = (start + safeMinSpan).coerceAtMost(1f)
        } else if (end - start < safeMinSpan) {
            val deficit = safeMinSpan - (end - start)
            start = (start - deficit / 2f).coerceIn(0f, 1f - safeMinSpan)
            end = (start + safeMinSpan).coerceAtMost(1f)
        }
        return TimeframeWindowRange(start, end)
    }

    fun applyLeftHandleDrag(
        current: TimeframeWindowRange,
        deltaFraction: Float,
        minSpan: Float = MIN_WINDOW_SPAN,
    ): TimeframeWindowRange {
        val norm = normalize(current, minSpan)
        val safeMinSpan = minSpan.coerceIn(0.01f, 1f)
        val maxStart = (norm.endFraction - safeMinSpan).coerceAtLeast(0f)
        val nextStart = (norm.startFraction + deltaFraction).coerceIn(0f, maxStart)
        return TimeframeWindowRange(nextStart, norm.endFraction)
    }

    fun applyRightHandleDrag(
        current: TimeframeWindowRange,
        deltaFraction: Float,
        minSpan: Float = MIN_WINDOW_SPAN,
    ): TimeframeWindowRange {
        val norm = normalize(current, minSpan)
        val safeMinSpan = minSpan.coerceIn(0.01f, 1f)
        val minEnd = (norm.startFraction + safeMinSpan).coerceAtMost(1f)
        val nextEnd = (norm.endFraction + deltaFraction).coerceIn(minEnd, 1f)
        return TimeframeWindowRange(norm.startFraction, nextEnd)
    }

    fun applySlideDrag(
        current: TimeframeWindowRange,
        deltaFraction: Float,
        minSpan: Float = MIN_WINDOW_SPAN,
    ): TimeframeWindowRange {
        val norm = normalize(current, minSpan)
        val span = norm.spanFraction.coerceIn(minSpan.coerceIn(0.01f, 1f), 1f)
        val maxStart = (1f - span).coerceAtLeast(0f)
        val nextStart = (norm.startFraction + deltaFraction).coerceIn(0f, maxStart)
        val nextEnd = (nextStart + span).coerceAtMost(1f)
        return TimeframeWindowRange(nextStart, nextEnd)
    }

    fun centerWindowAt(
        current: TimeframeWindowRange,
        targetCenterFraction: Float,
        minSpan: Float = MIN_WINDOW_SPAN,
    ): TimeframeWindowRange {
        val norm = normalize(current, minSpan)
        val span = norm.spanFraction.coerceIn(minSpan.coerceIn(0.01f, 1f), 1f)
        val maxStart = (1f - span).coerceAtLeast(0f)
        val nextStart = (targetCenterFraction.coerceIn(0f, 1f) - span / 2f).coerceIn(0f, maxStart)
        val nextEnd = (nextStart + span).coerceAtMost(1f)
        return TimeframeWindowRange(nextStart, nextEnd)
    }

    fun resolveGlobalFraction(
        range: TimeframeWindowRange,
        discreteSliderPosition: Float,
    ): Float {
        val norm = normalize(range)
        val pos = discreteSliderPosition.coerceIn(0f, 1f)
        return (norm.startFraction + pos * norm.spanFraction).coerceIn(0f, 1f)
    }

    fun resolveWindow(
        samples: List<RuckSample>,
        range: TimeframeWindowRange,
    ): ResolvedTimeframeWindow {
        val norm = normalize(range)
        if (samples.isEmpty()) {
            return ResolvedTimeframeWindow(
                startFraction = 0f,
                endFraction = 1f,
                startIndex = 0,
                endIndex = 0,
                isTruncated = false,
                windowStartSec = 0L,
                windowEndSec = 0L,
                totalDurationSec = 0L,
                windowDistanceMeters = 0.0,
                windowElevationGainMeters = 0.0,
            )
        }
        if (samples.size == 1) {
            return ResolvedTimeframeWindow(
                startFraction = 0f,
                endFraction = 1f,
                startIndex = 0,
                endIndex = 0,
                isTruncated = false,
                windowStartSec = 0L,
                windowEndSec = 0L,
                totalDurationSec = 0L,
                windowDistanceMeters = 0.0,
                windowElevationGainMeters = 0.0,
            )
        }

        val lastIdx = samples.lastIndex
        var startIdx = if (norm.startFraction <= 0.001f) {
            0
        } else {
            findSampleIndexForTimeFraction(samples, norm.startFraction)
        }
        var endIdx = if (norm.endFraction >= 0.999f) {
            lastIdx
        } else {
            findSampleIndexForTimeFraction(samples, norm.endFraction)
        }

        // Guarantee at least 2 samples inside the active window so profiles & map remain valid
        if (endIdx <= startIdx) {
            if (startIdx < lastIdx) {
                endIdx = startIdx + 1
            } else {
                startIdx = (lastIdx - 1).coerceAtLeast(0)
                endIdx = lastIdx
            }
        }

        val workoutStartTs = samples.first().timestampEpochMillis
        val workoutEndTs = samples.last().timestampEpochMillis
        val totalDurationSec = ((workoutEndTs - workoutStartTs) / 1000L).coerceAtLeast(0L)
        val windowStartSec = ((samples[startIdx].timestampEpochMillis - workoutStartTs) / 1000L).coerceAtLeast(0L)
        val windowEndSec = ((samples[endIdx].timestampEpochMillis - workoutStartTs) / 1000L).coerceAtLeast(windowStartSec)

        val windowDistanceMeters = (samples[endIdx].distanceSoFarMeters - samples[startIdx].distanceSoFarMeters)
            .takeIf { it.isFinite() }
            ?.coerceAtLeast(0.0)
            ?: 0.0

        var elevGain = 0.0
        for (i in (startIdx + 1)..endIdx) {
            val prev = samples[i - 1].elevationMeters
            val curr = samples[i].elevationMeters
            if (prev.isFinite() && curr.isFinite() && curr > prev) {
                elevGain += (curr - prev)
            }
        }

        return ResolvedTimeframeWindow(
            startFraction = norm.startFraction,
            endFraction = norm.endFraction,
            startIndex = startIdx,
            endIndex = endIdx,
            isTruncated = norm.isTruncated && (startIdx > 0 || endIdx < lastIdx),
            windowStartSec = windowStartSec,
            windowEndSec = windowEndSec,
            totalDurationSec = totalDurationSec,
            windowDistanceMeters = windowDistanceMeters,
            windowElevationGainMeters = elevGain,
        )
    }

    fun resolveSampleIndexInWindow(
        samples: List<RuckSample>,
        resolvedWindow: ResolvedTimeframeWindow,
        discreteSliderPosition: Float,
    ): Int {
        if (samples.size <= 1) return 0
        val globalFraction = resolveGlobalFraction(
            range = TimeframeWindowRange(resolvedWindow.startFraction, resolvedWindow.endFraction),
            discreteSliderPosition = discreteSliderPosition,
        )
        return findSampleIndexForTimeFraction(samples, globalFraction)
            .coerceIn(resolvedWindow.startIndex, resolvedWindow.endIndex)
    }

    fun formatBarLabel(
        resolved: ResolvedTimeframeWindow,
        formattedDistance: String,
        formatClock: (Long) -> String,
    ): String = if (resolved.isTruncated) {
        "${formatClock(resolved.windowStartSec)}–${formatClock(resolved.windowEndSec)} • $formattedDistance"
    } else {
        "FULL (${formatClock(resolved.totalDurationSec)}) • $formattedDistance"
    }

    /**
     * A single graduation tick positioned at [fraction] (`0f..1f`) along the timeframe cropper scales.
     * Major ticks carry a compact formatted [label] (e.g., `"10m"`, `"1h30"`, `"1mi"`, `"2km"`).
     */
    data class RulerTick(
        val fraction: Float,
        val isMajor: Boolean,
        val label: String? = null,
    )

    /**
     * Formats an elapsed-time reference point for the external Time Scale (e.g., `30s`, `10m`, `1h`, `1h30`).
     */
    fun formatTimeTickLabel(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        return when {
            s < 60L -> "${s}s"
            s < 3_600L -> {
                val mins = s / 60L
                val remSec = s % 60L
                if (remSec == 0L) "${mins}m" else "${mins}m${remSec}s"
            }
            else -> {
                val hours = s / 3_600L
                val remMins = (s % 3_600L) / 60L
                if (remMins == 0L) "${hours}h" else "${hours}h$remMins"
            }
        }
    }

    /**
     * Formats a cumulative-distance reference point for the external Distance Scale
     * (e.g., `0.5mi`, `1mi`, `2km`, `5km`).
     */
    fun formatDistanceTickLabel(unitValue: Double, unitSuffix: String): String {
        val roundedInt = kotlin.math.round(unitValue)
        val numText = if (kotlin.math.abs(unitValue - roundedInt) < 1e-4) {
            roundedInt.toLong().toString()
        } else {
            val roundedTenth = kotlin.math.round(unitValue * 10.0) / 10.0
            if (kotlin.math.abs(roundedTenth - kotlin.math.round(roundedTenth)) < 1e-4) {
                kotlin.math.round(roundedTenth).toLong().toString()
            } else {
                String.format(java.util.Locale.US, "%.1f", roundedTenth)
            }
        }
        return "$numText$unitSuffix"
    }

    /**
     * Computes clean elapsed-time ruler ticks along the external bottom Time Scale of the timeframe cropper.
     */
    fun computeTimeLineTicks(totalDurationSec: Long): List<RulerTick> {
        if (totalDurationSec < 45L) return emptyList()
        val (majorSec, minorSec) = when {
            totalDurationSec <= 300L -> 60L to 30L
            totalDurationSec <= 1_200L -> 300L to 60L
            totalDurationSec <= 3_600L -> 600L to 300L
            totalDurationSec <= 7_200L -> 900L to 300L
            totalDurationSec <= 14_400L -> 1_800L to 600L
            else -> 3_600L to 900L
        }
        val ticks = mutableListOf<RulerTick>()
        var t = minorSec
        while (t < totalDurationSec) {
            val frac = (t.toFloat() / totalDurationSec.toFloat()).coerceIn(0f, 1f)
            if (frac in 0.02f..0.98f) {
                val isMajor = (t % majorSec) == 0L
                ticks.add(
                    RulerTick(
                        fraction = frac,
                        isMajor = isMajor,
                        label = if (isMajor) formatTimeTickLabel(t) else null,
                    ),
                )
            }
            t += minorSec
        }
        return ticks
    }

    /**
     * Computes mile/km milestone ticks placed at the exact elapsed-time fraction where the rucker
     * crossed each distance increment, driving the external top Distance Scale of the timeframe cropper.
     */
    fun computeDistanceBarTicks(
        samples: List<RuckSample>,
        unitMeters: Double,
        unitSuffix: String = "",
    ): List<RulerTick> {
        if (samples.size < 2 || unitMeters <= 0.0) return emptyList()
        val startTs = samples.first().timestampEpochMillis
        val endTs = samples.last().timestampEpochMillis
        val durationMs = (endTs - startTs).toDouble()
        if (durationMs <= 0.0) return emptyList()

        val startDist = samples.first().distanceSoFarMeters.takeIf { it.isFinite() } ?: 0.0
        val endDist = samples.last().distanceSoFarMeters.takeIf { it.isFinite() } ?: startDist
        val totalDist = (endDist - startDist).coerceAtLeast(0.0)
        if (totalDist < unitMeters * 0.25) return emptyList()

        val totalUnits = totalDist / unitMeters
        val (majorUnits, minorUnits) = when {
            totalUnits <= 1.5 -> 0.5 to 0.25
            totalUnits <= 6.0 -> 1.0 to 0.5
            totalUnits <= 15.0 -> 2.0 to 1.0
            totalUnits <= 35.0 -> 5.0 to 1.0
            else -> 10.0 to 5.0
        }
        val majorEvery = kotlin.math.max(1, kotlin.math.round(majorUnits / minorUnits).toInt())

        val ticks = mutableListOf<RulerTick>()
        var stepIndex = 1
        var sampleIdx = 1
        while (true) {
            val unitValue = stepIndex * minorUnits
            val targetRelDist = unitValue * unitMeters
            if (targetRelDist >= totalDist - 1.0) break

            while (sampleIdx < samples.size) {
                val currRel = ((samples[sampleIdx].distanceSoFarMeters.takeIf { it.isFinite() } ?: startDist) - startDist)
                    .coerceAtLeast(0.0)
                if (currRel >= targetRelDist) break
                sampleIdx++
            }
            if (sampleIdx >= samples.size) break

            val prev = samples[sampleIdx - 1]
            val curr = samples[sampleIdx]
            val prevRel = ((prev.distanceSoFarMeters.takeIf { it.isFinite() } ?: startDist) - startDist)
                .coerceAtLeast(0.0)
            val currRel = ((curr.distanceSoFarMeters.takeIf { it.isFinite() } ?: startDist) - startDist)
                .coerceAtLeast(prevRel)
            val segDist = (currRel - prevRel).coerceAtLeast(1e-6)
            val interp = ((targetRelDist - prevRel) / segDist).coerceIn(0.0, 1.0)
            val crossedTs = prev.timestampEpochMillis +
                ((curr.timestampEpochMillis - prev.timestampEpochMillis) * interp)
            val frac = ((crossedTs - startTs) / durationMs).toFloat().coerceIn(0f, 1f)
            if (frac in 0.02f..0.98f) {
                val isMajor = (stepIndex % majorEvery) == 0
                ticks.add(
                    RulerTick(
                        fraction = frac,
                        isMajor = isMajor,
                        label = if (isMajor) formatDistanceTickLabel(unitValue, unitSuffix) else null,
                    ),
                )
            }
            stepIndex++
        }
        return ticks
    }
}
