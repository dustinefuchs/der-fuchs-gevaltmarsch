package com.example.derfuchsgevaltmarsch.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgevaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgevaltmarsch.db.toEntity
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneHomeScreen(
    workouts: List<Workout>,
    isWorkoutsLoaded: Boolean,
    activeProfile: SettingsProfile,
    testWorkoutCount: Int,
    isRecordingActive: Boolean,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
    progressionTimeframe: ProgressionTimeframe = ProgressionTimeframe.WEEKLY,
    onProgressionTimeframeChange: (ProgressionTimeframe) -> Unit = {},
    onOpenRecordRuck: () -> Unit,
    onOpenDataView: () -> Unit,
    onOpenAbout: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onLoadTestData: () -> Unit,
    onClearTestData: () -> Unit,
    isWatchSyncing: Boolean = false,
    onSyncFromWatch: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gson = Gson()
    val scrollState = rememberScrollState()

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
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
                }
                if (result.isSuccess) {
                    Toast.makeText(context, "CSV workout imported.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to import CSV workout.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppHeaderTitle("Der Fuchs Gevaltmarsch") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ProgressionCard(
                    workouts = workouts,
                    activeProfile = activeProfile,
                    selectedTimeframe = progressionTimeframe,
                    onSelectTimeframe = onProgressionTimeframeChange,
                    onOpenSettings = onOpenSettings,
                    bodyCompositionSamples = bodyCompositionSamples,
                )

                // Primary Action: Open Workout Data View
                FilledTonalButton(
                onClick = onOpenDataView,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
            ) {
                val subtitle = when {
                    !isWorkoutsLoaded -> "Loading..."
                    workouts.isEmpty() -> "No rucks yet"
                    workouts.size == 1 -> "1 ruck"
                    else -> "${workouts.size} rucks"
                }
                Text(
                    text = "📊  Workout Data View ($subtitle)",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            // About This Tool & Calculations Guide Button
            OutlinedButton(
                onClick = onOpenAbout,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = "ℹ️  About This Tool & Calculations",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Quick Data Tools Card (Test Dataset, CSV Import, Backup/Settings)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "DATA & TOOLS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FilledTonalButton(
                        onClick = onSyncFromWatch,
                        enabled = !isWatchSyncing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (isWatchSyncing) "⌚ Syncing from Watch..." else "⌚ Sync Rucks from Watch",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onLoadTestData,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (testWorkoutCount > 0) {
                                    "Reset Test (${TestRuckDataGenerator.SAMPLE_COUNT})"
                                } else {
                                    "Load Test (${TestRuckDataGenerator.SAMPLE_COUNT})"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (testWorkoutCount > 0) {
                            OutlinedButton(
                                onClick = onClearTestData,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Clear Test ($testWorkoutCount)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { csvImportLauncher.launch("*/*") },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "📥 Import CSV",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    if (testWorkoutCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { csvImportLauncher.launch("*/*") },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("📥 Import CSV", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Backup & Settings", fontSize = 12.sp)
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Backup, Profiles & Settings", fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val hrCount = workouts.count { it.avgHeartRate > 0 }
            val noHrCount = workouts.size - hrCount
            if (isWorkoutsLoaded && workouts.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$hrCount with HR  •  $noHrCount without HR",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            }

            // Floating Primary Action: Record a Ruck on Phone pinned cleanly at the bottom
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                MaterialTheme.colorScheme.background,
                            ),
                        ),
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Button(
                    onClick = onOpenRecordRuck,
                    colors = if (isRecordingActive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    shape = RoundedCornerShape(14.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                ) {
                    Text(
                        text = if (isRecordingActive) "●  Resume Active Ruck" else "▶  Record a Ruck on Phone",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
