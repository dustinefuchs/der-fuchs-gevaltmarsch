package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import kotlin.math.max

object KeytelCalculator {

    /**
     * Calculates energy expenditure rate in kcal/min based on Keytel formula.
     */
    fun calculateEnergyExpenditureKcalPerMin(
        heartRate: Int,
        bodyWeightKg: Double,
        ageYears: Int,
        isMale: Boolean
    ): Double {
        if (heartRate <= 40) return 0.0

        val hr = heartRate.toDouble()
        val weight = max(30.0, bodyWeightKg)
        val age = max(10, ageYears).toDouble()

        val kcalPerMinJoules = if (isMale) {
            -55.0969 + (0.6309 * hr) + (0.1988 * weight) + (0.2017 * age)
        } else {
            -20.4022 + (0.4472 * hr) - (0.1263 * weight) + (0.074 * age)
        }

        return max(0.0, kcalPerMinJoules / 4.184)
    }

    /**
     * Gender-aware Keytel energy expenditure in kcal/min.
     * Uses the male equation for [ProfileGender.MALE], female equation for [ProfileGender.FEMALE],
     * and the neutral midpoint between both equations when gender is [ProfileGender.UNSPECIFIED] or [ProfileGender.OTHER].
     */
    fun calculateEnergyExpenditureKcalPerMin(
        heartRate: Int,
        bodyWeightKg: Double,
        ageYears: Int,
        gender: ProfileGender,
    ): Double = when (gender) {
        ProfileGender.MALE -> calculateEnergyExpenditureKcalPerMin(heartRate, bodyWeightKg, ageYears, isMale = true)
        ProfileGender.FEMALE -> calculateEnergyExpenditureKcalPerMin(heartRate, bodyWeightKg, ageYears, isMale = false)
        ProfileGender.UNSPECIFIED, ProfileGender.OTHER -> {
            val male = calculateEnergyExpenditureKcalPerMin(heartRate, bodyWeightKg, ageYears, isMale = true)
            val female = calculateEnergyExpenditureKcalPerMin(heartRate, bodyWeightKg, ageYears, isMale = false)
            (male + female) / 2.0
        }
    }

    /**
     * Calculates heart rate calories for a duration in seconds.
     */
    fun calculateSegmentCalories(
        heartRate: Int,
        bodyWeightKg: Double,
        ageYears: Int,
        isMale: Boolean,
        durationSeconds: Double
    ): Double {
        val kcalPerMin = calculateEnergyExpenditureKcalPerMin(heartRate, bodyWeightKg, ageYears, isMale)
        return (kcalPerMin / 60.0) * durationSeconds
    }

    /**
     * Calculates gender-aware heart rate calories for a duration in seconds.
     */
    fun calculateSegmentCalories(
        heartRate: Int,
        bodyWeightKg: Double,
        ageYears: Int,
        gender: ProfileGender,
        durationSeconds: Double,
    ): Double {
        val kcalPerMin = calculateEnergyExpenditureKcalPerMin(heartRate, bodyWeightKg, ageYears, gender)
        return (kcalPerMin / 60.0) * durationSeconds
    }
}
