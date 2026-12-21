package com.example.derfuchsgevaltmarsch.ui

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.FullBackupArchive
import com.example.derfuchsgevaltmarsch.core.export.FullBackupExporterImporter
import com.example.derfuchsgevaltmarsch.export.DownloadsFileSaver
import com.example.derfuchsgevaltmarsch.export.SavedExportFile
import com.example.derfuchsgevaltmarsch.core.models.BirthDateUtils
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.CalorieCalculationPreference
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.ElevationUnit
import com.example.derfuchsgevaltmarsch.core.models.EnergyUnit
import com.example.derfuchsgevaltmarsch.core.models.LegalDocumentId
import com.example.derfuchsgevaltmarsch.core.models.LegalDocuments
import com.example.derfuchsgevaltmarsch.core.models.FluidUnit
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.PaceUnit
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.UserSettings
import com.example.derfuchsgevaltmarsch.core.models.WeightUnit
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgevaltmarsch.sync.HealthConnectAvailability
import com.example.derfuchsgevaltmarsch.sync.HealthConnectConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentSettings: UserSettings,
    profileState: ProfileStoreState,
    onSelectProfile: (String) -> Unit,
    onSetDefaultProfile: (String) -> Unit,
    onUpdateProfileUnits: (String, (UnitPreferences) -> UnitPreferences) -> Unit,
    onUpdateProfileBiometrics: (profileId: String, bodyWeightKg: Double?, heightCm: Double?) -> Unit = { _, _, _ -> },
    onUpdateProfileBirthDate: (profileId: String, birthDateIso: String?) -> Unit = { _, _ -> },
    onUpdateProfileGender: (profileId: String, gender: ProfileGender) -> Unit = { _, _ -> },
    onUpdateProfileRestingHeartRate: (profileId: String, restingHeartRateBpm: Int?) -> Unit = { _, _ -> },
    onUpdateProfileCorrectedMet: (profileId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onRenameProfile: (profileId: String, newName: String) -> Unit = { _, _ -> },
    onCreateProfile: (
        name: String,
        units: UnitPreferences,
        bodyWeightKg: Double,
        heightCm: Double,
        setAsDefault: Boolean,
    ) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onUpdatePackWeightPreset: (index: Int, weightKg: Double) -> Unit = { _, _ -> },
    onResetPackWeightPresets: () -> Unit = {},
    onUpdateNightMode: (NightModePreference) -> Unit = {},
    onUpdateMapType: (MapTypePreference) -> Unit = {},
    onUpdateAutoPauseEnabled: (Boolean) -> Unit = {},
    onUpdateDemTerrainSlopeEnabled: (Boolean) -> Unit = {},
    totalWorkoutCount: Int = 0,
    bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
    healthConnectState: HealthConnectConnectionState = HealthConnectConnectionState(),
    healthConnectStatusMessage: String? = null,
    isHealthConnectSyncing: Boolean = false,
    onRequestHealthConnectPermissions: () -> Unit = {},
    onOpenHealthConnectSettings: () -> Unit = {},
    onSyncHealthConnectBothWays: () -> Unit = {},
    onImportHealthConnectBodyStats: () -> Unit = {},
    onExportWorkoutsToHealthConnect: () -> Unit = {},
    onLogManualBodyStats: (
        heightCm: Double?,
        weightKg: Double?,
        bodyFatPercent: Double?,
        muscleMassPercent: Double?,
        sendToHealthConnect: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    onBuildFullBackupJson: () -> String = { "" },
    onBuildAllWorkoutsCsv: () -> String = { "" },
    onRestoreFullBackup: (FullBackupArchive) -> Unit = {},
    testWorkoutCount: Int = 0,
    onLoadTestData: () -> Unit = {},
    onClearTestData: () -> Unit = {},
    onOpenLegal: (LegalDocumentId) -> Unit = {},
    onSaveSettings: (UserSettings) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeProfile = profileState.activeProfile
    val units = activeProfile.units
    val isDefaultProfile = activeProfile.id == profileState.defaultProfileId
    var presetResetNonce by remember { mutableIntStateOf(0) }
    var backupStatusMessage by remember { mutableStateOf<String?>(null) }
    var lastSavedExport by remember { mutableStateOf<Pair<SavedExportFile, String>?>(null) }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val rawJson = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("Could not read selected backup file.")
                    }
                    withContext(Dispatchers.Default) {
                        FullBackupExporterImporter.importFromJson(rawJson)
                    }
                }
                result.onSuccess { archive ->
                    onRestoreFullBackup(archive)
                    val restoredProfiles = archive.profileState?.profiles?.size ?: 0
                    val msg = "Restored ${archive.workouts.size} workout(s) & $restoredProfiles profile(s)."
                    backupStatusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    val msg = "Restore failed: ${err.message ?: "invalid backup file"}"
                    backupStatusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    var profileNameDraft by remember(activeProfile.id, activeProfile.name) {
        mutableStateOf(activeProfile.name)
    }

    var bodyWeightStr by remember(activeProfile.id, units.weightUnit, activeProfile.userBodyWeightKg) {
        mutableStateOf(
            UnitFormatter.formatWeightValue(activeProfile.userBodyWeightKg, units.weightUnit, decimals = 1)
                .removeSuffix(".0"),
        )
    }

    val (initialFeet, initialInches) = remember(activeProfile.userHeightCm) {
        UnitFormatter.cmToFeetAndInches(activeProfile.userHeightCm)
    }
    var heightCmStr by remember(activeProfile.id, units.elevationUnit, activeProfile.userHeightCm) {
        mutableStateOf(activeProfile.userHeightCm.roundToInt().toString())
    }
    var heightFeetStr by remember(activeProfile.id, units.elevationUnit, activeProfile.userHeightCm) {
        mutableStateOf(initialFeet.toString())
    }
    var heightInchesStr by remember(activeProfile.id, units.elevationUnit, activeProfile.userHeightCm) {
        mutableStateOf(initialInches.toString())
    }
    var birthDateDraft by remember(activeProfile.id, activeProfile.birthDateIso) {
        mutableStateOf(activeProfile.birthDateIso.orEmpty())
    }
    var restingHrDraft by remember(activeProfile.id, activeProfile.restingHeartRateBpm) {
        mutableStateOf(activeProfile.restingHeartRateBpmOrNull()?.toString().orEmpty())
    }

    var targetPaceStr by remember(activeProfile.id, units.paceUnit) {
        mutableStateOf(
            String.format(
                Locale.US,
                "%.1f",
                UnitFormatter.convertPaceSec(currentSettings.targetPaceSecPerMile, units.paceUnit) / 60.0,
            ),
        )
    }
    var csvIntervalStr by remember { mutableStateOf(currentSettings.csvExportThinningIntervalSec.toString()) }
    var healthConnectEnabled by remember { mutableStateOf(currentSettings.healthConnectSyncEnabled) }
    var caloriePref by remember { mutableStateOf(currentSettings.caloriePreference) }

    var showCreateProfileDialog by remember { mutableStateOf(false) }
    var showLogBodyStatsDialog by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppHeaderTitle("Settings") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(scrollState),
        ) {
            // Section 0A: Map Style (Satellite vs Topographic — synced to Wear)
            Text(
                text = "MAP STYLE",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = profileState.mapType.displayName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "SYNCED WITH WEAR",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = when (profileState.mapType) {
                            MapTypePreference.SATELLITE ->
                                "High-resolution aerial satellite imagery on both Phone route maps and Wear live map."
                            MapTypePreference.TOPOGRAPHIC ->
                                "Elevation contour lines, trail network, and terrain relief on both Phone and Wear maps."
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MapTypePreference.entries.forEach { mapOption ->
                            val selected = profileState.mapType == mapOption
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateMapType(mapOption) },
                                modifier = Modifier.weight(1f),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                label = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (selected) "✓ ${mapOption.displayName}" else mapOption.displayName,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 0B: Appearance & Night Mode
            Text(
                text = "APPEARANCE & NIGHT MODE",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = profileState.nightMode.displayName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (profileState.nightMode == NightModePreference.RED_NIGHT_VISION) {
                                "LOW-GLARE RED"
                            } else {
                                "SYNCED WITH WEAR"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = when (profileState.nightMode) {
                            NightModePreference.RED_NIGHT_VISION ->
                                "Monochrome red-on-black palette on Phone & Wear to preserve night vision during night marches."
                            NightModePreference.DARK ->
                                "Always uses dark theme across Phone and Wear."
                            NightModePreference.LIGHT ->
                                "High-contrast light palette for bright daylight readability."
                            NightModePreference.SYSTEM ->
                                "Follows your Android device light/dark system theme."
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NightModePreference.entries.forEach { mode ->
                            val selected = profileState.nightMode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateNightMode(mode) },
                                label = {
                                    Text(
                                        text = mode.shortLabel,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 0C: Tracking Preferences (Auto-Pause — synced to Wear)
            Text(
                text = "TRACKING",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Auto-Pause Ruck",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "SYNCED WITH WEAR",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (profileState.isAutoPauseEnabled) {
                                "ON (Default) — Auto-pauses when 30s average speed drops below 0.35 m/s (~0.8 mph) or GPS stops for >45s. Resumes at 5s avg ≥0.55 m/s or 2 ticks ≥0.85 m/s."
                            } else {
                                "OFF — Ruck continues recording continuously until you manually pause or stop."
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = profileState.isAutoPauseEnabled,
                        onCheckedChange = { enabled -> onUpdateAutoPauseEnabled(enabled) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Terrain DEM Slope (DTED)",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "EXPERIMENTAL",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (profileState.isDemTerrainSlopeEnabled) {
                                "ON (Experimental) — Uses cached open-source DTED/DEM elevation tiles along your direction of travel for faster Power Meter slope response, falling back automatically to barometer/GPS slope when offline or on bridges. Note: DEM mode is phone-only and not implemented on watches at this time."
                            } else {
                                "OFF (Default) — Uses barometer and GPS altitude slope estimation only (no terrain elevation tile fetches). Experimental phone-only feature — not implemented on watches at this time."
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = profileState.isDemTerrainSlopeEnabled,
                        onCheckedChange = { enabled -> onUpdateDemTerrainSlopeEnabled(enabled) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Section 1: Synced User & Measurement Unit Profiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "USER & UNIT PROFILES (SYNCED)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Gray,
                )
                TextButton(onClick = { showCreateProfileDialog = true }) {
                    Text("+ New Profile", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                profileState.profiles.forEach { profile ->
                    val selected = profile.id == activeProfile.id
                    val isDef = profile.id == profileState.defaultProfileId
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectProfile(profile.id) },
                        label = {
                            Text(
                                text = if (isDef) "★ ${profile.name}" else profile.name,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Active Profile Editor Card (Name, Biometrics & Units — auto-synced with Wear)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeProfile.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            val profileSummaryParts = buildList {
                                if (activeProfile.gender != ProfileGender.UNSPECIFIED) {
                                    add(activeProfile.gender.displayName)
                                }
                                add(UnitFormatter.formatWeight(activeProfile.userBodyWeightKg, units.weightUnit))
                                add(UnitFormatter.formatHeight(activeProfile.userHeightCm, units.elevationUnit))
                                activeProfile.restingHeartRateBpmOrNull()?.let { rhr ->
                                    add("RHR $rhr bpm")
                                }
                                if (activeProfile.useCorrectedMet) {
                                    add("Corrected MET")
                                }
                                add(units.summary())
                            }
                            Text(
                                text = profileSummaryParts.joinToString(" • "),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (isDefaultProfile) {
                            Text(
                                text = "★ DEFAULT",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Button(
                                onClick = { onSetDefaultProfile(activeProfile.id) },
                            ) {
                                Text("Set Default", fontSize = 12.sp)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    // Profile Name Editor
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = profileNameDraft,
                            onValueChange = { profileNameDraft = it },
                            label = { Text("Profile Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        val nameDirty = profileNameDraft.trim().isNotEmpty() &&
                            profileNameDraft.trim() != activeProfile.name
                        Button(
                            onClick = { onRenameProfile(activeProfile.id, profileNameDraft.trim()) },
                            enabled = nameDirty,
                        ) {
                            Text("Save", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Optional Gender selector directly below Profile Name
                    Text(
                        text = "Gender (Optional)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ProfileGender.entries.forEach { option ->
                            val selected = activeProfile.gender == option
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateProfileGender(activeProfile.id, option)
                                    if (option == ProfileGender.MALE || option == ProfileGender.FEMALE) {
                                        onSaveSettings(currentSettings.copy(userSexIsMale = option == ProfileGender.MALE))
                                    }
                                },
                                label = {
                                    Text(
                                        text = option.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                            )
                        }
                    }
                    Text(
                        text = "Optional — calibrates Keytel HR energy, VO2 Max norms, and Corrected MET.",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // User Weight & Height saved inside this profile and synced with Wear
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = bodyWeightStr,
                            onValueChange = { input ->
                                bodyWeightStr = input
                                val parsed = input.toDoubleOrNull()
                                if (parsed != null && parsed > 0.0) {
                                    val weightKg = UnitFormatter.weightToKg(parsed, units.weightUnit)
                                    onUpdateProfileBiometrics(activeProfile.id, weightKg, null)
                                    onSaveSettings(currentSettings.copy(bodyWeightKg = weightKg))
                                }
                            },
                            label = { Text("Weight (${units.weightUnit.shortLabel})") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )

                        if (units.elevationUnit == ElevationUnit.METERS) {
                            OutlinedTextField(
                                value = heightCmStr,
                                onValueChange = { input ->
                                    heightCmStr = input
                                    val cm = input.toDoubleOrNull()
                                    if (cm != null && cm in SettingsProfile.MIN_USER_HEIGHT_CM..SettingsProfile.MAX_USER_HEIGHT_CM) {
                                        onUpdateProfileBiometrics(activeProfile.id, null, cm)
                                    }
                                },
                                label = { Text("Height (cm)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            OutlinedTextField(
                                value = heightFeetStr,
                                onValueChange = { input ->
                                    heightFeetStr = input
                                    val ft = input.toIntOrNull()
                                    val inc = heightInchesStr.toIntOrNull() ?: 0
                                    if (ft != null && ft in 3..8 && inc in 0..11) {
                                        val cm = UnitFormatter.feetInchesToCm(ft, inc)
                                        onUpdateProfileBiometrics(activeProfile.id, null, cm)
                                    }
                                },
                                label = { Text("Height (ft)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.55f),
                            )
                            OutlinedTextField(
                                value = heightInchesStr,
                                onValueChange = { input ->
                                    heightInchesStr = input
                                    val ft = heightFeetStr.toIntOrNull() ?: initialFeet
                                    val inc = input.toIntOrNull()
                                    if (inc != null && inc in 0..11 && ft in 3..8) {
                                        val cm = UnitFormatter.feetInchesToCm(ft, inc)
                                        onUpdateProfileBiometrics(activeProfile.id, null, cm)
                                    }
                                },
                                label = { Text("in") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.45f),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Optional Birth Date for age-calibrated HRmax, Keytel HR kcal, and VO2 Max feedback
                    val parsedBirthAge = BirthDateUtils.calculateAgeYears(activeProfile.birthDateIso)
                    val birthDraftTrimmed = birthDateDraft.trim()
                    val isBirthDraftInvalid = birthDraftTrimmed.isNotEmpty() &&
                        BirthDateUtils.calculateAgeYears(birthDraftTrimmed) == null

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = birthDateDraft,
                            onValueChange = { input ->
                                birthDateDraft = input
                                val trimmed = input.trim()
                                if (trimmed.isEmpty()) {
                                    onUpdateProfileBirthDate(activeProfile.id, null)
                                } else {
                                    val normalized = BirthDateUtils.normalizeIsoDate(trimmed)
                                    if (normalized != null && BirthDateUtils.calculateAgeYears(normalized) != null) {
                                        onUpdateProfileBirthDate(activeProfile.id, normalized)
                                    }
                                }
                            },
                            label = { Text("Birth Date (Optional)") },
                            placeholder = { Text("YYYY-MM-DD") },
                            isError = isBirthDraftInvalid,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )

                        OutlinedButton(
                            onClick = {
                                val parsed = BirthDateUtils.parseIsoDate(activeProfile.birthDateIso)
                                val initYear = parsed?.first ?: 1990
                                val initMonthZeroBased = (parsed?.second ?: 1) - 1
                                val initDay = parsed?.third ?: 1
                                val dialog = DatePickerDialog(
                                    context,
                                    { _, year, monthZeroBased, dayOfMonth ->
                                        val iso = BirthDateUtils.formatIsoDate(
                                            year = year,
                                            month = monthZeroBased + 1,
                                            day = dayOfMonth,
                                        )
                                        if (BirthDateUtils.calculateAgeYears(iso) != null) {
                                            birthDateDraft = iso
                                            onUpdateProfileBirthDate(activeProfile.id, iso)
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "Please choose a valid birth date (age ${BirthDateUtils.MIN_AGE_YEARS}–${BirthDateUtils.MAX_AGE_YEARS}).",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    initYear,
                                    initMonthZeroBased,
                                    initDay,
                                )
                                dialog.datePicker.maxDate = Calendar.getInstance().timeInMillis
                                dialog.show()
                            },
                        ) {
                            Text("📅 Pick", fontSize = 11.sp)
                        }

                        if (!activeProfile.birthDateIso.isNullOrBlank() || birthDateDraft.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    birthDateDraft = ""
                                    onUpdateProfileBirthDate(activeProfile.id, null)
                                },
                            ) {
                                Text("Clear", fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (isBirthDraftInvalid) {
                        Text(
                            text = "Enter YYYY-MM-DD (e.g. 1988-06-15) or tap Pick.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (parsedBirthAge != null) {
                        val normBracket = Vo2MaxCalculator.normBracketForAge(parsedBirthAge, activeProfile.gender)
                        val estHrMax = Vo2MaxCalculator.estimateMaxHeartRate(parsedBirthAge).roundToInt()
                        Text(
                            text = "${BirthDateUtils.formatDisplayDate(activeProfile.birthDateIso)} • Age $parsedBirthAge • Est. HRmax $estHrMax bpm",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "${normBracket.label} VO2 Max Norms: Good ${normBracket.goodMin.toInt()}+ • Excellent ${normBracket.excellentMin.toInt()}+ • Superior ${normBracket.superiorMin.toInt()}+ mL/kg/min",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "Optional — used to calibrate Tanaka HRmax, HR zones, Keytel HR energy, and age-stratified VO2 Max feedback (defaults to age ${SettingsProfile.DEFAULT_AGE_YEARS}).",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Optional Resting Heart Rate (synced from Health Connect or entered manually)
                    val trimmedRhr = restingHrDraft.trim()
                    val parsedRhr = trimmedRhr.toIntOrNull()
                    val isRhrInvalid = trimmedRhr.isNotEmpty() &&
                        (parsedRhr == null || parsedRhr !in SettingsProfile.MIN_RESTING_HEART_RATE_BPM..SettingsProfile.MAX_RESTING_HEART_RATE_BPM)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = restingHrDraft,
                            onValueChange = { input ->
                                restingHrDraft = input
                                val t = input.trim()
                                if (t.isEmpty()) {
                                    onUpdateProfileRestingHeartRate(activeProfile.id, null)
                                } else {
                                    val bpm = t.toIntOrNull()
                                    if (bpm != null && bpm in SettingsProfile.MIN_RESTING_HEART_RATE_BPM..SettingsProfile.MAX_RESTING_HEART_RATE_BPM) {
                                        onUpdateProfileRestingHeartRate(activeProfile.id, bpm)
                                    }
                                }
                            },
                            label = { Text("Resting Heart Rate (bpm)") },
                            placeholder = { Text("e.g. 58 (Health Connect)") },
                            isError = isRhrInvalid,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )

                        if (activeProfile.restingHeartRateBpmOrNull() != null || restingHrDraft.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    restingHrDraft = ""
                                    onUpdateProfileRestingHeartRate(activeProfile.id, null)
                                },
                            ) {
                                Text("Clear", fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val activeRhr = activeProfile.restingHeartRateBpmOrNull()
                    if (isRhrInvalid) {
                        Text(
                            text = "Enter a valid resting heart rate (${SettingsProfile.MIN_RESTING_HEART_RATE_BPM}–${SettingsProfile.MAX_RESTING_HEART_RATE_BPM} bpm).",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (activeRhr != null) {
                        Text(
                            text = "Resting HR $activeRhr bpm • Calibrates VO2 Max, Karvonen %HRR zones, and recovery time (auto-synced with Wear).",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Text(
                            text = "Optional — syncs automatically from Health Connect Resting HR or enter manually (defaults to ${SettingsProfile.DEFAULT_RESTING_HEART_RATE_BPM} bpm).",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Corrected MET option (Gender, Age, Height, Weight & Body Composition)
                    val latestBodyFatPct = remember(bodyCompositionSamples, activeProfile.bodyFatPercent) {
                        bodyCompositionSamples
                            .sortedByDescending { it.timestampEpochMillis }
                            .firstNotNullOfOrNull { it.bodyFatPercent?.takeIf { bf -> bf in 3.0..65.0 } }
                            ?: activeProfile.bodyFatPercent
                    }
                    val latestMusclePct = remember(bodyCompositionSamples, activeProfile.muscleMassPercent) {
                        bodyCompositionSamples
                            .sortedByDescending { it.timestampEpochMillis }
                            .firstNotNullOfOrNull { it.effectiveMuscleMassPercent()?.takeIf { mm -> mm in 15.0..95.0 } }
                            ?: activeProfile.muscleMassPercent
                    }
                    val metCalibration = remember(activeProfile, latestBodyFatPct, latestMusclePct) {
                        activeProfile.correctedMetCalibration(
                            bodyFatPercentOverride = latestBodyFatPct,
                            muscleMassPercentOverride = latestMusclePct,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Use Corrected MET",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Calibrate 1 MET from gender, age, and body composition across all MET, Pandolf, and VO2 Max calculations.",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = activeProfile.useCorrectedMet,
                            onCheckedChange = { enabled ->
                                onUpdateProfileCorrectedMet(activeProfile.id, enabled)
                            },
                        )
                    }

                    if (metCalibration.isCorrected) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val compSummary = buildList {
                            if (activeProfile.gender != ProfileGender.UNSPECIFIED) {
                                add(activeProfile.gender.displayName)
                            }
                            add("Age ${activeProfile.effectiveAgeYears()}")
                            if (latestBodyFatPct != null) {
                                add(String.format(Locale.US, "%.1f%% BF", latestBodyFatPct))
                            } else if (latestMusclePct != null) {
                                add(String.format(Locale.US, "%.1f%% Lean", latestMusclePct))
                            }
                        }.joinToString(" • ")

                        Text(
                            text = "${metCalibration.equationName} ($compSummary)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "BMR %.0f kcal/day • 1 Corrected MET = %.2f mL/kg/min (%.2f× std 3.50)",
                                metCalibration.bmrKcalPerDay,
                                metCalibration.rmrVo2MlKgMin,
                                metCalibration.metMultiplierVsStandard,
                            ),
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!metCalibration.usedBodyComposition) {
                            Text(
                                text = "Tip: Sync Health Connect or log Body Fat % / Muscle Mass % below to upgrade to Müller Body-Comp BMR.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    UnitSelectorRow(
                        label = "Distance",
                        options = DistanceUnit.entries,
                        selected = units.distanceUnit,
                        labelFor = { it.shortLabel },
                        onSelect = { selected ->
                            onUpdateProfileUnits(activeProfile.id) { it.copy(distanceUnit = selected) }
                        },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    UnitSelectorRow(
                        label = "Pace",
                        options = PaceUnit.entries,
                        selected = units.paceUnit,
                        labelFor = { it.displayName },
                        onSelect = { selected ->
                            onUpdateProfileUnits(activeProfile.id) { it.copy(paceUnit = selected) }
                        },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    UnitSelectorRow(
                        label = "Weight (Body & Pack)",
                        options = WeightUnit.entries,
                        selected = units.weightUnit,
                        labelFor = { it.shortLabel },
                        onSelect = { selected ->
                            onUpdateProfileUnits(activeProfile.id) { it.copy(weightUnit = selected) }
                        },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    UnitSelectorRow(
                        label = "Elevation & Height",
                        options = ElevationUnit.entries,
                        selected = units.elevationUnit,
                        labelFor = { it.shortLabel },
                        onSelect = { selected ->
                            onUpdateProfileUnits(activeProfile.id) { it.copy(elevationUnit = selected) }
                        },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    UnitSelectorRow(
                        label = "Energy",
                        options = EnergyUnit.entries,
                        selected = units.energyUnit,
                        labelFor = { it.shortLabel },
                        onSelect = { selected ->
                            onUpdateProfileUnits(activeProfile.id) { it.copy(energyUnit = selected) }
                        },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    UnitSelectorRow(
                        label = "Fluid / Sweat",
                        options = FluidUnit.entries,
                        selected = units.fluidUnit,
                        labelFor = { it.shortLabel },
                        onSelect = { selected ->
                            onUpdateProfileUnits(activeProfile.id) { it.copy(fluidUnit = selected) }
                        },
                    )

                    if (!activeProfile.isBuiltIn) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { onDeleteProfile(activeProfile.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Delete Custom Profile", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Section 2: 4 Default Pack Weight Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "DEFAULT PACK WEIGHTS (${units.weightUnit.shortLabel.uppercase(Locale.US)})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Gray,
                )
                TextButton(
                    onClick = {
                        onResetPackWeightPresets()
                        presetResetNonce++
                    },
                ) {
                    Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Text(
                text = "Sets the 4 quick-select pack load buttons used on Wear OS and Phone.",
                fontSize = 11.sp,
                color = Color.Gray,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = profileState.packWeightPresetsKg
                    for (rowIndex in 0..1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (colIndex in 0..1) {
                                val idx = (rowIndex * 2) + colIndex
                                val weightKg = presets.getOrElse(idx) {
                                    ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG[idx]
                                }
                                var fieldText by remember(activeProfile.id, units.weightUnit, presetResetNonce, idx) {
                                    mutableStateOf(
                                        UnitFormatter.formatWeightValue(weightKg, units.weightUnit, decimals = 1)
                                            .removeSuffix(".0"),
                                    )
                                }
                                OutlinedTextField(
                                    value = fieldText,
                                    onValueChange = { input ->
                                        fieldText = input
                                        val parsed = input.toDoubleOrNull()
                                        if (parsed != null && parsed > 0.0) {
                                            onUpdatePackWeightPreset(
                                                idx,
                                                UnitFormatter.weightToKg(parsed, units.weightUnit),
                                            )
                                        }
                                    },
                                    label = { Text("Weight ${idx + 1} (${units.weightUnit.shortLabel})") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "WORKOUT DEFAULTS",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Gray,
            )
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = targetPaceStr,
                onValueChange = {
                    targetPaceStr = it
                    val paceMinInUnit = it.toDoubleOrNull()
                    if (paceMinInUnit != null && paceMinInUnit > 0) {
                        val secPerMile = UnitFormatter.paceSecToCanonicalSecPerMile(
                            paceSecInUnit = paceMinInUnit * 60.0,
                            unit = units.paceUnit,
                        )
                        onSaveSettings(currentSettings.copy(targetPaceSecPerMile = secPerMile))
                    }
                },
                label = { Text("Target Pace (${units.paceUnit.displayName})") },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "CALORIE MODEL PREFERENCE",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Gray,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                CalorieCalculationPreference.entries.forEach { pref ->
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (caloriePref == pref) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                        onClick = {
                            caloriePref = pref
                            onSaveSettings(currentSettings.copy(caloriePreference = pref))
                        },
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(text = pref.name, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "EXPORT & HEALTH SYNC",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Gray,
            )
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = csvIntervalStr,
                onValueChange = {
                    csvIntervalStr = it
                    val interval = it.toIntOrNull()
                    if (interval != null && interval > 0) {
                        onSaveSettings(currentSettings.copy(csvExportThinningIntervalSec = interval))
                    }
                },
                label = { Text("CSV Export Thinning Interval (seconds)") },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Health Connect Bidirectional Sync & Body Composition Card
            HealthConnectSyncCard(
                healthConnectState = healthConnectState,
                healthConnectEnabled = healthConnectEnabled,
                onHealthConnectAutoSyncChange = { enabled ->
                    healthConnectEnabled = enabled
                    onSaveSettings(currentSettings.copy(healthConnectSyncEnabled = enabled))
                },
                bodyCompositionSamples = bodyCompositionSamples,
                restingHeartRateBpm = activeProfile.restingHeartRateBpmOrNull(),
                units = units,
                totalWorkoutCount = totalWorkoutCount,
                statusMessage = healthConnectStatusMessage,
                isSyncing = isHealthConnectSyncing,
                onRequestPermissions = onRequestHealthConnectPermissions,
                onOpenHealthConnectSettings = onOpenHealthConnectSettings,
                onSyncBothWays = onSyncHealthConnectBothWays,
                onImportBodyStats = onImportHealthConnectBodyStats,
                onExportWorkouts = onExportWorkoutsToHealthConnect,
                onOpenManualLog = { showLogBodyStatsDialog = true },
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Full Backup, Export All CSV & Device Transfer Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "EXPORT & DEVICE BACKUP",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Save all $totalWorkoutCount workout(s) directly to Downloads/${DownloadsFileSaver.SUBFOLDER_NAME}/ as a spreadsheet-ready .csv summary or a full portable .json backup (GPS tracks, splits, terrain, HR, ${profileState.profiles.size} profile(s), presets & settings).",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    backupStatusMessage?.let { status ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = status,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val result = runCatching {
                                        val csv = withContext(Dispatchers.Default) { onBuildAllWorkoutsCsv() }
                                        val fileName = CsvExporterImporter.defaultAllWorkoutsCsvFileName()
                                        withContext(Dispatchers.IO) {
                                            DownloadsFileSaver.saveTextToDownloads(
                                                context = context,
                                                fileName = fileName,
                                                mimeType = CsvExporterImporter.MIME_TYPE_CSV,
                                                content = csv,
                                            )
                                        }
                                    }
                                    result.onSuccess { saved ->
                                        lastSavedExport = saved to CsvExporterImporter.MIME_TYPE_CSV
                                        val msg = "Saved CSV ($totalWorkoutCount workout(s)) to ${saved.displayPath}"
                                        backupStatusMessage = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        val msg = "CSV export failed: ${err.message ?: "unknown error"}"
                                        backupStatusMessage = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = totalWorkoutCount > 0,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Export All CSV", fontSize = 12.sp)
                        }
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    val result = runCatching {
                                        val json = withContext(Dispatchers.Default) { onBuildFullBackupJson() }
                                        val fileName = FullBackupExporterImporter.defaultBackupFileName()
                                        withContext(Dispatchers.IO) {
                                            DownloadsFileSaver.saveTextToDownloads(
                                                context = context,
                                                fileName = fileName,
                                                mimeType = FullBackupExporterImporter.MIME_TYPE_JSON,
                                                content = json,
                                            )
                                        }
                                    }
                                    result.onSuccess { saved ->
                                        lastSavedExport = saved to FullBackupExporterImporter.MIME_TYPE_JSON
                                        val msg = "Saved full backup ($totalWorkoutCount workout(s)) to ${saved.displayPath}"
                                        backupStatusMessage = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        val msg = "Backup save failed: ${err.message ?: "unknown error"}"
                                        backupStatusMessage = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Save Backup", fontSize = 12.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val savedPair = lastSavedExport
                                if (savedPair != null) {
                                    val (saved, mime) = savedPair
                                    runCatching {
                                        DownloadsFileSaver.shareSavedFile(
                                            context = context,
                                            saved = saved,
                                            mimeType = mime,
                                            chooserTitle = "Share ${saved.fileName}",
                                            subject = "Der Fuchs Gevaltmarsch Export",
                                        )
                                    }.onFailure { err ->
                                        val msg = "Share failed: ${err.message ?: "unknown error"}"
                                        backupStatusMessage = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    scope.launch {
                                        val shareResult = runCatching {
                                            val json = withContext(Dispatchers.Default) { onBuildFullBackupJson() }
                                            val fileName = FullBackupExporterImporter.defaultBackupFileName()
                                            val file = withContext(Dispatchers.IO) {
                                                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                                File(exportDir, fileName).apply { writeText(json) }
                                            }
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file,
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = FullBackupExporterImporter.MIME_TYPE_JSON
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_SUBJECT, "Der Fuchs Gevaltmarsch Full Backup")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(
                                                Intent.createChooser(shareIntent, "Transfer / Share Full Backup"),
                                            )
                                        }
                                        shareResult.onSuccess {
                                            backupStatusMessage = "Ready to share full backup ($totalWorkoutCount workouts)."
                                        }.onFailure { err ->
                                            val msg = "Share failed: ${err.message ?: "unknown error"}"
                                            backupStatusMessage = msg
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (lastSavedExport != null) "Share Last Export" else "Share Backup",
                                fontSize = 12.sp,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                restoreBackupLauncher.launch(
                                    arrayOf(FullBackupExporterImporter.MIME_TYPE_JSON, "text/plain", "*/*"),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Restore Backup", fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Test & Demo Dataset Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "TEST & DEMO DATA",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (testWorkoutCount > 0) {
                            "$testWorkoutCount test ruck(s) currently loaded (${TestRuckDataGenerator.SAMPLE_WITH_HR_COUNT} with HR + ${TestRuckDataGenerator.SAMPLE_WITHOUT_HR_COUNT} phone-only without HR) across all 7 terrains. Clearing only removes test data."
                        } else {
                            "Load ${TestRuckDataGenerator.SAMPLE_COUNT} realistic sample rucks (${TestRuckDataGenerator.SAMPLE_WITH_HR_COUNT} with HR + ${TestRuckDataGenerator.SAMPLE_WITHOUT_HR_COUNT} phone-only without HR) across all 7 terrains to test HR-gating, charts, maps, METs, and backup exports."
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onLoadTestData,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (testWorkoutCount > 0) "Reset Test Rucks" else "Load Test Rucks",
                                fontSize = 12.sp,
                            )
                        }
                        if (testWorkoutCount > 0) {
                            OutlinedButton(
                                onClick = onClearTestData,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Clear Test Data", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Legal Software Agreement, Privacy Policy & Safety Disclaimers Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "LEGAL, PRIVACY & SAFETY DISCLAIMERS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (profileState.hasAcceptedCurrentLegalAgreement) {
                            "Software License Agreement (${LegalDocuments.CURRENT_AGREEMENT_LABEL}) & Safety Disclaimer accepted. Review any document below at any time."
                        } else {
                            "Review the Software License Agreement (EULA), Privacy Policy, Health & Navigation Safety Disclaimer, and Open-Source Licenses."
                        },
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onOpenLegal(LegalDocumentId.SAFETY_DISCLAIMER) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Safety Disclaimer", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { onOpenLegal(LegalDocumentId.TERMS_OF_USE) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("License (EULA)", fontSize = 11.sp)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onOpenLegal(LegalDocumentId.PRIVACY_POLICY) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Privacy Policy", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { onOpenLegal(LegalDocumentId.THIRD_PARTY_ATTRIBUTIONS) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Open Licenses", fontSize = 11.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "ℹ️ APPLE HEALTH SYNC NOTE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Android apps cannot write directly to Apple HealthKit (iOS-only). Workouts exported as GPX or CSV from this app can be imported into Apple Health via iPhone apps like HealthFit, RunGap, or Strava.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(96.dp))
        }
    }

    if (showCreateProfileDialog) {
        CreateProfileDialog(
            baseProfile = activeProfile,
            onDismiss = { showCreateProfileDialog = false },
            onConfirm = { name, bodyWeightKg, heightCm, setAsDefault ->
                onCreateProfile(name, units, bodyWeightKg, heightCm, setAsDefault)
                showCreateProfileDialog = false
            },
        )
    }

    if (showLogBodyStatsDialog) {
        LogBodyStatsDialog(
            activeProfile = activeProfile,
            latestSample = bodyCompositionSamples.firstOrNull(),
            canWriteToHealthConnect = healthConnectState.canWriteBodyStats,
            onDismiss = { showLogBodyStatsDialog = false },
            onConfirm = { heightCm, weightKg, bodyFatPct, musclePct, sendToHc ->
                onLogManualBodyStats(heightCm, weightKg, bodyFatPct, musclePct, sendToHc)
                showLogBodyStatsDialog = false
            },
        )
    }
}

@Composable
private fun <T> UnitSelectorRow(
    label: String,
    options: List<T>,
    selected: T,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(option) },
                    label = {
                        Text(
                            text = labelFor(option),
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun CreateProfileDialog(
    baseProfile: SettingsProfile,
    onDismiss: () -> Unit,
    onConfirm: (name: String, bodyWeightKg: Double, heightCm: Double, setAsDefault: Boolean) -> Unit,
) {
    val units = baseProfile.units
    var name by remember { mutableStateOf("") }
    var weightStr by remember {
        mutableStateOf(
            UnitFormatter.formatWeightValue(baseProfile.userBodyWeightKg, units.weightUnit, decimals = 1)
                .removeSuffix(".0"),
        )
    }
    val (initFt, initIn) = remember { UnitFormatter.cmToFeetAndInches(baseProfile.userHeightCm) }
    var heightCmStr by remember { mutableStateOf(baseProfile.userHeightCm.roundToInt().toString()) }
    var heightFtStr by remember { mutableStateOf(initFt.toString()) }
    var heightInStr by remember { mutableStateOf(initIn.toString()) }
    var setAsDefault by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New User Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    placeholder = { Text("e.g., Alex, Trail Metric, GORUCK") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = weightStr,
                    onValueChange = { weightStr = it },
                    label = { Text("Body Weight (${units.weightUnit.shortLabel})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (units.elevationUnit == ElevationUnit.METERS) {
                    OutlinedTextField(
                        value = heightCmStr,
                        onValueChange = { heightCmStr = it },
                        label = { Text("Height (cm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = heightFtStr,
                            onValueChange = { heightFtStr = it },
                            label = { Text("Height (ft)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = heightInStr,
                            onValueChange = { heightInStr = it },
                            label = { Text("in") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = "Synced to Wear • Starts with: ${units.summary()}",
                    fontSize = 11.sp,
                    color = Color.Gray,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = setAsDefault, onCheckedChange = { setAsDefault = it })
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Set as default profile", fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val weightKg = weightStr.toDoubleOrNull()?.let {
                        if (it > 0.0) UnitFormatter.weightToKg(it, units.weightUnit) else null
                    } ?: baseProfile.userBodyWeightKg
                    val heightCm = if (units.elevationUnit == ElevationUnit.METERS) {
                        heightCmStr.toDoubleOrNull() ?: baseProfile.userHeightCm
                    } else {
                        val ft = heightFtStr.toIntOrNull() ?: initFt
                        val inc = heightInStr.toIntOrNull() ?: initIn
                        UnitFormatter.feetInchesToCm(ft, inc)
                    }
                    onConfirm(name, weightKg, heightCm, setAsDefault)
                },
            ) {
                Text("Create & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun HealthConnectSyncCard(
    healthConnectState: HealthConnectConnectionState,
    healthConnectEnabled: Boolean,
    onHealthConnectAutoSyncChange: (Boolean) -> Unit,
    bodyCompositionSamples: List<BodyCompositionSample>,
    restingHeartRateBpm: Int? = null,
    units: UnitPreferences,
    totalWorkoutCount: Int,
    statusMessage: String?,
    isSyncing: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenHealthConnectSettings: () -> Unit,
    onSyncBothWays: () -> Unit,
    onImportBodyStats: () -> Unit,
    onExportWorkouts: () -> Unit,
    onOpenManualLog: () -> Unit,
) {
    val latestHeight = bodyCompositionSamples.firstOrNull { (it.heightCm ?: 0.0) > 0.0 }?.heightCm
    val latestWeight = bodyCompositionSamples.firstOrNull { (it.weightKg ?: 0.0) > 0.0 }?.weightKg
    val latestFat = bodyCompositionSamples.firstOrNull { (it.bodyFatPercent ?: 0.0) > 0.0 }?.bodyFatPercent
    val latestMuscle = bodyCompositionSamples.firstOrNull { it.effectiveMuscleMassPercent() != null }
        ?.effectiveMuscleMassPercent()

    val statusLabel = when {
        healthConnectState.availability == HealthConnectAvailability.UNAVAILABLE -> "Unavailable"
        healthConnectState.availability == HealthConnectAvailability.UPDATE_REQUIRED -> "Update Required"
        healthConnectState.isFullyConnected -> "Connected"
        healthConnectState.isConnected -> "Partial Access"
        else -> "Not Connected"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "HEALTH CONNECT SYNC",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = statusLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (healthConnectState.isFullyConnected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Text(
                text = "Send full rucks (GPS route, laps, pauses, distance, elevation, speed, Pandolf power, total & active kcal, overlap-free steps/cadence, plus HR & VO2 Max when recorded) and import Height, Weight, Body Fat %, Muscle %, and Resting HR.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (latestHeight != null ||
                latestWeight != null ||
                latestFat != null ||
                latestMuscle != null ||
                restingHeartRateBpm != null
            ) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    HcMetricSummaryItem(
                        label = "Height",
                        value = latestHeight?.let { UnitFormatter.formatHeight(it, units.elevationUnit) } ?: "--",
                    )
                    HcMetricSummaryItem(
                        label = "Weight",
                        value = latestWeight?.let {
                            val v = UnitFormatter.formatWeightValue(it, units.weightUnit, decimals = 1)
                            "$v ${units.weightUnit.shortLabel}"
                        } ?: "--",
                    )
                    HcMetricSummaryItem(
                        label = "Body Fat",
                        value = latestFat?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
                    )
                    HcMetricSummaryItem(
                        label = "Muscle",
                        value = latestMuscle?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
                    )
                    if (restingHeartRateBpm != null) {
                        HcMetricSummaryItem(
                            label = "RHR",
                            value = restingHeartRateBpm.toString(),
                        )
                    }
                }
                Text(
                    text = "${bodyCompositionSamples.size} body stat check-in${if (bodyCompositionSamples.size == 1) "" else "s"} tracked" +
                        if (restingHeartRateBpm != null) " • Resting HR $restingHeartRateBpm bpm" else "",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            when (healthConnectState.availability) {
                HealthConnectAvailability.UNAVAILABLE -> {
                    Text(
                        text = "Health Connect is not available on this device. You can still log body stats manually below.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                HealthConnectAvailability.UPDATE_REQUIRED -> {
                    Button(
                        onClick = onOpenHealthConnectSettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Install / Update Health Connect")
                    }
                }
                HealthConnectAvailability.AVAILABLE -> {
                    if (!healthConnectState.isConnected) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onRequestPermissions,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Connect Health Connect", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = onOpenHealthConnectSettings) {
                                Text("Manage", fontSize = 12.sp)
                            }
                        }
                    } else {
                        Button(
                            onClick = onSyncBothWays,
                            enabled = !isSyncing,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (isSyncing) "Syncing Health Connect..." else "Sync Now (Import Stats/RHR & Send Rucks)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onImportBodyStats,
                                enabled = !isSyncing && (healthConnectState.canReadBodyStats || healthConnectState.canReadRestingHeartRate),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Import Stats & RHR", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onExportWorkouts,
                                enabled = !isSyncing && healthConnectState.canWriteWorkouts && totalWorkoutCount > 0,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Send Rucks ($totalWorkoutCount)", fontSize = 11.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(onClick = onRequestPermissions) {
                                Text(
                                    text = if (healthConnectState.isFullyConnected) {
                                        "Review Permissions"
                                    } else {
                                        "Grant Missing Permissions"
                                    },
                                    fontSize = 11.sp,
                                )
                            }
                            TextButton(onClick = onOpenHealthConnectSettings) {
                                Text("Open HC Settings", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Auto-Send Finished Rucks", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        text = "Automatically export new phone & watch rucks to Health Connect",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = healthConnectEnabled,
                    onCheckedChange = onHealthConnectAutoSyncChange,
                )
            }

            OutlinedButton(
                onClick = onOpenManualLog,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("+ Log Body Stats (Weight / Body Fat % / Muscle %)", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun HcMetricSummaryItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LogBodyStatsDialog(
    activeProfile: SettingsProfile,
    latestSample: BodyCompositionSample?,
    canWriteToHealthConnect: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        heightCm: Double?,
        weightKg: Double?,
        bodyFatPercent: Double?,
        muscleMassPercent: Double?,
        sendToHealthConnect: Boolean,
    ) -> Unit,
) {
    val units = activeProfile.units
    val initialWeightKg = latestSample?.weightKg ?: activeProfile.userBodyWeightKg
    val initialHeightCm = latestSample?.heightCm ?: activeProfile.userHeightCm
    val (initFt, initIn) = UnitFormatter.cmToFeetAndInches(initialHeightCm)

    var weightStr by remember {
        mutableStateOf(
            UnitFormatter.formatWeightValue(initialWeightKg, units.weightUnit, decimals = 1).removeSuffix(".0"),
        )
    }
    var bodyFatStr by remember {
        mutableStateOf(latestSample?.bodyFatPercent?.let { String.format(Locale.US, "%.1f", it) } ?: "")
    }
    var musclePctStr by remember {
        mutableStateOf(latestSample?.effectiveMuscleMassPercent()?.let { String.format(Locale.US, "%.1f", it) } ?: "")
    }
    var heightCmStr by remember { mutableStateOf(initialHeightCm.roundToInt().toString()) }
    var heightFtStr by remember { mutableStateOf(initFt.toString()) }
    var heightInStr by remember { mutableStateOf(initIn.toString()) }
    var sendToHc by remember { mutableStateOf(canWriteToHealthConnect) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Body Composition", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = weightStr,
                    onValueChange = { weightStr = it },
                    label = { Text("Weight (${units.weightUnit.shortLabel})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = bodyFatStr,
                        onValueChange = { bodyFatStr = it },
                        label = { Text("Body Fat %") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = musclePctStr,
                        onValueChange = { musclePctStr = it },
                        label = { Text("Muscle Mass %") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (units.elevationUnit == ElevationUnit.METERS) {
                    OutlinedTextField(
                        value = heightCmStr,
                        onValueChange = { heightCmStr = it },
                        label = { Text("Height (cm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = heightFtStr,
                            onValueChange = { heightFtStr = it },
                            label = { Text("Height (ft)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = heightInStr,
                            onValueChange = { heightInStr = it },
                            label = { Text("in") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (canWriteToHealthConnect) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sendToHc, onCheckedChange = { sendToHc = it })
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Also write to Health Connect", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val weightKg = weightStr.toDoubleOrNull()?.let {
                        if (it > 0.0) UnitFormatter.weightToKg(it, units.weightUnit) else null
                    }
                    val bodyFat = bodyFatStr.toDoubleOrNull()?.takeIf { it in 1.0..80.0 }
                    val musclePct = musclePctStr.toDoubleOrNull()?.takeIf { it in 5.0..95.0 }
                    val heightCm = if (units.elevationUnit == ElevationUnit.METERS) {
                        heightCmStr.toDoubleOrNull()?.takeIf { it in 50.0..280.0 }
                    } else {
                        val ft = heightFtStr.toIntOrNull()
                        val inc = heightInStr.toIntOrNull() ?: 0
                        if (ft != null && ft > 0) UnitFormatter.feetInchesToCm(ft, inc) else null
                    }
                    onConfirm(heightCm, weightKg, bodyFat, musclePct, sendToHc && canWriteToHealthConnect)
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
