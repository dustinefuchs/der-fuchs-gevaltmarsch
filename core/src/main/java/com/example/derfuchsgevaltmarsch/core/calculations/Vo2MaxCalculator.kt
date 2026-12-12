package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.Workout
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Age-decade (and optionally gender-stratified) aerobic fitness cutoffs (mL/kg/min)
 * derived from ACSM / Cooper Institute norms.
 */
data class Vo2MaxNormBracket(
    val label: String,
    val fairMin: Double,
    val goodMin: Double,
    val excellentMin: Double,
    val superiorMin: Double,
)

/**
 * Structured VO2 max and heart-rate feedback calibrated to the user's optional birth-date age
 * and optional gender.
 */
data class Vo2MaxFeedback(
    val vo2Max: Double,
    val tier: String,
    val ageYears: Int?,
    val bracket: Vo2MaxNormBracket,
    val estimatedHrMax: Int,
    val summary: String,
    val nextTierHint: String?,
)

/**
 * Estimates aerobic capacity (VO2 max in mL/kg/min) for weighted rucking workouts
 * by combining Pandolf load/terrain/grade-adjusted metabolic demand (MET -> working VO2)
 * with submaximal Heart Rate Reserve (%HRR ≈ %VO2R, Swain & Leutholtz / ACSM) extrapolation.
 */
object Vo2MaxCalculator {

    const val RESTING_VO2_ML_KG_MIN = 3.5
    const val MIN_VO2_MAX = 20.0
    const val MAX_VO2_MAX = 85.0
    const val DEFAULT_AGE_YEARS = 30
    const val DEFAULT_RESTING_HR = 60

    private val GENERAL_BRACKET = Vo2MaxNormBracket(
        label = "General Adult",
        fairMin = 36.0,
        goodMin = 42.0,
        excellentMin = 48.0,
        superiorMin = 55.0,
    )

    private val GENERAL_FEMALE_BRACKET = Vo2MaxNormBracket(
        label = "Female Adult",
        fairMin = 30.0,
        goodMin = 35.0,
        excellentMin = 40.0,
        superiorMin = 46.0,
    )

    private val GENERAL_MALE_BRACKET = Vo2MaxNormBracket(
        label = "Male Adult",
        fairMin = 36.0,
        goodMin = 42.0,
        excellentMin = 48.0,
        superiorMin = 55.0,
    )

    /**
     * Tanaka equation for age-predicted maximum heart rate: HRmax = 208 - 0.7 * age.
     */
    fun estimateMaxHeartRate(ageYears: Int = DEFAULT_AGE_YEARS): Double {
        val safeAge = ageYears.coerceIn(14, 90)
        return 208.0 - (0.7 * safeAge)
    }

    /**
     * Converts Metabolic Equivalent of Task (MET) into oxygen uptake (mL O2 / kg / min),
     * using either the standard 3.5 mL/kg/min baseline or the profile's [metCalibration].
     */
    fun metToVo2MlKgMin(
        met: Double,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double = met.coerceAtLeast(0.0) * metCalibration.rmrVo2MlKgMin

    /**
     * Returns ACSM / Cooper-inspired VO2 max tier thresholds for the user's age decade
     * and optional [gender], falling back to general adult defaults when unspecified.
     */
    fun normBracketForAge(
        ageYears: Int?,
        gender: ProfileGender = ProfileGender.UNSPECIFIED,
    ): Vo2MaxNormBracket {
        if (gender == ProfileGender.FEMALE) {
            return when {
                ageYears == null -> GENERAL_FEMALE_BRACKET
                ageYears < 30 -> Vo2MaxNormBracket("Female <30", fairMin = 31.0, goodMin = 36.0, excellentMin = 42.0, superiorMin = 49.0)
                ageYears < 40 -> Vo2MaxNormBracket("Female 30–39", fairMin = 29.0, goodMin = 34.0, excellentMin = 40.0, superiorMin = 46.0)
                ageYears < 50 -> Vo2MaxNormBracket("Female 40–49", fairMin = 27.0, goodMin = 32.0, excellentMin = 38.0, superiorMin = 44.0)
                ageYears < 60 -> Vo2MaxNormBracket("Female 50–59", fairMin = 25.0, goodMin = 30.0, excellentMin = 35.0, superiorMin = 41.0)
                else -> Vo2MaxNormBracket("Female 60+", fairMin = 23.0, goodMin = 27.0, excellentMin = 32.0, superiorMin = 37.0)
            }
        }
        if (gender == ProfileGender.MALE) {
            return when {
                ageYears == null -> GENERAL_MALE_BRACKET
                ageYears < 30 -> Vo2MaxNormBracket("Male <30", fairMin = 37.0, goodMin = 42.0, excellentMin = 48.0, superiorMin = 55.0)
                ageYears < 40 -> Vo2MaxNormBracket("Male 30–39", fairMin = 35.0, goodMin = 41.0, excellentMin = 46.0, superiorMin = 53.0)
                ageYears < 50 -> Vo2MaxNormBracket("Male 40–49", fairMin = 33.0, goodMin = 39.0, excellentMin = 44.0, superiorMin = 50.0)
                ageYears < 60 -> Vo2MaxNormBracket("Male 50–59", fairMin = 30.0, goodMin = 36.0, excellentMin = 41.0, superiorMin = 47.0)
                else -> Vo2MaxNormBracket("Male 60+", fairMin = 27.0, goodMin = 33.0, excellentMin = 38.0, superiorMin = 44.0)
            }
        }
        return when {
            ageYears == null -> GENERAL_BRACKET
            ageYears < 30 -> Vo2MaxNormBracket("Age <30", fairMin = 37.0, goodMin = 42.0, excellentMin = 48.0, superiorMin = 55.0)
            ageYears < 40 -> Vo2MaxNormBracket("Age 30–39", fairMin = 35.0, goodMin = 41.0, excellentMin = 46.0, superiorMin = 53.0)
            ageYears < 50 -> Vo2MaxNormBracket("Age 40–49", fairMin = 33.0, goodMin = 39.0, excellentMin = 44.0, superiorMin = 50.0)
            ageYears < 60 -> Vo2MaxNormBracket("Age 50–59", fairMin = 30.0, goodMin = 36.0, excellentMin = 41.0, superiorMin = 47.0)
            else -> Vo2MaxNormBracket("Age 60+", fairMin = 27.0, goodMin = 33.0, excellentMin = 38.0, superiorMin = 44.0)
        }
    }

    /**
     * Estimates VO2 max (mL/kg/min) from average workout METs and average heart rate.
     *
     * Returns `0.0` when there is insufficient workout duration, distance, metabolic output,
     * or heart-rate data to produce a reliable estimate.
     */
    fun estimateVo2Max(
        avgMet: Double,
        avgHeartRate: Int,
        ageYears: Int = DEFAULT_AGE_YEARS,
        restingHeartRate: Int = DEFAULT_RESTING_HR,
        durationSeconds: Long = 300L,
        distanceMeters: Double = 300.0,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        if (durationSeconds < 60L || distanceMeters < 50.0) return 0.0
        if (avgMet <= 1.5) return 0.0
        val safeRestHr = restingHeartRate.coerceIn(38, 100)
        if (avgHeartRate <= safeRestHr + 15) return 0.0

        val restingVo2 = metCalibration.rmrVo2MlKgMin
        val workingVo2 = metToVo2MlKgMin(avgMet, metCalibration)
        val hrMax = estimateMaxHeartRate(ageYears)
        val hrReserve = (hrMax - safeRestHr).coerceAtLeast(40.0)
        val fractionHrr = ((avgHeartRate - safeRestHr) / hrReserve).coerceIn(0.25, 1.0)

        val estimated = restingVo2 + ((workingVo2 - restingVo2) / fractionHrr)
        return estimated.coerceIn(MIN_VO2_MAX, MAX_VO2_MAX)
    }

    /**
     * Convenience helper that computes average MET from a completed [Workout] and estimates VO2 max.
     */
    fun estimateFromWorkout(
        workout: Workout,
        ageYears: Int = DEFAULT_AGE_YEARS,
        restingHeartRate: Int = DEFAULT_RESTING_HR,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        val avgMet = PandolfCalculator.calculateAverageMet(
            totalCaloriesKcal = workout.caloriesPandolf,
            bodyWeightKg = workout.bodyWeightKg,
            durationSeconds = workout.durationSeconds,
            metCalibration = metCalibration,
        )
        return estimateVo2Max(
            avgMet = avgMet,
            avgHeartRate = workout.avgHeartRate,
            ageYears = ageYears,
            restingHeartRate = restingHeartRate,
            durationSeconds = workout.durationSeconds,
            distanceMeters = workout.distanceMeters,
            metCalibration = metCalibration,
        )
    }

    /**
     * Returns a concise aerobic fitness tier label for display alongside VO2 max
     * using general adult thresholds.
     */
    fun fitnessCategory(vo2Max: Double): String = fitnessCategory(vo2Max, ageYears = null)

    /**
     * Returns an age- and gender-stratified aerobic fitness tier label when provided,
     * falling back to general adult thresholds when unspecified.
     */
    fun fitnessCategory(
        vo2Max: Double,
        ageYears: Int?,
        gender: ProfileGender = ProfileGender.UNSPECIFIED,
    ): String {
        if (vo2Max <= 0.0) return "--"
        val bracket = normBracketForAge(ageYears, gender)
        return when {
            vo2Max >= bracket.superiorMin -> "Superior"
            vo2Max >= bracket.excellentMin -> "Excellent"
            vo2Max >= bracket.goodMin -> "Good"
            vo2Max >= bracket.fairMin -> "Fair"
            else -> "Developing"
        }
    }

    /**
     * Classifies an average heart rate as an aerobic training zone.
     *
     * When a real [restingHeartRate] is available (e.g. synced from Health Connect), uses the
     * Karvonen Heart Rate Reserve (`%HRR`) scale for superior physiological precision; otherwise
     * falls back to age-predicted `%HRmax`.
     */
    fun heartRateZoneLabel(
        avgHeartRate: Int,
        ageYears: Int = DEFAULT_AGE_YEARS,
        restingHeartRate: Int? = null,
    ): String {
        if (avgHeartRate <= 0) return "--"
        val hrMax = estimateMaxHeartRate(ageYears)
        val validRhr = restingHeartRate?.takeIf { it in 35..110 && hrMax - it >= 40.0 }
        if (validRhr != null) {
            val pctHrr = (((avgHeartRate - validRhr) / (hrMax - validRhr)) * 100.0).coerceIn(0.0, 120.0)
            return when {
                pctHrr >= 90.0 -> "Zone 5 (Peak • ${pctHrr.roundToInt()}% HRR)"
                pctHrr >= 80.0 -> "Zone 4 (Threshold • ${pctHrr.roundToInt()}% HRR)"
                pctHrr >= 70.0 -> "Zone 3 (Tempo • ${pctHrr.roundToInt()}% HRR)"
                pctHrr >= 60.0 -> "Zone 2 (Endurance • ${pctHrr.roundToInt()}% HRR)"
                else -> "Zone 1 (Recovery • ${pctHrr.roundToInt()}% HRR)"
            }
        }
        val pctMax = (avgHeartRate / hrMax) * 100.0
        return when {
            pctMax >= 90.0 -> "Zone 5 (Peak • ${pctMax.roundToInt()}% HRmax)"
            pctMax >= 80.0 -> "Zone 4 (Threshold • ${pctMax.roundToInt()}% HRmax)"
            pctMax >= 70.0 -> "Zone 3 (Tempo • ${pctMax.roundToInt()}% HRmax)"
            pctMax >= 60.0 -> "Zone 2 (Endurance • ${pctMax.roundToInt()}% HRmax)"
            else -> "Zone 1 (Recovery • ${pctMax.roundToInt()}% HRmax)"
        }
    }

    /**
     * Builds detailed VO2 max feedback calibrated to the user's optional birth-date age, gender,
     * and optional resting heart rate.
     */
    fun buildFeedback(
        vo2Max: Double,
        ageYears: Int?,
        gender: ProfileGender = ProfileGender.UNSPECIFIED,
        restingHeartRate: Int? = null,
    ): Vo2MaxFeedback {
        val bracket = normBracketForAge(ageYears, gender)
        val tier = fitnessCategory(vo2Max, ageYears, gender)
        val hrMax = estimateMaxHeartRate(ageYears ?: DEFAULT_AGE_YEARS).roundToInt()
        val validRhr = restingHeartRate?.takeIf { it in 35..110 }

        if (vo2Max <= 0.0) {
            return Vo2MaxFeedback(
                vo2Max = 0.0,
                tier = "--",
                ageYears = ageYears,
                bracket = bracket,
                estimatedHrMax = hrMax,
                summary = "Insufficient HR or duration to estimate VO2 max.",
                nextTierHint = null,
            )
        }

        val nextTarget: Pair<String, Double>? = when {
            vo2Max < bracket.fairMin -> "Fair" to bracket.fairMin
            vo2Max < bracket.goodMin -> "Good" to bracket.goodMin
            vo2Max < bracket.excellentMin -> "Excellent" to bracket.excellentMin
            vo2Max < bracket.superiorMin -> "Superior" to bracket.superiorMin
            else -> null
        }

        val rhrSuffix = if (validRhr != null) ", RHR $validRhr bpm" else ""
        val summary = when {
            ageYears != null -> "$tier aerobic capacity for age $ageYears (${bracket.label} norms; Est. HRmax $hrMax bpm$rhrSuffix)."
            gender == ProfileGender.MALE || gender == ProfileGender.FEMALE ->
                "$tier aerobic capacity (${bracket.label} norms$rhrSuffix). Add your optional Birth Date in Settings for age-calibrated HRmax & VO2 max feedback."
            else ->
                "$tier aerobic capacity (general adult baseline$rhrSuffix). Add your optional Gender & Birth Date in Settings for personalized HRmax & VO2 max feedback."
        }

        val nextHint = when {
            nextTarget != null -> {
                val gap = (nextTarget.second - vo2Max).coerceAtLeast(0.1)
                String.format(
                    Locale.US,
                    "+%.1f mL/kg/min to reach %s (%.0f+ for %s).",
                    gap,
                    nextTarget.first,
                    nextTarget.second,
                    bracket.label,
                )
            }
            ageYears != null -> "Top aerobic tier (≥${bracket.superiorMin.toInt()}) for ${bracket.label}."
            else -> "Top aerobic tier (≥${bracket.superiorMin.toInt()}) on the ${bracket.label.lowercase(Locale.US)} scale."
        }

        return Vo2MaxFeedback(
            vo2Max = vo2Max,
            tier = tier,
            ageYears = ageYears,
            bracket = bracket,
            estimatedHrMax = hrMax,
            summary = summary,
            nextTierHint = nextHint,
        )
    }
}
