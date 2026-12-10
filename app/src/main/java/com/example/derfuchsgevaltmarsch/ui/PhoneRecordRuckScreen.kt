package com.example.derfuchsgevaltmarsch.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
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
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.WeightUnit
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
    onTogglePocketLock: (Boolean) -> Unit = {},
    onOpenPowerSaverSettings: () -> Unit = {},
    onRequestUnrestrictedBattery: () -> Unit = {},
    onRequestBackgroundLocation: () -> Unit = {},
    onMapTypeChange: (MapTypePreference) -> Unit,
    onOpenSettings: () -> Unit,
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
    var showPowerSaverStartDialog by remember { mutableStateOf(false) }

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
                        if (isPowerSaveModeOn()) {
                            showPowerSaverStartDialog = true
                        } else {
                            onStartRuck(selectedPackWeightKg, targetPaceSecPerMile, selectedTerrain)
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
                    onMapTypeChange = onMapTypeChange,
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
        if (showPocketLock) {
            PocketLockOverlay(
                liveMetrics = liveMetrics,
                units = units,
                onUnlock = { onTogglePocketLock(false) },
            )
        }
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

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(16.dp),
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

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = onStartRuck,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(
                text = "▶  Start Phone Ruck",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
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

            // Row 2: Location "Allow all the time" status + 1-tap button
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
                        text = when {
                            status.hasBackgroundLocation -> "Allow all the time ✓"
                            status.hasForegroundLocation -> "While using app only"
                            else -> "Not granted"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (status.hasBackgroundLocation) readyAccent else warnAccent,
                    )
                }
                if (!status.hasBackgroundLocation) {
                    FilledTonalButton(
                        onClick = onRequestBackgroundLocation,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("Allow All Time", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text(
                text = "GPS is only requested while actively recording a ruck—never in the background when idle or paused.",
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
    onMapTypeChange: (MapTypePreference) -> Unit,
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
    var followRucker by remember { mutableStateOf(true) }

    Column(
        modifier = modifier
            .verticalScroll(scrollState, enabled = !isMapGestureActive)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Live Map Card (Satellite / Topographic) with 2-finger navigation & Follow toggle
        if (!isInspection && validGpsSamples.isNotEmpty()) {
            SatelliteMapView(
                samples = validGpsSamples,
                selectedSampleIndex = validGpsSamples.lastIndex,
                units = units,
                mapType = mapType,
                onMapTypeChange = onMapTypeChange,
                isLiveMode = true,
                showFollowToggle = true,
                followRucker = followRucker,
                onFollowRuckerChange = { followRucker = it },
                onMapGestureActiveChange = { isMapGestureActive = it },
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

        // Auto-Paused status banner (triggered only by >45s lost location or stopped speed)
        if (trackingState == PhoneTrackingState.PAUSED && liveMetrics.isAutoPaused) {
            val autoPauseAccent = if (isRedNv) MaterialTheme.colorScheme.primary else Color(0xFFF9A825)
            val reasonLabel = if (liveMetrics.autoPauseReason == AutoPauseReason.NO_LOCATION_DATA) {
                "location signal stopped for >45s"
            } else {
                "speed below moving threshold for >45s"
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

        // Pause / Resume & Stop Controls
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
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = "🔒 Pocket Lock (Black Screen • Keeps GPS Alive)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun PocketLockOverlay(
    liveMetrics: PhoneLiveMetrics,
    units: UnitPreferences,
    onUnlock: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val mutedPrimary = if (isRedNv) Color(0xFF992222) else Color(0xFF7A7A7A)
    val mutedSecondary = if (isRedNv) Color(0xFF661616) else Color(0xFF4A4A4A)
    val barFill = if (isRedNv) Color(0xFF8E1B1B) else Color(0xFF3E6B48)

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var unlockProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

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
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Text(
            text = "POCKET LOCK • GPS ACTIVE",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            color = mutedSecondary,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Do not press the Power button — slip phone into pocket as-is.\nPure-black OLED keeps GPS alive (on Samsung, disable Display > Accidental touch protection if it still sleeps).",
                fontSize = 11.sp,
                color = mutedSecondary.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
            )
        }

        // Hold 1.5s to Unlock anti-pocket-touch control
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF101010))
                .border(1.dp, mutedSecondary, RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isHolding = true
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
                                isHolding = false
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
                text = if (isHolding) "Keep Holding to Unlock..." else "Hold 1.5s to Unlock",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isHolding) Color(0xFFB0B0B0) else mutedPrimary,
            )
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

    Column(
        modifier = modifier
            .padding(24.dp),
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

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onForceStartRuck,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("▶  Start Now Anyway", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onCancelWarmup,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Cancel", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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

private fun formatLiveClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val mins = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
}
