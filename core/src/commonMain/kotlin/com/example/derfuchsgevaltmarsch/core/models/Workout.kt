package com.example.derfuchsgevaltmarsch.core.models

import com.example.derfuchsgevaltmarsch.core.platform.randomUuidString
import kotlinx.serialization.Serializable

@Serializable
data class Workout(
    val id: String = randomUuidString(),
    val startTimeEpochMillis: Long,
    val endTimeEpochMillis: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val totalElevationGainMeters: Double,
    val caloriesPandolf: Double,
    val caloriesHeartRate: Double,
    val packWeightKg: Double,
    val bodyWeightKg: Double,
    val avgPaceSecPerKm: Double,
    val avgPaceSecPerMile: Double,
    val avgHeartRate: Int,
    val maxHeartRate: Int,
    val sweatLossMl: Double = 0.0,
    val recoveryTimeHours: Double = 0.0,
    val estimatedVo2Max: Double = 0.0,
    val terrain: TerrainType = TerrainType.DEFAULT,
    val samples: List<RuckSample> = emptyList(),
    val splits: List<MileSplit> = emptyList(),
    val totalSteps: Long = 0L,
    val avgCadenceSpm: Double = 0.0,
    val avgStrideLengthMeters: Double = 0.0,
    /**
     * Forward-compatible extensible workout metric envelope keyed by [MetricKeys].
     * Always accessed via [extraMetric] or after [normalized] so legacy Gson payloads
     * missing this field never trigger NullPointerExceptions.
     */
    val extraMetrics: Map<String, Double> = emptyMap(),
) {
    /**
     * Returns the finite value stored for [key] in [extraMetrics], or `null` if absent.
     */
    fun extraMetric(key: String): Double? {
        @Suppress("USELESS_ELVIS")
        val map: Map<String, Double> = extraMetrics ?: return null
        return map[key]?.takeIf { it.isFinite() }
    }

    /**
     * Returns a copy of this workout with [key] -> [value] added to [extraMetrics] (ignored if non-finite).
     */
    fun withExtraMetric(key: String, value: Double): Workout {
        if (key.isBlank() || !value.isFinite()) return this
        val merged = MetricKeys.sanitize(extraMetrics).toMutableMap()
        merged[key] = value
        return copy(extraMetrics = merged)
    }

    /**
     * Effective total steps, falling back to the final sample's cumulative count if the
     * summary field was not populated.
     */
    fun effectiveTotalSteps(): Long {
        if (totalSteps > 0L) return totalSteps
        @Suppress("USELESS_ELVIS")
        val safeSamples = samples ?: emptyList()
        return safeSamples.lastOrNull()?.stepsSoFar?.coerceAtLeast(0L) ?: 0L
    }

    /**
     * Effective average cadence in steps per minute (SPM), derived from steps and active
     * duration when not explicitly stored.
     */
    fun effectiveAvgCadenceSpm(): Double {
        if (avgCadenceSpm.isFinite() && avgCadenceSpm > 0.0) return avgCadenceSpm
        val steps = effectiveTotalSteps()
        return if (steps > 0L && durationSeconds > 0L) {
            steps.toDouble() / (durationSeconds.toDouble() / 60.0)
        } else {
            0.0
        }
    }

    /**
     * Effective average stride length in meters (`distanceMeters / totalSteps`), derived on
     * demand if not explicitly stored.
     */
    fun effectiveAvgStrideLengthMeters(): Double {
        if (avgStrideLengthMeters.isFinite() && avgStrideLengthMeters > 0.0) return avgStrideLengthMeters
        val steps = effectiveTotalSteps()
        return if (steps > 0L && distanceMeters > 0.0) {
            (distanceMeters / steps.toDouble()).coerceIn(0.2, 2.5)
        } else {
            0.0
        }
    }

    /**
     * Sanitizes any fields that legacy Gson deserialization may have left null or non-finite.
     */
    fun normalized(): Workout {
        @Suppress("USELESS_ELVIS")
        val rawId: String = id ?: ""
        val safeId = rawId.takeIf { it.isNotBlank() } ?: randomUuidString()
        @Suppress("USELESS_ELVIS")
        val safeTerrain = terrain ?: TerrainType.DEFAULT
        @Suppress("USELESS_ELVIS")
        val safeSamples = (samples ?: emptyList()).map { it.normalized() }
        @Suppress("USELESS_ELVIS")
        val safeSplits = splits ?: emptyList()
        val safeExtra = MetricKeys.sanitize(extraMetrics)
        val safeSteps = totalSteps.coerceAtLeast(0L).let {
            if (it > 0L) it else (safeSamples.lastOrNull()?.stepsSoFar?.coerceAtLeast(0L) ?: 0L)
        }
        val safeCadence = if (avgCadenceSpm.isFinite() && avgCadenceSpm > 0.0) {
            avgCadenceSpm
        } else if (safeSteps > 0L && durationSeconds > 0L) {
            safeSteps.toDouble() / (durationSeconds.toDouble() / 60.0)
        } else {
            0.0
        }
        val safeStride = if (avgStrideLengthMeters.isFinite() && avgStrideLengthMeters > 0.0) {
            avgStrideLengthMeters
        } else if (safeSteps > 0L && distanceMeters > 0.0) {
            (distanceMeters / safeSteps.toDouble()).coerceIn(0.2, 2.5)
        } else {
            0.0
        }
        return copy(
            id = safeId,
            terrain = safeTerrain,
            samples = safeSamples,
            splits = safeSplits,
            totalSteps = safeSteps,
            avgCadenceSpm = safeCadence,
            avgStrideLengthMeters = safeStride,
            extraMetrics = safeExtra,
        )
    }
}
