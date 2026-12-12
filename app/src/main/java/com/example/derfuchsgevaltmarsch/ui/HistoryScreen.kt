package com.example.derfuchsgevaltmarsch.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import kotlin.math.abs
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.Workout
import kotlin.math.roundToInt
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgevaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgevaltmarsch.db.toEntity
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    workouts: List<Workout>,
    activeProfile: SettingsProfile,
    isWorkoutsLoaded: Boolean = true,
    testWorkoutCount: Int = 0,
    isRecordingActive: Boolean = false,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
    progressionTimeframe: ProgressionTimeframe = ProgressionTimeframe.WEEKLY,
    onProgressionTimeframeChange: (ProgressionTimeframe) -> Unit = {},
    onSelectWorkout: (Workout) -> Unit,
    onDeleteWorkout: (Workout) -> Unit = {},
    onOpenRecordRuck: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onWorkoutImported: () -> Unit,
    onLoadTestData: () -> Unit = {},
    onClearTestData: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gson = Gson()
    val units = activeProfile.units
    var workoutPendingDelete by remember { mutableStateOf<Workout?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { inputStream ->
                            val csvContent = inputStream.bufferedReader().readText()
                            val importedWorkout = CsvExporterImporter.importFromCsv(csvContent)
                            val samplesJson = gson.toJson(importedWorkout.samples)
                            val splitsJson = gson.toJson(importedWorkout.splits)
                            val entity = importedWorkout.toEntity(samplesJson, splitsJson)
                            WorkoutDatabase.getDatabase(context).workoutDao().insertWorkout(entity)
                        }
                    }
                    onWorkoutImported()
                } catch (_: Exception) {
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AppHeaderTitle(
                        title = if (onBack != null) "Workout Data View" else "Der Fuchs Gevaltmarsch",
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { filePickerLauncher.launch("*/*") }) {
                        Text("📥 CSV", fontSize = 14.sp)
                    }
                    IconButton(onClick = onOpenSettings) {
                        SettingsCogIcon(
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onOpenRecordRuck,
                containerColor = if (isRecordingActive) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                contentColor = if (isRecordingActive) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onPrimary
                },
            ) {
                Text(
                    text = if (isRecordingActive) "● Active Ruck" else "▶ Record Ruck",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
        },
    ) { padding ->
        if (isWorkoutsLoaded && workouts.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "progression_card") {
                    ProgressionCard(
                        workouts = workouts,
                        activeProfile = activeProfile,
                        selectedTimeframe = progressionTimeframe,
                        onSelectTimeframe = onProgressionTimeframeChange,
                        onOpenSettings = onOpenSettings,
                        bodyCompositionSamples = bodyCompositionSamples,
                    )
                }

                item(key = "history_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "WORKOUT HISTORY",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Long-hold a ruck to delete",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            )
                        }
                        if (testWorkoutCount > 0) {
                            TextButton(onClick = onClearTestData) {
                                Text(
                                    text = "Clear Test ($testWorkoutCount)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        } else {
                            TextButton(onClick = onLoadTestData) {
                                Text(
                                    text = "+ Load Test Data",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                items(workouts, key = { it.id }) { workout ->
                    WorkoutCard(
                        workout = workout,
                        units = units,
                        activeProfile = activeProfile,
                        bodyCompositionSamples = bodyCompositionSamples,
                        onClick = { onSelectWorkout(workout) },
                        onLongClick = { workoutPendingDelete = workout },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
            ) {
                ProgressionCard(
                    workouts = workouts,
                    activeProfile = activeProfile,
                    selectedTimeframe = progressionTimeframe,
                    onSelectTimeframe = onProgressionTimeframeChange,
                    onOpenSettings = onOpenSettings,
                    bodyCompositionSamples = bodyCompositionSamples,
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "WORKOUT HISTORY",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (!isWorkoutsLoaded) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(text = "Loading workouts...", color = Color.Gray)
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(text = "No workouts recorded yet.", color = Color.Gray)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onOpenRecordRuck) {
                            Text("▶ Record a Ruck on Phone")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = onLoadTestData) {
                            Text("Load Test Ruck Dataset (${TestRuckDataGenerator.SAMPLE_COUNT} Rucks)")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = { filePickerLauncher.launch("*/*") }) {
                            Text("Import CSV Workout")
                        }
                    }
                }
            }
        }
    }
    workoutPendingDelete?.let { pending ->
        val dateStr = remember(pending.startTimeEpochMillis) {
            SimpleDateFormat("EEE, MMM d, yyyy • HH:mm", Locale.US)
                .format(Date(pending.startTimeEpochMillis))
        }
        val distStr = UnitFormatter.formatDistance(pending.distanceMeters, units.distanceUnit)
        val durationMin = pending.durationSeconds / 60L
        AlertDialog(
            onDismissRequest = { workoutPendingDelete = null },
            title = { Text("Delete Ruck?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Permanently delete the $distStr ($durationMin min) ruck from $dateStr?",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        workoutPendingDelete = null
                        onDeleteWorkout(pending)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { workoutPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
fun WorkoutCard(
    workout: Workout,
    units: UnitPreferences,
    activeProfile: SettingsProfile? = null,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val dateFormat = SimpleDateFormat("EEE, MMM d, yyyy • HH:mm", Locale.US)
    val dateStr = dateFormat.format(Date(workout.startTimeEpochMillis))
    val durationMin = workout.durationSeconds / 60
    val isTest = TestRuckDataGenerator.isTestWorkoutId(workout.id)
    val metCalibration = if (activeProfile != null) {
        val nearestBf = bodyCompositionSamples
            .mapNotNull { s -> s.bodyFatPercent?.takeIf { it in 3.0..65.0 }?.let { s.timestampEpochMillis to it } }
            .minByOrNull { abs(it.first - workout.startTimeEpochMillis) }
            ?.second
        val nearestMm = bodyCompositionSamples
            .mapNotNull { s -> s.effectiveMuscleMassPercent()?.takeIf { it in 15.0..95.0 }?.let { s.timestampEpochMillis to it } }
            .minByOrNull { abs(it.first - workout.startTimeEpochMillis) }
            ?.second
        activeProfile.correctedMetCalibration(
            referenceEpochMillis = workout.startTimeEpochMillis,
            bodyWeightKgOverride = workout.bodyWeightKg,
            bodyFatPercentOverride = nearestBf,
            muscleMassPercentOverride = nearestMm,
        )
    } else {
        CorrectedMetCalibration.STANDARD
    }
    val ageAtWorkout = activeProfile?.ageYearsOrNull(workout.startTimeEpochMillis)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dateStr,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isTest) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "TEST",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = "${UnitFormatter.formatWeight(workout.packWeightKg, units.weightUnit)} • ${workout.terrain.displayName}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
            val hasHr = workout.avgHeartRate > 0 || workout.samples.any { it.heartRate > 0 }
            val rhrForWorkout = workout.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()
                ?.takeIf { it in 35..110 }
                ?: activeProfile?.restingHeartRateBpmOrNull()
            val effectiveVo2Max = if (!hasHr) {
                0.0
            } else if (ageAtWorkout != null || metCalibration.isCorrected || rhrForWorkout != null) {
                Vo2MaxCalculator.estimateFromWorkout(
                    workout = workout,
                    ageYears = ageAtWorkout ?: Vo2MaxCalculator.DEFAULT_AGE_YEARS,
                    restingHeartRate = rhrForWorkout ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
                    metCalibration = metCalibration,
                ).takeIf { it > 0.0 } ?: workout.estimatedVo2Max
            } else if (workout.estimatedVo2Max > 0.0) {
                workout.estimatedVo2Max
            } else {
                Vo2MaxCalculator.estimateFromWorkout(workout)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = UnitFormatter.formatDistance(workout.distanceMeters, units.distanceUnit),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(text = "$durationMin min", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = UnitFormatter.formatEnergy(workout.caloriesPandolf, units.energyUnit),
                    fontSize = 16.sp,
                    color = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFFF9800),
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Pace ${UnitFormatter.formatPace(workout.avgPaceSecPerMile, units.paceUnit)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Gain ${UnitFormatter.formatElevation(workout.totalElevationGainMeters, units.elevationUnit)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val avgMet = PandolfCalculator.calculateAverageMet(
                    totalCaloriesKcal = workout.caloriesPandolf,
                    bodyWeightKg = workout.bodyWeightKg,
                    durationSeconds = workout.durationSeconds,
                    metCalibration = metCalibration,
                )
                Text(
                    text = when {
                        effectiveVo2Max > 0.0 -> "VO2 ${String.format(Locale.US, "%.1f", effectiveVo2Max)}"
                        workout.avgHeartRate > 0 -> "HR ${workout.avgHeartRate} bpm"
                        else -> String.format(Locale.US, "%.1f MET", avgMet)
                    },
                    fontSize = 11.sp,
                    fontWeight = if (effectiveVo2Max > 0.0) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val totalSteps = workout.effectiveTotalSteps()
            val avgCadence = workout.effectiveAvgCadenceSpm()
            if (totalSteps > 0L || avgCadence > 0.0) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (totalSteps > 0L) "${UnitFormatter.formatSteps(totalSteps)} steps" else "",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                    Text(
                        text = if (avgCadence > 0.0) "Cadence ${UnitFormatter.formatCadence(avgCadence)}" else "",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}
