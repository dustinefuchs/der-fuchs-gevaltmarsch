package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.MileSplit
import com.example.derfuchsgevaltmarsch.core.models.RuckSample

object SplitCalculator {

    const val METERS_PER_MILE = 1609.344
    const val METERS_PER_KM = 1000.0

    fun computeSplits(
        samples: List<RuckSample>,
        splitUnitMeters: Double = METERS_PER_MILE,
        unitLabel: String = "mile"
    ): List<MileSplit> {
        if (samples.isEmpty()) return emptyList()

        val splits = mutableListOf<MileSplit>()
        var currentSplitIndex = 1
        var currentSplitStartDist = samples.first().distanceSoFarMeters
        var currentSplitStartElevationGain = samples.first().elevationGainSoFarMeters
        var currentSplitStartCalories = samples.first().caloriesPandolfSoFar
        var activeSplitDurationMs = 0L

        var hrSum = 0L
        var sampleCountInSplit = 0

        for (i in samples.indices) {
            val sample = samples[i]
            if (i > 0) {
                val prev = samples[i - 1]
                if (!GpsLocationFilter.isSegmentBreakBetween(prev, sample)) {
                    val deltaMs = (sample.timestampEpochMillis - prev.timestampEpochMillis).coerceAtLeast(0L)
                    activeSplitDurationMs += deltaMs
                }
            }

            val distInSplit = sample.distanceSoFarMeters - currentSplitStartDist
            if (sample.heartRate > 0) {
                hrSum += sample.heartRate
                sampleCountInSplit++
            }

            val isLast = (i == samples.lastIndex)
            if (distInSplit >= splitUnitMeters || (isLast && distInSplit > 50.0)) {
                val durationSec = (activeSplitDurationMs / 1000L).coerceAtLeast(1L)
                val distMeters = distInSplit
                val avgPaceSec = if (distMeters > 0) (durationSec / distMeters) * splitUnitMeters else 0.0
                val elevGain = (sample.elevationGainSoFarMeters - currentSplitStartElevationGain).coerceAtLeast(0.0)
                val calories = (sample.caloriesPandolfSoFar - currentSplitStartCalories).coerceAtLeast(0.0)
                val avgHr = if (sampleCountInSplit > 0) (hrSum / sampleCountInSplit).toInt() else 0
                val avgGrade = if (distMeters > 0) (elevGain / distMeters) * 100.0 else 0.0

                splits.add(
                    MileSplit(
                        index = currentSplitIndex,
                        unit = unitLabel,
                        distanceMeters = distMeters,
                        durationSeconds = durationSec,
                        avgPaceSecPerUnit = avgPaceSec,
                        avgGradePercent = avgGrade,
                        caloriesPandolf = calories,
                        avgHeartRate = avgHr,
                        elevationGainMeters = elevGain,
                    ),
                )

                currentSplitIndex++
                currentSplitStartDist = sample.distanceSoFarMeters
                currentSplitStartElevationGain = sample.elevationGainSoFarMeters
                currentSplitStartCalories = sample.caloriesPandolfSoFar
                activeSplitDurationMs = 0L
                hrSum = 0L
                sampleCountInSplit = 0
            }
        }

        return splits
    }
}
