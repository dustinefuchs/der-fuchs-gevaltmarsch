package com.example.derfuchsgevaltmarsch.wear.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.OutlinedButton
import androidx.wear.compose.material.Text
import com.example.derfuchsgevaltmarsch.core.calculations.PackWeightSafety
import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.models.BirthDateUtils
import com.example.derfuchsgevaltmarsch.core.models.LastRuckDefaults
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.PaceUnit
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.wear.R
import com.example.derfuchsgevaltmarsch.wear.service.LiveMetrics
import com.example.derfuchsgevaltmarsch.wear.service.TrackingState
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun WearApp(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    lastCompletedWorkout: Workout?,
    profileState: ProfileStoreState = ProfileStoreState.defaultState(),
    pendingSyncCount: Int = 0,
    onRetryPendingSync: () -> Unit = {},
    onSelectProfile: (String) -> Unit = {},
    onSetDefaultProfile: (String) -> Unit = {},
    onUpdateProfileUnits: (String, (UnitPreferences) -> UnitPreferences) -> Unit = { _, _ -> },
    onUpdateProfileBiometrics: (profileId: String, bodyWeightKg: Double?, heightCm: Double?) -> Unit = { _, _, _ -> },
    onRenameProfile: (profileId: String, newName: String) -> Unit = { _, _ -> },
    onUpdatePackWeightPreset: (index: Int, weightKg: Double) -> Unit = { _, _ -> },
    onResetPackWeightPresets: () -> Unit = {},
    onUpdateNightMode: (NightModePreference) -> Unit = {},
    onUpdateMapType: (MapTypePreference) -> Unit = {},
    onUpdatePaceDriftVibrationEnabled: (Boolean) -> Unit = {},
    onUpdateAutoPauseEnabled: (Boolean) -> Unit = {},
    onCreateCustomProfile: (name: String) -> Unit = {},
    onDeleteProfile: (String) -> Unit = {},
    onStartTracking: (packWeightKg: Double, targetPaceSecPerMile: Double, terrain: TerrainType) -> Unit,
    onForceStartTracking: () -> Unit = {},
    onCancelWarmup: () -> Unit = {},
    onPauseTracking: () -> Unit,
    onResumeTracking: () -> Unit,
    onStopTracking: () -> Unit,
    onDismissSummary: () -> Unit,
    isAmbient: Boolean = false,
) {
    var showProfileSettings by remember { mutableStateOf(false) }
    val activeProfile = profileState.activeProfile
    val units = activeProfile.units
    val palette = wearColorsFor(profileState.nightMode)

    BackHandler(enabled = showProfileSettings && trackingState == TrackingState.IDLE && lastCompletedWorkout == null) {
        showProfileSettings = false
    }

    BackHandler(enabled = trackingState == TrackingState.ACQUIRING_GPS) {
        onCancelWarmup()
    }

    BackHandler(enabled = lastCompletedWorkout != null && trackingState == TrackingState.IDLE) {
        onDismissSummary()
    }

    CompositionLocalProvider(LocalWearColors provides palette) {
        MaterialTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background),
                contentAlignment = Alignment.Center,
            ) {
                if (showProfileSettings && trackingState == TrackingState.IDLE && lastCompletedWorkout == null) {
                    WearProfileSettingsScreen(
                        profileState = profileState,
                        onSelectProfile = onSelectProfile,
                        onSetDefaultProfile = onSetDefaultProfile,
                        onUpdateProfileUnits = onUpdateProfileUnits,
                        onUpdateProfileBiometrics = onUpdateProfileBiometrics,
                        onRenameProfile = onRenameProfile,
                        onUpdatePackWeightPreset = onUpdatePackWeightPreset,
                        onResetPackWeightPresets = onResetPackWeightPresets,
                        onUpdateNightMode = onUpdateNightMode,
                        onUpdateMapType = onUpdateMapType,
                        onUpdatePaceDriftVibrationEnabled = onUpdatePaceDriftVibrationEnabled,
                        onUpdateAutoPauseEnabled = onUpdateAutoPauseEnabled,
                        onCreateCustomProfile = onCreateCustomProfile,
                        onDeleteProfile = onDeleteProfile,
                        onBack = { showProfileSettings = false },
                    )
                } else {
                    when (trackingState) {
                        TrackingState.IDLE -> {
                            if (lastCompletedWorkout != null) {
                                WorkoutSummaryScreen(
                                    workout = lastCompletedWorkout,
                                    units = units,
                                    activeProfile = activeProfile,
                                    onDone = onDismissSummary,
                                )
                            } else {
                                SetupScreen(
                                    activeProfile = activeProfile,
                                    packWeightPresetsKg = profileState.packWeightPresetsKg,
                                    lastRuckDefaults = profileState.lastRuckDefaults,
                                    nightMode = profileState.nightMode,
                                    pendingSyncCount = pendingSyncCount,
                                    onRetryPendingSync = onRetryPendingSync,
                                    onOpenSettings = { showProfileSettings = true },
                                    onStart = onStartTracking,
                                )
                            }
                        }
                        TrackingState.ACQUIRING_GPS -> {
                            WearGpsWarmupScreen(
                                liveMetrics = liveMetrics,
                                units = units,
                                nightMode = profileState.nightMode,
                                onForceStart = onForceStartTracking,
                                onCancel = onCancelWarmup,
                            )
                        }
                        TrackingState.TRACKING, TrackingState.PAUSED -> {
                            if (isAmbient) {
                                AmbientRuckHud(
                                    trackingState = trackingState,
                                    liveMetrics = liveMetrics,
                                    units = units,
                                )
                            } else {
                                ActiveTrackingPager(
                                    trackingState = trackingState,
                                    liveMetrics = liveMetrics,
                                    units = units,
                                    mapType = profileState.mapType,
                                    nightMode = profileState.nightMode,
                                    onMapTypeChange = onUpdateMapType,
                                    onPause = onPauseTracking,
                                    onResume = onResumeTracking,
                                    onStop = onStopTracking,
                                )
                            }
                        }
                        TrackingState.FINISHED -> {
                            if (lastCompletedWorkout != null) {
                                WorkoutSummaryScreen(
                                    workout = lastCompletedWorkout,
                                    units = units,
                                    birthDateIso = activeProfile.birthDateIso,
                                    activeProfile = activeProfile,
                                    onDone = onDismissSummary,
                                )
                            } else {
                                Text(text = "Finishing session...", color = palette.textPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WearGpsWarmupScreen(
    liveMetrics: LiveMetrics,
    units: UnitPreferences,
    nightMode: NightModePreference,
    onForceStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = LocalWearColors.current
    val isRedNv = nightMode == NightModePreference.RED_NIGHT_VISION
    val spaceBg = if (isRedNv) Color(0xFF000000) else Color(0xFF080E18)
    val maxSec = liveMetrics.warmupMaxSeconds.coerceAtLeast(1)
    val timeProgress = (liveMetrics.warmupElapsedSeconds.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
    val hasAcc = liveMetrics.gpsAccuracyMeters > 0f
    val accProgress = if (hasAcc) {
        (1f - ((liveMetrics.gpsAccuracyMeters - 6f) / 30f)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val lockProgress = maxOf(timeProgress, accProgress)
    val statusPill = when {
        hasAcc -> "GPS LOCK • ±${UnitFormatter.formatElevation(liveMetrics.gpsAccuracyMeters.toDouble(), units.elevationUnit)}"
        liveMetrics.satellitesInUse > 0 -> "GPS LOCK • ${liveMetrics.satellitesInUse} sat"
        else -> "GPS LOCK"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(spaceBg),
        contentAlignment = Alignment.Center,
    ) {
        WearFoxChasingSatelliteAnimation(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            lockProgress = lockProgress,
            isRedNightVision = isRedNv,
            centerOffsetYFraction = -0.05f,
            orbitRadiusFraction = 0.34f,
        )

        Text(
            text = statusPill,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(spaceBg.copy(alpha = 0.82f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp, start = 36.dp, end = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = palette.textPrimary,
                ),
                border = ButtonDefaults.outlinedButtonBorder(
                    borderColor = palette.surfaceBorder,
                ),
            ) {
                Text(
                    text = "Cancel",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                )
            }

            Button(
                onClick = onForceStart,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp),
                colors = ButtonDefaults.primaryButtonColors(
                    backgroundColor = palette.primaryAccent,
                    contentColor = palette.onPrimaryAccent,
                ),
            ) {
                Text(
                    text = "Start",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.onPrimaryAccent,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Circular Fox-with-Rucksack emblem surrounded by a geometric settings cog ring,
 * doubling as the selectable top-center Settings button on the watch start screen.
 */
@Composable
fun WearSettingsCogButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isRedNightVision: Boolean = false,
) {
    val palette = LocalWearColors.current
    val redNightVisionFilter = remember(isRedNightVision) {
        if (!isRedNightVision) {
            null
        } else {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.40f, 0.50f, 0.15f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .size(38.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Settings" },
        contentAlignment = Alignment.Center,
    ) {
        // Surrounding 10-tooth geometric settings cog ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension * 0.49f
            val valleyR = size.minDimension * 0.39f
            val bezelR = size.minDimension * 0.355f
            val teeth = 10

            val cogPath = Path()
            val totalSteps = teeth * 4
            val stepSpan = (2.0 * PI) / teeth.toDouble()
            for (i in 0 until totalSteps) {
                val toothIndex = i / 4
                val sub = i % 4
                // Center tooth 0 symmetrically at 12 o'clock
                val baseAngle = (toothIndex.toDouble() / teeth.toDouble()) * 2.0 * PI - (PI / 2.0) - (stepSpan * 0.25)
                val angleOffset = when (sub) {
                    0 -> stepSpan * 0.08
                    1 -> stepSpan * 0.42
                    2 -> stepSpan * 0.57
                    else -> stepSpan * 0.93
                }
                val r = if (sub == 0 || sub == 1) outerR else valleyR
                val angle = baseAngle + angleOffset
                val px = cx + (cos(angle) * r).toFloat()
                val py = cy + (sin(angle) * r).toFloat()
                if (i == 0) cogPath.moveTo(px, py) else cogPath.lineTo(px, py)
            }
            cogPath.close()

            drawPath(path = cogPath, color = palette.primaryAccent)

            // Recessed circular badge cavity behind the fox-with-ruck icon
            drawCircle(
                color = if (isRedNightVision) Color(0xFF140202) else Color(0xFF101B22),
                radius = bezelR,
                center = Offset(cx, cy),
            )
            // Crisp inner accent ring framing the circular emblem
            drawCircle(
                color = palette.primaryAccent,
                radius = bezelR,
                center = Offset(cx, cy),
                style = Stroke(width = 0.8.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        // Circular Fox-with-Rucksack emblem nested cleanly inside the cog
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_background),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = redNightVisionFilter,
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = redNightVisionFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.52f),
            )
        }
    }
}

@Composable
fun SetupScreen(
    activeProfile: SettingsProfile,
    packWeightPresetsKg: List<Double> = ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG,
    lastRuckDefaults: LastRuckDefaults = LastRuckDefaults(),
    nightMode: NightModePreference = NightModePreference.DARK,
    pendingSyncCount: Int = 0,
    onRetryPendingSync: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onStart: (packWeightKg: Double, targetPaceSecPerMile: Double, terrain: TerrainType) -> Unit,
    initialTerrainDropdownExpanded: Boolean = false,
) {
    val palette = LocalWearColors.current
    val units = activeProfile.units
    val weightPresetsKg = if (packWeightPresetsKg.size == ProfileStoreState.PRESET_COUNT) {
        packWeightPresetsKg
    } else {
        ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG
    }
    var packWeightKg by remember(lastRuckDefaults) {
        mutableDoubleStateOf(lastRuckDefaults.packWeightKg)
    }
    val minPace = if (units.paceUnit == PaceUnit.MIN_PER_KM) 4.0 else 8.0
    val maxPace = if (units.paceUnit == PaceUnit.MIN_PER_KM) 20.0 else 30.0
    var targetPaceMinutesInUnit by remember(units.paceUnit, lastRuckDefaults) {
        val convertedMinutes = (
            UnitFormatter.convertPaceSec(lastRuckDefaults.targetPaceSecPerMile, units.paceUnit) / 60.0
            ).roundToInt().toDouble().coerceIn(minPace, maxPace)
        mutableDoubleStateOf(convertedMinutes)
    }
    var selectedTerrain by remember(lastRuckDefaults) {
        mutableStateOf(lastRuckDefaults.terrain)
    }
    var terrainDropdownExpanded by remember { mutableStateOf(initialTerrainDropdownExpanded) }
    var showHeavyPackWarning by remember { mutableStateOf(false) }

    BackHandler(enabled = showHeavyPackWarning) {
        showHeavyPackWarning = false
    }

    val scrollState = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
        // Circular Fox-with-Ruck icon surrounded by selectable settings cog
        WearSettingsCogButton(
            onClick = onOpenSettings,
            isRedNightVision = nightMode == NightModePreference.RED_NIGHT_VISION,
        )

        Spacer(modifier = Modifier.height(3.dp))

        Text(
            text = "Pack: ${UnitFormatter.formatWeight(packWeightKg, units.weightUnit)}",
            fontSize = 10.sp,
            color = palette.textPrimary,
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            weightPresetsKg.forEach { weightKg ->
                val isSelected = abs(weightKg - packWeightKg) <= 0.25
                val label = UnitFormatter.convertWeight(weightKg, units.weightUnit).roundToInt().toString()
                if (isSelected) {
                    Button(
                        onClick = { packWeightKg = weightKg },
                        colors = ButtonDefaults.primaryButtonColors(
                            backgroundColor = palette.primaryAccent,
                            contentColor = palette.onPrimaryAccent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(25.dp),
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.sp,
                            color = palette.onPrimaryAccent,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { packWeightKg = weightKg },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                        border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(25.dp),
                    ) {
                        Text(text = label, fontSize = 10.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Target: ${targetPaceMinutesInUnit.toInt()}:00${units.paceUnit.shortLabel}",
            fontSize = 10.sp,
            color = palette.textPrimary,
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val minPace = if (units.paceUnit == PaceUnit.MIN_PER_KM) 4.0 else 8.0
            val maxPace = if (units.paceUnit == PaceUnit.MIN_PER_KM) 20.0 else 30.0
            OutlinedButton(
                onClick = { if (targetPaceMinutesInUnit > minPace) targetPaceMinutesInUnit -= 1.0 },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                modifier = Modifier.height(25.dp),
            ) {
                Text("-", fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = { if (targetPaceMinutesInUnit < maxPace) targetPaceMinutesInUnit += 1.0 },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                modifier = Modifier.height(25.dp),
            ) {
                Text("+", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Terrain dropdown selector (default: Paved Road)
        Column(
            modifier = Modifier.fillMaxWidth(0.86f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surface)
                    .border(
                        width = 1.dp,
                        color = if (terrainDropdownExpanded) palette.primaryAccent else palette.surfaceBorder,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { terrainDropdownExpanded = !terrainDropdownExpanded }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Terrain: ${selectedTerrain.displayName}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (terrainDropdownExpanded) "▲" else "▼",
                    fontSize = 9.sp,
                    color = palette.secondaryAccent,
                )
            }

            AnimatedVisibility(visible = terrainDropdownExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.surfaceBorder, RoundedCornerShape(10.dp))
                        .padding(vertical = 2.dp),
                ) {
                    TerrainType.entries.forEach { terrain ->
                        val isSelected = terrain == selectedTerrain
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isSelected) palette.surfaceSelected else Color.Transparent,
                                )
                                .clickable {
                                    selectedTerrain = terrain
                                    terrainDropdownExpanded = false
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isSelected) "✓ ${terrain.displayName}" else terrain.displayName,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) palette.primaryAccent else palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = String.format(Locale.US, "%.1fx", terrain.pandolfFactor),
                                fontSize = 9.sp,
                                color = palette.textMuted,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Button(
            onClick = {
                if (PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg, activeProfile.userBodyWeightKg)) {
                    showHeavyPackWarning = true
                } else {
                    val canonicalSecPerMile = UnitFormatter.paceSecToCanonicalSecPerMile(
                        paceSecInUnit = targetPaceMinutesInUnit * 60.0,
                        unit = units.paceUnit,
                    )
                    onStart(packWeightKg, canonicalSecPerMile, selectedTerrain)
                }
            },
            colors = ButtonDefaults.primaryButtonColors(
                backgroundColor = palette.primaryAccent,
                contentColor = palette.onPrimaryAccent,
            ),
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(30.dp),
        ) {
            Text(
                text = "START RUCK",
                color = palette.onPrimaryAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        if (pendingSyncCount > 0) {
            Spacer(modifier = Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.secondaryAccent, RoundedCornerShape(10.dp))
                    .clickable(onClick = onRetryPendingSync)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (pendingSyncCount == 1) {
                        "⏳ 1 ruck awaiting phone sync"
                    } else {
                        "⏳ $pendingSyncCount rucks awaiting sync"
                    },
                    fontSize = 9.sp,
                    color = palette.secondaryAccent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        }

        if (showHeavyPackWarning) {
            val assessment = PackWeightSafety.assess(
                packWeightKg = packWeightKg,
                bodyWeightKg = activeProfile.userBodyWeightKg,
            )
            val packLabel = UnitFormatter.formatWeight(assessment.packWeightKg, units.weightUnit)
            val maxLabel = UnitFormatter.formatWeight(assessment.maxRecommendedPackWeightKg, units.weightUnit)
            val pctLabel = String.format(Locale.US, "%.0f%%", assessment.percentOfBodyWeight)
            val warningScroll = rememberScrollState()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background)
                    .verticalScroll(warningScroll)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "⚠ Heavy Pack",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.alertColor,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = "$packLabel ($pctLabel of body wt) exceeds 1/3 body weight (max $maxLabel).",
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Carrying over 1/3 body weight is not recommended.",
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { showHeavyPackWarning = false },
                    colors = ButtonDefaults.primaryButtonColors(
                        backgroundColor = palette.primaryAccent,
                        contentColor = palette.onPrimaryAccent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(30.dp),
                ) {
                    Text(
                        text = "LOWER WEIGHT",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.onPrimaryAccent,
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                OutlinedButton(
                    onClick = {
                        showHeavyPackWarning = false
                        val canonicalSecPerMile = UnitFormatter.paceSecToCanonicalSecPerMile(
                            paceSecInUnit = targetPaceMinutesInUnit * 60.0,
                            unit = units.paceUnit,
                        )
                        onStart(packWeightKg, canonicalSecPerMile, selectedTerrain)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(28.dp),
                ) {
                    Text(
                        text = "START ANYWAY",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AmbientRuckHud(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    units: UnitPreferences,
) {
    val hours = liveMetrics.durationSeconds / 3600L
    val mins = (liveMetrics.durationSeconds % 3600L) / 60L
    val secs = liveMetrics.durationSeconds % 60L
    val clockStr = if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
    val distStr = UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit)
    val avgPaceStr = UnitFormatter.formatPace(liveMetrics.avgPaceSecPerMile, units.paceUnit)
    val hrStr = if (liveMetrics.currentHeartRate > 0) "${liveMetrics.currentHeartRate} bpm" else "-- bpm"
    val stateLabel = if (trackingState == TrackingState.PAUSED) "PAUSED" else "RUCK ACTIVE"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stateLabel,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFB0B0B0),
            )
            Text(
                text = clockStr,
                fontSize = 30.sp,
                fontWeight = FontWeight.Light,
                color = Color(0xFFEAEAEA),
            )
            Text(
                text = distStr,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFFD0D0D0),
            )
            Text(
                text = "AVG $avgPaceStr",
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFFA8A8A8),
            )
            Text(
                text = "♥ $hrStr",
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFFA8A8A8),
            )
        }
    }
}

@Composable
fun ActiveTrackingPager(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    units: UnitPreferences = UnitPreferences(),
    mapType: MapTypePreference = MapTypePreference.SATELLITE,
    nightMode: NightModePreference = NightModePreference.DARK,
    onMapTypeChange: (MapTypePreference) -> Unit = {},
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    initialPage: Int = 0,
) {
    val palette = LocalWearColors.current
    val pagerState = rememberPagerState(initialPage = initialPage) { 2 }
    var isMapGestureActive by remember { mutableStateOf(false) }
    var useTrueNorth by remember { mutableStateOf(true) }

    Box(modifier = Modifier.fillMaxSize()) {
        VerticalPager(
            state = pagerState,
            userScrollEnabled = !isMapGestureActive,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                0 -> ActiveTrackingScreen(
                    trackingState = trackingState,
                    liveMetrics = liveMetrics,
                    units = units,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    useTrueNorth = useTrueNorth,
                )
                else -> LiveMapPane(
                    trackingState = trackingState,
                    liveMetrics = liveMetrics,
                    units = units,
                    mapType = mapType,
                    nightMode = nightMode,
                    onMapTypeChange = onMapTypeChange,
                    onMapGestureActiveChange = { isMapGestureActive = it },
                    useTrueNorth = useTrueNorth,
                    onUseTrueNorthChange = { useTrueNorth = it },
                )
            }
        }

        // Right-edge vertical page indicator (Stats / Map)
        // Inset neatly inside the perimeter compass bezel on both pages.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(2) { index ->
                val isSelected = pagerState.currentPage == index
                Box(
                    modifier = Modifier
                        .size(if (isSelected) 5.dp else 3.5.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) palette.primaryAccent else palette.textMuted.copy(alpha = 0.45f),
                        ),
                )
            }
        }
    }
}

@Composable
fun ActiveTrackingScreen(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    units: UnitPreferences = UnitPreferences(),
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    headingOverride: CompassHeadingState? = null,
    useTrueNorth: Boolean = true,
) {
    val palette = LocalWearColors.current
    val compassHeading = headingOverride ?: rememberWearCompassHeading(
        trackPoints = liveMetrics.trackPoints,
        altitudeMeters = liveMetrics.elevationMeters,
        useTrueNorth = useTrueNorth,
    )
    val headingStr = WearCompassMath.formatHeading(
        azimuthDeg = compassHeading.azimuthDegrees,
        hasLiveReading = compassHeading.hasLiveReading,
    )

    val durationMin = liveMetrics.durationSeconds / 60
    val durationSec = liveMetrics.durationSeconds % 60
    val timeStr = String.format(Locale.US, "%02d:%02d", durationMin, durationSec)

    val distStr = UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit)
    val curPaceStr = UnitFormatter.formatPace(liveMetrics.currentPaceSecPerMile, units.paceUnit)
    val avgPaceStr = UnitFormatter.formatPace(liveMetrics.avgPaceSecPerMile, units.paceUnit)
    val elevStr = UnitFormatter.formatElevation(liveMetrics.elevationGainMeters, units.elevationUnit)
    val pandolfStr = UnitFormatter.formatEnergy(liveMetrics.caloriesPandolf, units.energyUnit)
    val stepsStr = UnitFormatter.formatCompactSteps(liveMetrics.totalSteps)
    val cadenceStr = if (liveMetrics.currentCadenceSpm > 0.0) {
        liveMetrics.currentCadenceSpm.toInt().toString()
    } else {
        "--"
    }
    val vo2Str = if (liveMetrics.estimatedVo2Max > 0.0) {
        String.format(Locale.US, "%.1f", liveMetrics.estimatedVo2Max)
    } else {
        "--"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        // Rotating compass ring around the outer watch perimeter
        WearPerimeterCompassOverlay(
            headingDegrees = compassHeading.azimuthDegrees,
            hasLiveReading = compassHeading.hasLiveReading,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Compact digital heading directly below the 12 o'clock lubber pointer + status
            if (liveMetrics.isPaceOffTarget) {
                Text(
                    text = "$headingStr • ⚠ PACE",
                    color = palette.alertColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                val stateLabel = if (trackingState == TrackingState.PAUSED) "PAUSED" else liveMetrics.terrain.displayName.uppercase(Locale.US)
                Text(
                    text = "$headingStr • $stateLabel",
                    color = if (trackingState == TrackingState.PAUSED) palette.pausedColor else palette.primaryAccent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = timeStr,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = distStr,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.distanceColor,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Split Pace Row: Current Pace vs Average Pace
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surface)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CUR PACE",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = curPaceStr,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (liveMetrics.isPaceOffTarget) palette.alertColor else palette.textPrimary,
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(palette.surfaceBorder),
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "AVG PACE",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = avgPaceStr,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.avgPaceColor,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Vitals, Climbing & Energy Row (widest equator of round watch): HR | Elev | MET | Pandolf
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "HR", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = if (liveMetrics.currentHeartRate > 0) liveMetrics.currentHeartRate.toString() else "--",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.heartRateColor,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Elev", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = elevStr,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.elevationColor,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "MET", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = String.format(Locale.US, "%.1f", liveMetrics.currentMet),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.metColor,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "kcal", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = pandolfStr,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.pandolfColor,
                    )
                }
            }

            Spacer(modifier = Modifier.height(1.dp))

            // Steps, Cadence & VO2 Max Row
            Row(
                modifier = Modifier.fillMaxWidth(0.90f),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Steps", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = stepsStr,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "Cad", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = cadenceStr,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.secondaryAccent,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "VO2", fontSize = 7.sp, color = palette.textMuted)
                    Text(
                        text = vo2Str,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.vo2Color,
                    )
                }
            }

            Spacer(modifier = Modifier.height(5.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isTracking = trackingState == TrackingState.TRACKING
                Box(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.surfaceBorder, RoundedCornerShape(13.dp))
                        .clickable(
                            role = Role.Button,
                            onClick = if (isTracking) onPause else onResume,
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isTracking) "Pause" else "Resume",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }

                Box(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(palette.dangerBg)
                        .clickable(
                            role = Role.Button,
                            onClick = onStop,
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "STOP",
                        fontSize = 9.5.sp,
                        color = palette.dangerContent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Subtle swipe-up affordance tucked neatly inside the bottom compass perimeter
        Text(
            text = "▲ MAP",
            fontSize = 7.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textMuted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 17.dp),
        )
    }
}

@Composable
fun WorkoutSummaryScreen(
    workout: Workout,
    units: UnitPreferences = UnitPreferences(),
    birthDateIso: String? = null,
    activeProfile: SettingsProfile? = null,
    onDone: () -> Unit,
) {
    val palette = LocalWearColors.current
    val scrollState = rememberScrollState()
    val effectiveBirthDateIso = activeProfile?.birthDateIso ?: birthDateIso
    val effectiveGender = activeProfile?.gender ?: com.example.derfuchsgevaltmarsch.core.models.ProfileGender.UNSPECIFIED
    val ageAtWorkout = BirthDateUtils.calculateAgeYears(effectiveBirthDateIso, workout.startTimeEpochMillis)
    val metCalibration = activeProfile?.correctedMetCalibration(
        referenceEpochMillis = workout.startTimeEpochMillis,
        bodyWeightKgOverride = workout.bodyWeightKg,
    ) ?: com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalibration.STANDARD
    val rhrForWorkout = workout.extraMetric(MetricKeys.RESTING_HR_BPM)?.toInt()
        ?.takeIf { it in 35..110 }
        ?: activeProfile?.restingHeartRateBpmOrNull()
    val effectiveVo2Max = if (workout.avgHeartRate <= 0 && workout.samples.none { it.heartRate > 0 }) {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(10.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "RUCK SUMMARY",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = palette.successColor,
        )

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = "${UnitFormatter.formatDistance(workout.distanceMeters, units.distanceUnit)} in ${workout.durationSeconds / 60} min",
            fontSize = 12.sp,
            color = palette.textPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Avg Pace: ${UnitFormatter.formatPace(workout.avgPaceSecPerMile, units.paceUnit)}",
            fontSize = 11.sp,
            color = palette.avgPaceColor,
        )

        Spacer(modifier = Modifier.height(3.dp))

        Text(
            text = "Terrain: ${workout.terrain.displayName}",
            fontSize = 11.sp,
            color = palette.secondaryAccent,
        )
        Text(
            text = "Pandolf: ${UnitFormatter.formatEnergy(workout.caloriesPandolf, units.energyUnit)} • ${
                String.format(
                    Locale.US,
                    "%.1f",
                    PandolfCalculator.calculateAverageMet(
                        totalCaloriesKcal = workout.caloriesPandolf,
                        bodyWeightKg = workout.bodyWeightKg,
                        durationSeconds = workout.durationSeconds,
                        metCalibration = metCalibration,
                    ),
                )
            } ${if (metCalibration.isCorrected) "cMET" else "MET"}",
            fontSize = 11.sp,
            color = palette.pandolfColor,
        )
        val totalSteps = workout.effectiveTotalSteps()
        val avgCadence = workout.effectiveAvgCadenceSpm()
        if (totalSteps > 0L || avgCadence > 0.0) {
            Text(
                text = "Steps: ${UnitFormatter.formatSteps(totalSteps)} • ${UnitFormatter.formatCadence(avgCadence)}",
                fontSize = 11.sp,
                color = palette.textPrimary,
            )
        }
        if (effectiveVo2Max > 0.0) {
            Text(
                text = "VO2 Max: ${String.format(Locale.US, "%.1f", effectiveVo2Max)} (${Vo2MaxCalculator.fitnessCategory(effectiveVo2Max, ageAtWorkout, effectiveGender)})",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.vo2Color,
            )
        }
        Text(
            text = "Elev Gain: ${UnitFormatter.formatElevation(workout.totalElevationGainMeters, units.elevationUnit)}",
            fontSize = 11.sp,
            color = palette.elevationColor,
        )
        Text(
            text = "Sweat Loss: ${UnitFormatter.formatFluid(workout.sweatLossMl, units.fluidUnit)}",
            fontSize = 11.sp,
            color = palette.distanceColor,
        )
        Text(
            text = "Recovery: ${workout.recoveryTimeHours.toInt()} hrs",
            fontSize = 11.sp,
            color = palette.hrEnergyColor,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "✓ Synced to Phone",
            fontSize = 10.sp,
            color = palette.successColor,
            fontWeight = FontWeight.SemiBold,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = onDone,
            colors = ButtonDefaults.primaryButtonColors(
                backgroundColor = palette.primaryAccent,
                contentColor = palette.onPrimaryAccent,
            ),
            modifier = Modifier.height(34.dp),
        ) {
            Text(
                text = "DONE",
                color = palette.onPrimaryAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
