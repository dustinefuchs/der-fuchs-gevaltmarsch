package com.example.derfuchsgewaltmarsch.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgewaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgewaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgewaltmarsch.core.export.GpxExporter
import com.example.derfuchsgewaltmarsch.core.export.KmlExporter
import com.example.derfuchsgewaltmarsch.core.models.BirthDateUtils
import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgewaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgewaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.MileSplit
import com.example.derfuchsgewaltmarsch.core.models.NightModePreference
import com.example.derfuchsgewaltmarsch.core.models.PaceUnit
import com.example.derfuchsgewaltmarsch.core.models.ProfileGender
import com.example.derfuchsgewaltmarsch.core.models.RuckSample
import com.example.derfuchsgewaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgewaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgewaltmarsch.export.DownloadsFileSaver
import com.example.derfuchsgewaltmarsch.export.SavedExportFile
import com.example.derfuchsgewaltmarsch.tracking.PhoneHrGate
import com.example.derfuchsgewaltmarsch.ui.theme.LocalNightMode
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutDetailScreen(
    workout: Workout,
    units: UnitPreferences,
    birthDateIso: String? = null,
    activeProfile: SettingsProfile? = null,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
    mapType: MapTypePreference = MapTypePreference.SATELLITE,
    csvExportThinningIntervalSec: Int = 10,
    onHealthConnectBadgeClick: (() -> Unit)? = null,
    onMapTypeChange: (MapTypePreference) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var isMapGestureActive by remember { mutableStateOf(false) }
    var lastSavedExport by remember { mutableStateOf<Pair<SavedExportFile, String>?>(null) }
    var exportStatusMessage by remember { mutableStateOf<String?>(null) }

    val dateFormat = SimpleDateFormat("EEEE, MMM d, yyyy • HH:mm", Locale.US)
    val dateStr = dateFormat.format(Date(workout.startTimeEpochMillis))
    val durationMin = workout.durationSeconds / 60
    val durationSec = workout.durationSeconds % 60

    val paceStr = UnitFormatter.formatPace(workout.avgPaceSecPerMile, units.paceUnit)
    val rehydrationAdvice = UnitFormatter.formatRehydrationRecommendation(workout.sweatLossMl, units.fluidUnit)

    val useKmSplits = units.distanceUnit == DistanceUnit.KILOMETERS || units.paceUnit == PaceUnit.MIN_PER_KM
    val displaySplits = remember(workout, useKmSplits) {
        if (workout.samples.isNotEmpty()) {
            SplitCalculator.computeSplits(
                samples = workout.samples,
                splitUnitMeters = if (useKmSplits) SplitCalculator.METERS_PER_KM else SplitCalculator.METERS_PER_MILE,
                unitLabel = if (useKmSplits) "km" else "mile",
            )
        } else {
            workout.splits
        }
    }

    val hasHeartRate = remember(workout) {
        PhoneHrGate.hasHeartRateData(workout)
    }
    val hasCadenceData = remember(workout.samples) {
        workout.samples.any { it.cadenceSpm.isFinite() && it.cadenceSpm > 0.0 }
    }
    val effectiveBirthDateIso = activeProfile?.birthDateIso ?: birthDateIso
    val effectiveGender = activeProfile?.gender ?: ProfileGender.UNSPECIFIED
    val ageAtWorkout = remember(effectiveBirthDateIso, workout.startTimeEpochMillis) {
        BirthDateUtils.calculateAgeYears(effectiveBirthDateIso, workout.startTimeEpochMillis)
    }
    val metCalibration = remember(activeProfile, bodyCompositionSamples, workout.startTimeEpochMillis, workout.bodyWeightKg) {
        val profile = activeProfile ?: return@remember CorrectedMetCalibration.STANDARD
        val nearestBodyFat = bodyCompositionSamples
            .mapNotNull { s -> s.bodyFatPercent?.takeIf { it in 3.0..65.0 }?.let { s.timestampEpochMillis to it } }
            .minByOrNull { abs(it.first - workout.startTimeEpochMillis) }
            ?.second
        val nearestMuscle = bodyCompositionSamples
            .mapNotNull { s -> s.effectiveMuscleMassPercent()?.takeIf { it in 15.0..95.0 }?.let { s.timestampEpochMillis to it } }
            .minByOrNull { abs(it.first - workout.startTimeEpochMillis) }
            ?.second
        profile.correctedMetCalibration(
            referenceEpochMillis = workout.startTimeEpochMillis,
            bodyWeightKgOverride = workout.bodyWeightKg,
            bodyFatPercentOverride = nearestBodyFat,
            muscleMassPercentOverride = nearestMuscle,
        )
    }
    val workoutRhr = remember(workout, activeProfile) {
        workout.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()?.takeIf { it in 35..110 }
            ?: activeProfile?.restingHeartRateBpmOrNull()
    }
    val effectiveVo2Max = remember(workout, ageAtWorkout, hasHeartRate, metCalibration, workoutRhr) {
        if (!hasHeartRate) {
            0.0
        } else if (ageAtWorkout != null || metCalibration.isCorrected || workoutRhr != null) {
            Vo2MaxCalculator.estimateFromWorkout(
                workout = workout,
                ageYears = ageAtWorkout ?: Vo2MaxCalculator.DEFAULT_AGE_YEARS,
                restingHeartRate = workoutRhr ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
                metCalibration = metCalibration,
            ).takeIf { it > 0.0 } ?: workout.estimatedVo2Max
        } else if (workout.estimatedVo2Max > 0.0) {
            workout.estimatedVo2Max
        } else {
            Vo2MaxCalculator.estimateFromWorkout(workout)
        }
    }
    val vo2Feedback = remember(effectiveVo2Max, ageAtWorkout, effectiveGender, workoutRhr) {
        Vo2MaxCalculator.buildFeedback(
            vo2Max = effectiveVo2Max,
            ageYears = ageAtWorkout,
            gender = effectiveGender,
            restingHeartRate = workoutRhr,
        )
    }
    val effectiveRecoveryHours = remember(workout, hasHeartRate, ageAtWorkout, workoutRhr) {
        if (hasHeartRate && workoutRhr != null && workout.avgHeartRate > 0) {
            PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
                durationSeconds = workout.durationSeconds,
                bodyWeightKg = workout.bodyWeightKg,
                packWeightKg = workout.packWeightKg,
                avgHeartRate = workout.avgHeartRate,
                userAge = ageAtWorkout ?: Vo2MaxCalculator.DEFAULT_AGE_YEARS,
                restingHeartRate = workoutRhr,
            )
        } else {
            workout.recoveryTimeHours
        }
    }
    val (minSpeedMps, maxSpeedMps) = remember(workout.samples) {
        SpeedHeatmapPalette.computeSpeedBounds(workout.samples)
    }

    // Synchronized Sliding Timeframe Box + Discrete Time Slider state
    // (sliderPosition runs 0f..1f across the currently active timeframe window)
    var windowRange by remember(workout.id) { mutableStateOf(TimeframeWindowRange.FULL) }
    var sliderPosition by remember(workout.id) { mutableFloatStateOf(0f) }
    var isPlaying by remember(workout.id) { mutableStateOf(false) }
    var isFullScreenMap by remember(workout.id) { mutableStateOf(false) }
    var savedMapCamera by remember(workout.id) { mutableStateOf<MapCameraSnapshot?>(null) }

    LaunchedEffect(isPlaying, workout.id) {
        if (!isPlaying) return@LaunchedEffect
        if (sliderPosition >= 0.999f) {
            sliderPosition = 0f
        }
        while (isPlaying && sliderPosition < 1f) {
            delay(32.milliseconds)
            sliderPosition = (sliderPosition + 0.0032f).coerceAtMost(1f)
        }
        isPlaying = false
    }

    val resolvedWindow = remember(workout.samples, windowRange) {
        TimeframeWindowMath.resolveWindow(workout.samples, windowRange)
    }
    val selectedSampleIndex = remember(workout.samples, resolvedWindow, sliderPosition) {
        TimeframeWindowMath.resolveSampleIndexInWindow(
            samples = workout.samples,
            resolvedWindow = resolvedWindow,
            discreteSliderPosition = sliderPosition,
        )
    }
    val windowSamples = remember(workout.samples, resolvedWindow) {
        if (workout.samples.isEmpty()) {
            emptyList()
        } else {
            workout.samples.subList(resolvedWindow.startIndex, resolvedWindow.endIndex + 1)
        }
    }
    val localSelectedIndex = (selectedSampleIndex - resolvedWindow.startIndex)
        .coerceIn(0, (windowSamples.lastIndex).coerceAtLeast(0))

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
        topBar = {
            TopAppBar(
                title = { AppHeaderTitle("Workout Details") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        SettingsCogIcon(
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .verticalScroll(scrollState, enabled = !isMapGestureActive),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = dateStr,
                    fontSize = 13.sp,
                    color = Color.Gray,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!TestRuckDataGenerator.isTestWorkoutId(workout.id)) {
                    Spacer(modifier = Modifier.width(8.dp))
                    HealthConnectSyncBadge(
                        state = WorkoutUnionMerger.resolveSyncBadgeState(workout),
                        onClick = onHealthConnectBadgeClick,
                    )
                }
            }
            Text(
                text = UnitFormatter.formatDistance(workout.distanceMeters, units.distanceUnit),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Main Stats Grid
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StatItem(
                            title = "Duration",
                            value = String.format(Locale.US, "%02d:%02d", durationMin, durationSec),
                        )
                        StatItem(title = "Avg Pace", value = paceStr)
                        StatItem(
                            title = "Pack Load",
                            value = UnitFormatter.formatWeight(workout.packWeightKg, units.weightUnit),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val avgMet = PandolfCalculator.calculateAverageMet(
                        totalCaloriesKcal = workout.caloriesPandolf,
                        bodyWeightKg = workout.bodyWeightKg,
                        durationSeconds = workout.durationSeconds,
                        metCalibration = metCalibration,
                    )
                    val metLabel = if (metCalibration.isCorrected) "Corr. MET" else "Avg MET"

                    if (hasHeartRate) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatItem(
                                title = "Elev Gain",
                                value = UnitFormatter.formatElevation(workout.totalElevationGainMeters, units.elevationUnit),
                            )
                            StatItem(
                                title = "Pandolf",
                                value = UnitFormatter.formatEnergy(workout.caloriesPandolf, units.energyUnit),
                            )
                            StatItem(
                                title = "HR Energy",
                                value = UnitFormatter.formatEnergy(workout.caloriesHeartRate, units.energyUnit),
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatItem(
                                title = "Terrain",
                                value = "${workout.terrain.displayName} (${String.format(Locale.US, "%.1fx", workout.terrain.pandolfFactor)})",
                            )
                            StatItem(
                                title = metLabel,
                                value = String.format(Locale.US, "%.1f MET", avgMet),
                            )
                            StatItem(
                                title = "Avg HR",
                                value = if (workout.avgHeartRate > 0) "${workout.avgHeartRate} bpm" else "--",
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatItem(
                                title = "Est. VO2 Max",
                                value = if (effectiveVo2Max > 0.0) {
                                    String.format(Locale.US, "%.1f mL/kg/min", effectiveVo2Max)
                                } else {
                                    "--"
                                },
                            )
                            StatItem(
                                title = if (ageAtWorkout != null || effectiveGender == ProfileGender.MALE || effectiveGender == ProfileGender.FEMALE) {
                                    "Tier (${vo2Feedback.bracket.label})"
                                } else {
                                    "Aerobic Tier"
                                },
                                value = vo2Feedback.tier,
                            )
                            StatItem(
                                title = "Max HR",
                                value = if (workout.maxHeartRate > 0) "${workout.maxHeartRate} bpm" else "--",
                            )
                        }
                    } else {
                        // Recorded without an external HR monitor: strictly omit HR Energy, Avg/Max HR & HR-based VO2 Max
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatItem(
                                title = "Elev Gain",
                                value = UnitFormatter.formatElevation(workout.totalElevationGainMeters, units.elevationUnit),
                            )
                            StatItem(
                                title = "Pandolf",
                                value = UnitFormatter.formatEnergy(workout.caloriesPandolf, units.energyUnit),
                            )
                            StatItem(
                                title = metLabel,
                                value = String.format(Locale.US, "%.1f MET", avgMet),
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatItem(
                                title = "Terrain",
                                value = "${workout.terrain.displayName} (${String.format(Locale.US, "%.1fx", workout.terrain.pandolfFactor)})",
                            )
                        }
                    }

                    val totalSteps = workout.effectiveTotalSteps()
                    val avgCadence = workout.effectiveAvgCadenceSpm()
                    val avgStride = workout.effectiveAvgStrideLengthMeters()
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StatItem(
                            title = "Steps",
                            value = UnitFormatter.formatSteps(totalSteps),
                        )
                        StatItem(
                            title = "Avg Cadence",
                            value = UnitFormatter.formatCadence(avgCadence),
                        )
                        StatItem(
                            title = "Avg Stride",
                            value = UnitFormatter.formatStrideLength(avgStride, units.elevationUnit),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Route Map (Satellite or Topographic) with integrated header inside the tile
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (mapType == MapTypePreference.TOPOGRAPHIC) {
                                "TOPOGRAPHIC SPEED HEATMAP"
                            } else {
                                "SATELLITE SPEED HEATMAP"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Text(
                            text = if (resolvedWindow.isTruncated) {
                                "${formatElapsedClock(resolvedWindow.windowStartSec)}–${formatElapsedClock(resolvedWindow.windowEndSec)} • ${UnitFormatter.formatDistance(resolvedWindow.windowDistanceMeters, units.distanceUnit)}"
                            } else {
                                "Tap ⛶ Full to expand"
                            },
                            fontSize = 9.sp,
                            fontWeight = if (resolvedWindow.isTruncated) FontWeight.Bold else FontWeight.Normal,
                            color = if (resolvedWindow.isTruncated) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            },
                            maxLines = 1,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        if (isFullScreenMap) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        } else {
                            SatelliteMapView(
                                samples = workout.samples,
                                selectedSampleIndex = selectedSampleIndex,
                                units = units,
                                mapType = mapType,
                                onMapTypeChange = onMapTypeChange,
                                isLiveMode = false,
                                showFollowToggle = false,
                                isFullScreen = false,
                                cornerRadius = 0.dp,
                                initialCameraSnapshot = savedMapCamera,
                                onCameraSnapshotChange = { savedMapCamera = it },
                                onToggleFullScreen = { isFullScreenMap = true },
                                onMapGestureActiveChange = { isMapGestureActive = it },
                                activeWindowStartIndex = resolvedWindow.startIndex,
                                activeWindowEndIndex = resolvedWindow.endIndex,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            if (windowSamples.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                ElevationProfileChart(
                    samples = windowSamples,
                    selectedSampleIndex = localSelectedIndex,
                    elevationUnit = units.elevationUnit,
                    minSpeedMpsOverride = minSpeedMps,
                    maxSpeedMpsOverride = maxSpeedMps,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                )
            }

            if (hasCadenceData && windowSamples.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                CadenceProfileChart(
                    samples = windowSamples,
                    selectedSampleIndex = localSelectedIndex,
                    minSpeedMpsOverride = minSpeedMps,
                    maxSpeedMpsOverride = maxSpeedMps,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                )
            }

            if (hasHeartRate && windowSamples.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                HeartRateProfileChart(
                    samples = windowSamples,
                    selectedSampleIndex = localSelectedIndex,
                    minSpeedMpsOverride = minSpeedMps,
                    maxSpeedMpsOverride = maxSpeedMps,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Post-Workout Insights Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "POST-WORKOUT INSIGHTS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "💧 Est. Sweat Loss: ${UnitFormatter.formatFluid(workout.sweatLossMl, units.fluidUnit)}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = rehydrationAdvice,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                    )

                    if (hasHeartRate && effectiveVo2Max > 0.0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "🫁 Est. VO2 Max: ${String.format(Locale.US, "%.1f", effectiveVo2Max)} mL/kg/min (${vo2Feedback.tier})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = vo2Feedback.summary,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                        )
                        vo2Feedback.nextTierHint?.let { hint ->
                            Text(
                                text = hint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        if (workout.avgHeartRate > 0) {
                            val hrZone = Vo2MaxCalculator.heartRateZoneLabel(
                                avgHeartRate = workout.avgHeartRate,
                                ageYears = ageAtWorkout ?: Vo2MaxCalculator.DEFAULT_AGE_YEARS,
                                restingHeartRate = workoutRhr,
                            )
                            Text(
                                text = "❤️ Avg Effort: $hrZone",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.88f),
                            )
                        }
                    }

                    if (metCalibration.isCorrected) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = String.format(
                                Locale.US,
                                "⚡ Corrected MET (%s): 1 MET = %.2f mL/kg/min (%.2f× std)",
                                metCalibration.equationName,
                                metCalibration.rmrVo2MlKgMin,
                                metCalibration.metMultiplierVsStandard,
                            ),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.88f),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "🔋 Est. Recovery Time: ${effectiveRecoveryHours.roundToInt()} Hours",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Splits Table
            Text(
                text = if (useKmSplits) "PER-KM SPLITS" else "PER-MILE SPLITS",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Gray,
            )
            Spacer(modifier = Modifier.height(6.dp))
            SplitsTable(
                splits = displaySplits,
                units = units,
                splitHeader = if (useKmSplits) "Km" else "Mile",
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Export Options (saves directly to Downloads/DerFuchsGewaltmarsch/ with optional Share)
            Text(
                text = "EXPORT WORKOUT (DOWNLOADS/${DownloadsFileSaver.SUBFOLDER_NAME.uppercase(Locale.US)})",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Gray,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val gpx = GpxExporter.exportToGpx(workout)
                            val fileName = CsvExporterImporter.defaultSingleWorkoutFileName(workout, "gpx")
                            DownloadsFileSaver.saveTextToDownloads(context, fileName, "application/gpx+xml", gpx)
                        }.onSuccess { saved ->
                            lastSavedExport = saved to "application/gpx+xml"
                            val msg = "Saved to ${saved.displayPath}"
                            exportStatusMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }.onFailure { err ->
                            val msg = "GPX export failed: ${err.message ?: "unknown error"}"
                            exportStatusMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("GPX", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val kml = KmlExporter.exportToKml(workout)
                            val fileName = CsvExporterImporter.defaultSingleWorkoutFileName(workout, "kml")
                            DownloadsFileSaver.saveTextToDownloads(
                                context,
                                fileName,
                                "application/vnd.google-earth.kml+xml",
                                kml,
                            )
                        }.onSuccess { saved ->
                            lastSavedExport = saved to "application/vnd.google-earth.kml+xml"
                            val msg = "Saved to ${saved.displayPath}"
                            exportStatusMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }.onFailure { err ->
                            val msg = "KML export failed: ${err.message ?: "unknown error"}"
                            exportStatusMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("KML", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val csv = CsvExporterImporter.exportToCsv(
                                workout = workout,
                                thinningIntervalSec = csvExportThinningIntervalSec,
                            )
                            val fileName = CsvExporterImporter.defaultSingleWorkoutFileName(workout, "csv")
                            DownloadsFileSaver.saveTextToDownloads(
                                context,
                                fileName,
                                CsvExporterImporter.MIME_TYPE_CSV,
                                csv,
                            )
                        }.onSuccess { saved ->
                            lastSavedExport = saved to CsvExporterImporter.MIME_TYPE_CSV
                            val msg = "Saved to ${saved.displayPath}"
                            exportStatusMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }.onFailure { err ->
                            val msg = "CSV export failed: ${err.message ?: "unknown error"}"
                            exportStatusMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("CSV", fontSize = 12.sp)
                }
            }
            exportStatusMessage?.let { status ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = status,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            lastSavedExport?.let { (saved, mime) ->
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = {
                        DownloadsFileSaver.shareSavedFile(
                            context = context,
                            saved = saved,
                            mimeType = mime,
                            chooserTitle = "Share ${saved.fileName}",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Share ${saved.fileName}", fontSize = 12.sp)
                }
            }

            // Generous bottom scroll clearance so Insights, Splits, and Export/Share stay completely readable above the floating dual-track scrubber
            Spacer(modifier = Modifier.height(if (workout.samples.size >= 2) 204.dp else 48.dp))
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
        }

        if (workout.samples.size >= 2 && !isFullScreenMap) {
            FoxTimeScrubberCard(
                samples = workout.samples,
                selectedSampleIndex = selectedSampleIndex,
                sliderPosition = sliderPosition,
                windowRange = windowRange,
                resolvedWindow = resolvedWindow,
                isPlaying = isPlaying,
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
                hasHeartRate = hasHeartRate,
                hasCadence = hasCadenceData,
                units = units,
                onSliderChange = { newPos ->
                    isPlaying = false
                    sliderPosition = newPos
                },
                onWindowRangeChange = { nextRange ->
                    isPlaying = false
                    windowRange = nextRange
                },
                onTogglePlay = {
                    isPlaying = !isPlaying
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        if (isFullScreenMap) {
            WorkoutFullScreenMapOverlay(
                workout = workout,
                selectedSampleIndex = selectedSampleIndex,
                sliderPosition = sliderPosition,
                windowRange = windowRange,
                resolvedWindow = resolvedWindow,
                isPlaying = isPlaying,
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
                hasHeartRate = hasHeartRate,
                units = units,
                mapType = mapType,
                savedMapCamera = savedMapCamera,
                onSavedMapCameraChange = { savedMapCamera = it },
                onMapTypeChange = onMapTypeChange,
                onSliderChange = { next ->
                    isPlaying = false
                    sliderPosition = next
                },
                onWindowRangeChange = { nextRange ->
                    isPlaying = false
                    windowRange = nextRange
                },
                onTogglePlay = { isPlaying = !isPlaying },
                onExit = { isFullScreenMap = false },
            )
        }
    }
}

@Composable
private fun WorkoutFullScreenMapOverlay(
    workout: Workout,
    selectedSampleIndex: Int,
    sliderPosition: Float,
    windowRange: TimeframeWindowRange,
    resolvedWindow: ResolvedTimeframeWindow,
    isPlaying: Boolean,
    minSpeedMps: Double,
    maxSpeedMps: Double,
    hasHeartRate: Boolean,
    units: UnitPreferences,
    mapType: MapTypePreference,
    savedMapCamera: MapCameraSnapshot?,
    onSavedMapCameraChange: (MapCameraSnapshot) -> Unit,
    onMapTypeChange: (MapTypePreference) -> Unit,
    onSliderChange: (Float) -> Unit,
    onWindowRangeChange: (TimeframeWindowRange) -> Unit,
    onTogglePlay: () -> Unit,
    onExit: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val hudBg = if (isRedNv) Color(0xF0120404) else Color(0xEB0D161D)
    val hudBorder = if (isRedNv) Color(0x66CC3333) else Color(0x44FFFFFF)
    val labelColor = if (isRedNv) Color(0xFFAA4444) else Color(0xFF90A4AE)
    val valueColor = if (isRedNv) Color(0xFFFF4D4D) else Color.White
    val sliderAccent = if (isRedNv) Color(0xFFCC3333) else Color(0xFFFF9800)

    BackHandler(enabled = true) {
        onExit()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        SatelliteMapView(
            samples = workout.samples,
            selectedSampleIndex = selectedSampleIndex,
            units = units,
            mapType = mapType,
            onMapTypeChange = onMapTypeChange,
            isLiveMode = false,
            showFollowToggle = false,
            isFullScreen = true,
            initialCameraSnapshot = savedMapCamera,
            onCameraSnapshotChange = onSavedMapCameraChange,
            onToggleFullScreen = onExit,
            bottomOverlayPadding = if (workout.samples.size >= 2) 158.dp else 82.dp,
            activeWindowStartIndex = resolvedWindow.startIndex,
            activeWindowEndIndex = resolvedWindow.endIndex,
            modifier = Modifier.fillMaxSize(),
        )

        // Bottom metrics & scrubber HUD
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(hudBg)
                .border(1.dp, hudBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (workout.samples.isNotEmpty()) {
                val safeIndex = selectedSampleIndex.coerceIn(0, workout.samples.lastIndex)
                val sample = workout.samples[safeIndex]
                val startTs = workout.samples.first().timestampEpochMillis
                val elapsedSec = ((sample.timestampEpochMillis - startTs) / 1000L).coerceAtLeast(0L)
                val samplePaceSecPerMile = if (sample.paceSecPerMile > 0.0) {
                    sample.paceSecPerMile
                } else if (sample.speedMetersPerSec > 0.1) {
                    SplitCalculator.METERS_PER_MILE / sample.speedMetersPerSec
                } else {
                    0.0
                }
                val speedColor = if (isRedNv) {
                    valueColor
                } else {
                    SpeedHeatmapPalette.speedToComposeColor(
                        speedMps = sample.speedMetersPerSec,
                        minSpeedMps = minSpeedMps,
                        maxSpeedMps = maxSpeedMps,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    WorkoutFullScreenMetricCell(
                        label = "TIME",
                        value = formatElapsedClock(elapsedSec),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    WorkoutFullScreenMetricCell(
                        label = "DIST",
                        value = UnitFormatter.formatDistance(sample.distanceSoFarMeters, units.distanceUnit),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    WorkoutFullScreenMetricCell(
                        label = "PACE",
                        value = UnitFormatter.formatPaceValue(samplePaceSecPerMile, units.paceUnit),
                        labelColor = labelColor,
                        valueColor = speedColor,
                        modifier = Modifier.weight(1f),
                    )
                    WorkoutFullScreenMetricCell(
                        label = "ELEV",
                        value = UnitFormatter.formatElevation(sample.elevationMeters, units.elevationUnit),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasHeartRate) {
                        WorkoutFullScreenMetricCell(
                            label = "♥ HR",
                            value = if (sample.heartRate > 0) sample.heartRate.toString() else "--",
                            labelColor = labelColor,
                            valueColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF8A80),
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Text(
                            text = if (isPlaying) "⏸" else "▶",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = sliderPosition,
                        onValueChange = onSliderChange,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = sliderAccent,
                            activeTrackColor = sliderAccent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp),
                    )
                }

                if (workout.samples.size >= 2) {
                    SlidingTimeframeBar(
                        samples = workout.samples,
                        windowRange = windowRange,
                        resolvedWindow = resolvedWindow,
                        discreteSliderPosition = sliderPosition,
                        units = units,
                        onWindowRangeChange = onWindowRangeChange,
                        isDarkSurface = true,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    WorkoutFullScreenMetricCell(
                        label = "DURATION",
                        value = formatElapsedClock(workout.durationSeconds),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    WorkoutFullScreenMetricCell(
                        label = "DIST",
                        value = UnitFormatter.formatDistance(workout.distanceMeters, units.distanceUnit),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    WorkoutFullScreenMetricCell(
                        label = "AVG PACE",
                        value = UnitFormatter.formatPaceValue(workout.avgPaceSecPerMile, units.paceUnit),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    WorkoutFullScreenMetricCell(
                        label = "ELEV GAIN",
                        value = "+${UnitFormatter.formatElevation(workout.totalElevationGainMeters, units.elevationUnit)}",
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasHeartRate) {
                        WorkoutFullScreenMetricCell(
                            label = "♥ AVG HR",
                            value = if (workout.avgHeartRate > 0) "${workout.avgHeartRate}" else "--",
                            labelColor = labelColor,
                            valueColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF8A80),
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutFullScreenMetricCell(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun FoxTimeScrubberCard(
    samples: List<RuckSample>,
    selectedSampleIndex: Int,
    sliderPosition: Float,
    isPlaying: Boolean,
    minSpeedMps: Double,
    maxSpeedMps: Double,
    hasHeartRate: Boolean,
    units: UnitPreferences,
    onSliderChange: (Float) -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    hasCadence: Boolean = false,
    windowRange: TimeframeWindowRange = TimeframeWindowRange.FULL,
    resolvedWindow: ResolvedTimeframeWindow = remember(samples, windowRange) {
        TimeframeWindowMath.resolveWindow(samples, windowRange)
    },
    onWindowRangeChange: ((TimeframeWindowRange) -> Unit)? = null,
) {
    val safeIndex = selectedSampleIndex.coerceIn(0, samples.lastIndex)
    val sample = samples[safeIndex]
    val startTs = samples.first().timestampEpochMillis
    val endTs = samples.last().timestampEpochMillis
    val elapsedSec = ((sample.timestampEpochMillis - startTs) / 1000L).coerceAtLeast(0L)
    val totalSec = ((endTs - startTs) / 1000L).coerceAtLeast(1L)

    val speedColor = SpeedHeatmapPalette.speedToComposeColor(
        speedMps = sample.speedMetersPerSec,
        minSpeedMps = minSpeedMps,
        maxSpeedMps = maxSpeedMps,
    )
    val samplePaceSecPerMile = if (sample.paceSecPerMile > 0.0) {
        sample.paceSecPerMile
    } else if (sample.speedMetersPerSec > 0.1) {
        SplitCalculator.METERS_PER_MILE / sample.speedMetersPerSec
    } else {
        0.0
    }

    val isRedNightVision = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val isDarkContainer = MaterialTheme.colorScheme.secondaryContainer.luminance() < 0.5f
    val accentColor = if (isRedNightVision) Color(0xFFFF3B30) else Color(0xFFFF9800)
    val elevationTint = when {
        isRedNightVision -> Color(0xFFFF6E66)
        isDarkContainer -> Color(0xFF81C784)
        else -> Color(0xFF2E7D32)
    }
    val cadenceTint = when {
        isRedNightVision -> Color(0xFFFF8A80)
        isDarkContainer -> Color(0xFF4DD0E1)
        else -> Color(0xFF00838F)
    }
    val hrTint = when {
        isRedNightVision -> Color(0xFFFF3B30)
        isDarkContainer -> Color(0xFFFF8A80)
        else -> Color(0xFFC62828)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isRedNightVision) Color(0x88CC3333) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
            ),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isRedNightVision) {
                Color(0xF51A0404)
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f)
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Row 1: Discrete Time Slider (scrubs with full precision across the active timeframe window)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalIconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.size(28.dp),
                ) {
                    Text(
                        text = if (isPlaying) "⏸" else "▶",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Slider(
                    value = sliderPosition,
                    onValueChange = onSliderChange,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.24f),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp),
                )

                Text(
                    text = "${formatElapsedClock(elapsedSec)}/${formatElapsedClock(totalSec)}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }

            // Row 2: Interactive Sliding Timeframe Box with in-bar timeframe & map distance readout
            if (onWindowRangeChange != null && samples.size >= 2) {
                SlidingTimeframeBar(
                    samples = samples,
                    windowRange = windowRange,
                    resolvedWindow = resolvedWindow,
                    discreteSliderPosition = sliderPosition,
                    units = units,
                    onWindowRangeChange = onWindowRangeChange,
                    isDarkSurface = isDarkContainer || isRedNightVision,
                )
            }

            // Row 3: Compact live scrubber readout strip (Pace | Dist | Elev | [Cad] | [HR])
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ScrubberMetricTile(
                    label = "Pace ${units.paceUnit.shortLabel}",
                    value = UnitFormatter.formatPaceValue(samplePaceSecPerMile, units.paceUnit),
                    dotColor = speedColor,
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1.08f)
                        .fillMaxHeight(),
                )
                ScrubberMetricTile(
                    label = "Dist",
                    value = UnitFormatter.formatDistance(sample.distanceSoFarMeters, units.distanceUnit),
                    dotColor = MaterialTheme.colorScheme.primary,
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                ScrubberMetricTile(
                    label = "Elev",
                    value = UnitFormatter.formatElevation(sample.elevationMeters, units.elevationUnit),
                    dotColor = elevationTint,
                    valueColor = elevationTint,
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                )
                if (hasCadence) {
                    ScrubberMetricTile(
                        label = "Cad",
                        value = UnitFormatter.formatCadence(sample.cadenceSpm),
                        dotColor = cadenceTint,
                        valueColor = cadenceTint,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                if (hasHeartRate) {
                    ScrubberMetricTile(
                        label = "HR",
                        value = if (sample.heartRate > 0) "${sample.heartRate} bpm" else "--",
                        dotColor = hrTint,
                        valueColor = hrTint,
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

private enum class TimeframeDragMode {
    NONE,
    LEFT_HANDLE,
    RIGHT_HANDLE,
    SLIDE_WINDOW,
}

@Composable
internal fun SlidingTimeframeBar(
    samples: List<RuckSample>,
    windowRange: TimeframeWindowRange,
    resolvedWindow: ResolvedTimeframeWindow,
    discreteSliderPosition: Float,
    units: UnitPreferences,
    onWindowRangeChange: (TimeframeWindowRange) -> Unit,
    isDarkSurface: Boolean,
    modifier: Modifier = Modifier,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    val accentColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF9800)
    val trackBgColor = when {
        isRedNv -> Color(0xFF140303)
        isDarkSurface -> Color(0xFF101920)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
    }
    val trackBorderColor = when {
        isRedNv -> Color(0x77CC3333)
        isDarkSurface -> Color.White.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }
    val timeLineColor = when {
        isRedNv -> Color(0xFFFF6E66)
        isDarkSurface -> Color(0xFF64B5F6)
        else -> Color(0xFF1976D2)
    }
    val distanceBarColor = when {
        isRedNv -> Color(0xFFE53935)
        isDarkSurface -> Color(0xFF00E676)
        else -> Color(0xFF2E7D32)
    }
    val dimmedFlankColor = when {
        isRedNv -> Color(0xB3090000)
        isDarkSurface -> Color(0x99060A0E)
        else -> Color(0x52101820)
    }
    val pillBgColor = when {
        isRedNv -> Color(0xE61E0505)
        isDarkSurface -> Color(0xE60D161D)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    }
    val pillTextColor = when {
        isRedNv -> Color(0xFFFF6E66)
        isDarkSurface -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val gripTickColor = if (isRedNv) Color(0xFF280505) else Color(0xFF14181D)
    val mutedResetBg = when {
        isRedNv -> Color(0xFF1A0505)
        isDarkSurface -> Color(0xFF131D25)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val mutedResetBorder = when {
        isRedNv -> Color(0x44CC3333)
        isDarkSurface -> Color.White.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    }
    val mutedResetText = when {
        isRedNv -> Color(0x55FF6E66)
        isDarkSurface -> Color.White.copy(alpha = 0.30f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }

    val tickLabelStyle = remember {
        TextStyle(
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    }

    val isKm = units.distanceUnit == DistanceUnit.KILOMETERS
    val distanceUnitMeters = if (isKm) {
        SplitCalculator.METERS_PER_KM
    } else {
        SplitCalculator.METERS_PER_MILE
    }
    val distanceUnitSuffix = if (isKm) "km" else "mi"
    val timeTicks = remember(resolvedWindow.totalDurationSec) {
        TimeframeWindowMath.computeTimeLineTicks(resolvedWindow.totalDurationSec)
    }
    val distanceTicks = remember(samples, distanceUnitMeters, distanceUnitSuffix) {
        TimeframeWindowMath.computeDistanceBarTicks(
            samples = samples,
            unitMeters = distanceUnitMeters,
            unitSuffix = distanceUnitSuffix,
        )
    }

    val globalCursorFraction = TimeframeWindowMath.resolveGlobalFraction(
        range = windowRange,
        discreteSliderPosition = discreteSliderPosition,
    )
    val formattedWindowDistance = UnitFormatter.formatDistance(
        meters = resolvedWindow.windowDistanceMeters,
        unit = units.distanceUnit,
    )
    val inBarLabel = TimeframeWindowMath.formatBarLabel(
        resolved = resolvedWindow,
        formattedDistance = formattedWindowDistance,
        formatClock = ::formatElapsedClock,
    )

    val latestWindowRange by rememberUpdatedState(windowRange)
    val latestOnWindowRangeChange by rememberUpdatedState(onWindowRangeChange)
    var trackWidthPx by remember { mutableIntStateOf(0) }
    var labelWidthPx by remember { mutableIntStateOf(0) }
    val handleWidthPx = with(density) { 7.5.dp.toPx() }
    val handleGrabSlopPx = with(density) { 22.dp.toPx() }
    val barHeight = 32.dp
    val scaleHeight = 16.dp

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // 1. External Top Distance Scale: cumulative progress bar + color-matched mile/km ticks & labels above the bar
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(scaleHeight),
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val boxLeft = (windowRange.startFraction * w).coerceIn(0f, w)
                val boxRight = (windowRange.endFraction * w).coerceIn(boxLeft, w)
                val cursorX = (globalCursorFraction * w).coerceIn(0f, w)
                val distBarHeight = 3.dp.toPx()
                val distBarTop = h - distBarHeight - 0.5.dp.toPx()
                val distBarRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                val majorTickLen = 3.5.dp.toPx()
                val minorTickLen = 2.dp.toPx()
                val labelGapPx = 4.dp.toPx()
                val edgePadPx = 1.dp.toPx()

                // Full workout distance track
                drawRoundRect(
                    color = distanceBarColor.copy(alpha = 0.24f),
                    topLeft = Offset(0f, distBarTop),
                    size = Size(w, distBarHeight),
                    cornerRadius = distBarRadius,
                )
                // Active cropped window distance span
                if (boxRight > boxLeft) {
                    drawRoundRect(
                        color = distanceBarColor.copy(alpha = 0.62f),
                        topLeft = Offset(boxLeft, distBarTop),
                        size = Size((boxRight - boxLeft).coerceAtLeast(1f), distBarHeight),
                        cornerRadius = distBarRadius,
                    )
                }
                // Progress fill from window start up to the active Fox cursor
                val progressEnd = cursorX.coerceIn(boxLeft, boxRight)
                if (progressEnd > boxLeft + 0.5f) {
                    drawRoundRect(
                        color = distanceBarColor.copy(alpha = 0.96f),
                        topLeft = Offset(boxLeft, distBarTop),
                        size = Size((progressEnd - boxLeft).coerceAtLeast(1f), distBarHeight),
                        cornerRadius = distBarRadius,
                    )
                }

                var lastLabelRight = Float.NEGATIVE_INFINITY
                for (tick in distanceTicks) {
                    val dx = tick.fraction * w
                    val inWindow = dx in boxLeft..boxRight
                    val len = if (tick.isMajor) majorTickLen else minorTickLen
                    val tickAlpha = when {
                        inWindow && tick.isMajor -> 0.95f
                        inWindow -> 0.65f
                        tick.isMajor -> 0.44f
                        else -> 0.25f
                    }
                    drawLine(
                        color = distanceBarColor.copy(alpha = tickAlpha),
                        start = Offset(dx, distBarTop),
                        end = Offset(dx, distBarTop - len),
                        strokeWidth = if (tick.isMajor) 1.35.dp.toPx() else 0.95.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    if (tick.isMajor && !tick.label.isNullOrEmpty()) {
                        val measured = textMeasurer.measure(tick.label, style = tickLabelStyle)
                        val lw = measured.size.width.toFloat()
                        val lh = measured.size.height.toFloat()
                        val lx = (dx - lw / 2f).coerceIn(edgePadPx, (w - lw - edgePadPx).coerceAtLeast(edgePadPx))
                        if (lx >= lastLabelRight + labelGapPx) {
                            drawText(
                                textLayoutResult = measured,
                                color = distanceBarColor.copy(alpha = if (inWindow) 0.98f else 0.46f),
                                topLeft = Offset(lx, (distBarTop - majorTickLen - lh - 1.dp.toPx()).coerceAtLeast(0f)),
                            )
                            lastLabelRight = lx + lw
                        }
                    }
                }
            }

            // 2. Clean Interactive Time Cropper Bar (handles + synced Fox cursor + centered timeframe/distance pill)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(RoundedCornerShape(7.dp))
                    .background(trackBgColor)
                    .border(1.dp, trackBorderColor, RoundedCornerShape(7.dp))
                    .onSizeChanged { trackWidthPx = it.width }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (latestWindowRange.isTruncated) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnWindowRangeChange(TimeframeWindowRange.FULL)
                                }
                            },
                        )
                    }
                    .pointerInput(handleGrabSlopPx) {
                        var activeMode = TimeframeDragMode.NONE
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val cur = latestWindowRange
                                val boxLeft = cur.startFraction * w
                                val boxRight = cur.endFraction * w
                                val boxWidth = boxRight - boxLeft
                                val x = startOffset.x
                                val distLeft = abs(x - boxLeft)
                                val distRight = abs(x - boxRight)

                                activeMode = when {
                                    // Wide enough window: generous edge grab zones + wide center slide zone
                                    boxWidth >= handleGrabSlopPx * 1.6f -> when {
                                        distLeft <= handleGrabSlopPx && distLeft <= distRight -> TimeframeDragMode.LEFT_HANDLE
                                        distRight <= handleGrabSlopPx -> TimeframeDragMode.RIGHT_HANDLE
                                        x in boxLeft..boxRight -> TimeframeDragMode.SLIDE_WINDOW
                                        else -> {
                                            // Dragging from a dimmed flank jumps the box center there and slides immediately
                                            latestOnWindowRangeChange(
                                                TimeframeWindowMath.centerWindowAt(cur, (x / w).coerceIn(0f, 1f)),
                                            )
                                            TimeframeDragMode.SLIDE_WINDOW
                                        }
                                    }
                                    // Narrow window: split cleanly so both resize and center slide remain reachable
                                    x in (boxLeft - handleGrabSlopPx)..(boxRight + handleGrabSlopPx) -> {
                                        val third = (boxWidth / 3f).coerceAtLeast(1f)
                                        when {
                                            x <= boxLeft + third -> TimeframeDragMode.LEFT_HANDLE
                                            x >= boxRight - third -> TimeframeDragMode.RIGHT_HANDLE
                                            else -> TimeframeDragMode.SLIDE_WINDOW
                                        }
                                    }
                                    else -> {
                                        latestOnWindowRangeChange(
                                            TimeframeWindowMath.centerWindowAt(cur, (x / w).coerceIn(0f, 1f)),
                                        )
                                        TimeframeDragMode.SLIDE_WINDOW
                                    }
                                }
                            },
                            onDragEnd = { activeMode = TimeframeDragMode.NONE },
                            onDragCancel = { activeMode = TimeframeDragMode.NONE },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val deltaFraction = dragAmount / w
                                val cur = latestWindowRange
                                val next = when (activeMode) {
                                    TimeframeDragMode.LEFT_HANDLE ->
                                        TimeframeWindowMath.applyLeftHandleDrag(cur, deltaFraction)
                                    TimeframeDragMode.RIGHT_HANDLE ->
                                        TimeframeWindowMath.applyRightHandleDrag(cur, deltaFraction)
                                    TimeframeDragMode.SLIDE_WINDOW ->
                                        TimeframeWindowMath.applySlideDrag(cur, deltaFraction)
                                    TimeframeDragMode.NONE -> cur
                                }
                                if (next != cur) {
                                    latestOnWindowRangeChange(next)
                                }
                            },
                        )
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    val boxLeft = (windowRange.startFraction * w).coerceIn(0f, w)
                    val boxRight = (windowRange.endFraction * w).coerceIn(boxLeft, w)
                    val boxWidth = (boxRight - boxLeft).coerceAtLeast(handleWidthPx * 2f)
                    val cursorX = (globalCursorFraction * w)
                        .coerceIn(handleWidthPx, (w - handleWidthPx).coerceAtLeast(handleWidthPx))

                    // Subtle alignment hairlines carrying external major ticks lightly into the cropper bar
                    for (tick in distanceTicks) {
                        if (!tick.isMajor) continue
                        val dx = tick.fraction * w
                        val inWindow = dx in boxLeft..boxRight
                        drawLine(
                            color = distanceBarColor.copy(alpha = if (inWindow) 0.16f else 0.06f),
                            start = Offset(dx, 0f),
                            end = Offset(dx, h * 0.35f),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    for (tick in timeTicks) {
                        if (!tick.isMajor) continue
                        val tx = tick.fraction * w
                        val inWindow = tx in boxLeft..boxRight
                        drawLine(
                            color = timeLineColor.copy(alpha = if (inWindow) 0.16f else 0.06f),
                            start = Offset(tx, h * 0.65f),
                            end = Offset(tx, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    // Dimmed flanks outside the active timeframe window
                    if (boxLeft > 0.5f) {
                        drawRect(
                            color = dimmedFlankColor,
                            topLeft = Offset.Zero,
                            size = Size(boxLeft, h),
                        )
                    }
                    if (boxRight < w - 0.5f) {
                        drawRect(
                            color = dimmedFlankColor,
                            topLeft = Offset(boxRight, 0f),
                            size = Size((w - boxRight).coerceAtLeast(0f), h),
                        )
                    }

                    // Highlighted active timeframe window fill + border
                    val borderStroke = 1.5.dp.toPx()
                    drawRoundRect(
                        color = accentColor.copy(alpha = if (resolvedWindow.isTruncated) 0.12f else 0.06f),
                        topLeft = Offset(boxLeft, 0f),
                        size = Size(boxRight - boxLeft, h),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    )
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(boxLeft + borderStroke / 2f, borderStroke / 2f),
                        size = Size(
                            (boxRight - boxLeft - borderStroke).coerceAtLeast(1f),
                            (h - borderStroke).coerceAtLeast(1f),
                        ),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                        style = Stroke(width = borderStroke),
                    )

                    // Synced discrete Fox cursor needle inside the overview timeline
                    drawLine(
                        color = accentColor,
                        start = Offset(cursorX, 2.dp.toPx()),
                        end = Offset(cursorX, h - 2.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )

                    // Crisp left & right drag grip handles with double vertical grip ticks
                    val actualHandleW = handleWidthPx.coerceAtMost(boxWidth / 3f)
                    val leftHandleX = boxLeft.coerceIn(0f, (w - actualHandleW).coerceAtLeast(0f))
                    val rightHandleX = (boxRight - actualHandleW).coerceIn(0f, (w - actualHandleW).coerceAtLeast(0f))
                    val handleRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                    fun drawHandle(xLeft: Float) {
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(xLeft, 0f),
                            size = Size(actualHandleW, h),
                            cornerRadius = handleRadius,
                        )
                        val tickTop = h * 0.26f
                        val tickBottom = h * 0.74f
                        val tickStroke = 1.1.dp.toPx()
                        val cx = xLeft + actualHandleW / 2f
                        val dx = (actualHandleW * 0.18f).coerceAtLeast(1.2.dp.toPx())
                        drawLine(
                            color = gripTickColor,
                            start = Offset(cx - dx, tickTop),
                            end = Offset(cx - dx, tickBottom),
                            strokeWidth = tickStroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = gripTickColor,
                            start = Offset(cx + dx, tickTop),
                            end = Offset(cx + dx, tickBottom),
                            strokeWidth = tickStroke,
                            cap = StrokeCap.Round,
                        )
                    }

                    drawHandle(leftHandleX)
                    drawHandle(rightHandleX)
                }

                // Timeframe + Map Distance readout rendered cleanly INSIDE the sliding bar itself
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .onSizeChanged { labelWidthPx = it.width }
                        .graphicsLayer {
                            val w = trackWidthPx.toFloat()
                            val lw = labelWidthPx.toFloat()
                            if (w > 0f && lw > 0f) {
                                val boxCenter = ((windowRange.startFraction + windowRange.endFraction) / 2f) * w
                                val margin = handleWidthPx + 4.dp.toPx()
                                val maxX = (w - lw - margin).coerceAtLeast(margin)
                                translationX = (boxCenter - lw / 2f).coerceIn(margin, maxX)
                            }
                        }
                        .clip(RoundedCornerShape(4.dp))
                        .background(pillBgColor)
                        .padding(horizontal = 5.dp, vertical = 1.5.dp),
                ) {
                    Text(
                        text = inBarLabel,
                        style = TextStyle(
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = pillTextColor,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 3. External Bottom Time Scale: color-matched elapsed-time ticks + reference labels below the bar
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(scaleHeight),
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val boxLeft = (windowRange.startFraction * w).coerceIn(0f, w)
                val boxRight = (windowRange.endFraction * w).coerceIn(boxLeft, w)
                val axisY = 1.dp.toPx()
                val majorTickLen = 4.dp.toPx()
                val minorTickLen = 2.2.dp.toPx()
                val labelGapPx = 4.dp.toPx()
                val edgePadPx = 1.dp.toPx()

                drawLine(
                    color = timeLineColor.copy(alpha = 0.32f),
                    start = Offset(0f, axisY),
                    end = Offset(w, axisY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = timeLineColor.copy(alpha = 0.95f),
                    start = Offset(boxLeft, axisY),
                    end = Offset(boxRight, axisY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                var lastLabelRight = Float.NEGATIVE_INFINITY
                for (tick in timeTicks) {
                    val tx = tick.fraction * w
                    val inWindow = tx in boxLeft..boxRight
                    val len = if (tick.isMajor) majorTickLen else minorTickLen
                    val tickAlpha = when {
                        inWindow && tick.isMajor -> 0.95f
                        inWindow -> 0.65f
                        tick.isMajor -> 0.42f
                        else -> 0.25f
                    }
                    drawLine(
                        color = timeLineColor.copy(alpha = tickAlpha),
                        start = Offset(tx, axisY),
                        end = Offset(tx, axisY + len),
                        strokeWidth = if (tick.isMajor) 1.35.dp.toPx() else 0.95.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    if (tick.isMajor && !tick.label.isNullOrEmpty()) {
                        val measured = textMeasurer.measure(tick.label, style = tickLabelStyle)
                        val lw = measured.size.width.toFloat()
                        val lx = (tx - lw / 2f).coerceIn(edgePadPx, (w - lw - edgePadPx).coerceAtLeast(edgePadPx))
                        if (lx >= lastLabelRight + labelGapPx) {
                            drawText(
                                textLayoutResult = measured,
                                color = timeLineColor.copy(alpha = if (inWindow) 0.98f else 0.44f),
                                topLeft = Offset(lx, axisY + majorTickLen + 1.dp.toPx()),
                            )
                            lastLabelRight = lx + lw
                        }
                    }
                }
            }
        }

        // Static Reset button — permanently anchored on the right (muted when full, active when cropped)
        val isTruncated = resolvedWindow.isTruncated
        Box(
            modifier = Modifier
                .width(30.dp)
                .height(barHeight)
                .clip(RoundedCornerShape(7.dp))
                .background(if (isTruncated) accentColor.copy(alpha = 0.20f) else mutedResetBg)
                .border(
                    width = 1.dp,
                    color = if (isTruncated) accentColor.copy(alpha = 0.78f) else mutedResetBorder,
                    shape = RoundedCornerShape(7.dp),
                )
                .clickable(enabled = isTruncated) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onWindowRangeChange(TimeframeWindowRange.FULL)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "↺",
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isTruncated) accentColor else mutedResetText,
            )
        }
    }
}

@Composable
private fun ScrubberMetricTile(
    label: String,
    value: String,
    dotColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.74f))
            .padding(horizontal = 3.dp, vertical = 3.dp),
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
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = value,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 10.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun findSampleIndexForTimeFraction(
    samples: List<RuckSample>,
    fraction: Float,
): Int {
    if (samples.size <= 1) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    val startTs = samples.first().timestampEpochMillis
    val endTs = samples.last().timestampEpochMillis
    if (endTs <= startTs) {
        return (clamped * samples.lastIndex).toInt().coerceIn(0, samples.lastIndex)
    }
    val targetTs = startTs + ((endTs - startTs) * clamped.toDouble()).toLong()

    // Binary search for nearest timestamp
    var low = 0
    var high = samples.lastIndex
    while (low < high) {
        val mid = (low + high) ushr 1
        if (samples[mid].timestampEpochMillis < targetTs) {
            low = mid + 1
        } else {
            high = mid
        }
    }
    if (low == 0) return 0
    val prevDiff = abs(samples[low - 1].timestampEpochMillis - targetTs)
    val currDiff = abs(samples[low].timestampEpochMillis - targetTs)
    return if (prevDiff <= currDiff) low - 1 else low
}

private fun formatElapsedClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val mins = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

@Composable
fun StatItem(title: String, value: String) {
    Column {
        Text(text = title, fontSize = 11.sp, color = Color.Gray)
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SplitsTable(
    splits: List<MileSplit>,
    units: UnitPreferences,
    splitHeader: String = "Mile",
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(splitHeader, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    "Pace (${units.paceUnit.shortLabel})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1.5f),
                )
                Text("Grade", fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    "Pandolf (${units.energyUnit.shortLabel})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1.5f),
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            if (splits.isEmpty()) {
                Text("No split data available.", fontSize = 12.sp, color = Color.Gray)
            } else {
                splits.forEach { split ->
                    val paceSecForDisplay = if (split.unit == "km") {
                        UnitFormatter.paceSecToCanonicalSecPerMile(split.avgPaceSecPerUnit, PaceUnit.MIN_PER_KM)
                    } else {
                        split.avgPaceSecPerUnit
                    }
                    val pStr = UnitFormatter.formatPaceValue(paceSecForDisplay, units.paceUnit)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${split.index}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(pStr, fontSize = 12.sp, modifier = Modifier.weight(1.5f))
                        Text(
                            String.format(Locale.US, "%.1f%%", split.avgGradePercent),
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            UnitFormatter.formatEnergy(split.caloriesPandolf, units.energyUnit),
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1.5f),
                        )
                    }
                }
            }
        }
    }
}
