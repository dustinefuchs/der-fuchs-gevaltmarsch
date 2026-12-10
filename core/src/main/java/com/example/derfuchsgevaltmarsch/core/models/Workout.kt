package com.example.derfuchsgevaltmarsch.core.models

import java.util.UUID

data class Workout(
    val id: String = UUID.randomUUID().toString(),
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
    val splits: List<MileSplit> = emptyList()
)
