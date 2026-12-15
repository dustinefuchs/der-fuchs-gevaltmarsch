package com.example.derfuchsgevaltmarsch.core.models

import com.example.derfuchsgevaltmarsch.core.platform.randomUuidString
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Snapshot of body composition & anthropometric measurements imported from Health Connect
 * (or logged manually) for tracking over time alongside ruck performance metrics.
 *
 * Units are stored in canonical SI/percentage form:
 * - [heightCm]: centimeters (cm)
 * - [weightKg]: kilograms (kg)
 * - [bodyFatPercent]: percentage (0.0 .. 100.0)
 * - [leanBodyMassKg]: lean/muscle mass in kilograms (kg), as stored in Health Connect's LeanBodyMassRecord
 * - [muscleMassPercent]: muscle / lean mass percentage of total body weight (0.0 .. 100.0)
 */
@Serializable
data class BodyCompositionSample(
    val id: String = randomUuidString(),
    val timestampEpochMillis: Long,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val leanBodyMassKg: Double? = null,
    val muscleMassPercent: Double? = null,
    val source: String = SOURCE_HEALTH_CONNECT,
) {
    /**
     * Returns the muscle mass percentage if stored directly, or derives it from
     * [leanBodyMassKg] / [weightKg] * 100 when both are positive.
     */
    fun effectiveMuscleMassPercent(): Double? {
        val direct = muscleMassPercent?.takeIf { it > 0.0 && it <= 100.0 }
        if (direct != null) return direct
        val lean = leanBodyMassKg?.takeIf { it > 0.0 } ?: return null
        val weight = weightKg?.takeIf { it > 0.0 } ?: return null
        return ((lean / weight) * 100.0).coerceIn(0.0, 100.0)
    }

    fun hasAnyProgressionMetric(): Boolean {
        return (weightKg != null && weightKg > 0.0) ||
            (bodyFatPercent != null && bodyFatPercent > 0.0) ||
            effectiveMuscleMassPercent() != null
    }

    companion object {
        const val SOURCE_HEALTH_CONNECT = "health_connect"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_TEST = "test"
    }
}

/**
 * Raw timestamped scalar reading from Health Connect before merging into cohesive weigh-ins.
 */
data class TimestampedValue(
    val timestampEpochMillis: Long,
    val value: Double,
)

/**
 * Pure JVM helper that merges separate Health Connect instantaneous records (Height, Weight,
 * Body Fat %, and Lean Body Mass) taken around the same weigh-in into unified
 * [BodyCompositionSample] snapshots with deterministic IDs and derived muscle mass %.
 */
object BodyCompositionMerger {

    private const val DEFAULT_BUCKET_WINDOW_MILLIS = 15L * 60L * 1000L // 15 minutes
    private const val NEAREST_WEIGHT_MAX_DELTA_MILLIS = 7L * 24L * 60L * 60L * 1000L // 7 days

    fun mergeMeasurements(
        heightsCm: List<TimestampedValue>,
        weightsKg: List<TimestampedValue>,
        bodyFatPercents: List<TimestampedValue>,
        leanBodyMassesKg: List<TimestampedValue>,
        fallbackWeightKg: Double? = null,
        bucketWindowMillis: Long = DEFAULT_BUCKET_WINDOW_MILLIS,
        source: String = BodyCompositionSample.SOURCE_HEALTH_CONNECT,
    ): List<BodyCompositionSample> {
        val validHeights = heightsCm.filter { it.value > 0.0 }.sortedBy { it.timestampEpochMillis }
        val validWeights = weightsKg.filter { it.value > 0.0 }.sortedBy { it.timestampEpochMillis }
        val validBodyFat = bodyFatPercents.filter { it.value > 0.0 && it.value <= 100.0 }.sortedBy { it.timestampEpochMillis }
        val validLeanMass = leanBodyMassesKg.filter { it.value > 0.0 }.sortedBy { it.timestampEpochMillis }

        if (validHeights.isEmpty() && validWeights.isEmpty() && validBodyFat.isEmpty() && validLeanMass.isEmpty()) {
            return emptyList()
        }

        val safeWindow = bucketWindowMillis.coerceAtLeast(1L)

        class MutableBucket(
            var timestampEpochMillis: Long,
            var heightCm: Double? = null,
            var weightKg: Double? = null,
            var bodyFatPercent: Double? = null,
            var leanBodyMassKg: Double? = null,
        )

        val buckets = linkedMapOf<Long, MutableBucket>()

        fun bucketFor(ts: Long): MutableBucket {
            val key = ts / safeWindow
            return buckets.getOrPut(key) { MutableBucket(timestampEpochMillis = ts) }.also {
                if (ts > it.timestampEpochMillis) it.timestampEpochMillis = ts
            }
        }

        validHeights.forEach { r -> bucketFor(r.timestampEpochMillis).heightCm = r.value }
        validWeights.forEach { r -> bucketFor(r.timestampEpochMillis).weightKg = r.value }
        validBodyFat.forEach { r -> bucketFor(r.timestampEpochMillis).bodyFatPercent = r.value }
        validLeanMass.forEach { r -> bucketFor(r.timestampEpochMillis).leanBodyMassKg = r.value }

        fun nearestWeightFor(ts: Long): Double? {
            if (validWeights.isEmpty()) return fallbackWeightKg?.takeIf { it > 0.0 }
            val nearest = validWeights.minByOrNull { abs(it.timestampEpochMillis - ts) }
            return if (nearest != null && abs(nearest.timestampEpochMillis - ts) <= NEAREST_WEIGHT_MAX_DELTA_MILLIS) {
                nearest.value
            } else {
                fallbackWeightKg?.takeIf { it > 0.0 } ?: validWeights.last().value
            }
        }

        return buckets.entries
            .sortedBy { it.value.timestampEpochMillis }
            .map { (bucketKey, bucket) ->
                val resolvedWeightForRatio = bucket.weightKg ?: nearestWeightFor(bucket.timestampEpochMillis)
                val musclePct = if (bucket.leanBodyMassKg != null && resolvedWeightForRatio != null && resolvedWeightForRatio > 0.0) {
                    ((bucket.leanBodyMassKg!! / resolvedWeightForRatio) * 100.0).coerceIn(0.0, 100.0)
                } else {
                    null
                }

                BodyCompositionSample(
                    id = "${source}_bc_$bucketKey",
                    timestampEpochMillis = bucket.timestampEpochMillis,
                    heightCm = bucket.heightCm,
                    weightKg = bucket.weightKg,
                    bodyFatPercent = bucket.bodyFatPercent,
                    leanBodyMassKg = bucket.leanBodyMassKg,
                    muscleMassPercent = musclePct,
                    source = source,
                )
            }
    }
}
