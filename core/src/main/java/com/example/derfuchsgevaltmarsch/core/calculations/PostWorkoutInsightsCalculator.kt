package com.example.derfuchsgevaltmarsch.core.calculations

import kotlin.math.max
import kotlin.math.pow

object PostWorkoutInsightsCalculator {

    /**
     * Estimates sweat loss in milliliters based on workout metrics.
     */
    fun estimateSweatLossMl(
        durationSeconds: Long,
        totalCaloriesBurned: Double,
        packWeightKg: Double
    ): Double {
        if (durationSeconds <= 0) return 0.0
        val durationHours = durationSeconds.toDouble() / 3600.0
        val avgWatts = (totalCaloriesBurned * 4184.0) / durationSeconds.toDouble()

        val sweatRateLitersPerHour = 0.30 + (0.0008 * avgWatts) + (0.005 * max(0.0, packWeightKg))
        val totalLiters = sweatRateLitersPerHour * durationHours
        return max(0.0, totalLiters * 1000.0)
    }

    /**
     * Generates a rehydration recommendation string from estimated sweat loss in ml.
     */
    fun getRehydrationRecommendation(sweatLossMl: Double): String {
        val targetLiters = (sweatLossMl * 1.25) / 1000.0
        return String.format("Drink ~%.2f L of water + electrolytes to fully rehydrate.", targetLiters)
    }

    /**
     * Estimates recovery time in hours required after the rucking session.
     */
    fun estimateRecoveryTimeHours(
        durationSeconds: Long,
        bodyWeightKg: Double,
        packWeightKg: Double,
        avgHeartRate: Int,
        userAge: Int
    ): Double {
        if (durationSeconds <= 0) return 0.0
        val durationHours = durationSeconds.toDouble() / 3600.0
        val loadFactor = 1.0 + (max(0.0, packWeightKg) / max(30.0, bodyWeightKg))
        val maxHrEstimated = (220 - max(15, userAge)).toDouble()
        val hrRatio = if (avgHeartRate > 40) (avgHeartRate / maxHrEstimated).coerceIn(0.4, 1.0) else 0.65

        val stressIndex = durationHours * loadFactor * hrRatio.pow(1.8)
        val recoveryHours = stressIndex * 14.0
        return recoveryHours.coerceIn(4.0, 72.0)
    }
}
