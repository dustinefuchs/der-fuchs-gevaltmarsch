package com.example.derfuchsgewaltmarsch.core.models

import kotlinx.serialization.Serializable

@Serializable
data class MileSplit(
    val index: Int,
    val unit: String = "mile",
    val distanceMeters: Double,
    val durationSeconds: Long,
    val avgPaceSecPerUnit: Double,
    val avgGradePercent: Double,
    val caloriesPandolf: Double,
    val avgHeartRate: Int,
    val elevationGainMeters: Double
)
