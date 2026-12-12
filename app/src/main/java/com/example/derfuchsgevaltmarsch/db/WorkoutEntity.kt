package com.example.derfuchsgevaltmarsch.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.MileSplit
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

private val extraMetricsGson = Gson()
private val extraMetricsMapType = object : TypeToken<Map<String, Double>>() {}.type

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
    val splitsJson: String,
    val totalSteps: Long = 0L,
    val avgCadenceSpm: Double = 0.0,
    val avgStrideLengthMeters: Double = 0.0,
    val extraMetricsJson: String = "{}",
)

fun WorkoutEntity.toDomainModel(
    samples: List<RuckSample>,
    splits: List<MileSplit>,
): Workout {
    val parsedExtra: Map<String, Double> = try {
        if (extraMetricsJson.isBlank() || extraMetricsJson == "{}") {
            emptyMap()
        } else {
            val raw: Map<String, Double>? = extraMetricsGson.fromJson(extraMetricsJson, extraMetricsMapType)
            MetricKeys.sanitize(raw)
        }
    } catch (_: Exception) {
        emptyMap()
    }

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
        splits = splits,
        totalSteps = totalSteps,
        avgCadenceSpm = avgCadenceSpm,
        avgStrideLengthMeters = avgStrideLengthMeters,
        extraMetrics = parsedExtra,
    ).normalized()
}

fun Workout.toEntity(samplesJson: String, splitsJson: String): WorkoutEntity {
    val safe = normalized()
    val cleanExtraJson = if (safe.extraMetrics.isEmpty()) {
        "{}"
    } else {
        extraMetricsGson.toJson(safe.extraMetrics)
    }
    return WorkoutEntity(
        id = safe.id,
        startTimeEpochMillis = safe.startTimeEpochMillis,
        endTimeEpochMillis = safe.endTimeEpochMillis,
        durationSeconds = safe.durationSeconds,
        distanceMeters = safe.distanceMeters,
        totalElevationGainMeters = safe.totalElevationGainMeters,
        caloriesPandolf = safe.caloriesPandolf,
        caloriesHeartRate = safe.caloriesHeartRate,
        packWeightKg = safe.packWeightKg,
        bodyWeightKg = safe.bodyWeightKg,
        avgPaceSecPerKm = safe.avgPaceSecPerKm,
        avgPaceSecPerMile = safe.avgPaceSecPerMile,
        avgHeartRate = safe.avgHeartRate,
        maxHeartRate = safe.maxHeartRate,
        sweatLossMl = safe.sweatLossMl,
        recoveryTimeHours = safe.recoveryTimeHours,
        estimatedVo2Max = safe.estimatedVo2Max,
        terrain = safe.terrain.name,
        samplesJson = samplesJson,
        splitsJson = splitsJson,
        totalSteps = safe.totalSteps,
        avgCadenceSpm = safe.avgCadenceSpm,
        avgStrideLengthMeters = safe.avgStrideLengthMeters,
        extraMetricsJson = cleanExtraJson,
    )
}
