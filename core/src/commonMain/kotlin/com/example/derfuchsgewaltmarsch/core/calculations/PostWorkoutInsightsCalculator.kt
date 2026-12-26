package com.example.derfuchsgewaltmarsch.core.calculations

import com.example.derfuchsgewaltmarsch.core.platform.formatFixed
import kotlin.math.max
import kotlin.math.pow

object PostWorkoutInsightsCalculator {

    /**
     * Estimates sweat loss in milliliters based on workout metrics.
     */
    fun estimateSweatLossMl(
        durationSeconds: Long,
        totalCaloriesBurned: Double,
        packWeightKg: Double,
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
        return "Drink ~${formatFixed(targetLiters, 2)} L of water + electrolytes to fully rehydrate."
    }

    /**
     * Estimates recovery time in hours required after the rucking session.
     *
     * When [restingHeartRate] is available (e.g. synced from Health Connect), uses Tanaka HRmax
     * (`208 - 0.7 * age`) and Karvonen Heart Rate Reserve (`%HRR`) to scale cardiovascular strain
     * more accurately than raw `%HRmax`.
     */
    fun estimateRecoveryTimeHours(
        durationSeconds: Long,
        bodyWeightKg: Double,
        packWeightKg: Double,
        avgHeartRate: Int,
        userAge: Int,
        restingHeartRate: Int? = null,
    ): Double {
        if (durationSeconds <= 0) return 0.0
        val durationHours = durationSeconds.toDouble() / 3600.0
        val loadFactor = 1.0 + (max(0.0, packWeightKg) / max(30.0, bodyWeightKg))
        val hrMax = Vo2MaxCalculator.estimateMaxHeartRate(userAge)
        val validRhr = restingHeartRate?.takeIf { it in 35..110 && hrMax - it >= 40.0 }

        val hrIntensity = when {
            avgHeartRate <= 40 -> 0.65
            validRhr != null -> {
                val hrrFraction = ((avgHeartRate - validRhr) / (hrMax - validRhr)).coerceIn(0.20, 1.0)
                // Anchor 0.55..1.0 HRR onto the same physiological strain curve as %HRmax
                (0.32 + (0.68 * hrrFraction)).coerceIn(0.40, 1.0)
            }
            else -> (avgHeartRate / hrMax).coerceIn(0.40, 1.0)
        }

        val stressIndex = durationHours * loadFactor * hrIntensity.pow(1.8)
        val recoveryHours = stressIndex * 14.0
        return recoveryHours.coerceIn(4.0, 72.0)
    }
}
