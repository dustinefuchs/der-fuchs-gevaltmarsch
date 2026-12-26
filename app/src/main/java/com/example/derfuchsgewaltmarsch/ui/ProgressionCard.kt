package com.example.derfuchsgewaltmarsch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgewaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.NightModePreference
import com.example.derfuchsgewaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgewaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgewaltmarsch.core.models.WeightUnit
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.ui.theme.LocalNightMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ProgressionTimeframe(
    val label: String,
    val headerTitle: String,
    val lookbackDays: Long?,
) {
    WEEKLY("Weekly", "WEEKLY PROGRESSION", 7L),
    MONTHLY("Monthly", "MONTHLY PROGRESSION", 30L),
    YEARLY("Yearly", "YEARLY PROGRESSION", 365L),
    ALL("All", "ALL-TIME PROGRESSION", null),
}

enum class ProgressionMetricKey(val label: String) {
    DISTANCE("Distance"),
    ELEVATION("Elev Gain"),
    ENERGY("Energy"),
    AVG_MET("Avg MET"),
    PACK_LOAD("Pack Load"),
    AVG_HR("Avg HR"),
    STEPS("Steps"),
    CADENCE("Cadence"),
    VO2_MAX("VO2 Max"),
    BODY_WEIGHT("Weight"),
    BODY_FAT("Body Fat %"),
    MUSCLE_MASS("Muscle %"),
}

data class NormalizedMetricPoint(
    val xFraction: Float,
    val normalizedY: Float,
    val rawValue: Double,
    val timestampEpochMillis: Long,
)

data class ProgressionMetricSeries(
    val key: ProgressionMetricKey,
    val peakRawValue: Double,
    val points: List<NormalizedMetricPoint>,
)

/**
 * Interactive selectable anchor representing a single ruck on the Relative Metrics timeline,
 * paired with any body-composition measurements recorded near that ruck's date.
 */
data class RuckDatapointAnchor(
    val workout: Workout,
    val xFraction: Float,
    val avgMet: Double,
    val steps: Long = 0L,
    val avgCadenceSpm: Double = 0.0,
    val vo2Max: Double? = null,
    val matchedWeightKg: Double?,
    val matchedWeightTimestampMillis: Long?,
    val matchedBodyFatPercent: Double?,
    val matchedBodyFatTimestampMillis: Long?,
    val matchedMuscleMassPercent: Double?,
    val matchedMuscleTimestampMillis: Long?,
)

data class ProgressionChartData(
    val timeframe: ProgressionTimeframe,
    val filteredWorkouts: List<Workout>,
    val filteredBodySamples: List<BodyCompositionSample>,
    val ruckAnchors: List<RuckDatapointAnchor>,
    val totalDistanceMeters: Double,
    val totalElevationGainMeters: Double,
    val totalCaloriesPandolf: Double,
    val averageMet: Double?,
    val averagePackWeightKg: Double?,
    val averageHeartRate: Int?,
    val totalSteps: Long = 0L,
    val averageCadenceSpm: Double? = null,
    val averageVo2Max: Double? = null,
    val latestWeightKg: Double?,
    val weightDeltaKg: Double?,
    val latestBodyFatPercent: Double?,
    val bodyFatDeltaPercent: Double?,
    val latestMuscleMassPercent: Double?,
    val muscleMassDeltaPercent: Double?,
    val series: List<ProgressionMetricSeries>,
    val startTimestampMillis: Long?,
    val endTimestampMillis: Long?,
) {
    val hasAnyBodyStats: Boolean
        get() = latestWeightKg != null || latestBodyFatPercent != null || latestMuscleMassPercent != null

    val hasAnyTimelineData: Boolean
        get() = filteredWorkouts.isNotEmpty() || filteredBodySamples.any { it.hasAnyProgressionMetric() }
}

object ProgressionSeriesBuilder {

    private const val MILLIS_PER_DAY = 86_400_000L
    private const val BODY_STAT_PAIRING_WINDOW_MILLIS = 48L * 3_600_000L // ±48 hours

    fun filterWorkouts(
        workouts: List<Workout>,
        timeframe: ProgressionTimeframe,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): List<Workout> {
        val cutoff = timeframe.lookbackDays?.let { days ->
            nowEpochMillis - (days * MILLIS_PER_DAY)
        }
        return workouts
            .asSequence()
            .filter { (cutoff == null) || (it.startTimeEpochMillis >= cutoff) }
            .sortedBy { it.startTimeEpochMillis }
            .toList()
    }

    fun filterBodySamples(
        bodySamples: List<BodyCompositionSample>,
        timeframe: ProgressionTimeframe,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): List<BodyCompositionSample> {
        val cutoff = timeframe.lookbackDays?.let { days ->
            nowEpochMillis - (days * MILLIS_PER_DAY)
        }
        return bodySamples
            .asSequence()
            .filter { ((cutoff == null) || (it.timestampEpochMillis >= cutoff)) && it.hasAnyProgressionMetric() }
            .sortedBy { it.timestampEpochMillis }
            .toList()
    }

    /**
     * Finds the index of the ruck anchor closest along the horizontal timeline to [touchXFraction].
     */
    fun findNearestRuckIndex(
        anchors: List<RuckDatapointAnchor>,
        touchXFraction: Float,
    ): Int? {
        if (anchors.isEmpty()) return null
        val clamped = touchXFraction.coerceIn(0f, 1f)
        return anchors.indices.minByOrNull { idx -> abs(anchors[idx].xFraction - clamped) }
    }

    fun buildChartData(
        workouts: List<Workout>,
        timeframe: ProgressionTimeframe,
        nowEpochMillis: Long = System.currentTimeMillis(),
        bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
        activeProfile: SettingsProfile? = null,
    ): ProgressionChartData {
        val filteredWorkouts = filterWorkouts(workouts, timeframe, nowEpochMillis)
        val filteredBody = filterBodySamples(bodyCompositionSamples, timeframe, nowEpochMillis)

        val totalDist = filteredWorkouts.sumOf { it.distanceMeters }
        val totalElev = filteredWorkouts.sumOf { it.totalElevationGainMeters }
        val totalCal = filteredWorkouts.sumOf { it.caloriesPandolf }

        val allBodyFatSamples = bodyCompositionSamples.mapNotNull { s ->
            s.bodyFatPercent?.takeIf { it in 3.0..65.0 }?.let { s.timestampEpochMillis to it }
        }
        val allMuscleSamples = bodyCompositionSamples.mapNotNull { s ->
            s.effectiveMuscleMassPercent()?.takeIf { it in 15.0..95.0 }?.let { s.timestampEpochMillis to it }
        }
        fun calibrationFor(workout: Workout): CorrectedMetCalibration {
            val profile = activeProfile ?: return CorrectedMetCalibration.STANDARD
            if (!profile.useCorrectedMet) return CorrectedMetCalibration.STANDARD
            val nearestBf = allBodyFatSamples.minByOrNull { abs(it.first - workout.startTimeEpochMillis) }?.second
            val nearestMm = allMuscleSamples.minByOrNull { abs(it.first - workout.startTimeEpochMillis) }?.second
            return profile.correctedMetCalibration(
                referenceEpochMillis = workout.startTimeEpochMillis,
                bodyWeightKgOverride = workout.bodyWeightKg,
                bodyFatPercentOverride = nearestBf,
                muscleMassPercentOverride = nearestMm,
            )
        }

        val metValues = filteredWorkouts.map { workout ->
            PandolfCalculator.calculateAverageMet(
                totalCaloriesKcal = workout.caloriesPandolf,
                bodyWeightKg = workout.bodyWeightKg,
                durationSeconds = workout.durationSeconds,
                metCalibration = calibrationFor(workout),
            )
        }
        val stepValues = filteredWorkouts.map { it.effectiveTotalSteps() }
        val cadenceValues = filteredWorkouts.map { it.effectiveAvgCadenceSpm() }

        // Strictly HR-gated VO2 Max: only calculated for workouts that recorded real heart rate.
        val profileRhr = activeProfile?.effectiveRestingHeartRateBpm() ?: Vo2MaxCalculator.DEFAULT_RESTING_HR
        val vo2Values = filteredWorkouts.map { workout ->
            val hasRealHr = workout.avgHeartRate > 0 || workout.samples.any { it.heartRate > 0 }
            if (!hasRealHr) {
                null
            } else {
                val ageAtWorkout = activeProfile?.effectiveAgeYears(workout.startTimeEpochMillis)
                    ?: Vo2MaxCalculator.DEFAULT_AGE_YEARS
                val rhrForWorkout = workout.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()
                    ?.takeIf { it in 35..110 }
                    ?: profileRhr
                val recomputed = Vo2MaxCalculator.estimateFromWorkout(
                    workout = workout,
                    ageYears = ageAtWorkout,
                    restingHeartRate = rhrForWorkout,
                    metCalibration = calibrationFor(workout),
                )
                when {
                    recomputed in 20.0..85.0 -> recomputed
                    workout.estimatedVo2Max in 20.0..85.0 -> workout.estimatedVo2Max
                    else -> null
                }
            }
        }

        val avgMetPeriod = metValues.takeIf { it.isNotEmpty() }?.average()
        val avgPackPeriod = filteredWorkouts.takeIf { it.isNotEmpty() }
            ?.map { it.packWeightKg }
            ?.average()
        val hrWorkouts = filteredWorkouts.filter { it.avgHeartRate > 0 }
        val avgHrPeriod = hrWorkouts.takeIf { it.isNotEmpty() }
            ?.map { it.avgHeartRate }
            ?.average()
            ?.toInt()
        val totalStepsPeriod = stepValues.sum()
        val avgCadencePeriod = cadenceValues.filter { it > 0.0 }.takeIf { it.isNotEmpty() }?.average()
        val avgVo2MaxPeriod = vo2Values.filterNotNull().takeIf { it.isNotEmpty() }?.average()

        val weightPoints = filteredBody.mapNotNull { s ->
            s.weightKg?.takeIf { it > 0.0 }?.let { s.timestampEpochMillis to it }
        }
        val fatPoints = filteredBody.mapNotNull { s ->
            s.bodyFatPercent?.takeIf { it > 0.0 }?.let { s.timestampEpochMillis to it }
        }
        val musclePoints = filteredBody.mapNotNull { s ->
            s.effectiveMuscleMassPercent()?.let { s.timestampEpochMillis to it }
        }

        val latestWeight = weightPoints.lastOrNull()?.second
        val weightDelta = if (weightPoints.size >= 2) weightPoints.last().second - weightPoints.first().second else null
        val latestFat = fatPoints.lastOrNull()?.second
        val fatDelta = if (fatPoints.size >= 2) fatPoints.last().second - fatPoints.first().second else null
        val latestMuscle = musclePoints.lastOrNull()?.second
        val muscleDelta = if (musclePoints.size >= 2) musclePoints.last().second - musclePoints.first().second else null

        val allTimestamps = buildList {
            filteredWorkouts.forEach { add(it.startTimeEpochMillis) }
            filteredBody.forEach { add(it.timestampEpochMillis) }
        }

        if (allTimestamps.isEmpty()) {
            return ProgressionChartData(
                timeframe = timeframe,
                filteredWorkouts = emptyList(),
                filteredBodySamples = emptyList(),
                ruckAnchors = emptyList(),
                totalDistanceMeters = 0.0,
                totalElevationGainMeters = 0.0,
                totalCaloriesPandolf = 0.0,
                averageMet = null,
                averagePackWeightKg = null,
                averageHeartRate = null,
                totalSteps = 0L,
                averageCadenceSpm = null,
                averageVo2Max = null,
                latestWeightKg = null,
                weightDeltaKg = null,
                latestBodyFatPercent = null,
                bodyFatDeltaPercent = null,
                latestMuscleMassPercent = null,
                muscleMassDeltaPercent = null,
                series = emptyList(),
                startTimestampMillis = null,
                endTimestampMillis = null,
            )
        }

        val minTs = allTimestamps.min()
        val maxTs = allTimestamps.max()
        val tsSpan = (maxTs - minTs).coerceAtLeast(0L)

        fun xForTimestamp(ts: Long, index: Int, count: Int): Float {
            if (tsSpan > 0L) {
                return ((ts - minTs).toDouble() / tsSpan.toDouble()).toFloat().coerceIn(0f, 1f)
            }
            return if (count <= 1) 0.5f else index.toFloat() / (count - 1).toFloat()
        }

        fun nearestWithinWindow(
            pairs: List<Pair<Long, Double>>,
            targetTs: Long,
        ): Pair<Long, Double>? {
            val nearest = pairs.minByOrNull { abs(it.first - targetTs) } ?: return null
            return if (abs(nearest.first - targetTs) <= BODY_STAT_PAIRING_WINDOW_MILLIS) nearest else null
        }

        val anchors = filteredWorkouts.mapIndexed { idx, workout ->
            val ts = workout.startTimeEpochMillis
            val matchedW = nearestWithinWindow(weightPoints, ts)
            val matchedBf = nearestWithinWindow(fatPoints, ts)
            val matchedMm = nearestWithinWindow(musclePoints, ts)
            RuckDatapointAnchor(
                workout = workout,
                xFraction = xForTimestamp(ts, idx, filteredWorkouts.size),
                avgMet = metValues[idx],
                steps = stepValues[idx],
                avgCadenceSpm = cadenceValues[idx],
                vo2Max = vo2Values[idx],
                matchedWeightKg = matchedW?.second,
                matchedWeightTimestampMillis = matchedW?.first,
                matchedBodyFatPercent = matchedBf?.second,
                matchedBodyFatTimestampMillis = matchedBf?.first,
                matchedMuscleMassPercent = matchedMm?.second,
                matchedMuscleTimestampMillis = matchedMm?.first,
            )
        }

        fun buildSeriesFromPairs(
            key: ProgressionMetricKey,
            pairs: List<Pair<Long, Double>>,
        ): ProgressionMetricSeries? {
            if (pairs.isEmpty()) return null
            val peak = pairs.maxOf { it.second }
            if (peak <= 0.0) return null

            val points = pairs.mapIndexed { idx, (ts, raw) ->
                NormalizedMetricPoint(
                    xFraction = xForTimestamp(ts, idx, pairs.size),
                    normalizedY = (raw / peak).toFloat().coerceIn(0f, 1f),
                    rawValue = raw,
                    timestampEpochMillis = ts,
                )
            }
            return ProgressionMetricSeries(
                key = key,
                peakRawValue = peak,
                points = points,
            )
        }

        fun buildWorkoutSeries(
            key: ProgressionMetricKey,
            extractor: (Int, Workout) -> Double?,
        ): ProgressionMetricSeries? {
            val pairs = filteredWorkouts.mapIndexedNotNull { idx, workout ->
                val value = extractor(idx, workout)?.coerceAtLeast(0.0) ?: return@mapIndexedNotNull null
                workout.startTimeEpochMillis to value
            }
            return buildSeriesFromPairs(key, pairs)
        }

        val seriesList = buildList {
            buildWorkoutSeries(ProgressionMetricKey.DISTANCE) { _, w -> w.distanceMeters }?.let(::add)
            buildWorkoutSeries(ProgressionMetricKey.ELEVATION) { _, w -> w.totalElevationGainMeters }?.let(::add)
            buildWorkoutSeries(ProgressionMetricKey.ENERGY) { _, w -> w.caloriesPandolf }?.let(::add)
            buildWorkoutSeries(ProgressionMetricKey.AVG_MET) { idx, _ -> metValues[idx] }?.let(::add)
            buildWorkoutSeries(ProgressionMetricKey.PACK_LOAD) { _, w -> w.packWeightKg }?.let(::add)
            // Strictly HR-gated: only include Avg HR line if workouts in this window actually have HR data
            buildWorkoutSeries(ProgressionMetricKey.AVG_HR) { _, w ->
                if (w.avgHeartRate > 0) w.avgHeartRate.toDouble() else null
            }?.let(::add)

            // Row 3: Steps, Cadence, and strictly HR-gated VO2 Max
            buildWorkoutSeries(ProgressionMetricKey.STEPS) { idx, _ ->
                stepValues[idx].takeIf { it > 0L }?.toDouble()
            }?.let(::add)
            buildWorkoutSeries(ProgressionMetricKey.CADENCE) { idx, _ ->
                cadenceValues[idx].takeIf { it > 0.0 }
            }?.let(::add)
            buildWorkoutSeries(ProgressionMetricKey.VO2_MAX) { idx, _ ->
                vo2Values[idx]
            }?.let(::add)

            // Row 4: Body composition trends from Health Connect / manual weigh-ins
            buildSeriesFromPairs(ProgressionMetricKey.BODY_WEIGHT, weightPoints)?.let(::add)
            buildSeriesFromPairs(ProgressionMetricKey.BODY_FAT, fatPoints)?.let(::add)
            buildSeriesFromPairs(ProgressionMetricKey.MUSCLE_MASS, musclePoints)?.let(::add)
        }

        return ProgressionChartData(
            timeframe = timeframe,
            filteredWorkouts = filteredWorkouts,
            filteredBodySamples = filteredBody,
            ruckAnchors = anchors,
            totalDistanceMeters = totalDist,
            totalElevationGainMeters = totalElev,
            totalCaloriesPandolf = totalCal,
            averageMet = avgMetPeriod,
            averagePackWeightKg = avgPackPeriod,
            averageHeartRate = avgHrPeriod,
            totalSteps = totalStepsPeriod,
            averageCadenceSpm = avgCadencePeriod,
            averageVo2Max = avgVo2MaxPeriod,
            latestWeightKg = latestWeight,
            weightDeltaKg = weightDelta,
            latestBodyFatPercent = latestFat,
            bodyFatDeltaPercent = fatDelta,
            latestMuscleMassPercent = latestMuscle,
            muscleMassDeltaPercent = muscleDelta,
            series = seriesList,
            startTimestampMillis = minTs,
            endTimestampMillis = maxTs,
        )
    }
}

@Composable
fun ProgressionCard(
    workouts: List<Workout>,
    activeProfile: SettingsProfile,
    selectedTimeframe: ProgressionTimeframe,
    onSelectTimeframe: (ProgressionTimeframe) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
) {
    val units = activeProfile.units
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION

    val chartData = remember(workouts, bodyCompositionSamples, selectedTimeframe, activeProfile) {
        ProgressionSeriesBuilder.buildChartData(
            workouts = workouts,
            timeframe = selectedTimeframe,
            bodyCompositionSamples = bodyCompositionSamples,
            activeProfile = activeProfile,
        )
    }

    var hiddenMetrics by remember { mutableStateOf(emptySet<ProgressionMetricKey>()) }
    // Clear selected single ruck whenever timeframe or dataset changes
    var selectedRuckIndex by remember(selectedTimeframe, workouts.size) { mutableStateOf<Int?>(null) }

    val selectedAnchor = selectedRuckIndex?.let { idx -> chartData.ruckAnchors.getOrNull(idx) }
    val availableKeys = remember(chartData.series) { chartData.series.map { it.key }.toSet() }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header row: Dynamic title + active profile shortcut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selectedTimeframe.headerTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = "Profile: ${activeProfile.name}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onOpenSettings() },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 4-way selector: Weekly | Monthly | Yearly | All
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ProgressionTimeframe.entries.forEach { option ->
                    val isSelected = option == selectedTimeframe
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable { onSelectTimeframe(option) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = option.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Period Summary Totals Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = UnitFormatter.formatDistance(chartData.totalDistanceMeters, units.distanceUnit),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Distance",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    )
                }
                Column {
                    Text(
                        text = UnitFormatter.formatElevation(chartData.totalElevationGainMeters, units.elevationUnit),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Elev Gain",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = UnitFormatter.formatEnergy(chartData.totalCaloriesPandolf, units.energyUnit),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${chartData.filteredWorkouts.size} ruck${if (chartData.filteredWorkouts.size == 1) "" else "s"}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    )
                }
            }

            // Body Composition Trend Snapshot Strip (Weight, Body Fat %, Muscle Mass % + period deltas)
            if (chartData.hasAnyBodyStats) {
                Spacer(modifier = Modifier.height(8.dp))
                BodyCompositionProgressionStrip(
                    chartData = chartData,
                    units = units,
                    isRedNightVision = isRedNv,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Interactive Multi-Metric Relative Continuous Line Graph (tap or drag to select a single ruck)
            val visibleSeries = remember(chartData.series, hiddenMetrics) {
                chartData.series.filterNot { it.key in hiddenMetrics }
            }

            ProgressionMultiMetricChart(
                chartData = chartData,
                visibleSeries = visibleSeries,
                selectedAnchor = selectedAnchor,
                isRedNightVision = isRedNv,
                onSelectRuckIndex = { newIndex -> selectedRuckIndex = newIndex },
                onClearSelection = { selectedRuckIndex = null },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Mode indicator bar above the 3x3 Metric Button Matrix
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selectedAnchor != null) {
                        val dateLabel = formatSelectedRuckDate(selectedAnchor.workout.startTimeEpochMillis)
                        "RUCK: $dateLabel • ${selectedAnchor.workout.terrain.displayName}"
                    } else {
                        "${selectedTimeframe.label.uppercase(Locale.US)} SUMMARY (TAP GRAPH FOR SINGLE RUCK)"
                    },
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selectedAnchor != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selectedAnchor != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Period Sum ✕",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .clickable { selectedRuckIndex = null }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Compact 3x4 Matrix of Interactive Metric Buttons (~203dp total, matching prior 3x3 height)
            // Row 3 houses Steps, Cadence, and strictly HR-gated VO2 Max.
            ProgressionMetricMatrix3x4(
                chartData = chartData,
                selectedAnchor = selectedAnchor,
                availableKeys = availableKeys,
                hiddenMetrics = hiddenMetrics,
                units = units,
                isRedNightVision = isRedNv,
                onToggleMetric = { key ->
                    if (key in availableKeys) {
                        hiddenMetrics = if (key in hiddenMetrics) {
                            hiddenMetrics - key
                        } else {
                            hiddenMetrics + key
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun ProgressionMetricMatrix3x4(
    chartData: ProgressionChartData,
    selectedAnchor: RuckDatapointAnchor?,
    availableKeys: Set<ProgressionMetricKey>,
    hiddenMetrics: Set<ProgressionMetricKey>,
    units: UnitPreferences,
    isRedNightVision: Boolean,
    onToggleMetric: (ProgressionMetricKey) -> Unit,
) {
    val rows = remember {
        listOf(
            listOf(ProgressionMetricKey.DISTANCE, ProgressionMetricKey.ELEVATION, ProgressionMetricKey.ENERGY),
            listOf(ProgressionMetricKey.AVG_MET, ProgressionMetricKey.PACK_LOAD, ProgressionMetricKey.AVG_HR),
            listOf(ProgressionMetricKey.STEPS, ProgressionMetricKey.CADENCE, ProgressionMetricKey.VO2_MAX),
            listOf(ProgressionMetricKey.BODY_WEIGHT, ProgressionMetricKey.BODY_FAT, ProgressionMetricKey.MUSCLE_MASS),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowKeys.forEach { key ->
                    val hasSeries = key in availableKeys
                    val isVisible = hasSeries && key !in hiddenMetrics
                    val color = metricColor(key, isRedNightVision)
                    val valueText = formatMatrixButtonValue(
                        key = key,
                        chartData = chartData,
                        selectedAnchor = selectedAnchor,
                        units = units,
                    )
                    val isHighlightedPoint = selectedAnchor != null &&
                        isVisible &&
                        valueText != "--" &&
                        valueText != "No HR"

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 47.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    isHighlightedPoint -> color.copy(alpha = 0.14f)
                                    isVisible -> MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                                    else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.28f)
                                },
                            )
                            .border(
                                width = if (isHighlightedPoint) 1.5.dp else 1.dp,
                                color = when {
                                    isHighlightedPoint -> color.copy(alpha = 0.85f)
                                    isVisible -> color.copy(alpha = 0.45f)
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                },
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable(enabled = hasSeries) { onToggleMetric(key) }
                            .padding(horizontal = 5.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isVisible) color else color.copy(alpha = 0.28f)),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = key.label,
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                color = if (isVisible) {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = valueText,
                            modifier = Modifier.fillMaxWidth(),
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = if (isVisible) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BodyCompositionProgressionStrip(
    chartData: ProgressionChartData,
    units: UnitPreferences,
    isRedNightVision: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BodyStatCell(
            label = "Weight",
            value = chartData.latestWeightKg?.let { formatBodyWeight(it, units.weightUnit) } ?: "--",
            delta = chartData.weightDeltaKg?.let { formatSignedWeightDelta(it, units.weightUnit) },
            accent = metricColor(ProgressionMetricKey.BODY_WEIGHT, isRedNightVision),
            alignment = Alignment.Start,
        )
        BodyStatCell(
            label = "Body Fat",
            value = chartData.latestBodyFatPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
            delta = chartData.bodyFatDeltaPercent?.let { formatSignedPercentDelta(it) },
            accent = metricColor(ProgressionMetricKey.BODY_FAT, isRedNightVision),
            alignment = Alignment.CenterHorizontally,
        )
        BodyStatCell(
            label = "Muscle Mass",
            value = chartData.latestMuscleMassPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
            delta = chartData.muscleMassDeltaPercent?.let { formatSignedPercentDelta(it) },
            accent = metricColor(ProgressionMetricKey.MUSCLE_MASS, isRedNightVision),
            alignment = Alignment.End,
        )
    }
}

@Composable
private fun BodyStatCell(
    label: String,
    value: String,
    delta: String?,
    accent: Color,
    alignment: Alignment.Horizontal,
) {
    Column(horizontalAlignment = alignment) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
            )
        }
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (delta != null) {
            Text(
                text = delta,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
            )
        }
    }
}

@Composable
private fun ProgressionMultiMetricChart(
    chartData: ProgressionChartData,
    visibleSeries: List<ProgressionMetricSeries>,
    selectedAnchor: RuckDatapointAnchor?,
    isRedNightVision: Boolean,
    onSelectRuckIndex: (Int?) -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    val surfaceBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
    val highlightLineColor = MaterialTheme.colorScheme.primary
    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    val padXPx = 10f

    fun xToNearestIndex(xPx: Float): Int? {
        val plotW = (canvasWidthPx - padXPx * 2f).coerceAtLeast(1f)
        val frac = ((xPx - padXPx) / plotW).coerceIn(0f, 1f)
        return ProgressionSeriesBuilder.findNearestRuckIndex(chartData.ruckAnchors, frac)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(surfaceBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (!chartData.hasAnyTimelineData) {
            Text(
                text = "No rucks or body stats in this ${chartData.timeframe.label.lowercase(Locale.US)} window.",
                fontSize = 11.sp,
                color = labelColor,
                modifier = Modifier.align(Alignment.Center),
            )
            return
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "RELATIVE METRICS (0–100% OF PERIOD PEAK)",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = labelColor,
                )
                if (chartData.filteredBodySamples.isNotEmpty()) {
                    Text(
                        text = "${chartData.filteredBodySamples.size} weigh-in${if (chartData.filteredBodySamples.size == 1) "" else "s"}",
                        fontSize = 9.sp,
                        color = labelColor,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 4.dp, bottom = 2.dp)
                    .onSizeChanged { size -> canvasWidthPx = size.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(chartData.ruckAnchors, selectedAnchor) {
                        detectTapGestures { offset ->
                            val tappedIndex = xToNearestIndex(offset.x)
                            if (tappedIndex != null) {
                                val alreadySelected = selectedAnchor?.workout?.id ==
                                    chartData.ruckAnchors.getOrNull(tappedIndex)?.workout?.id
                                if (alreadySelected) {
                                    onClearSelection()
                                } else {
                                    onSelectRuckIndex(tappedIndex)
                                }
                            }
                        }
                    }
                    .pointerInput(chartData.ruckAnchors) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                xToNearestIndex(startOffset.x)?.let(onSelectRuckIndex)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                xToNearestIndex(change.position.x)?.let(onSelectRuckIndex)
                            },
                        )
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = size.width
                    val height = size.height
                    if (width <= 0f || height <= 0f) return@Canvas

                    val padTop = 10f
                    val padBottom = 10f
                    val plotWidth = (width - padXPx * 2f).coerceAtLeast(1f)
                    val plotHeight = (height - padTop - padBottom).coerceAtLeast(1f)

                    // Horizontal relative grid lines at 0%, 50%, 100%
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val y = padTop + plotHeight * (1f - frac)
                        drawLine(
                            color = gridColor,
                            start = Offset(padXPx, y),
                            end = Offset(width - padXPx, y),
                            strokeWidth = 1.2f,
                            pathEffect = if (frac == 0f) null else dashEffect,
                        )
                    }

                    // Selected single ruck vertical cursor highlight
                    if (selectedAnchor != null) {
                        val selX = padXPx + selectedAnchor.xFraction * plotWidth
                        drawLine(
                            color = highlightLineColor.copy(alpha = 0.14f),
                            start = Offset(selX, padTop - 4f),
                            end = Offset(selX, height - padBottom + 4f),
                            strokeWidth = 18f,
                        )
                        drawLine(
                            color = highlightLineColor.copy(alpha = 0.85f),
                            start = Offset(selX, padTop - 4f),
                            end = Offset(selX, height - padBottom + 4f),
                            strokeWidth = 2.4f,
                        )
                    }

                    // Draw each metric series as a smooth continuous colored line
                    visibleSeries.forEach { series ->
                        val lineColor = metricColor(series.key, isRedNightVision)
                        val pts = series.points
                        if (pts.isEmpty()) return@forEach

                        val offsets = pts.map { pt ->
                            val x = padXPx + pt.xFraction * plotWidth
                            val y = padTop + plotHeight * (1f - pt.normalizedY)
                            Offset(x, y)
                        }

                        if (offsets.size >= 2) {
                            val path = Path().apply {
                                moveTo(offsets.first().x, offsets.first().y)
                                for (i in 0 until offsets.lastIndex) {
                                    val p0 = offsets[i]
                                    val p1 = offsets[i + 1]
                                    val midX = (p0.x + p1.x) / 2f
                                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                                }
                            }
                            drawPath(
                                path = path,
                                color = if (selectedAnchor != null) lineColor.copy(alpha = 0.72f) else lineColor,
                                style = Stroke(
                                    width = if (pts.size > 20) 3.4f else 4.2f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }

                        // Subtle regular point markers
                        val normalRadius = if (pts.size > 18) 2.2f else 3.4f
                        val matchedTs = selectedAnchor?.matchedTimestampFor(series.key)

                        pts.forEachIndexed { idx, pt ->
                            val center = offsets[idx]
                            val isSelectedPoint = matchedTs != null && pt.timestampEpochMillis == matchedTs
                            if (!isSelectedPoint) {
                                drawCircle(
                                    color = surfaceBg,
                                    radius = normalRadius + 1.3f,
                                    center = center,
                                )
                                drawCircle(
                                    color = if (selectedAnchor != null) lineColor.copy(alpha = 0.55f) else lineColor,
                                    radius = normalRadius,
                                    center = center,
                                )
                            }
                        }

                        // Draw highlighted ring + enlarged core dot on top for the selected ruck's datapoint
                        if (matchedTs != null) {
                            val selectedIdx = pts.indexOfFirst { it.timestampEpochMillis == matchedTs }
                            if (selectedIdx >= 0) {
                                val center = offsets[selectedIdx]
                                drawCircle(
                                    color = lineColor.copy(alpha = 0.28f),
                                    radius = 12f,
                                    center = center,
                                )
                                drawCircle(
                                    color = surfaceBg,
                                    radius = 7.6f,
                                    center = center,
                                )
                                drawCircle(
                                    color = lineColor,
                                    radius = 5.4f,
                                    center = center,
                                )
                            }
                        }
                    }
                }
            }

            // X-axis date range labels
            val startLabel = chartData.startTimestampMillis?.let { formatAxisDate(it, chartData.timeframe) } ?: ""
            val endLabel = chartData.endTimestampMillis?.let { formatAxisDate(it, chartData.timeframe) } ?: ""
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = startLabel, fontSize = 9.sp, color = labelColor)
                if (chartData.startTimestampMillis != chartData.endTimestampMillis) {
                    Text(text = endLabel, fontSize = 9.sp, color = labelColor)
                }
            }
        }
    }
}

private fun RuckDatapointAnchor.matchedTimestampFor(key: ProgressionMetricKey): Long? = when (key) {
    ProgressionMetricKey.DISTANCE,
    ProgressionMetricKey.ELEVATION,
    ProgressionMetricKey.ENERGY,
    ProgressionMetricKey.AVG_MET,
    ProgressionMetricKey.PACK_LOAD,
    -> workout.startTimeEpochMillis

    ProgressionMetricKey.AVG_HR -> if (workout.avgHeartRate > 0) workout.startTimeEpochMillis else null
    ProgressionMetricKey.STEPS -> if (steps > 0L) workout.startTimeEpochMillis else null
    ProgressionMetricKey.CADENCE -> if (avgCadenceSpm > 0.0) workout.startTimeEpochMillis else null
    ProgressionMetricKey.VO2_MAX -> if (vo2Max != null) workout.startTimeEpochMillis else null
    ProgressionMetricKey.BODY_WEIGHT -> matchedWeightTimestampMillis
    ProgressionMetricKey.BODY_FAT -> matchedBodyFatTimestampMillis
    ProgressionMetricKey.MUSCLE_MASS -> matchedMuscleTimestampMillis
}

internal fun formatMatrixButtonValue(
    key: ProgressionMetricKey,
    chartData: ProgressionChartData,
    selectedAnchor: RuckDatapointAnchor?,
    units: UnitPreferences,
): String {
    if (selectedAnchor != null) {
        val w = selectedAnchor.workout
        return when (key) {
            ProgressionMetricKey.DISTANCE -> UnitFormatter.formatDistance(w.distanceMeters, units.distanceUnit)
            ProgressionMetricKey.ELEVATION -> UnitFormatter.formatElevation(w.totalElevationGainMeters, units.elevationUnit)
            ProgressionMetricKey.ENERGY -> UnitFormatter.formatEnergy(w.caloriesPandolf, units.energyUnit)
            ProgressionMetricKey.AVG_MET -> String.format(Locale.US, "%.1f MET", selectedAnchor.avgMet)
            ProgressionMetricKey.PACK_LOAD -> UnitFormatter.formatWeight(w.packWeightKg, units.weightUnit)
            ProgressionMetricKey.AVG_HR -> if (w.avgHeartRate > 0) "${w.avgHeartRate} bpm" else "No HR"
            ProgressionMetricKey.STEPS -> if (selectedAnchor.steps > 0L) {
                UnitFormatter.formatCompactSteps(selectedAnchor.steps)
            } else {
                "--"
            }
            ProgressionMetricKey.CADENCE -> UnitFormatter.formatCadence(selectedAnchor.avgCadenceSpm)
            ProgressionMetricKey.VO2_MAX -> selectedAnchor.vo2Max?.let {
                String.format(Locale.US, "%.1f", it)
            } ?: if (w.avgHeartRate <= 0) "No HR" else "--"
            ProgressionMetricKey.BODY_WEIGHT -> selectedAnchor.matchedWeightKg?.let {
                formatBodyWeight(it, units.weightUnit)
            } ?: "--"
            ProgressionMetricKey.BODY_FAT -> selectedAnchor.matchedBodyFatPercent?.let {
                String.format(Locale.US, "%.1f%%", it)
            } ?: "--"
            ProgressionMetricKey.MUSCLE_MASS -> selectedAnchor.matchedMuscleMassPercent?.let {
                String.format(Locale.US, "%.1f%%", it)
            } ?: "--"
        }
    }

    // Period summary / sum mode (when not selecting a single ruck datapoint)
    return when (key) {
        ProgressionMetricKey.DISTANCE -> if (chartData.filteredWorkouts.isNotEmpty()) {
            UnitFormatter.formatDistance(chartData.totalDistanceMeters, units.distanceUnit)
        } else {
            "--"
        }
        ProgressionMetricKey.ELEVATION -> if (chartData.filteredWorkouts.isNotEmpty()) {
            UnitFormatter.formatElevation(chartData.totalElevationGainMeters, units.elevationUnit)
        } else {
            "--"
        }
        ProgressionMetricKey.ENERGY -> if (chartData.filteredWorkouts.isNotEmpty()) {
            UnitFormatter.formatEnergy(chartData.totalCaloriesPandolf, units.energyUnit)
        } else {
            "--"
        }
        ProgressionMetricKey.AVG_MET -> chartData.averageMet?.let {
            String.format(Locale.US, "%.1f MET", it)
        } ?: "--"
        ProgressionMetricKey.PACK_LOAD -> chartData.averagePackWeightKg?.let {
            UnitFormatter.formatWeight(it, units.weightUnit)
        } ?: "--"
        ProgressionMetricKey.AVG_HR -> chartData.averageHeartRate?.let { "$it bpm" } ?: "--"
        ProgressionMetricKey.STEPS -> if (chartData.totalSteps > 0L) {
            UnitFormatter.formatCompactSteps(chartData.totalSteps)
        } else {
            "--"
        }
        ProgressionMetricKey.CADENCE -> chartData.averageCadenceSpm?.let {
            UnitFormatter.formatCadence(it)
        } ?: "--"
        ProgressionMetricKey.VO2_MAX -> chartData.averageVo2Max?.let {
            String.format(Locale.US, "%.1f", it)
        } ?: "--"
        ProgressionMetricKey.BODY_WEIGHT -> chartData.latestWeightKg?.let {
            formatBodyWeight(it, units.weightUnit)
        } ?: "--"
        ProgressionMetricKey.BODY_FAT -> chartData.latestBodyFatPercent?.let {
            String.format(Locale.US, "%.1f%%", it)
        } ?: "--"
        ProgressionMetricKey.MUSCLE_MASS -> chartData.latestMuscleMassPercent?.let {
            String.format(Locale.US, "%.1f%%", it)
        } ?: "--"
    }
}

internal fun metricColor(
    key: ProgressionMetricKey,
    isRedNightVision: Boolean,
): Color = if (isRedNightVision) {
    when (key) {
        ProgressionMetricKey.DISTANCE -> Color(0xFFFF3B30)
        ProgressionMetricKey.ELEVATION -> Color(0xFFFF6E40)
        ProgressionMetricKey.ENERGY -> Color(0xFFD32F2F)
        ProgressionMetricKey.AVG_MET -> Color(0xFFFF8A80)
        ProgressionMetricKey.PACK_LOAD -> Color(0xFFB71C1C)
        ProgressionMetricKey.AVG_HR -> Color(0xFFFF1744)
        ProgressionMetricKey.STEPS -> Color(0xFFFF5722)
        ProgressionMetricKey.CADENCE -> Color(0xFFFFAB91)
        ProgressionMetricKey.VO2_MAX -> Color(0xFFFF1744)
        ProgressionMetricKey.BODY_WEIGHT -> Color(0xFFFF5252)
        ProgressionMetricKey.BODY_FAT -> Color(0xFFFF9E80)
        ProgressionMetricKey.MUSCLE_MASS -> Color(0xFFE53935)
    }
} else {
    when (key) {
        ProgressionMetricKey.DISTANCE -> Color(0xFF0288D1) // Ocean Blue
        ProgressionMetricKey.ELEVATION -> Color(0xFF2E7D32) // Forest Green
        ProgressionMetricKey.ENERGY -> Color(0xFFF57C00) // Warm Amber
        ProgressionMetricKey.AVG_MET -> Color(0xFF8E24AA) // Vivid Purple
        ProgressionMetricKey.PACK_LOAD -> Color(0xFF00897B) // Tactical Teal
        ProgressionMetricKey.AVG_HR -> Color(0xFFD32F2F) // Crimson Red
        ProgressionMetricKey.STEPS -> Color(0xFF00ACC1) // Crisp Cyan
        ProgressionMetricKey.CADENCE -> Color(0xFFFFB300) // Gold Amber
        ProgressionMetricKey.VO2_MAX -> Color(0xFFE91E63) // Vibrant Rose
        ProgressionMetricKey.BODY_WEIGHT -> Color(0xFF3949AB) // Deep Indigo
        ProgressionMetricKey.BODY_FAT -> Color(0xFFEC407A) // Coral Magenta
        ProgressionMetricKey.MUSCLE_MASS -> Color(0xFF7CB342) // Olive Emerald
    }
}

private fun formatBodyWeight(weightKg: Double, unit: WeightUnit): String {
    return when (unit) {
        WeightUnit.KILOGRAMS -> String.format(Locale.US, "%.1f kg", weightKg)
        WeightUnit.POUNDS -> String.format(Locale.US, "%.1f lbs", weightKg * UnitFormatter.LBS_PER_KG)
    }
}

private fun formatSignedWeightDelta(deltaKg: Double, unit: WeightUnit): String {
    val converted = when (unit) {
        WeightUnit.KILOGRAMS -> deltaKg
        WeightUnit.POUNDS -> deltaKg * UnitFormatter.LBS_PER_KG
    }
    val suffix = if (unit == WeightUnit.KILOGRAMS) "kg" else "lbs"
    return String.format(Locale.US, "%+.1f %s", converted, suffix)
}

private fun formatSignedPercentDelta(deltaPct: Double): String {
    return String.format(Locale.US, "%+.1f%%", deltaPct)
}

private fun formatAxisDate(
    epochMillis: Long,
    timeframe: ProgressionTimeframe,
): String {
    val pattern = when (timeframe) {
        ProgressionTimeframe.WEEKLY, ProgressionTimeframe.MONTHLY -> "MMM d"
        ProgressionTimeframe.YEARLY, ProgressionTimeframe.ALL -> "MMM d, yy"
    }
    return SimpleDateFormat(pattern, Locale.US).format(Date(epochMillis))
}

private fun formatSelectedRuckDate(epochMillis: Long): String {
    return SimpleDateFormat("MMM d, yy", Locale.US).format(Date(epochMillis))
}
