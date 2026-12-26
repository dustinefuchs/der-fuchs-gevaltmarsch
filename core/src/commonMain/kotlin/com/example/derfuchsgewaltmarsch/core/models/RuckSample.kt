package com.example.derfuchsgewaltmarsch.core.models

import kotlinx.serialization.Serializable

@Serializable
data class RuckSample(
    val timestampEpochMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double,
    val heartRate: Int,
    val speedMetersPerSec: Double,
    val paceSecPerKm: Double,
    val paceSecPerMile: Double,
    val gradePercent: Double,
    val distanceSoFarMeters: Double,
    val elevationGainSoFarMeters: Double,
    val caloriesPandolfSoFar: Double,
    val caloriesHeartRateSoFar: Double,
    val stepsSoFar: Long = 0L,
    val cadenceSpm: Double = 0.0,
    val powerWatts: Double = 0.0,
    /**
     * Optional forward-compatible per-sample metrics envelope (nullable so 1 Hz JSON remains
     * compact when empty and legacy Gson payloads deserialize safely).
     */
    val extraMetrics: Map<String, Double>? = null,
) {
    fun extraMetric(key: String): Double? = extraMetrics?.get(key)?.takeIf { it.isFinite() }

    fun normalized(): RuckSample {
        val cleanExtra = extraMetrics?.let { MetricKeys.sanitize(it) }?.takeIf { it.isNotEmpty() }
        return copy(
            stepsSoFar = stepsSoFar.coerceAtLeast(0L),
            cadenceSpm = if (cadenceSpm.isFinite()) cadenceSpm.coerceAtLeast(0.0) else 0.0,
            powerWatts = if (powerWatts.isFinite()) powerWatts.coerceAtLeast(0.0) else 0.0,
            extraMetrics = cleanExtra,
        )
    }
}
