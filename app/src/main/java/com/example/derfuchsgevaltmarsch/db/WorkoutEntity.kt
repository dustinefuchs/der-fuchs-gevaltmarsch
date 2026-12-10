package com.example.derfuchsgevaltmarsch.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.derfuchsgevaltmarsch.core.models.MileSplit
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey val id: String,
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
    val sweatLossMl: Double,
    val recoveryTimeHours: Double,
    val estimatedVo2Max: Double = 0.0,
    val terrain: String = TerrainType.DEFAULT.name,
    val samplesJson: String,
    val splitsJson: String
)

fun WorkoutEntity.toDomainModel(
    samples: List<RuckSample>,
    splits: List<MileSplit>
): Workout {
    return Workout(
        id = id,
        startTimeEpochMillis = startTimeEpochMillis,
        endTimeEpochMillis = endTimeEpochMillis,
        durationSeconds = durationSeconds,
        distanceMeters = distanceMeters,
        totalElevationGainMeters = totalElevationGainMeters,
        caloriesPandolf = caloriesPandolf,
        caloriesHeartRate = caloriesHeartRate,
        packWeightKg = packWeightKg,
        bodyWeightKg = bodyWeightKg,
        avgPaceSecPerKm = avgPaceSecPerKm,
        avgPaceSecPerMile = avgPaceSecPerMile,
        avgHeartRate = avgHeartRate,
        maxHeartRate = maxHeartRate,
        sweatLossMl = sweatLossMl,
        recoveryTimeHours = recoveryTimeHours,
        estimatedVo2Max = estimatedVo2Max,
        terrain = TerrainType.fromNameOrDefault(terrain),
        samples = samples,
        splits = splits
    )
}

fun Workout.toEntity(samplesJson: String, splitsJson: String): WorkoutEntity {
    @Suppress("USELESS_ELVIS") // Defensive for legacy Gson payloads without a terrain field
    val safeTerrain: TerrainType = terrain ?: TerrainType.DEFAULT
    return WorkoutEntity(
        id = id,
        startTimeEpochMillis = startTimeEpochMillis,
        endTimeEpochMillis = endTimeEpochMillis,
        durationSeconds = durationSeconds,
        distanceMeters = distanceMeters,
        totalElevationGainMeters = totalElevationGainMeters,
        caloriesPandolf = caloriesPandolf,
        caloriesHeartRate = caloriesHeartRate,
        packWeightKg = packWeightKg,
        bodyWeightKg = bodyWeightKg,
        avgPaceSecPerKm = avgPaceSecPerKm,
        avgPaceSecPerMile = avgPaceSecPerMile,
        avgHeartRate = avgHeartRate,
        maxHeartRate = maxHeartRate,
        sweatLossMl = sweatLossMl,
        recoveryTimeHours = recoveryTimeHours,
        estimatedVo2Max = estimatedVo2Max,
        terrain = safeTerrain.name,
        samplesJson = samplesJson,
        splitsJson = splitsJson
    )
}
