package com.example.derfuchsgevaltmarsch.core.export

import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object CsvExporterImporter {

    private const val HEADER_META_PREFIX = "# META:"
    private const val CSV_HEADER = "timestamp_ms,iso_time,latitude,longitude,elevation_m,heart_rate_bpm,speed_m_s,pace_sec_km,pace_sec_mile,grade_pct,distance_so_far_m,elevation_gain_m,calories_pandolf,calories_hr,steps_so_far,cadence_spm,power_watts"
    private const val ALL_WORKOUTS_CSV_HEADER = "workout_id,start_iso_utc,end_iso_utc,duration_sec,distance_m,distance_mi,elevation_gain_m,elevation_gain_ft,pack_weight_kg,pack_weight_lb,body_weight_kg,body_weight_lb,terrain,avg_pace_sec_km,avg_pace_sec_mile,avg_hr_bpm,max_hr_bpm,calories_pandolf_kcal,calories_hr_kcal,estimated_vo2max,sweat_loss_ml,recovery_hours,sample_count,split_count,total_steps,avg_cadence_spm,avg_stride_m"
    const val MIME_TYPE_CSV = "text/csv"

    fun defaultAllWorkoutsCsvFileName(epochMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "der_fuchs_all_rucks_${formatter.format(Date(epochMillis))}.csv"
    }

    fun defaultSingleWorkoutFileName(workout: Workout, extension: String): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        val stamp = formatter.format(Date(workout.startTimeEpochMillis))
        val shortId = workout.id.replace(Regex("[^A-Za-z0-9]"), "").take(8).ifEmpty { "ruck" }
        val ext = extension.trimStart('.')
        return "ruck_${stamp}_${shortId}.$ext"
    }

    /**
     * Exports a spreadsheet-ready summary CSV containing one row per workout (newest first).
     */
    fun exportAllWorkoutsToCsv(workouts: List<Workout>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.append("$ALL_WORKOUTS_CSV_HEADER\n")

        val sorted = workouts.sortedByDescending { it.startTimeEpochMillis }
        for (w in sorted) {
            val startIso = dateFormat.format(Date(w.startTimeEpochMillis))
            val endIso = dateFormat.format(Date(w.endTimeEpochMillis))
            val distMi = w.distanceMeters / 1609.344
            val elevFt = w.totalElevationGainMeters * 3.28084
            val packLb = w.packWeightKg * 2.2046226
            val bodyLb = w.bodyWeightKg * 2.2046226
            sb.append("${escapeCsv(w.id)},")
            sb.append("$startIso,")
            sb.append("$endIso,")
            sb.append("${w.durationSeconds},")
            sb.append("${formatCsvDouble(w.distanceMeters, 2)},")
            sb.append("${formatCsvDouble(distMi, 3)},")
            sb.append("${formatCsvDouble(w.totalElevationGainMeters, 2)},")
            sb.append("${formatCsvDouble(elevFt, 1)},")
            sb.append("${formatCsvDouble(w.packWeightKg, 2)},")
            sb.append("${formatCsvDouble(packLb, 2)},")
            sb.append("${formatCsvDouble(w.bodyWeightKg, 2)},")
            sb.append("${formatCsvDouble(bodyLb, 2)},")
            sb.append("${escapeCsv(w.terrain.displayName)},")
            sb.append("${formatCsvDouble(w.avgPaceSecPerKm, 1)},")
            sb.append("${formatCsvDouble(w.avgPaceSecPerMile, 1)},")
            sb.append("${w.avgHeartRate},")
            sb.append("${w.maxHeartRate},")
            sb.append("${formatCsvDouble(w.caloriesPandolf, 1)},")
            sb.append("${formatCsvDouble(w.caloriesHeartRate, 1)},")
            sb.append("${formatCsvDouble(w.estimatedVo2Max, 2)},")
            sb.append("${formatCsvDouble(w.sweatLossMl, 1)},")
            sb.append("${formatCsvDouble(w.recoveryTimeHours, 2)},")
            sb.append("${w.samples.size},")
            sb.append("${w.splits.size},")
            sb.append("${w.effectiveTotalSteps()},")
            sb.append("${formatCsvDouble(w.effectiveAvgCadenceSpm(), 1)},")
            sb.append("${formatCsvDouble(w.effectiveAvgStrideLengthMeters(), 2)}\n")
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun formatCsvDouble(value: Double, decimals: Int): String {
        val safe = if (value.isFinite()) value else 0.0
        return String.format(Locale.US, "%.${decimals}f", safe)
    }

    fun exportToCsv(workout: Workout, thinningIntervalSec: Int = 10): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val sb = StringBuilder()
        sb.append("$HEADER_META_PREFIX id=${workout.id},startTime=${workout.startTimeEpochMillis},endTime=${workout.endTimeEpochMillis},durationSec=${workout.durationSeconds},packWeightKg=${workout.packWeightKg},bodyWeightKg=${workout.bodyWeightKg},terrain=${workout.terrain.name},vo2Max=${workout.estimatedVo2Max},totalSteps=${workout.effectiveTotalSteps()},avgCadenceSpm=${formatCsvDouble(workout.effectiveAvgCadenceSpm(), 1)},avgStrideM=${formatCsvDouble(workout.effectiveAvgStrideLengthMeters(), 3)}\n")
        sb.append("$CSV_HEADER\n")

        val interval = maxOf(1, thinningIntervalSec)
        val samplesToExport = workout.samples.filterIndexed { index, _ ->
            index % interval == 0 || index == workout.samples.lastIndex
        }

        for (sample in samplesToExport) {
            val isoTime = dateFormat.format(Date(sample.timestampEpochMillis))
            sb.append("${sample.timestampEpochMillis},")
            sb.append("$isoTime,")
            sb.append("${sample.latitude},")
            sb.append("${sample.longitude},")
            sb.append("${sample.elevationMeters},")
            sb.append("${sample.heartRate},")
            sb.append("${sample.speedMetersPerSec},")
            sb.append("${sample.paceSecPerKm},")
            sb.append("${sample.paceSecPerMile},")
            sb.append("${sample.gradePercent},")
            sb.append("${sample.distanceSoFarMeters},")
            sb.append("${sample.elevationGainSoFarMeters},")
            sb.append("${sample.caloriesPandolfSoFar},")
            sb.append("${sample.caloriesHeartRateSoFar},")
            sb.append("${sample.stepsSoFar},")
            sb.append("${formatCsvDouble(sample.cadenceSpm, 1)},")
            sb.append("${formatCsvDouble(sample.powerWatts, 1)}\n")
        }

        return sb.toString()
    }

    fun importFromCsv(csvContent: String): Workout {
        var id = UUID.randomUUID().toString()
        var startTime = System.currentTimeMillis()
        var endTime = System.currentTimeMillis()
        var durationSec = 0L
        var packWeightKg = 14.0
        var bodyWeightKg = 80.0
        var terrain = TerrainType.DEFAULT
        var importedVo2Max = 0.0
        var importedTotalSteps = 0L
        var importedAvgCadence = 0.0
        var importedAvgStride = 0.0

        val lines = csvContent.lines()
        val samples = mutableListOf<RuckSample>()

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (trimmed.startsWith(HEADER_META_PREFIX)) {
                val metaDataStr = trimmed.removePrefix(HEADER_META_PREFIX).trim()
                val pairs = metaDataStr.split(",")
                for (pair in pairs) {
                    val keyValue = pair.split("=")
                    if (keyValue.size == 2) {
                        val key = keyValue[0].trim()
                        val value = keyValue[1].trim()
                        when (key) {
                            "id" -> id = value
                            "startTime" -> startTime = value.toLongOrNull() ?: startTime
                            "endTime" -> endTime = value.toLongOrNull() ?: endTime
                            "durationSec" -> durationSec = value.toLongOrNull() ?: durationSec
                            "packWeightKg" -> packWeightKg = value.toDoubleOrNull() ?: packWeightKg
                            "bodyWeightKg" -> bodyWeightKg = value.toDoubleOrNull() ?: bodyWeightKg
                            "terrain" -> terrain = TerrainType.fromNameOrDefault(value)
                            "vo2Max" -> importedVo2Max = value.toDoubleOrNull() ?: importedVo2Max
                            "totalSteps" -> importedTotalSteps = value.toLongOrNull() ?: importedTotalSteps
                            "avgCadenceSpm" -> importedAvgCadence = value.toDoubleOrNull() ?: importedAvgCadence
                            "avgStrideM" -> importedAvgStride = value.toDoubleOrNull() ?: importedAvgStride
                        }
                    }
                }
                continue
            }

            if (trimmed.startsWith("timestamp_ms")) continue

            val tokens = trimmed.split(",")
            if (tokens.size >= 14) {
                val ts = tokens[0].toLongOrNull() ?: 0L
                val lat = tokens[2].toDoubleOrNull() ?: 0.0
                val lon = tokens[3].toDoubleOrNull() ?: 0.0
                val ele = tokens[4].toDoubleOrNull() ?: 0.0
                val hr = tokens[5].toIntOrNull() ?: 0
                val speed = tokens[6].toDoubleOrNull() ?: 0.0
                val paceKm = tokens[7].toDoubleOrNull() ?: 0.0
                val paceMile = tokens[8].toDoubleOrNull() ?: 0.0
                val grade = tokens[9].toDoubleOrNull() ?: 0.0
                val dist = tokens[10].toDoubleOrNull() ?: 0.0
                val elevGain = tokens[11].toDoubleOrNull() ?: 0.0
                val calPandolf = tokens[12].toDoubleOrNull() ?: 0.0
                val calHr = tokens[13].toDoubleOrNull() ?: 0.0
                val stepsSoFar = tokens.getOrNull(14)?.toLongOrNull() ?: 0L
                val cadenceSpm = tokens.getOrNull(15)?.toDoubleOrNull() ?: 0.0
                val powerWatts = tokens.getOrNull(16)?.toDoubleOrNull() ?: 0.0

                samples.add(
                    RuckSample(
                        timestampEpochMillis = ts,
                        latitude = lat,
                        longitude = lon,
                        elevationMeters = ele,
                        heartRate = hr,
                        speedMetersPerSec = speed,
                        paceSecPerKm = paceKm,
                        paceSecPerMile = paceMile,
                        gradePercent = grade,
                        distanceSoFarMeters = dist,
                        elevationGainSoFarMeters = elevGain,
                        caloriesPandolfSoFar = calPandolf,
                        caloriesHeartRateSoFar = calHr,
                        stepsSoFar = stepsSoFar,
                        cadenceSpm = cadenceSpm,
                        powerWatts = powerWatts,
                    ),
                )
            }
        }

        val totalDist = samples.lastOrNull()?.distanceSoFarMeters ?: 0.0
        val totalElevGain = samples.lastOrNull()?.elevationGainSoFarMeters ?: 0.0
        val totalCalPandolf = samples.lastOrNull()?.caloriesPandolfSoFar ?: 0.0
        val totalCalHr = samples.lastOrNull()?.caloriesHeartRateSoFar ?: 0.0
        val finalSteps = importedTotalSteps.takeIf { it > 0L } ?: (samples.lastOrNull()?.stepsSoFar ?: 0L)

        val validHrs = samples.map { it.heartRate }.filter { it > 0 }
        val avgHr = if (validHrs.isNotEmpty()) validHrs.average().toInt() else 0
        val maxHr = if (validHrs.isNotEmpty()) validHrs.maxOrNull() ?: 0 else 0

        val computedDurationSec = if (durationSec > 0) durationSec else {
            val startTs = samples.firstOrNull()?.timestampEpochMillis ?: startTime
            val endTs = samples.lastOrNull()?.timestampEpochMillis ?: endTime
            maxOf(1L, (endTs - startTs) / 1000L)
        }

        val avgPaceKm = if (totalDist > 0) (computedDurationSec.toDouble() / (totalDist / 1000.0)) else 0.0
        val avgPaceMile = if (totalDist > 0) (computedDurationSec.toDouble() / (totalDist / 1609.344)) else 0.0
        val finalCadence = if (importedAvgCadence > 0.0) {
            importedAvgCadence
        } else if (finalSteps > 0L && computedDurationSec > 0L) {
            finalSteps.toDouble() / (computedDurationSec.toDouble() / 60.0)
        } else {
            0.0
        }
        val finalStride = if (importedAvgStride > 0.0) {
            importedAvgStride
        } else if (finalSteps > 0L && totalDist > 0.0) {
            (totalDist / finalSteps.toDouble()).coerceIn(0.2, 2.5)
        } else {
            0.0
        }

        val sweatLoss = PostWorkoutInsightsCalculator.estimateSweatLossMl(computedDurationSec, totalCalPandolf, packWeightKg)
        val recoveryHours = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(computedDurationSec, bodyWeightKg, packWeightKg, avgHr, 30)
        val computedVo2Max = if (importedVo2Max > 0.0) {
            importedVo2Max
        } else {
            val avgMet = PandolfCalculator.calculateAverageMet(totalCalPandolf, bodyWeightKg, computedDurationSec)
            Vo2MaxCalculator.estimateVo2Max(
                avgMet = avgMet,
                avgHeartRate = avgHr,
                durationSeconds = computedDurationSec,
                distanceMeters = totalDist,
            )
        }

        val splits = SplitCalculator.computeSplits(samples)

        return Workout(
            id = id,
            startTimeEpochMillis = samples.firstOrNull()?.timestampEpochMillis ?: startTime,
            endTimeEpochMillis = samples.lastOrNull()?.timestampEpochMillis ?: endTime,
            durationSeconds = computedDurationSec,
            distanceMeters = totalDist,
            totalElevationGainMeters = totalElevGain,
            caloriesPandolf = totalCalPandolf,
            caloriesHeartRate = totalCalHr,
            packWeightKg = packWeightKg,
            bodyWeightKg = bodyWeightKg,
            avgPaceSecPerKm = avgPaceKm,
            avgPaceSecPerMile = avgPaceMile,
            avgHeartRate = avgHr,
            maxHeartRate = maxHr,
            sweatLossMl = sweatLoss,
            recoveryTimeHours = recoveryHours,
            estimatedVo2Max = computedVo2Max,
            terrain = terrain,
            samples = samples,
            splits = splits,
            totalSteps = finalSteps,
            avgCadenceSpm = finalCadence,
            avgStrideLengthMeters = finalStride,
        ).normalized()
    }
}
