package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import kotlin.math.max

object PandolfCalculator {

    /**
     * Standard metabolic equivalent conversion:
     * 1 MET = 1 kcal / (kg * hr) = 4184 J / (kg * 3600 s) ≈ 1.16222 W/kg.
     */
    const val WATTS_PER_KG_PER_MET = 4184.0 / 3600.0

    /**
     * Calculates metabolic rate M in Watts using the Pandolf equation.
     *
     * Standard:
     * M = 1.5 * W + 2.0 * (W + L) * (L / W)^2 + eta * (W + L) * (1.5 * V^2 + 0.35 * V * G)
     *
     * When [metCalibration] has Corrected MET enabled, the standing resting component scales by
     * [CorrectedMetCalibration.rmrKcalPerKgPerHr] (individualized from gender, age, height, weight,
     * and body composition), while external load & locomotion mechanical cost remains physical.
     *
     * @param bodyWeightKg W (kg)
     * @param packWeightKg L (kg)
     * @param speedMetersPerSec V (m/s)
     * @param gradePercent G (slope in %, e.g., 5.0 for 5% uphill; clamped at >= 0 for standard Pandolf)
     * @param terrainFactor eta (1.0 = Paved Road, 1.1 = Dirt Road, 1.2 = Light Brush, 1.5 = Heavy Brush, 1.8 = Mud, 2.1 = Sand, 2.3 = Snow)
     * @param metCalibration Standard or Corrected MET resting metabolic baseline
     */
    fun calculateMetabolicRateWatts(
        bodyWeightKg: Double,
        packWeightKg: Double,
        speedMetersPerSec: Double,
        gradePercent: Double,
        terrainFactor: Double = TerrainType.DEFAULT.pandolfFactor,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        val w = max(30.0, bodyWeightKg)
        val l = max(0.0, packWeightKg)
        val v = max(0.0, speedMetersPerSec)
        val g = max(0.0, gradePercent)

        val loadRatio = l / w
        val rmrScale = metCalibration.rmrKcalPerKgPerHr
        val standingMetabolicRate = (1.5 * rmrScale * w) + 2.0 * (w + l) * (loadRatio * loadRatio)

        if (v <= 0.001) {
            return standingMetabolicRate
        }

        val movementCost = terrainFactor * (w + l) * (1.5 * v * v + 0.35 * v * g)
        return standingMetabolicRate + movementCost
    }

    /**
     * Calculates metabolic rate M in Watts using the terrain's Pandolf terrain factor.
     */
    fun calculateMetabolicRateWatts(
        bodyWeightKg: Double,
        packWeightKg: Double,
        speedMetersPerSec: Double,
        gradePercent: Double,
        terrain: TerrainType,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double = calculateMetabolicRateWatts(
        bodyWeightKg = bodyWeightKg,
        packWeightKg = packWeightKg,
        speedMetersPerSec = speedMetersPerSec,
        gradePercent = gradePercent,
        terrainFactor = terrain.pandolfFactor,
        metCalibration = metCalibration,
    )

    /**
     * Converts metabolic rate in Watts to calories burned over a given time delta in seconds.
     */
    fun wattsToCalories(watts: Double, durationSeconds: Double): Double {
        // 1 Watt = 1 Joule/second. 1 kcal = 4184 Joules.
        return (watts * durationSeconds) / 4184.0
    }

    /**
     * Converts metabolic rate in Watts to METs (Metabolic Equivalent of Task) for the given body weight,
     * using either the standard 1 MET denominator (1.1622 W/kg) or the profile's [metCalibration].
     */
    fun wattsToMet(
        watts: Double,
        bodyWeightKg: Double,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        val w = max(30.0, bodyWeightKg)
        return max(0.0, watts) / (w * metCalibration.wattsPerKgPerMet)
    }

    /**
     * Calculates instantaneous METs using the Pandolf equation, incorporating pack load,
     * speed, uphill grade, terrain factor eta, and optional Corrected MET calibration.
     */
    fun calculateMet(
        bodyWeightKg: Double,
        packWeightKg: Double,
        speedMetersPerSec: Double,
        gradePercent: Double,
        terrainFactor: Double = TerrainType.DEFAULT.pandolfFactor,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        val watts = calculateMetabolicRateWatts(
            bodyWeightKg = bodyWeightKg,
            packWeightKg = packWeightKg,
            speedMetersPerSec = speedMetersPerSec,
            gradePercent = gradePercent,
            terrainFactor = terrainFactor,
            metCalibration = metCalibration,
        )
        return wattsToMet(watts, bodyWeightKg, metCalibration)
    }

    /**
     * Calculates instantaneous METs for a specific [TerrainType].
     */
    fun calculateMet(
        bodyWeightKg: Double,
        packWeightKg: Double,
        speedMetersPerSec: Double,
        gradePercent: Double,
        terrain: TerrainType,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double = calculateMet(
        bodyWeightKg = bodyWeightKg,
        packWeightKg = packWeightKg,
        speedMetersPerSec = speedMetersPerSec,
        gradePercent = gradePercent,
        terrainFactor = terrain.pandolfFactor,
        metCalibration = metCalibration,
    )

    /**
     * Calculates average METs across a completed workout from total Pandolf kilocalories,
     * body weight, active duration, and optional [metCalibration].
     */
    fun calculateAverageMet(
        totalCaloriesKcal: Double,
        bodyWeightKg: Double,
        durationSeconds: Long,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        if (durationSeconds <= 0L || totalCaloriesKcal <= 0.0) return 0.0
        val w = max(30.0, bodyWeightKg)
        val hours = durationSeconds.toDouble() / 3600.0
        return totalCaloriesKcal / (w * hours * metCalibration.rmrKcalPerKgPerHr)
    }

    /**
     * Calculates total Pandolf calories for a segment.
     */
    fun calculateSegmentCalories(
        bodyWeightKg: Double,
        packWeightKg: Double,
        speedMetersPerSec: Double,
        gradePercent: Double,
        durationSeconds: Double,
        terrainFactor: Double = TerrainType.DEFAULT.pandolfFactor,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        val watts = calculateMetabolicRateWatts(
            bodyWeightKg = bodyWeightKg,
            packWeightKg = packWeightKg,
            speedMetersPerSec = speedMetersPerSec,
            gradePercent = gradePercent,
            terrainFactor = terrainFactor,
            metCalibration = metCalibration,
        )
        return wattsToCalories(watts, durationSeconds)
    }

    /**
     * Calculates total Pandolf calories for a segment on a specific [TerrainType].
     */
    fun calculateSegmentCalories(
        bodyWeightKg: Double,
        packWeightKg: Double,
        speedMetersPerSec: Double,
        gradePercent: Double,
        durationSeconds: Double,
        terrain: TerrainType,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double = calculateSegmentCalories(
        bodyWeightKg = bodyWeightKg,
        packWeightKg = packWeightKg,
        speedMetersPerSec = speedMetersPerSec,
        gradePercent = gradePercent,
        durationSeconds = durationSeconds,
        terrainFactor = terrain.pandolfFactor,
        metCalibration = metCalibration,
    )

    /**
     * Separates total Pandolf metabolic expenditure into resting (basal/RMR) calories and net
     * active calories over [durationSeconds] so Health Connect `TotalCaloriesBurnedRecord` and
     * `ActiveCaloriesBurnedRecord` never double-count resting metabolism.
     */
    fun splitActiveAndTotalCalories(
        totalCaloriesKcal: Double,
        bodyWeightKg: Double,
        durationSeconds: Long,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): PandolfEnergyBreakdown {
        val safeTotal = if (totalCaloriesKcal.isFinite()) max(0.0, totalCaloriesKcal) else 0.0
        if (safeTotal <= 0.0 || durationSeconds <= 0L) {
            return PandolfEnergyBreakdown(totalKcal = safeTotal, restingKcal = 0.0, activeKcal = safeTotal)
        }
        val w = max(30.0, bodyWeightKg)
        val hours = durationSeconds.toDouble() / 3600.0
        val restingKcal = (w * hours * metCalibration.rmrKcalPerKgPerHr).coerceAtMost(safeTotal)
        val activeKcal = (safeTotal - restingKcal).coerceAtLeast(0.0)
        return PandolfEnergyBreakdown(
            totalKcal = safeTotal,
            restingKcal = restingKcal,
            activeKcal = activeKcal,
        )
    }
}

data class PandolfEnergyBreakdown(
    val totalKcal: Double,
    val restingKcal: Double,
    val activeKcal: Double,
)
