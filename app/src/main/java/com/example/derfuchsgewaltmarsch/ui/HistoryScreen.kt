package com.example.derfuchsgewaltmarsch.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgewaltmarsch.core.calculations.HealthConnectSyncBadgeState
import com.example.derfuchsgewaltmarsch.core.calculations.HistoryDisplayItem
import com.example.derfuchsgewaltmarsch.core.calculations.OverlapCluster
import com.example.derfuchsgewaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutMergeOverride
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutUnionMerger
import kotlin.math.abs
import com.example.derfuchsgewaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.NightModePreference
import com.example.derfuchsgewaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgewaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgewaltmarsch.core.models.Workout
import kotlin.math.roundToInt
import com.example.derfuchsgewaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgewaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgewaltmarsch.db.toEntity
import com.example.derfuchsgewaltmarsch.ui.theme.LocalNightMode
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
    onMergeWorkouts: (Workout, Workout, WorkoutMergeOverride?) -> Unit = { _, _, _ -> },
    onApproveHealthConnectExport: (OverlapCluster, WorkoutMergeOverride?) -> Unit = { _, _ -> },
    isHealthConnectAvailable: Boolean = false,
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
    var workoutPendingMerge by remember { mutableStateOf<Workout?>(null) }
    var clusterPendingHcReview by remember { mutableStateOf<OverlapCluster?>(null) }
    var expandedMergedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }

    val realWorkouts = remember(workouts) {
        workouts.filter { !TestRuckDataGenerator.isTestWorkoutId(it.id) }
    }
    val displayItems = remember(workouts) {
        WorkoutUnionMerger.buildHistoryDisplayItems(
            workouts = workouts,
            isTestWorkout = TestRuckDataGenerator::isTestWorkoutId,
        )
    }
    val pendingHcClusters = remember(realWorkouts) {
        val clusters = WorkoutUnionMerger.clusterOverlappingWorkouts(realWorkouts)
        clusters.filter { cluster ->
            cluster.workouts.any { w ->
                val st = WorkoutUnionMerger.resolveSyncBadgeState(w)
                st == HealthConnectSyncBadgeState.HELD_CONFLICT || st == HealthConnectSyncBadgeState.HELD_SHORT
            }
        }
    }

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
                        title = if (onBack != null) "Workout Data View" else "Der Fuchs Gewaltmarsch",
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

                if (pendingHcClusters.isNotEmpty() && isHealthConnectAvailable) {
                    item(key = "hc_pending_banner") {
                        val firstPending = pendingHcClusters.first()
                        val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
                        val hasConflict = pendingHcClusters.any { it.conflict.hasConflict }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isRedNv) {
                                    Color(0xFF2D0707)
                                } else {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                },
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (hasConflict) {
                                            "⚠ Health Connect Export Needs Review"
                                        } else {
                                            "⏸ Short Ruck Held From Auto-Send"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isRedNv) Color(0xFFFF5252) else MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        text = "${pendingHcClusters.size} item(s) waiting for your approval before sending.",
                                        fontSize = 11.sp,
                                        color = if (isRedNv) {
                                            Color(0xFFFF8A80)
                                        } else {
                                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                        },
                                    )
                                }
                                TextButton(onClick = { clusterPendingHcReview = firstPending }) {
                                    Text(
                                        text = "Review",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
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
                                text = "Long-hold a ruck to delete or merge",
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

                items(displayItems, key = { it.stableKey }) { item ->
                    when (item) {
                        is HistoryDisplayItem.Single -> {
                            val workout = item.workout
                            val isTest = TestRuckDataGenerator.isTestWorkoutId(workout.id)
                            WorkoutCard(
                                workout = workout,
                                units = units,
                                activeProfile = activeProfile,
                                bodyCompositionSamples = bodyCompositionSamples,
                                onClick = { onSelectWorkout(workout) },
                                onLongClick = { workoutPendingDelete = workout },
                                onHealthConnectBadgeClick = if (isHealthConnectAvailable && !isTest) {
                                    {
                                        clusterPendingHcReview = WorkoutUnionMerger.findClusterForWorkout(
                                            targetWorkout = workout,
                                            allWorkouts = realWorkouts,
                                        )
                                    }
                                } else {
                                    null
                                },
                                onTestConflictClick = if (isTest &&
                                    WorkoutUnionMerger.resolveSyncBadgeState(workout) == HealthConnectSyncBadgeState.HELD_CONFLICT
                                ) {
                                    { workoutPendingMerge = workout }
                                } else {
                                    null
                                },
                            )
                        }

                        is HistoryDisplayItem.MergedStack -> {
                            val isExpanded = item.groupKey in expandedMergedGroups
                            val isTestStack = item.memberWorkouts.any { TestRuckDataGenerator.isTestWorkoutId(it.id) }
                            StackedMergedWorkoutCard(
                                stack = item,
                                expanded = isExpanded,
                                units = units,
                                activeProfile = activeProfile,
                                bodyCompositionSamples = bodyCompositionSamples,
                                isTestStack = isTestStack,
                                onToggleExpand = {
                                    expandedMergedGroups = if (isExpanded) {
                                        expandedMergedGroups - item.groupKey
                                    } else {
                                        expandedMergedGroups + item.groupKey
                                    }
                                },
                                onSelectMember = onSelectWorkout,
                                onLongClickMember = { member -> workoutPendingDelete = member },
                                onHealthConnectBadgeClick = if (isHealthConnectAvailable && !isTestStack) {
                                    {
                                        clusterPendingHcReview = WorkoutUnionMerger.findClusterForWorkout(
                                            targetWorkout = item.summaryWorkout,
                                            allWorkouts = realWorkouts,
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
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
        val canMerge = workouts.size >= 2
        AlertDialog(
            onDismissRequest = { workoutPendingDelete = null },
            title = { Text("Delete Ruck?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Permanently delete the $distStr ($durationMin min) ruck from $dateStr?",
                    )
                    Button(
                        onClick = {
                            workoutPendingDelete = null
                            onDeleteWorkout(pending)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete Workout", fontWeight = FontWeight.Bold)
                    }
                    if (canMerge) {
                        OutlinedButton(
                            onClick = {
                                workoutPendingDelete = null
                                workoutPendingMerge = pending
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "⊕ Merge with Another",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { workoutPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    workoutPendingMerge?.let { source ->
        MergeWorkoutDialog(
            sourceWorkout = source,
            allWorkouts = workouts,
            units = units,
            onConfirmMerge = { first, second, override ->
                workoutPendingMerge = null
                onMergeWorkouts(first, second, override)
            },
            onDismiss = { workoutPendingMerge = null },
        )
    }

    clusterPendingHcReview?.let { cluster ->
        HealthConnectApprovalDialog(
            cluster = cluster,
            units = units,
            onApproveAndSend = { override ->
                clusterPendingHcReview = null
                onApproveHealthConnectExport(cluster, override)
            },
            onDismiss = { clusterPendingHcReview = null },
        )
    }
}

@Composable
fun StackedMergedWorkoutCard(
    stack: HistoryDisplayItem.MergedStack,
    expanded: Boolean,
    units: UnitPreferences,
    activeProfile: SettingsProfile? = null,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
    isTestStack: Boolean = false,
    onToggleExpand: () -> Unit,
    onSelectMember: (Workout) -> Unit,
    onLongClickMember: (Workout) -> Unit = {},
    onHealthConnectBadgeClick: (() -> Unit)? = null,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val accentColor = if (isRedNv) Color(0xFFFF5252) else Color(0xFF00BFA5)
    val layer2Bg = if (isRedNv) Color(0xFF140303) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val layer1Bg = if (isRedNv) Color(0xFF1F0606) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
    val stackBorder = accentColor.copy(alpha = if (isRedNv) 0.55f else 0.65f)
    val count = stack.memberWorkouts.size
    val summary = stack.summaryWorkout

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        if (!expanded) {
            val bottomOffset = if (count >= 3) 12.dp else 7.dp
            val dateStr = remember(summary.startTimeEpochMillis) {
                SimpleDateFormat("EEE, MMM d, yyyy • HH:mm", Locale.US)
                    .format(Date(summary.startTimeEpochMillis))
            }
            val durationMin = summary.durationSeconds / 60
            val metCalibration = if (activeProfile != null) {
                val nearestBf = bodyCompositionSamples
                    .mapNotNull { s -> s.bodyFatPercent?.takeIf { it in 3.0..65.0 }?.let { s.timestampEpochMillis to it } }
                    .minByOrNull { abs(it.first - summary.startTimeEpochMillis) }
                    ?.second
                val nearestMm = bodyCompositionSamples
                    .mapNotNull { s -> s.effectiveMuscleMassPercent()?.takeIf { it in 15.0..95.0 }?.let { s.timestampEpochMillis to it } }
                    .minByOrNull { abs(it.first - summary.startTimeEpochMillis) }
                    ?.second
                activeProfile.correctedMetCalibration(
                    referenceEpochMillis = summary.startTimeEpochMillis,
                    bodyWeightKgOverride = summary.bodyWeightKg,
                    bodyFatPercentOverride = nearestBf,
                    muscleMassPercentOverride = nearestMm,
                )
            } else {
                CorrectedMetCalibration.STANDARD
            }
            val hasHr = summary.avgHeartRate > 0 || summary.samples.any { it.heartRate > 0 }
            val rhrForWorkout = summary.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()
                ?.takeIf { it in 35..110 }
                ?: activeProfile?.restingHeartRateBpmOrNull()
            val ageAtWorkout = activeProfile?.ageYearsOrNull(summary.startTimeEpochMillis)
            val effectiveVo2Max = if (!hasHr) {
                0.0
            } else if (ageAtWorkout != null || metCalibration.isCorrected || rhrForWorkout != null) {
                Vo2MaxCalculator.estimateFromWorkout(
                    workout = summary,
                    ageYears = ageAtWorkout ?: Vo2MaxCalculator.DEFAULT_AGE_YEARS,
                    restingHeartRate = rhrForWorkout ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
                    metCalibration = metCalibration,
                ).takeIf { it > 0.0 } ?: summary.estimatedVo2Max
            } else if (summary.estimatedVo2Max > 0.0) {
                summary.estimatedVo2Max
            } else {
                Vo2MaxCalculator.estimateFromWorkout(summary)
            }

            // Peeking stacked layers behind the front card
            if (count >= 3) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(top = 14.dp)
                        .height(106.dp)
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(12.dp))
                        .background(layer2Bg)
                        .border(1.dp, stackBorder.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 7.dp)
                    .padding(top = if (count >= 3) 8.dp else 7.dp, bottom = if (count >= 3) 6.dp else 0.dp)
                    .height(108.dp)
                    .align(Alignment.BottomCenter)
                    .clip(RoundedCornerShape(12.dp))
                    .background(layer1Bg)
                    .border(1.dp, stackBorder.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
            )

            // Front summary card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomOffset)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.25.dp, stackBorder, RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleExpand),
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
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            if (isTestStack) {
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
                            } else {
                                HealthConnectSyncBadge(
                                    state = stack.syncBadgeState,
                                    onClick = onHealthConnectBadgeClick,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "⊕ $count Merged ▾",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(5.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = UnitFormatter.formatDistance(summary.distanceMeters, units.distanceUnit),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(text = "$durationMin min", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = UnitFormatter.formatEnergy(summary.caloriesPandolf, units.energyUnit),
                            fontSize = 16.sp,
                            color = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFFF9800),
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val avgMet = PandolfCalculator.calculateAverageMet(
                        totalCaloriesKcal = summary.caloriesPandolf,
                        bodyWeightKg = summary.bodyWeightKg,
                        durationSeconds = summary.durationSeconds,
                        metCalibration = metCalibration,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Pace ${UnitFormatter.formatPace(summary.avgPaceSecPerMile, units.paceUnit)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${UnitFormatter.formatWeight(summary.packWeightKg, units.weightUnit)} • ${summary.terrain.displayName}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = when {
                                effectiveVo2Max > 0.0 -> "VO2 ${String.format(Locale.US, "%.1f", effectiveVo2Max)}"
                                summary.avgHeartRate > 0 -> "HR ${summary.avgHeartRate} bpm"
                                else -> String.format(Locale.US, "%.1f MET", avgMet)
                            },
                            fontSize = 11.sp,
                            fontWeight = if (effectiveVo2Max > 0.0) FontWeight.SemiBold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(3.dp))
                    val totalSteps = summary.effectiveTotalSteps()
                    val avgCadence = summary.effectiveAvgCadenceSpm()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val stepText = buildList {
                            if (totalSteps > 0L) add("${UnitFormatter.formatSteps(totalSteps)} steps")
                            if (avgCadence > 0.0) add(UnitFormatter.formatCadence(avgCadence))
                        }.joinToString(" • ")
                        Text(
                            text = stepText.ifEmpty {
                                "Gain ${UnitFormatter.formatElevation(summary.totalElevationGainMeters, units.elevationUnit)}"
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        )
                        Text(
                            text = "Tap to expand",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                        )
                    }
                }
            }
        } else {
            // Expanded Merged Group Container showing every workout in the merged group
            val groupBg = if (isRedNv) Color(0xFF120303) else accentColor.copy(alpha = 0.08f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(groupBg)
                    .border(1.25.dp, stackBorder, RoundedCornerShape(14.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleExpand)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "⊕ MERGED GROUP ($count)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor,
                        )
                        if (isTestStack) {
                            Text(
                                text = "TEST",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier
                                    .background(
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                        shape = RoundedCornerShape(4.dp),
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        } else {
                            HealthConnectSyncBadge(
                                state = stack.syncBadgeState,
                                onClick = onHealthConnectBadgeClick,
                            )
                        }
                    }
                    Text(
                        text = "Collapse ▴",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                    )
                }

                stack.memberWorkouts.forEach { member ->
                    val roleLabel = stack.memberRoleLabels[member.id]
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (!roleLabel.isNullOrBlank()) {
                            Text(
                                text = roleLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor.copy(alpha = 0.9f),
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                        WorkoutCard(
                            workout = member,
                            units = units,
                            activeProfile = activeProfile,
                            bodyCompositionSamples = bodyCompositionSamples,
                            onClick = { onSelectMember(member) },
                            onLongClick = { onLongClickMember(member) },
                            onHealthConnectBadgeClick = if (!isTestStack) onHealthConnectBadgeClick else null,
                        )
                    }
                }
            }
        }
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
    onHealthConnectBadgeClick: (() -> Unit)? = null,
    onTestConflictClick: (() -> Unit)? = null,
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
                        if (onTestConflictClick != null) {
                            Spacer(modifier = Modifier.width(4.dp))
                            HealthConnectSyncBadge(
                                state = HealthConnectSyncBadgeState.HELD_CONFLICT,
                                onClick = onTestConflictClick,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(6.dp))
                        HealthConnectSyncBadge(
                            state = WorkoutUnionMerger.resolveSyncBadgeState(workout),
                            onClick = onHealthConnectBadgeClick,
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
