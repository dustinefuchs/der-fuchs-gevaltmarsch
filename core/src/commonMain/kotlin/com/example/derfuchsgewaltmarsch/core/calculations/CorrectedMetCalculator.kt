package com.example.derfuchsgewaltmarsch.core.calculations

import com.example.derfuchsgewaltmarsch.core.models.ProfileGender
import com.example.derfuchsgewaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgewaltmarsch.core.platform.currentTimeMillis

/**
 * Input biometric profile used to compute an individualized resting metabolic rate (RMR)
 * and Byrne / Kozey Corrected MET baseline.
 */
data class CorrectedMetConfig(
    val enabled: Boolean = false,
    val gender: ProfileGender = ProfileGender.UNSPECIFIED,
    val ageYears: Int = SettingsProfile.DEFAULT_AGE_YEARS,
    val bodyWeightKg: Double = SettingsProfile.DEFAULT_USER_BODY_WEIGHT_KG,
    val heightCm: Double = SettingsProfile.DEFAULT_USER_HEIGHT_CM,
    val bodyFatPercent: Double? = null,
    val muscleMassPercent: Double? = null,
)

/**
 * Resolved 1-MET resting metabolic baseline for a user profile.
 *
 * - Standard 1 MET assumes a fixed 3.5 mL O2/(kg*min) = 1.0 kcal/(kg*hr) ≈ 1.16222 W/kg.
 * - Corrected 1 MET replaces the fixed denominator with the individual's predicted RMR
 *   from gender, age, height, weight, and (when available) body composition.
 */
data class CorrectedMetCalibration(
    val isCorrected: Boolean,
    val equationName: String,
    val bmrKcalPerDay: Double,
    val rmrKcalPerKgPerHr: Double,
    val rmrVo2MlKgMin: Double,
    val wattsPerKgPerMet: Double,
    val metMultiplierVsStandard: Double,
    val usedBodyComposition: Boolean,
) {
    companion object {
        val STANDARD = CorrectedMetCalibration(
            isCorrected = false,
            equationName = "Standard 1 MET (3.50 mL/kg/min)",
            bmrKcalPerDay = 24.0 * SettingsProfile.DEFAULT_USER_BODY_WEIGHT_KG,
            rmrKcalPerKgPerHr = 1.0,
            rmrVo2MlKgMin = Vo2MaxCalculator.RESTING_VO2_ML_KG_MIN,
            wattsPerKgPerMet = PandolfCalculator.WATTS_PER_KG_PER_MET,
            metMultiplierVsStandard = 1.0,
            usedBodyComposition = false,
        )
    }
}

/**
 * Pure JVM calculator implementing Byrne et al. (2005) / Kozey et al. (2010) Corrected MET
 * using:
 * 1. **Müller et al. (2004)** body-composition REE equation when Body Fat % or Lean/Muscle Mass %
 *    is available (explicitly incorporates Fat-Free Mass, Fat Mass, Gender, and Age).
 * 2. **Mifflin-St Jeor (1990)** BMR equation as the gold-standard fallback when only Gender, Age,
 *    Height, and Body Weight are available.
 */
object CorrectedMetCalculator {

    private const val MJ_TO_KCAL = 239.006
    private const val MIN_BMR_KCAL = 800.0
    private const val MAX_BMR_KCAL = 4500.0
    private const val MIN_RMR_KCAL_KG_HR = 0.55
    private const val MAX_RMR_KCAL_KG_HR = 1.45

    fun calibrate(config: CorrectedMetConfig): CorrectedMetCalibration {
        val w = config.bodyWeightKg.coerceIn(
            SettingsProfile.MIN_USER_BODY_WEIGHT_KG,
            SettingsProfile.MAX_USER_BODY_WEIGHT_KG,
        )
        if (!config.enabled) {
            return CorrectedMetCalibration(
                isCorrected = false,
                equationName = "Standard 1 MET (3.50 mL/kg/min)",
                bmrKcalPerDay = 24.0 * w,
                rmrKcalPerKgPerHr = 1.0,
                rmrVo2MlKgMin = Vo2MaxCalculator.RESTING_VO2_ML_KG_MIN,
                wattsPerKgPerMet = PandolfCalculator.WATTS_PER_KG_PER_MET,
                metMultiplierVsStandard = 1.0,
                usedBodyComposition = false,
            )
        }

        val h = config.heightCm.coerceIn(
            SettingsProfile.MIN_USER_HEIGHT_CM,
            SettingsProfile.MAX_USER_HEIGHT_CM,
        )
        val age = config.ageYears.coerceIn(10, 115)
        val validBodyFat = config.bodyFatPercent?.takeIf { it in 3.0..65.0 }
        val validMusclePct = config.muscleMassPercent?.takeIf { it in 15.0..95.0 }

        val bmrKcalPerDay: Double
        val equationName: String
        val usedBodyComposition: Boolean

        if (validBodyFat != null || validMusclePct != null) {
            // Müller et al. (2004), Am J Clin Nutr:
            // REE (MJ/day) = 0.05192 * FFM + 0.04036 * FM + 0.869 * Sex - 0.01181 * Age + 2.992
            val ffmKg: Double
            val fatMassKg: Double
            if (validBodyFat != null) {
                fatMassKg = w * (validBodyFat / 100.0)
                ffmKg = (w - fatMassKg).coerceAtLeast(w * 0.35)
                equationName = "Müller Body-Comp + Gender/Age"
            } else {
                ffmKg = (w * (validMusclePct!! / 100.0)).coerceIn(w * 0.35, w * 0.96)
                fatMassKg = (w - ffmKg).coerceAtLeast(0.0)
                equationName = "Müller Lean-Mass + Gender/Age"
            }
            val sexFactor = when (config.gender) {
                ProfileGender.MALE -> 1.0
                ProfileGender.FEMALE -> 0.0
                ProfileGender.UNSPECIFIED, ProfileGender.OTHER -> 0.5
            }
            val reeMj = (0.05192 * ffmKg) +
                (0.04036 * fatMassKg) +
                (0.869 * sexFactor) -
                (0.01181 * age) +
                2.992
            bmrKcalPerDay = (reeMj * MJ_TO_KCAL).coerceIn(MIN_BMR_KCAL, MAX_BMR_KCAL)
            usedBodyComposition = true
        } else {
            // Mifflin-St Jeor (1990):
            // BMR = 10*W(kg) + 6.25*H(cm) - 5*Age(yr) + s (+5 male, -161 female, -78 neutral)
            val sexOffset = when (config.gender) {
                ProfileGender.MALE -> 5.0
                ProfileGender.FEMALE -> -161.0
                ProfileGender.UNSPECIFIED, ProfileGender.OTHER -> -78.0
            }
            bmrKcalPerDay = (10.0 * w + 6.25 * h - 5.0 * age + sexOffset)
                .coerceIn(MIN_BMR_KCAL, MAX_BMR_KCAL)
            equationName = "Mifflin-St Jeor (Gender/Age/Height/Weight)"
            usedBodyComposition = false
        }

        val rmrKcalPerKgPerHr = (bmrKcalPerDay / (24.0 * w))
            .coerceIn(MIN_RMR_KCAL_KG_HR, MAX_RMR_KCAL_KG_HR)
        val rmrVo2MlKgMin = Vo2MaxCalculator.RESTING_VO2_ML_KG_MIN * rmrKcalPerKgPerHr
        val wattsPerKgPerMet = PandolfCalculator.WATTS_PER_KG_PER_MET * rmrKcalPerKgPerHr
        val metMultiplierVsStandard = 1.0 / rmrKcalPerKgPerHr

        return CorrectedMetCalibration(
            isCorrected = true,
            equationName = equationName,
            bmrKcalPerDay = bmrKcalPerDay,
            rmrKcalPerKgPerHr = rmrKcalPerKgPerHr,
            rmrVo2MlKgMin = rmrVo2MlKgMin,
            wattsPerKgPerMet = wattsPerKgPerMet,
            metMultiplierVsStandard = metMultiplierVsStandard,
            usedBodyComposition = usedBodyComposition,
        )
    }

    fun calibrateForProfile(
        profile: SettingsProfile,
        referenceEpochMillis: Long = currentTimeMillis(),
        bodyWeightKgOverride: Double? = null,
        bodyFatPercentOverride: Double? = null,
        muscleMassPercentOverride: Double? = null,
    ): CorrectedMetCalibration {
        val normalized = profile.normalized()
        return calibrate(
            CorrectedMetConfig(
                enabled = normalized.useCorrectedMet,
                gender = normalized.gender,
                ageYears = normalized.effectiveAgeYears(referenceEpochMillis),
                bodyWeightKg = bodyWeightKgOverride?.takeIf { it > 0.0 } ?: normalized.userBodyWeightKg,
                heightCm = normalized.userHeightCm,
                bodyFatPercent = bodyFatPercentOverride ?: normalized.bodyFatPercent,
                muscleMassPercent = muscleMassPercentOverride ?: normalized.muscleMassPercent,
            ),
        )
    }
}
