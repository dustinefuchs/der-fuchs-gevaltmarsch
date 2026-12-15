package com.example.derfuchsgevaltmarsch.core.models

import kotlinx.serialization.Serializable

@Serializable
enum class CalorieCalculationPreference {
    PANDOLF,
    HEART_RATE,
    BOTH
}

@Serializable
data class UserSettings(
    val bodyWeightKg: Double = 80.0,
    val packWeightPresetsKg: List<Double> = listOf(9.0, 14.0, 20.0, 25.0),
    val defaultPackWeightKg: Double = 14.0,
    val targetPaceSecPerMile: Double = 900.0, // 15:00 min/mile default
    val targetPaceToleranceSec: Double = 60.0, // +/- 1 min
    val caloriePreference: CalorieCalculationPreference = CalorieCalculationPreference.BOTH,
    val csvExportThinningIntervalSec: Int = 10,
    val healthConnectSyncEnabled: Boolean = true,
    val userAge: Int = 30,
    val userSexIsMale: Boolean = true,
    val restingHeartRate: Int = 60,
    val vo2Max: Double? = null
)
