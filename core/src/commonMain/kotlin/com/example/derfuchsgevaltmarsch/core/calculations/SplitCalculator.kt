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
        var currentSplitStartTime = samples.first().timestampEpochMillis
        var currentSplitStartElevationGain = samples.first().elevationGainSoFarMeters
        var currentSplitStartCalories = samples.first().caloriesPandolfSoFar

        var hrSum = 0L
        var sampleCountInSplit = 0

        for (i in samples.indices) {
            val sample = samples[i]
            val distInSplit = sample.distanceSoFarMeters - currentSplitStartDist
            if (sample.heartRate > 0) {
                hrSum += sample.heartRate
                sampleCountInSplit++
            }

            val isLast = (i == samples.lastIndex)
            if (distInSplit >= splitUnitMeters || (isLast && distInSplit > 50.0)) {
                val durationSec = (sample.timestampEpochMillis - currentSplitStartTime) / 1000L
                val distMeters = distInSplit
                val avgPaceSec = if (distMeters > 0) (durationSec / distMeters) * splitUnitMeters else 0.0
                val elevGain = sample.elevationGainSoFarMeters - currentSplitStartElevationGain
                val calories = sample.caloriesPandolfSoFar - currentSplitStartCalories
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
                        elevationGainMeters = elevGain
                    )
                )

                currentSplitIndex++
                currentSplitStartDist = sample.distanceSoFarMeters
                currentSplitStartTime = sample.timestampEpochMillis
                currentSplitStartElevationGain = sample.elevationGainSoFarMeters
                currentSplitStartCalories = sample.caloriesPandolfSoFar
                hrSum = 0L
                sampleCountInSplit = 0
            }
        }

        return splits
    }
}
