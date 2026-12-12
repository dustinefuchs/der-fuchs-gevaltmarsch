package com.example.derfuchsgevaltmarsch.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.GpxExporter
import com.example.derfuchsgevaltmarsch.core.export.KmlExporter
import com.example.derfuchsgevaltmarsch.core.models.BirthDateUtils
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.MileSplit
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.PaceUnit
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.export.DownloadsFileSaver
import com.example.derfuchsgevaltmarsch.export.SavedExportFile
import com.example.derfuchsgevaltmarsch.tracking.PhoneHrGate
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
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

    // Synchronized Time Slider state (0f..1f across workout elapsed time)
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

    val selectedSampleIndex = remember(workout.samples, sliderPosition) {
        findSampleIndexForTimeFraction(workout.samples, sliderPosition)
    }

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
            Text(text = dateStr, fontSize = 13.sp, color = Color.Gray)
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
                            text = "Tap ⛶ Full to expand",
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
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
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            if (workout.samples.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                ElevationProfileChart(
                    samples = workout.samples,
                    selectedSampleIndex = selectedSampleIndex,
                    elevationUnit = units.elevationUnit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                )
            }

            if (hasCadenceData) {
                Spacer(modifier = Modifier.height(6.dp))
                CadenceProfileChart(
                    samples = workout.samples,
                    selectedSampleIndex = selectedSampleIndex,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                )
            }

            if (hasHeartRate) {
                Spacer(modifier = Modifier.height(6.dp))
                HeartRateProfileChart(
                    samples = workout.samples,
                    selectedSampleIndex = selectedSampleIndex,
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

            // Export Options (saves directly to Downloads/DerFuchsGevaltmarsch/ with optional Share)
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

            // Generous bottom scroll clearance so Insights, Splits, and Export/Share stay completely readable above the floating scrubber
            Spacer(modifier = Modifier.height(if (workout.samples.size >= 2) 136.dp else 48.dp))
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
        }

        if (workout.samples.size >= 2 && !isFullScreenMap) {
            FoxTimeScrubberCard(
                samples = workout.samples,
                selectedSampleIndex = selectedSampleIndex,
                sliderPosition = sliderPosition,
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
            bottomOverlayPadding = if (workout.samples.isNotEmpty()) 124.dp else 82.dp,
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
                        modifier = Modifier.size(32.dp),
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
                            .height(34.dp),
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
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            // Single compact row: Play/Pause + Slider + Elapsed/Total clock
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

            // Compact live scrubber readout strip (Pace | Dist | Elev | [Cad] | [HR])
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
