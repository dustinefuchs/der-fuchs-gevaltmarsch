package com.example.derfuchsgewaltmarsch.core.calculations

import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.RuckSample
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class TimeIntervalMillis(
    val startEpochMillis: Long,
    val endEpochMillis: Long,
) {
    val durationMillis: Long
        get() = (endEpochMillis - startEpochMillis).coerceAtLeast(0L)
}

data class StepBucket(
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val stepCount: Long,
)

data class CadencePoint(
    val timestampEpochMillis: Long,
    val rateSpm: Double,
)

data class ActiveSegmentMetricSlice(
    val interval: TimeIntervalMillis,
    val value: Double,
)

/**
 * Pure JVM interval-subtraction and deduplication utilities that guarantee our Health Connect
 * `StepsRecord` and `StepsCadenceRecord` writes never overlap existing records written by other
 * apps (e.g., Wear OS / Samsung Health pedometer) or other workouts from this app.
 */
object HealthConnectOverlapResolver {

    const val MIN_UNCOVERED_SLICE_MS = 5_000L
    const val PAUSE_GAP_THRESHOLD_MS = 15_000L

    /**
     * Merges overlapping or adjacent [intervals] into sorted, disjoint intervals.
     */
    fun mergeIntervals(intervals: List<TimeIntervalMillis>): List<TimeIntervalMillis> {
        val valid = intervals
            .filter { it.endEpochMillis > it.startEpochMillis }
            .sortedBy { it.startEpochMillis }
        if (valid.isEmpty()) return emptyList()

        val merged = mutableListOf(valid.first())
        for (i in 1 until valid.size) {
            val current = valid[i]
            val prev = merged.last()
            if (current.startEpochMillis <= prev.endEpochMillis) {
                merged[merged.lastIndex] = TimeIntervalMillis(
                    startEpochMillis = prev.startEpochMillis,
                    endEpochMillis = max(prev.endEpochMillis, current.endEpochMillis),
                )
            } else {
                merged.add(current)
            }
        }
        return merged
    }

    /**
     * Subtracts [occupied] intervals from [candidate], returning only disjoint uncovered slices
     * whose duration is at least [minSliceMillis].
     */
    fun subtractIntervals(
        candidate: TimeIntervalMillis,
        occupied: List<TimeIntervalMillis>,
        minSliceMillis: Long = MIN_UNCOVERED_SLICE_MS,
    ): List<TimeIntervalMillis> {
        if (candidate.endEpochMillis <= candidate.startEpochMillis) return emptyList()
        val mergedOccupied = mergeIntervals(occupied)
        if (mergedOccupied.isEmpty()) {
            return if (candidate.durationMillis >= minSliceMillis) listOf(candidate) else emptyList()
        }

        val result = mutableListOf<TimeIntervalMillis>()
        var cursor = candidate.startEpochMillis

        for (occ in mergedOccupied) {
            if (occ.endEpochMillis <= cursor) continue
            if (occ.startEpochMillis >= candidate.endEpochMillis) break

            if (occ.startEpochMillis > cursor) {
                val slice = TimeIntervalMillis(cursor, min(occ.startEpochMillis, candidate.endEpochMillis))
                if (slice.durationMillis >= minSliceMillis) {
                    result.add(slice)
                }
            }
            cursor = max(cursor, occ.endEpochMillis)
            if (cursor >= candidate.endEpochMillis) break
        }

        if (cursor < candidate.endEpochMillis) {
            val tail = TimeIntervalMillis(cursor, candidate.endEpochMillis)
            if (tail.durationMillis >= minSliceMillis) {
                result.add(tail)
            }
        }
        return result
    }

    /**
     * Builds non-overlapping [StepBucket] slices for a workout's active step data after
     * subtracting every [occupiedIntervals] window already present in Health Connect.
     *
     * - When sample-level `stepsSoFar` progression exists, slices are computed directly from the
     *   exact step counts in each uncovered interval (and split across pause gaps > 15s).
     * - When only summary [totalSteps] is available, steps are proportionally allocated to
     *   uncovered slices by duration ratio.
     * - Returns an empty list if 100% of the workout window is already covered by existing records.
     */
    fun buildNonOverlappingStepBuckets(
        workoutStartMs: Long,
        workoutEndMs: Long,
        totalSteps: Long,
        samples: List<RuckSample>,
        occupiedIntervals: List<TimeIntervalMillis>,
    ): List<StepBucket> {
        if (workoutEndMs <= workoutStartMs || totalSteps <= 0L) return emptyList()

        val sortedSamples = samples
            .filter { it.timestampEpochMillis in workoutStartMs..workoutEndMs }
            .sortedBy { it.timestampEpochMillis }

        val hasSampleSteps = sortedSamples.any { it.stepsSoFar > 0L }

        // Split workout into active (non-paused) intervals so pauses don't create false step spans
        val activeSegments = buildActiveSegments(workoutStartMs, workoutEndMs, sortedSamples)
        val mergedOccupied = mergeIntervals(occupiedIntervals)

        val uncoveredSlices = activeSegments.flatMap { segment ->
            subtractIntervals(segment, mergedOccupied, MIN_UNCOVERED_SLICE_MS)
        }
        if (uncoveredSlices.isEmpty()) return emptyList()

        val buckets = mutableListOf<StepBucket>()
        if (hasSampleSteps) {
            for (slice in uncoveredSlices) {
                val stepsAtStart = interpolateStepsAt(sortedSamples, slice.startEpochMillis)
                val stepsAtEnd = interpolateStepsAt(sortedSamples, slice.endEpochMillis)
                val sliceSteps = (stepsAtEnd - stepsAtStart).roundToLong().coerceAtLeast(0L)
                if (sliceSteps > 0L) {
                    buckets.add(
                        StepBucket(
                            startEpochMillis = slice.startEpochMillis,
                            endEpochMillis = slice.endEpochMillis,
                            stepCount = sliceSteps,
                        ),
                    )
                }
            }
        } else {
            val totalActiveMs = activeSegments.sumOf { it.durationMillis }.coerceAtLeast(1L)
            for (slice in uncoveredSlices) {
                val fraction = (slice.durationMillis.toDouble() / totalActiveMs.toDouble()).coerceIn(0.0, 1.0)
                val sliceSteps = (totalSteps * fraction).roundToLong().coerceAtLeast(0L)
                if (sliceSteps > 0L) {
                    buckets.add(
                        StepBucket(
                            startEpochMillis = slice.startEpochMillis,
                            endEpochMillis = slice.endEpochMillis,
                            stepCount = sliceSteps,
                        ),
                    )
                }
            }
        }
        return buckets
    }

    /**
     * Filters cadence samples to strictly monotonic, deduplicated timestamps that fall inside
     * `[workoutStartMs, workoutEndMs]` and do NOT overlap any [occupiedIntervals] already present
     * in Health Connect.
     */
    fun buildNonOverlappingCadencePoints(
        workoutStartMs: Long,
        workoutEndMs: Long,
        samples: List<RuckSample>,
        occupiedIntervals: List<TimeIntervalMillis>,
    ): List<CadencePoint> {
        if (workoutEndMs <= workoutStartMs) return emptyList()
        val mergedOccupied = mergeIntervals(occupiedIntervals)

        val result = mutableListOf<CadencePoint>()
        var lastTs = Long.MIN_VALUE

        val sorted = samples
            .filter {
                it.timestampEpochMillis in workoutStartMs..workoutEndMs &&
                    it.cadenceSpm.isFinite() &&
                    it.cadenceSpm > 0.0
            }
            .sortedBy { it.timestampEpochMillis }

        for (sample in sorted) {
            val ts = sample.timestampEpochMillis
            if (ts <= lastTs) continue
            val isCovered = mergedOccupied.any { ts in it.startEpochMillis until it.endEpochMillis }
            if (isCovered) continue
            lastTs = ts
            result.add(
                CadencePoint(
                    timestampEpochMillis = ts,
                    rateSpm = sample.cadenceSpm.coerceIn(1.0, StepCadenceTracker.MAX_PLAUSIBLE_CADENCE_SPM),
                ),
            )
        }
        return result
    }

    /**
     * Detects active (non-paused) intervals inside `[workoutStartMs, workoutEndMs]` from explicit
     * [MetricKeys.SEGMENT_BREAK] flags or sample timestamp gaps exceeding [PAUSE_GAP_THRESHOLD_MS].
     * Also trims trailing dead pause time if the workout was stopped while paused.
     */
    fun buildActiveSegments(
        workoutStartMs: Long,
        workoutEndMs: Long,
        sortedSamples: List<RuckSample>,
    ): List<TimeIntervalMillis> {
        if (workoutEndMs <= workoutStartMs) return emptyList()
        if (sortedSamples.size < 2) {
            return listOf(TimeIntervalMillis(workoutStartMs, workoutEndMs))
        }

        val segments = mutableListOf<TimeIntervalMillis>()
        var segStart = workoutStartMs
        var prevTs = sortedSamples.first().timestampEpochMillis.coerceIn(workoutStartMs, workoutEndMs)

        for (i in 1 until sortedSamples.size) {
            val sample = sortedSamples[i]
            val ts = sample.timestampEpochMillis.coerceIn(workoutStartMs, workoutEndMs)
            val hasExplicitBreak = (sample.extraMetrics?.get(MetricKeys.SEGMENT_BREAK) ?: 0.0) >= 0.5
            if (hasExplicitBreak || ts - prevTs > PAUSE_GAP_THRESHOLD_MS) {
                if (prevTs > segStart) {
                    segments.add(TimeIntervalMillis(segStart, prevTs))
                }
                segStart = ts
            }
            prevTs = ts
        }

        val finalEnd = if (workoutEndMs - prevTs > PAUSE_GAP_THRESHOLD_MS && prevTs > segStart) {
            prevTs
        } else {
            workoutEndMs
        }
        if (finalEnd > segStart) {
            segments.add(TimeIntervalMillis(segStart, finalEnd))
        }
        return segments.ifEmpty { listOf(TimeIntervalMillis(workoutStartMs, workoutEndMs)) }
    }

    /**
     * Allocates a workout's cumulative scalar metric (e.g., distance, elevation gain, total/active
     * calories) across [activeSegments] so that Health Connect interval records never span across
     * paused windows (preventing conflicts with Samsung Health and background trackers) while the
     * sum across all emitted slices equals [totalValue].
     */
    fun allocateMetricAcrossActiveSegments(
        activeSegments: List<TimeIntervalMillis>,
        totalValue: Double,
        sortedSamples: List<RuckSample>,
        cumulativeExtractor: ((RuckSample) -> Double)? = null,
    ): List<ActiveSegmentMetricSlice> {
        if (activeSegments.isEmpty() || !totalValue.isFinite() || totalValue <= 0.0) {
            return emptyList()
        }
        val validSegments = activeSegments.filter { it.durationMillis > 0L }
        if (validSegments.isEmpty()) return emptyList()
        if (validSegments.size == 1) {
            return listOf(ActiveSegmentMetricSlice(validSegments.first(), totalValue))
        }

        val rawWeights: List<Double> = if (cumulativeExtractor != null && sortedSamples.size >= 2) {
            val deltas = validSegments.map { seg ->
                val startVal = interpolateMetricAt(sortedSamples, seg.startEpochMillis, cumulativeExtractor)
                val endVal = interpolateMetricAt(sortedSamples, seg.endEpochMillis, cumulativeExtractor)
                (endVal - startVal).coerceAtLeast(0.0)
            }
            if (deltas.sum() > 1e-6) deltas else validSegments.map { it.durationMillis.toDouble() }
        } else {
            validSegments.map { it.durationMillis.toDouble() }
        }

        val weightSum = rawWeights.sum()
        if (weightSum <= 0.0) return emptyList()

        return validSegments.zip(rawWeights).mapNotNull { (seg, weight) ->
            val allocated = totalValue * (weight / weightSum)
            if (allocated > 0.0 && allocated.isFinite()) {
                ActiveSegmentMetricSlice(interval = seg, value = allocated)
            } else {
                null
            }
        }
    }

    private fun interpolateMetricAt(
        sortedSamples: List<RuckSample>,
        targetMs: Long,
        extractor: (RuckSample) -> Double,
    ): Double {
        if (sortedSamples.isEmpty()) return 0.0
        if (targetMs <= sortedSamples.first().timestampEpochMillis) {
            return extractor(sortedSamples.first()).takeIf { it.isFinite() } ?: 0.0
        }
        if (targetMs >= sortedSamples.last().timestampEpochMillis) {
            return extractor(sortedSamples.last()).takeIf { it.isFinite() } ?: 0.0
        }
        for (i in 1 until sortedSamples.size) {
            val a = sortedSamples[i - 1]
            val b = sortedSamples[i]
            if (targetMs <= b.timestampEpochMillis) {
                val va = extractor(a).takeIf { it.isFinite() } ?: 0.0
                val vb = extractor(b).takeIf { it.isFinite() } ?: 0.0
                val span = (b.timestampEpochMillis - a.timestampEpochMillis).coerceAtLeast(1L)
                val frac = ((targetMs - a.timestampEpochMillis).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
                return va + frac * (vb - va)
            }
        }
        return extractor(sortedSamples.last()).takeIf { it.isFinite() } ?: 0.0
    }

    private fun interpolateStepsAt(sortedSamples: List<RuckSample>, targetMs: Long): Double {
        return interpolateMetricAt(sortedSamples, targetMs) { it.stepsSoFar.toDouble() }
    }
}
