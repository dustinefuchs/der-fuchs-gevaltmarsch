package com.example.derfuchsgevaltmarsch.core.models

data class RuckSample(
    val timestampEpochMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double,
    val heartRate: Int,
    val speedMetersPerSec: Double,
    val paceSecPerKm: Double,
    val paceSecPerMile: Double,
    val gradePercent: Double,
    val distanceSoFarMeters: Double,
    val elevationGainSoFarMeters: Double,
    val caloriesPandolfSoFar: Double,
    val caloriesHeartRateSoFar: Double
)
