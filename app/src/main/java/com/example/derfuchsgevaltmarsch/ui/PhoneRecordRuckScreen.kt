package com.example.derfuchsgevaltmarsch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseReason
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.PackWeightSafety
import com.example.derfuchsgevaltmarsch.core.calculations.SlopeSource
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.WeightUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.example.derfuchsgevaltmarsch.tracking.BackgroundTrackingStatus
import com.example.derfuchsgevaltmarsch.tracking.BleHrConnectionStatus
import com.example.derfuchsgevaltmarsch.tracking.BleHrUiState
import com.example.derfuchsgevaltmarsch.tracking.PaceDriftStatus
import com.example.derfuchsgevaltmarsch.tracking.PhoneLiveMetrics
import com.example.derfuchsgevaltmarsch.tracking.PhoneTrackingState
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneRecordRuckScreen(
    trackingState: PhoneTrackingState,
    liveMetrics: PhoneLiveMetrics,
    bleHrState: BleHrUiState,
    profileState: ProfileStoreState,
    backgroundTrackingStatus: BackgroundTrackingStatus = BackgroundTrackingStatus(),
    isPowerSaveModeOn: () -> Boolean = { backgroundTrackingStatus.isPowerSaveMode },
    isPocketLockActive: Boolean = false,
    pocketLockBrightness: Float = 0.95f,
    onPocketLockBrightnessChange: (Float) -> Unit = {},
    onTogglePocketLock: (Boolean) -> Unit = {},
    onOpenPowerSaverSettings: () -> Unit = {},
    onRequestUnrestrictedBattery: () -> Unit = {},
    onRequestBackgroundLocation: () -> Unit = {},
    onMapTypeChange: (MapTypePreference) -> Unit,
    onOpenSettings: () -> Unit,
    onUpdateDemTerrainSlopeEnabled: (Boolean) -> Unit = {},
    onStartHrScan: () -> Unit,
    onStopHrScan: () -> Unit,
    onConnectHrMonitor: (address: String, name: String) -> Unit,
    onDisconnectHrMonitor: () -> Unit,
    onStartRuck: (packWeightKg: Double, targetPaceSecPerMile: Double, terrain: TerrainType) -> Unit,
    onForceStartRuck: () -> Unit = {},
    onCancelWarmup: () -> Unit = {},
    onPauseRuck: () -> Unit,
    onResumeRuck: () -> Unit,
    onStopRuck: () -> Unit,
    onBack: () -> Unit,
) {
    val units = profileState.activeProfile.units
    val isWarmingUp = trackingState == PhoneTrackingState.ACQUIRING_GPS
    val isActiveSession = trackingState == PhoneTrackingState.TRACKING ||
        trackingState == PhoneTrackingState.PAUSED ||
        trackingState == PhoneTrackingState.FINISHED

    val lastDefaults = profileState.lastRuckDefaults
    var selectedPackWeightKg by remember(lastDefaults) {
        mutableDoubleStateOf(lastDefaults.packWeightKg)
    }
    var targetPaceSecPerMile by remember(lastDefaults) {
        mutableDoubleStateOf(lastDefaults.targetPaceSecPerMile)
    }
    var selectedTerrain by remember(lastDefaults) {
        mutableStateOf(lastDefaults.terrain)
    }
    var showStopConfirmDialog by remember { mutableStateOf(false) }
    var showHeavyPackWarningDialog by remember { mutableStateOf(false) }
    var showPowerSaverStartDialog by remember { mutableStateOf(false) }
    val bodyWeightKg = profileState.activeProfile.userBodyWeightKg
    val proceedToPowerSaverOrStart: () -> Unit = {
        if (isPowerSaveModeOn()) {
            showPowerSaverStartDialog = true
        } else {
            onStartRuck(selectedPackWeightKg, targetPaceSecPerMile, selectedTerrain)
        }
    }
    var isFullScreenMap by remember { mutableStateOf(false) }
    var followRucker by remember { mutableStateOf(true) }
    var useTrueNorth by remember { mutableStateOf(true) }
    var savedLiveMapCamera by remember { mutableStateOf<MapCameraSnapshot?>(null) }

    LaunchedEffect(isActiveSession, isPocketLockActive) {
        if (!isActiveSession || isPocketLockActive) {
            isFullScreenMap = false
        }
        if (!isActiveSession) {
            savedLiveMapCamera = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        AppHeaderTitle(
                            title = when (trackingState) {
                                PhoneTrackingState.ACQUIRING_GPS -> "Acquiring GPS..."
                                PhoneTrackingState.TRACKING -> "Active Ruck"
                                PhoneTrackingState.PAUSED -> if (liveMetrics.isAutoPaused) "Ruck Auto-Paused" else "Ruck Paused"
                                PhoneTrackingState.FINISHED -> "Saving Ruck..."
                                PhoneTrackingState.IDLE -> "Record Ruck"
                            },
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (isWarmingUp) onCancelWarmup() else onBack()
                            },
                        ) {
                            Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenSettings) {
                            SettingsCogIcon(tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    },
                )
            },
        ) { padding ->
            if (isWarmingUp) {
                PhoneGpsWarmupContent(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    liveMetrics = liveMetrics,
                    units = units,
                    onForceStartRuck = onForceStartRuck,
                    onCancelWarmup = onCancelWarmup,
                )
            } else if (!isActiveSession) {
                PhoneSetupContent(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    units = units,
                    packWeightPresetsKg = profileState.packWeightPresetsKg,
                    selectedPackWeightKg = selectedPackWeightKg,
                    targetPaceSecPerMile = targetPaceSecPerMile,
                    selectedTerrain = selectedTerrain,
                    bleHrState = bleHrState,
                    backgroundTrackingStatus = backgroundTrackingStatus,
                    onRequestUnrestrictedBattery = onRequestUnrestrictedBattery,
                    onRequestBackgroundLocation = onRequestBackgroundLocation,
                    onOpenPowerSaverSettings = onOpenPowerSaverSettings,
                    onSelectPackWeight = { selectedPackWeightKg = it },
                    onTargetPaceChange = { targetPaceSecPerMile = it },
                    onSelectTerrain = { selectedTerrain = it },
                    onStartHrScan = onStartHrScan,
                    onStopHrScan = onStopHrScan,
                    onConnectHrMonitor = onConnectHrMonitor,
                    onDisconnectHrMonitor = onDisconnectHrMonitor,
                    onStartRuck = {
                        if (PackWeightSafety.isExceedingOneThirdBodyWeight(selectedPackWeightKg, bodyWeightKg)) {
                            showHeavyPackWarningDialog = true
                        } else {
                            proceedToPowerSaverOrStart()
                        }
                    },
                )
            } else {
                PhoneActiveTrackingContent(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    trackingState = trackingState,
                    liveMetrics = liveMetrics,
                    units = units,
                    mapType = profileState.mapType,
                    followRucker = followRucker,
                    onFollowRuckerChange = { followRucker = it },
                    useTrueNorth = useTrueNorth,
                    savedMapCamera = savedLiveMapCamera,
                    onSavedMapCameraChange = { savedLiveMapCamera = it },
                    hideEmbeddedMap = isFullScreenMap,
                    onEnterFullScreenMap = { isFullScreenMap = true },
                    onMapTypeChange = onMapTypeChange,
                    isDemTerrainSlopeEnabled = profileState.isDemTerrainSlopeEnabled,
                    onToggleDemTerrainSlope = {
                        onUpdateDemTerrainSlopeEnabled(!profileState.isDemTerrainSlopeEnabled)
                    },
                    onEnterPocketLock = { onTogglePocketLock(true) },
                    onOpenPowerSaverSettings = onOpenPowerSaverSettings,
                    onDisconnectHrMonitor = onDisconnectHrMonitor,
                    onPauseRuck = onPauseRuck,
                    onResumeRuck = onResumeRuck,
                    onRequestStop = { showStopConfirmDialog = true },
                )
            }
        }

        val showPocketLock = isPocketLockActive &&
            (trackingState == PhoneTrackingState.TRACKING ||
                (trackingState == PhoneTrackingState.PAUSED && liveMetrics.isAutoPaused))

        if (isFullScreenMap && isActiveSession && !showPocketLock) {
            LiveFullScreenMapOverlay(
                trackingState = trackingState,
                liveMetrics = liveMetrics,
                units = units,
                mapType = profileState.mapType,
                followRucker = followRucker,
                onFollowRuckerChange = { followRucker = it },
                useTrueNorth = useTrueNorth,
                onUseTrueNorthChange = { useTrueNorth = it },
                savedMapCamera = savedLiveMapCamera,
                onSavedMapCameraChange = { savedLiveMapCamera = it },
                onMapTypeChange = onMapTypeChange,
                onExit = { isFullScreenMap = false },
            )
        }

        if (showPocketLock) {
            PocketLockOverlay(
                liveMetrics = liveMetrics,
                units = units,
                brightness = pocketLockBrightness,
                onBrightnessChange = onPocketLockBrightnessChange,
                onUnlock = { onTogglePocketLock(false) },
            )
        }
    }

    if (showHeavyPackWarningDialog) {
        val assessment = PackWeightSafety.assess(
            packWeightKg = selectedPackWeightKg,
            bodyWeightKg = bodyWeightKg,
        )
        val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
        val packLabel = UnitFormatter.formatWeight(assessment.packWeightKg, units.weightUnit)
        val maxRecommendedLabel = UnitFormatter.formatWeight(assessment.maxRecommendedPackWeightKg, units.weightUnit)
        val bodyLabel = UnitFormatter.formatWeight(assessment.bodyWeightKg, units.weightUnit)
        val pctLabel = String.format(Locale.US, "%.0f%%", assessment.percentOfBodyWeight)

        AlertDialog(
            onDismissRequest = { showHeavyPackWarningDialog = false },
            title = {
                Text(
                    text = "⚠ Heavy Pack Warning",
                    fontWeight = FontWeight.Bold,
                    color = if (isRedNv) Color(0xFFFF3B30) else MaterialTheme.colorScheme.error,
                )
            },
            text = {
                Text(
                    "Your selected pack weight ($packLabel, $pctLabel of your $bodyLabel body weight) exceeds 1/3 of your body weight (max recommended: $maxRecommendedLabel).\n\nRucking with more than 1/3 of your body weight is not recommended and increases the risk of joint, back, and overuse injuries.\n\nWould you like to lower your pack weight or start anyway?",
                )
            },
            confirmButton = {
                Button(
                    onClick = { showHeavyPackWarningDialog = false },
                ) {
                    Text("Lower Weight")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showHeavyPackWarningDialog = false
                        proceedToPowerSaverOrStart()
                    },
                ) {
                    Text("Start Anyway")
                }
            },
        )
    }

    if (showPowerSaverStartDialog) {
        AlertDialog(
            onDismissRequest = { showPowerSaverStartDialog = false },
            title = { Text("Power Saving Mode Is On", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Power Saving mode is currently enabled on your phone. Android may restrict or stop GPS tracking when the screen turns off. For best functionality, we recommend turning Power Saving mode off.\n\nWould you like to turn it off or start anyway?",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPowerSaverStartDialog = false
                        onOpenPowerSaverSettings()
                    },
                ) {
                    Text("Turn Off Power Saver")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPowerSaverStartDialog = false
                        onStartRuck(selectedPackWeightKg, targetPaceSecPerMile, selectedTerrain)
                    },
                ) {
                    Text("Start Anyway")
                }
            },
        )
    }

    if (showStopConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showStopConfirmDialog = false },
            title = { Text("Finish & Save Ruck?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Stop recording and save this ${UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit)} ruck to your workout history?",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirmDialog = false
                        onStopRuck()
                    },
                ) {
                    Text("Save Ruck")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirmDialog = false }) {
                    Text("Keep Rucking")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhoneSetupContent(
    modifier: Modifier,
    units: UnitPreferences,
    packWeightPresetsKg: List<Double>,
    selectedPackWeightKg: Double,
    targetPaceSecPerMile: Double,
    selectedTerrain: TerrainType,
    bleHrState: BleHrUiState,
    backgroundTrackingStatus: BackgroundTrackingStatus,
    onRequestUnrestrictedBattery: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onOpenPowerSaverSettings: () -> Unit,
    onSelectPackWeight: (Double) -> Unit,
    onTargetPaceChange: (Double) -> Unit,
    onSelectTerrain: (TerrainType) -> Unit,
    onStartHrScan: () -> Unit,
    onStopHrScan: () -> Unit,
    onConnectHrMonitor: (address: String, name: String) -> Unit,
    onDisconnectHrMonitor: () -> Unit,
    onStartRuck: () -> Unit,
) {
    val scrollState = rememberScrollState()
    var terrainMenuExpanded by remember { mutableStateOf(false) }

    val weightStepKg = if (units.weightUnit == WeightUnit.POUNDS) 1.0 / UnitFormatter.LBS_PER_KG else 1.0
    val weightStepLabel = if (units.weightUnit == WeightUnit.POUNDS) "1 lb" else "1 kg"

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        // Pack Weight Card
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
                        text = "PACK WEIGHT",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = UnitFormatter.formatWeight(selectedPackWeightKg, units.weightUnit),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    packWeightPresetsKg.forEach { presetKg ->
                        val isSelected = abs(selectedPackWeightKg - presetKg) < 0.2
                        val label = UnitFormatter.formatWeight(presetKg, units.weightUnit)
                        if (isSelected) {
                            Button(
                                onClick = { onSelectPackWeight(presetKg) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            ) {
                                Text(label, fontSize = 12.sp, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onSelectPackWeight(presetKg) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            ) {
                                Text(label, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { onSelectPackWeight((selectedPackWeightKg - weightStepKg).coerceAtLeast(0.0)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("− $weightStepLabel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = { onSelectPackWeight((selectedPackWeightKg + weightStepKg).coerceAtMost(70.0)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("+ $weightStepLabel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Target Pace & Terrain Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "TARGET PACE & TERRAIN",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Target Pace", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = UnitFormatter.formatPace(targetPaceSecPerMile, units.paceUnit),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                val displaySec = UnitFormatter.convertPaceSec(targetPaceSecPerMile, units.paceUnit)
                                val nextDisplay = (displaySec - 15.0).coerceAtLeast(180.0)
                                val next = UnitFormatter.paceSecToCanonicalSecPerMile(nextDisplay, units.paceUnit)
                                onTargetPaceChange(next)
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text("−15s", fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = {
                                val displaySec = UnitFormatter.convertPaceSec(targetPaceSecPerMile, units.paceUnit)
                                val nextDisplay = (displaySec + 15.0).coerceAtMost(2400.0)
                                val next = UnitFormatter.paceSecToCanonicalSecPerMile(nextDisplay, units.paceUnit)
                                onTargetPaceChange(next)
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text("+15s", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                ExposedDropdownMenuBox(
                    expanded = terrainMenuExpanded,
                    onExpandedChange = { terrainMenuExpanded = !terrainMenuExpanded },
                ) {
                    OutlinedTextField(
                        value = "${selectedTerrain.displayName} (${String.format(Locale.US, "%.1fx", selectedTerrain.pandolfFactor)} Pandolf)",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Terrain Surface") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = terrainMenuExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = terrainMenuExpanded,
                        onDismissRequest = { terrainMenuExpanded = false },
                    ) {
                        TerrainType.entries.forEach { terrain ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${terrain.displayName} (${String.format(Locale.US, "%.1fx", terrain.pandolfFactor)})",
                                    )
                                },
                                onClick = {
                                    onSelectTerrain(terrain)
                                    terrainMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }

        // Optional External BLE Heart Rate Monitor Card
        ExternalBleHrMonitorCard(
            bleHrState = bleHrState,
            onStartHrScan = onStartHrScan,
            onStopHrScan = onStopHrScan,
            onConnectHrMonitor = onConnectHrMonitor,
            onDisconnectHrMonitor = onDisconnectHrMonitor,
        )

        // Lock-Screen & Power-Saver Reliability Card (Unrestricted Battery + Location All The Time)
        LockScreenPowerSaverCard(
            status = backgroundTrackingStatus,
            onRequestUnrestrictedBattery = onRequestUnrestrictedBattery,
            onRequestBackgroundLocation = onRequestBackgroundLocation,
            onOpenPowerSaverSettings = onOpenPowerSaverSettings,
        )
        }

        // Floating Start Phone Ruck button pinned cleanly at the bottom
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
                onClick = onStartRuck,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
            ) {
                Text(
                    text = "▶  Start Phone Ruck",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ExternalBleHrMonitorCard(
    bleHrState: BleHrUiState,
    onStartHrScan: () -> Unit,
    onStopHrScan: () -> Unit,
    onConnectHrMonitor: (address: String, name: String) -> Unit,
    onDisconnectHrMonitor: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val syncedAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFF2E7D32)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (bleHrState.isHrEnabled) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "EXTERNAL HR MONITOR (OPTIONAL)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (bleHrState.isHrEnabled) {
                                syncedAccent.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = when (bleHrState.status) {
                            BleHrConnectionStatus.CONNECTED_SYNCED -> "SYNCED"
                            BleHrConnectionStatus.CONNECTING -> "CONNECTING"
                            BleHrConnectionStatus.SCANNING -> "SCANNING"
                            BleHrConnectionStatus.DISCONNECTED -> "OFF"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (bleHrState.isHrEnabled) syncedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (bleHrState.isHrEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bleHrState.connectedDeviceName ?: "BLE HR Monitor",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (bleHrState.liveHeartRateBpm > 0) {
                                "♥ ${bleHrState.liveHeartRateBpm} bpm • HR Energy & VO2 Max enabled"
                            } else {
                                "Connected & synced • waiting for BPM signal"
                            },
                            fontSize = 12.sp,
                            color = syncedAccent,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    OutlinedButton(onClick = onDisconnectHrMonitor) {
                        Text("Disconnect", fontSize = 12.sp)
                    }
                }
            } else {
                Text(
                    text = "Phone recording tracks GPS, pace, elevation, Pandolf energy, and METs without HR. Connect a Bluetooth chest strap or armband to unlock HR, HR calories, and VO2 Max.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (bleHrState.status == BleHrConnectionStatus.SCANNING) {
                        OutlinedButton(onClick = onStopHrScan) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Stop Scan", fontSize = 13.sp)
                        }
                    } else if (bleHrState.status == BleHrConnectionStatus.CONNECTING) {
                        OutlinedButton(onClick = onDisconnectHrMonitor) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Cancel", fontSize = 13.sp)
                        }
                    } else {
                        FilledTonalButton(onClick = onStartHrScan) {
                            Text("Scan BLE HR Monitor", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    bleHrState.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (bleHrState.discoveredDevices.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(6.dp))
                    bleHrState.discoveredDevices.forEach { device ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onConnectHrMonitor(device.address, device.name) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = device.address,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { onConnectHrMonitor(device.address, device.name) }) {
                                Text("Connect", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockScreenPowerSaverCard(
    status: BackgroundTrackingStatus,
    onRequestUnrestrictedBattery: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onOpenPowerSaverSettings: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val readyAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFF2E7D32)
    val warnAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFE65100)
    val showPowerSaveAlert = status.isPowerSaveMode && status.isOsBlockingScreenOffGps

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LOCK-SCREEN & POWER SAVER",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (status.isFullyConfigured && !showPowerSaveAlert) {
                                readyAccent.copy(alpha = 0.16f)
                            } else {
                                warnAccent.copy(alpha = 0.16f)
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = when {
                            showPowerSaveAlert -> "POWER SAVER ON"
                            status.isFullyConfigured -> "READY ✓"
                            else -> "ACTION NEEDED"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (status.isFullyConfigured && !showPowerSaveAlert) readyAccent else warnAccent,
                    )
                }
            }

            if (status.isPowerSaveMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(warnAccent.copy(alpha = 0.12f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "⚠ ${status.locationPowerSaveWarning ?: "Power Saving mode is ON — OS may stop GPS when screen turns off."}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = warnAccent,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Or use 🔒 Pocket Lock while recording",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onOpenPowerSaverSettings,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("Power Saver", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Row 1: Battery Unrestricted status + 1-tap button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Battery Usage",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (status.isBatteryUnrestricted) {
                            "Unrestricted ✓"
                        } else {
                            "Optimized (may pause when locked)"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (status.isBatteryUnrestricted) readyAccent else warnAccent,
                    )
                }
                if (!status.isBatteryUnrestricted) {
                    FilledTonalButton(
                        onClick = onRequestUnrestrictedBattery,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("Set Unrestricted", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            HorizontalDivider()

            // Row 2: Foreground GPS Location status + 1-tap button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Location Access",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (status.hasForegroundLocation) {
                            "Precise GPS granted ✓"
                        } else {
                            "Not granted"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (status.hasForegroundLocation) readyAccent else warnAccent,
                    )
                }
                if (!status.hasForegroundLocation) {
                    FilledTonalButton(
                        onClick = onRequestBackgroundLocation,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("Grant GPS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text(
                text = "Active rucks run in a foreground location service so GPS continues with the screen off—never in the background when idle or paused.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PhoneActiveTrackingContent(
    modifier: Modifier,
    trackingState: PhoneTrackingState,
    liveMetrics: PhoneLiveMetrics,
    units: UnitPreferences,
    mapType: MapTypePreference,
    followRucker: Boolean,
    onFollowRuckerChange: (Boolean) -> Unit,
    useTrueNorth: Boolean,
    savedMapCamera: MapCameraSnapshot?,
    onSavedMapCameraChange: (MapCameraSnapshot) -> Unit,
    hideEmbeddedMap: Boolean,
    onEnterFullScreenMap: () -> Unit,
    onMapTypeChange: (MapTypePreference) -> Unit,
    isDemTerrainSlopeEnabled: Boolean,
    onToggleDemTerrainSlope: () -> Unit,
    onEnterPocketLock: () -> Unit,
    onOpenPowerSaverSettings: () -> Unit,
    onDisconnectHrMonitor: () -> Unit,
    onPauseRuck: () -> Unit,
    onResumeRuck: () -> Unit,
    onRequestStop: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val isInspection = LocalInspectionMode.current
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val validGpsSamples = remember(liveMetrics.samples) {
        GpsLocationFilter.filterValidSamples(liveMetrics.samples)
    }
    var isMapGestureActive by remember { mutableStateOf(false) }
    val bottomDockClearance = if (trackingState == PhoneTrackingState.TRACKING) 172.dp else 112.dp
    val embeddedCompassHeading = if (!hideEmbeddedMap && !isInspection) {
        rememberPhoneCompassHeading(
            samples = validGpsSamples,
            altitudeMeters = liveMetrics.elevationMeters,
            useTrueNorth = useTrueNorth,
        )
    } else {
        null
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = !isMapGestureActive)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomDockClearance),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        // Live Map Card (Satellite / Topographic) with heading-up rotation when locked, double-tap lock & full-screen toggle
        if (hideEmbeddedMap) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A2421)),
            )
        } else if (!isInspection && validGpsSamples.isNotEmpty()) {
            SatelliteMapView(
                samples = validGpsSamples,
                selectedSampleIndex = validGpsSamples.lastIndex,
                units = units,
                mapType = mapType,
                onMapTypeChange = onMapTypeChange,
                isLiveMode = true,
                showFollowToggle = true,
                followRucker = followRucker,
                onFollowRuckerChange = onFollowRuckerChange,
                targetMapBearingDegrees = embeddedCompassHeading
                    ?.takeIf { it.hasLiveReading }
                    ?.trueAzimuthDegrees,
                initialCameraSnapshot = savedMapCamera,
                onCameraSnapshotChange = onSavedMapCameraChange,
                onMapGestureActiveChange = { isMapGestureActive = it },
                onToggleFullScreen = onEnterFullScreenMap,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp),
            )
        } else {
            LiveMapPlaceholderCard(
                mapType = mapType,
                gpsPointCount = validGpsSamples.size,
                isPreview = isInspection,
                onMapTypeChange = onMapTypeChange,
            )
        }

        // Live Multi-Constellation GNSS Accuracy & Satellite Lock Readout
        val hasGpsLock = liveMetrics.gpsAccuracyMeters > 0f
        val gpsSignalColor = when {
            isRedNv -> MaterialTheme.colorScheme.primary
            !hasGpsLock -> MaterialTheme.colorScheme.onSurfaceVariant
            liveMetrics.gpsAccuracyMeters <= 10f -> Color(0xFF2E7D32)
            liveMetrics.gpsAccuracyMeters <= 20f -> Color(0xFFF9A825)
            else -> Color(0xFFD32F2F)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(gpsSignalColor),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (hasGpsLock) {
                        "GNSS Locked • ±${liveMetrics.gpsAccuracyMeters.toInt()}m"
                    } else if (trackingState == PhoneTrackingState.PAUSED) {
                        "GNSS Paused"
                    } else {
                        "Acquiring Multi-Constellation GNSS..."
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = gpsSignalColor,
                )
            }
            Text(
                text = if (liveMetrics.satellitesInUse > 0) {
                    "${liveMetrics.satellitesInUse} sats"
                } else {
                    "-- sats"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Auto-Paused status banner
        if (trackingState == PhoneTrackingState.PAUSED && liveMetrics.isAutoPaused) {
            val autoPauseAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFF9A825)
            val reasonLabel = if (liveMetrics.autoPauseReason == AutoPauseReason.NO_LOCATION_DATA) {
                "location signal stopped for >45s"
            } else {
                "30s avg speed below 0.35 m/s"
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, autoPauseAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = autoPauseAccent.copy(alpha = 0.16f)),
            ) {
                Text(
                    text = "⏸ Auto-Paused ($reasonLabel) — will resume automatically when you begin rucking again.",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // OS Power-Saver Screen-Off GPS Block Warning with 1-tap Pocket Lock
        if (trackingState == PhoneTrackingState.TRACKING && liveMetrics.isOsBlockingScreenOffGps) {
            val warnAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFE65100)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, warnAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = warnAccent.copy(alpha = 0.14f)),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "⚠ ${liveMetrics.locationPowerSaveWarning ?: "OS Power Saver disables GPS when screen turns off."}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = warnAccent,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onEnterPocketLock,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("🔒 Pocket Lock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onOpenPowerSaverSettings,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("Power Saver", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Target Pace Drift Alert Banner:
        // Low / too slow = Red, High / too fast = Yellow
        val activeDriftStatus = if (trackingState == PhoneTrackingState.TRACKING) {
            liveMetrics.paceDriftStatus
        } else {
            PaceDriftStatus.ON_TARGET
        }
        if (activeDriftStatus != PaceDriftStatus.ON_TARGET) {
            val isTooSlow = activeDriftStatus == PaceDriftStatus.TOO_SLOW
            val bannerBg = if (isTooSlow) Color(0xFFD32F2F) else Color(0xFFFBC02D)
            val bannerFg = if (isTooSlow) Color.White else Color(0xFF1A1A1A)
            val bannerLabel = if (isTooSlow) {
                "⚠ Pace low / too slow (target ${UnitFormatter.formatPace(liveMetrics.targetPaceSecPerMile, units.paceUnit)})"
            } else {
                "⚠ Pace high / too fast (target ${UnitFormatter.formatPace(liveMetrics.targetPaceSecPerMile, units.paceUnit)})"
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = bannerBg),
            ) {
                Text(
                    text = bannerLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = bannerFg,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        // Hero Clock & Distance Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatLiveClock(liveMetrics.durationSeconds),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "${liveMetrics.terrain.displayName} • ${UnitFormatter.formatWeight(liveMetrics.packWeightKg, units.weightUnit)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }

        // Live Pandolf Power Meter Card (matching iOS RuckHomeView powerGaugeCard)
        ActiveRuckPowerGaugeCard(
            powerWatts = if (trackingState == PhoneTrackingState.TRACKING) liveMetrics.currentPowerWatts else 0.0,
            terrainName = liveMetrics.terrain.displayName,
            slopeSource = liveMetrics.slopeSource,
            isDemEnabled = isDemTerrainSlopeEnabled,
            onToggleDemEnabled = onToggleDemTerrainSlope,
            useImperialHp = units.distanceUnit == DistanceUnit.MILES,
            showHr = liveMetrics.isExternalHrSynced && liveMetrics.currentHeartRate > 0,
            heartRateBpm = liveMetrics.currentHeartRate,
            isRedNv = isRedNv,
        )

        // Split Current vs Average Pace Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CURRENT PACE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val paceText = if (liveMetrics.currentPaceSecPerMile > 0.0) {
                        UnitFormatter.formatPace(liveMetrics.currentPaceSecPerMile, units.paceUnit)
                    } else {
                        "--:--"
                    }
                    when (activeDriftStatus) {
                        PaceDriftStatus.TOO_SLOW -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFD32F2F))
                                    .padding(horizontal = 10.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = paceText,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                        PaceDriftStatus.TOO_FAST -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFFBC02D))
                                    .padding(horizontal = 10.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = paceText,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1A1A1A),
                                )
                            }
                        }
                        PaceDriftStatus.ON_TARGET -> {
                            Text(
                                text = paceText,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "AVERAGE PACE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (liveMetrics.avgPaceSecPerMile > 0.0) {
                            UnitFormatter.formatPace(liveMetrics.avgPaceSecPerMile, units.paceUnit)
                        } else {
                            "--:--"
                        },
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Core Non-HR Telemetry Grid
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatItem(
                        title = "Elev Gain",
                        value = UnitFormatter.formatElevation(liveMetrics.elevationGainMeters, units.elevationUnit),
                    )
                    StatItem(
                        title = "Pandolf Energy",
                        value = UnitFormatter.formatEnergy(liveMetrics.caloriesPandolf, units.energyUnit),
                    )
                    StatItem(
                        title = "Current MET",
                        value = String.format(Locale.US, "%.1f MET", liveMetrics.currentMet),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatItem(
                        title = "Steps",
                        value = UnitFormatter.formatSteps(liveMetrics.totalSteps),
                    )
                    StatItem(
                        title = "Cadence",
                        value = UnitFormatter.formatCadence(liveMetrics.currentCadenceSpm),
                    )
                    StatItem(
                        title = "Avg Stride",
                        value = UnitFormatter.formatStrideLength(
                            liveMetrics.avgStrideLengthMeters,
                            units.elevationUnit,
                        ),
                    )
                }
            }
        }

        // STRICT HR GATE: Only rendered when an external BLE HR monitor is connected & synced!
        if (liveMetrics.isExternalHrSynced) {
            val hrAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFD32F2F)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = hrAccent.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp),
                    ),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(hrAccent),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "♥ ${liveMetrics.hrDeviceName ?: "External HR"} • SYNCED",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = hrAccent,
                            )
                        }
                        Text(
                            text = "Disconnect",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { onDisconnectHrMonitor() },
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StatItem(
                            title = "Heart Rate",
                            value = if (liveMetrics.currentHeartRate > 0) {
                                "${liveMetrics.currentHeartRate} bpm"
                            } else {
                                "--"
                            },
                        )
                        StatItem(
                            title = "HR Energy",
                            value = UnitFormatter.formatEnergy(liveMetrics.caloriesHeartRate, units.energyUnit),
                        )
                        StatItem(
                            title = "Est. VO2 Max",
                            value = if (liveMetrics.estimatedVo2Max > 0.0) {
                                String.format(Locale.US, "%.1f", liveMetrics.estimatedVo2Max)
                            } else {
                                "--"
                            },
                        )
                    }
                }
            }
        }

        }

        // Floating Pause / Resume, Stop & Save, and Pocket Lock controls pinned at the bottom
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (trackingState == PhoneTrackingState.TRACKING) {
                            FilledTonalButton(
                                onClick = onPauseRuck,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("⏸ Pause", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = onResumeRuck,
                                enabled = trackingState == PhoneTrackingState.PAUSED,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("▶ Resume", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Button(
                            onClick = onRequestStop,
                            enabled = trackingState != PhoneTrackingState.FINISHED,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("■ Stop & Save", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Pure-black OLED Pocket Lock button — keeps Android interactive so Power Saver cannot kill GNSS
                    if (trackingState == PhoneTrackingState.TRACKING) {
                        OutlinedButton(
                            onClick = onEnterPocketLock,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = "🔒 Pocket Lock (Black Screen • Keeps GPS Alive)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PocketLockOverlay(
    liveMetrics: PhoneLiveMetrics,
    units: UnitPreferences,
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    onUnlock: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val mutedPrimary = if (isRedNv) Color(0xFFCC3333) else Color(0xFFC4C4C4)
    val mutedSecondary = if (isRedNv) Color(0xFF882222) else Color(0xFF7A7A7A)
    val barFill = if (isRedNv) Color(0xFF9E1F1F) else Color(0xFF2E7D32)
    val sliderAccent = if (isRedNv) Color(0xFFCC3333) else Color(0xFF00E676)

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var unlockProgress by remember { mutableFloatStateOf(0f) }
    var isHoldingUnlock by remember { mutableStateOf(false) }

    var isBrightnessLocked by remember { mutableStateOf(true) }
    var brightnessLockProgress by remember { mutableFloatStateOf(0f) }
    var isHoldingBrightnessLock by remember { mutableStateOf(false) }

    // Block accidental hardware/gesture Back events while phone is in pocket
    BackHandler(enabled = true) {}

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { /* Swallow all stray pocket touches */ }
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text(
            text = "POCKET LOCK • GPS ACTIVE • MANUAL BRIGHTNESS",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = mutedSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatLiveClock(liveMetrics.durationSeconds),
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                color = mutedPrimary,
            )
            Text(
                text = UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit),
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = mutedPrimary,
            )
            val gnssLine = if (liveMetrics.gpsAccuracyMeters > 0f) {
                val sats = if (liveMetrics.satellitesInUse > 0) " • ${liveMetrics.satellitesInUse} sats" else ""
                "GNSS Locked ±${liveMetrics.gpsAccuracyMeters.toInt()}m$sats"
            } else {
                "Acquiring GNSS..."
            }
            Text(
                text = gnssLine,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = mutedSecondary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Ambient auto-brightness is disabled in Pocket Lock so the screen stays readable moving from pocket to sunlight. Slip phone into pocket without pressing Power.",
                fontSize = 11.sp,
                color = mutedSecondary.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Manual Screen Brightness Control with its own 1.5s hold lock/unlock guard
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0E0E0E))
                    .border(
                        width = 1.dp,
                        color = if (isBrightnessLocked) mutedSecondary.copy(alpha = 0.6f) else sliderAccent.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "☀ BRIGHTNESS • ${(brightness * 100f).roundToInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = mutedPrimary,
                    )
                    Text(
                        text = if (isBrightnessLocked) "🔒 LOCKED" else "🔓 ADJUSTABLE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isBrightnessLocked) mutedSecondary else sliderAccent,
                    )
                }

                Slider(
                    value = brightness,
                    onValueChange = { next ->
                        if (!isBrightnessLocked) {
                            onBrightnessChange(next)
                        }
                    },
                    valueRange = 0.05f..1.0f,
                    enabled = !isBrightnessLocked,
                    colors = SliderDefaults.colors(
                        thumbColor = sliderAccent,
                        activeTrackColor = sliderAccent,
                        inactiveTrackColor = mutedSecondary.copy(alpha = 0.35f),
                        disabledThumbColor = mutedSecondary,
                        disabledActiveTrackColor = mutedSecondary.copy(alpha = 0.65f),
                        disabledInactiveTrackColor = mutedSecondary.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Independent 1.5s hold button to unlock or re-lock the brightness slider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF171717))
                        .border(1.dp, mutedSecondary.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                        .pointerInput(isBrightnessLocked) {
                            detectTapGestures(
                                onPress = {
                                    isHoldingBrightnessLock = true
                                    brightnessLockProgress = 0f
                                    var completed = false
                                    val holdJob: Job = scope.launch {
                                        val durationMs = 1500L
                                        val stepMs = 30L
                                        var elapsed = 0L
                                        while (elapsed < durationMs) {
                                            delay(stepMs)
                                            elapsed += stepMs
                                            brightnessLockProgress = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
                                        }
                                        completed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isBrightnessLocked = !isBrightnessLocked
                                        isHoldingBrightnessLock = false
                                        brightnessLockProgress = 0f
                                    }
                                    tryAwaitRelease()
                                    if (!completed) {
                                        holdJob.cancel()
                                        isHoldingBrightnessLock = false
                                        brightnessLockProgress = 0f
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (brightnessLockProgress > 0f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .fillMaxWidth(brightnessLockProgress)
                                .background(barFill.copy(alpha = 0.85f)),
                        )
                    }
                    Text(
                        text = when {
                            isHoldingBrightnessLock && isBrightnessLocked -> "Keep Holding to Unlock Brightness..."
                            isHoldingBrightnessLock && !isBrightnessLocked -> "Keep Holding to Lock Brightness..."
                            isBrightnessLocked -> "🔒 Hold 1.5s to Unlock Brightness Slider"
                            else -> "🔓 Hold 1.5s to Lock Brightness Slider"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isHoldingBrightnessLock) Color.White else mutedPrimary,
                    )
                }
            }

            // Hold 1.5s to Unlock Pocket Lock anti-pocket-touch control
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF141414))
                    .border(1.5.dp, mutedPrimary.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isHoldingUnlock = true
                                unlockProgress = 0f
                                var unlocked = false
                                val holdJob: Job = scope.launch {
                                    val durationMs = 1500L
                                    val stepMs = 30L
                                    var elapsed = 0L
                                    while (elapsed < durationMs) {
                                        delay(stepMs)
                                        elapsed += stepMs
                                        unlockProgress = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
                                    }
                                    unlocked = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onUnlock()
                                }
                                tryAwaitRelease()
                                if (!unlocked) {
                                    holdJob.cancel()
                                    isHoldingUnlock = false
                                    unlockProgress = 0f
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (unlockProgress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .fillMaxWidth(unlockProgress)
                            .background(barFill),
                    )
                }
                Text(
                    text = if (isHoldingUnlock) "Keep Holding to Unlock..." else "Hold 1.5s to Unlock Pocket Lock",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isHoldingUnlock) Color.White else mutedPrimary,
                )
            }
        }
    }
}

@Composable
private fun PhoneGpsWarmupContent(
    modifier: Modifier,
    liveMetrics: PhoneLiveMetrics,
    units: UnitPreferences,
    onForceStartRuck: () -> Unit,
    onCancelWarmup: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val hasCandidateAcc = liveMetrics.gpsAccuracyMeters > 0f
    val timeProgress = (liveMetrics.warmupElapsedSeconds.toFloat() /
        liveMetrics.warmupMaxSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val accProgress = if (hasCandidateAcc) {
        (1f - ((liveMetrics.gpsAccuracyMeters - 6f) / 30f)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val lockProgress = maxOf(timeProgress, accProgress)
    val spaceBg = if (isRedNv) Color(0xFF070101) else Color(0xFF0B1320)
    val signalColor = when {
        isRedNv -> MaterialTheme.colorScheme.primary
        !hasCandidateAcc -> MaterialTheme.colorScheme.onSurfaceVariant
        liveMetrics.gpsAccuracyMeters <= 10f -> Color(0xFF2E7D32)
        liveMetrics.gpsAccuracyMeters <= 20f -> Color(0xFFF9A825)
        else -> Color(0xFFD32F2F)
    }

    val warmupScrollState = rememberScrollState()

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(warmupScrollState)
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 156.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        Box(
            modifier = Modifier
                .size(210.dp)
                .clip(CircleShape)
                .background(spaceBg)
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            FoxChasingSatelliteAnimation(
                modifier = Modifier.fillMaxSize(),
                lockProgress = lockProgress,
                isRedNightVision = isRedNv,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Chasing GPS Lock",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Locking onto fresh satellites so your starting point is right on the trailhead. Recording starts automatically as soon as GPS locks.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(signalColor),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hasCandidateAcc) {
                                "Signal settling • ±${liveMetrics.gpsAccuracyMeters.toInt()}m"
                            } else {
                                "Searching for fresh GNSS satellites..."
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = signalColor,
                        )
                    }
                    Text(
                        text = if (liveMetrics.satellitesInUse > 0) {
                            "${liveMetrics.satellitesInUse} sats"
                        } else {
                            "-- sats"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider()

                Text(
                    text = "${liveMetrics.terrain.displayName} • ${UnitFormatter.formatWeight(liveMetrics.packWeightKg, units.weightUnit)} • Target ${UnitFormatter.formatPace(liveMetrics.targetPaceSecPerMile, units.paceUnit)}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        }

        // Floating Start Now Anyway & Cancel controls pinned at the bottom
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onForceStartRuck,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                ) {
                    Text("▶  Start Now Anyway", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onCancelWarmup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Cancel", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun LiveMapPlaceholderCard(
    mapType: MapTypePreference,
    gpsPointCount: Int,
    isPreview: Boolean,
    onMapTypeChange: (MapTypePreference) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A2421)),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (isPreview) {
                    "Live ${if (mapType == MapTypePreference.TOPOGRAPHIC) "Topographic" else "Satellite"} Track ($gpsPointCount pts)"
                } else {
                    "Acquiring GPS lock..."
                },
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isPreview) {
                    "Speed heatmap & Fox marker update live during ruck"
                } else {
                    "Move outdoors for faster GPS signal"
                },
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp,
            )
        }

        // Interactive Satellite | Topo switcher
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xCC0D1318))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            listOf(
                MapTypePreference.SATELLITE to "Satellite",
                MapTypePreference.TOPOGRAPHIC to "Topo",
            ).forEach { (option, label) ->
                val selected = mapType == option
                Text(
                    text = label,
                    color = if (selected) Color.Black else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) Color(0xFFFF9800) else Color.Transparent)
                        .clickable { onMapTypeChange(option) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun LiveFullScreenMapOverlay(
    trackingState: PhoneTrackingState,
    liveMetrics: PhoneLiveMetrics,
    units: UnitPreferences,
    mapType: MapTypePreference,
    followRucker: Boolean,
    onFollowRuckerChange: (Boolean) -> Unit,
    useTrueNorth: Boolean,
    onUseTrueNorthChange: (Boolean) -> Unit,
    savedMapCamera: MapCameraSnapshot?,
    onSavedMapCameraChange: (MapCameraSnapshot) -> Unit,
    onMapTypeChange: (MapTypePreference) -> Unit,
    onExit: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val validGpsSamples = remember(liveMetrics.samples) {
        GpsLocationFilter.filterValidSamples(liveMetrics.samples)
    }
    val (minSpeedMps, maxSpeedMps) = remember(validGpsSamples) {
        SpeedHeatmapPalette.computeSpeedBounds(validGpsSamples)
    }
    var metersPerPixel by remember { mutableDoubleStateOf(0.0) }
    var mapTrueBearingDegrees by remember {
        mutableFloatStateOf(
            savedMapCamera?.takeIf { it.isValid() }?.bearingDegrees?.toFloat() ?: 0f,
        )
    }

    val sensorHeading = rememberPhoneCompassHeading(
        samples = validGpsSamples,
        altitudeMeters = liveMetrics.elevationMeters,
        useTrueNorth = useTrueNorth,
    )
    val displayedCompassHeading = PhoneCompassAndScaleMath.resolveCompassHeadingForMode(
        followRucker = followRucker,
        sensorHeading = sensorHeading,
        mapTrueBearingDeg = mapTrueBearingDegrees,
        useTrueNorth = useTrueNorth,
    )

    val hudBg = if (isRedNv) Color(0xEE140303) else Color(0xEA0D161D)
    val hudBorder = if (isRedNv) Color(0x99CC3333) else Color(0x55FFFFFF)
    val activeDriftStatus = if (trackingState == PhoneTrackingState.TRACKING) {
        liveMetrics.paceDriftStatus
    } else {
        PaceDriftStatus.ON_TARGET
    }

    BackHandler(enabled = true) {
        onExit()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        SatelliteMapView(
            samples = validGpsSamples,
            selectedSampleIndex = (validGpsSamples.lastIndex).coerceAtLeast(0),
            units = units,
            mapType = mapType,
            onMapTypeChange = onMapTypeChange,
            isLiveMode = true,
            showFollowToggle = true,
            followRucker = followRucker,
            onFollowRuckerChange = onFollowRuckerChange,
            isFullScreen = true,
            onToggleFullScreen = onExit,
            showBottomOverlays = false,
            hintBelowMapTypeToggle = if (followRucker) {
                "2× tap unlock • Pinch zoom"
            } else {
                "2× tap lock • Pan, rotate & pinch"
            },
            targetMapBearingDegrees = sensorHeading.takeIf { it.hasLiveReading }?.trueAzimuthDegrees,
            onCameraBearingChange = { mapTrueBearingDegrees = it },
            onMetersPerPixelChange = { metersPerPixel = it },
            initialCameraSnapshot = savedMapCamera,
            onCameraSnapshotChange = onSavedMapCameraChange,
            modifier = Modifier.fillMaxSize(),
        )

        // Top-center compact live status badge (Pace Drift / Paused / Lock & GNSS status)
        val statusText: String
        val statusBg: Color
        val statusFg: Color
        when {
            activeDriftStatus == PaceDriftStatus.TOO_SLOW -> {
                statusText = "⚠ TOO SLOW"
                statusBg = Color(0xE6D32F2F)
                statusFg = Color.White
            }
            activeDriftStatus == PaceDriftStatus.TOO_FAST -> {
                statusText = "⚠ TOO FAST"
                statusBg = Color(0xE6FBC02D)
                statusFg = Color(0xFF1A1A1A)
            }
            trackingState == PhoneTrackingState.PAUSED && liveMetrics.isAutoPaused -> {
                statusText = "⏸ AUTO-PAUSED"
                statusBg = Color(0xE6F9A825)
                statusFg = Color(0xFF1A1A1A)
            }
            trackingState == PhoneTrackingState.PAUSED -> {
                statusText = "⏸ PAUSED"
                statusBg = Color(0xE6546E7A)
                statusFg = Color.White
            }
            else -> {
                val acc = if (liveMetrics.gpsAccuracyMeters > 0f) " • ±${liveMetrics.gpsAccuracyMeters.toInt()}m" else ""
                statusText = if (followRucker) "● LOCKED$acc" else "● UNLOCKED$acc"
                statusBg = hudBg
                statusFg = if (followRucker) Color(0xFF00E676) else Color(0xFFFF5252)
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(statusBg)
                .border(1.dp, hudBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = statusText,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = statusFg,
            )
        }

        // Bottom Half-Compass Dome + Live Ruck Data + Far-Bottom Multifunctional Heatmap/Scale Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HalfCompassMetricsDome(
                trackingState = trackingState,
                liveMetrics = liveMetrics,
                units = units,
                headingState = displayedCompassHeading,
                isCoordinatedWithCompass = followRucker,
                useTrueNorth = useTrueNorth,
                onUseTrueNorthChange = onUseTrueNorthChange,
            )

            MultifunctionalHeatmapScaleBar(
                metersPerPixel = metersPerPixel,
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
                hasSpeedBounds = validGpsSamples.size >= 2,
                units = units,
            )
        }
    }
}

@Composable
internal fun ActiveRuckPowerGaugeCard(
    powerWatts: Double,
    terrainName: String,
    useImperialHp: Boolean,
    showHr: Boolean,
    heartRateBpm: Int,
    isRedNv: Boolean,
    modifier: Modifier = Modifier,
    slopeSource: SlopeSource = SlopeSource.BAROMETER,
    isDemEnabled: Boolean = false,
    onToggleDemEnabled: (() -> Unit)? = null,
) {
    val gaugeState = remember(powerWatts, useImperialHp) {
        PhoneCompassAndScaleMath.computePowerGaugeState(
            powerWatts = powerWatts,
            useImperialHp = useImperialHp,
        )
    }
    val animatedFraction by animateFloatAsState(
        targetValue = gaugeState.fraction,
        animationSpec = tween(durationMillis = 240),
        label = "activeRuckPowerArc",
    )

    val cardBg = if (isRedNv) Color(0xFF140404) else MaterialTheme.colorScheme.surfaceVariant
    val borderCol = if (isRedNv) Color(0xFF5A1616) else MaterialTheme.colorScheme.outlineVariant
    val trackCol = if (isRedNv) Color(0xFF3A0D0D) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val labelCol = if (isRedNv) Color(0xFFB84A4A) else MaterialTheme.colorScheme.onSurfaceVariant
    val primaryCol = if (isRedNv) Color(0xFFFF5252) else MaterialTheme.colorScheme.onSurface
    val accentCol = if (isRedNv) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary
    val hrColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF453A)
    val isDemActive = isDemEnabled && slopeSource == SlopeSource.DEM
    val slopeBadgeLabel = when {
        isDemEnabled && isDemActive -> "DEM • EXP ⇄"
        isDemEnabled -> "DEM→${slopeSource.shortBadge} ⇄"
        else -> "${slopeSource.shortBadge} ⇄"
    }
    val slopeBadgeBg = when {
        isRedNv && isDemActive -> Color(0xFF3A0C0C)
        isRedNv && isDemEnabled -> Color(0xFF2E0A0A)
        isRedNv -> Color(0xFF220707)
        isDemActive -> Color(0xFF00E676).copy(alpha = 0.16f)
        isDemEnabled -> Color(0xFFFF9100).copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    }
    val slopeBadgeFg = when {
        isRedNv && isDemActive -> Color(0xFFFF6E6E)
        isRedNv && isDemEnabled -> Color(0xFFFF5252)
        isRedNv -> Color(0xFFB84A4A)
        isDemActive -> Color(0xFF00E676)
        isDemEnabled -> Color(0xFFFF9100)
        else -> labelCol
    }
    val slopeBadgeBorder = when {
        isRedNv && isDemEnabled -> Color(0xFF8C2323)
        isRedNv -> Color(0xFF5A1616)
        isDemActive -> Color(0xFF00E676).copy(alpha = 0.5f)
        isDemEnabled -> Color(0xFFFF9100).copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val arcColors = if (isRedNv) {
        listOf(
            Color(0xFF6B1414),
            Color(0xFFA81D1D),
            Color(0xFFD92626),
            Color(0xFFFF3B30),
        )
    } else {
        listOf(
            Color(0xFF00E676),
            Color(0xFFFFD600),
            Color(0xFFFF9100),
            Color(0xFFFF3D00),
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, borderCol, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "PANDOLF POWER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = labelCol,
                    )
                    Text(
                        text = slopeBadgeLabel,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = slopeBadgeFg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(slopeBadgeBg)
                            .border(1.dp, slopeBadgeBorder, RoundedCornerShape(6.dp))
                            .then(
                                if (onToggleDemEnabled != null) {
                                    Modifier.clickable(onClick = onToggleDemEnabled)
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = terrainName,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentCol,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(114.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Canvas(
                    modifier = Modifier
                        .width(220.dp)
                        .height(110.dp),
                ) {
                    val strokePx = 13.dp.toPx()
                    val diameter = minOf(size.width - strokePx, (size.height - strokePx * 0.6f) * 2f)
                    val radius = diameter / 2f
                    val centerX = size.width / 2f
                    val centerY = size.height - strokePx * 0.5f
                    val topLeft = Offset(centerX - radius, centerY - radius)
                    val arcSize = Size(diameter, diameter)

                    // Background 180° semicircular track
                    drawArc(
                        color = trackCol,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    val sweep = (animatedFraction * 180f).coerceIn(0f, 180f)
                    if (sweep > 0.5f) {
                        val arcBrush = Brush.horizontalGradient(
                            colors = arcColors,
                            startX = centerX - radius,
                            endX = centerX + radius,
                        )
                        drawArc(
                            brush = arcBrush,
                            startAngle = 180f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )

                        // Glowing indicator tip at active arc end
                        val endAngleRad = (180.0 + sweep) * PI / 180.0
                        val tipX = centerX + (cos(endAngleRad) * radius).toFloat()
                        val tipY = centerY + (sin(endAngleRad) * radius).toFloat()
                        val tipColor = arcColors[
                            (animatedFraction * (arcColors.size - 1))
                                .toInt()
                                .coerceIn(0, arcColors.lastIndex)
                        ]
                        drawCircle(
                            color = tipColor.copy(alpha = 0.35f),
                            radius = strokePx * 0.85f,
                            center = Offset(tipX, tipY),
                        )
                        drawCircle(
                            color = if (isRedNv) Color(0xFFFF8A80) else Color.White,
                            radius = strokePx * 0.30f,
                            center = Offset(tipX, tipY),
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    Text(
                        text = gaugeState.displayPower,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryCol,
                    )
                    if (showHr && heartRateBpm > 0) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(hrColor.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "♥ $heartRateBpm BPM",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = hrColor,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "0",
                    fontSize = 10.sp,
                    color = labelCol,
                )
                if (onToggleDemEnabled != null) {
                    Text(
                        text = if (isDemEnabled) {
                            "DEM Experimental • Tap to switch"
                        } else {
                            "Tap ${slopeSource.shortBadge} for DEM (Exp)"
                        },
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDemEnabled) slopeBadgeFg else labelCol.copy(alpha = 0.85f),
                    )
                }
                Text(
                    text = if (useImperialHp) "1.50 hp max" else "1119 W max",
                    fontSize = 10.sp,
                    color = labelCol,
                )
            }
        }
    }
}

private fun formatLiveClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val mins = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
}
