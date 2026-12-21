package com.example.derfuchsgevaltmarsch.wear.presentation

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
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
import kotlinx.coroutines.delay
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds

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

private const val WEAR_MAX_POWER_GAUGE_WATTS = 1118.55 // 1.50 hp full scale
private const val LOCAL_CLOCK_PEEK_SECONDS = 10

private fun wearPowerZoneColors(isRedNv: Boolean): List<Color> = if (isRedNv) {
    listOf(
        Color(0xFF6B1414),
        Color(0xFF9E1B1B),
        Color(0xFFCC2222),
        Color(0xFFE53028),
        Color(0xFFFF3B30),
    )
} else {
    listOf(
        Color(0xFF00E676),
        Color(0xFFAEEA00),
        Color(0xFFFFD600),
        Color(0xFFFF9100),
        Color(0xFFFF3D00),
    )
}

private fun formatElapsedRuckClock(durationSeconds: Long): String {
    val safeSec = durationSeconds.coerceAtLeast(0L)
    val hours = safeSec / 3600L
    val mins = (safeSec % 3600L) / 60L
    val secs = safeSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun formatWearPowerLabel(watts: Double, useImperialHp: Boolean): String {
    val safeWatts = watts.coerceAtLeast(0.0)
    return if (useImperialHp) {
        String.format(Locale.US, "%.2f hp", safeWatts / 745.7)
    } else {
        String.format(Locale.US, "%.0f W", safeWatts)
    }
}

/**
 * Manages the 10-second Local Clock peek triggered by double-tapping the Elapsed Ruck Time.
 */
@Composable
private fun rememberLocalClockPeek(
    showLocalTime: Boolean,
    onDismiss: () -> Unit,
): String {
    val context = LocalContext.current
    var localTimeText by remember(context) {
        mutableStateOf(DateFormat.getTimeFormat(context).format(Date()))
    }
    LaunchedEffect(showLocalTime) {
        if (showLocalTime) {
            repeat(LOCAL_CLOCK_PEEK_SECONDS) {
                localTimeText = DateFormat.getTimeFormat(context).format(Date())
                delay(1.seconds)
            }
            onDismiss()
        }
    }
    return localTimeText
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
    val pagerState = rememberPagerState(initialPage = initialPage) { 3 }
    var isMapGestureActive by remember { mutableStateOf(false) }
    var useTrueNorth by remember { mutableStateOf(true) }

    Box(modifier = Modifier.fillMaxSize()) {
        VerticalPager(
            state = pagerState,
            userScrollEnabled = !isMapGestureActive,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                0 -> GlanceablePowerTrackingScreen(
                    trackingState = trackingState,
                    liveMetrics = liveMetrics,
                    units = units,
                    nightMode = nightMode,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                )
                1 -> ActiveTrackingScreen(
                    trackingState = trackingState,
                    liveMetrics = liveMetrics,
                    units = units,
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

        // Right-edge vertical page indicator (Glanceable Power / Full Stats / Map)
        val dotEndPadding = if (pagerState.currentPage == 0) 6.dp else 14.dp
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = dotEndPadding),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(3) { index ->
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

/**
 * First active-ruck screen on Wear OS:
 * - Animated 5-zone Top-Arc Pandolf Power Meter hugging the upper circular watch bezel
 * - High-contrast large essential metrics (Elapsed Time, Distance, Current Pace, HR, Avg Pace)
 * - Double-tap the Elapsed Ruck Time to peek at Local Time for 10 seconds before reverting
 * - Single dedicated location for Pause / Resume & STOP controls during a ruck
 */
@Composable
fun GlanceablePowerTrackingScreen(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    units: UnitPreferences = UnitPreferences(),
    nightMode: NightModePreference = NightModePreference.DARK,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val palette = LocalWearColors.current
    val isRedNv = nightMode == NightModePreference.RED_NIGHT_VISION
    val isTracking = trackingState == TrackingState.TRACKING
    val isPaused = trackingState == TrackingState.PAUSED
    val useImperialHp = units.distanceUnit == DistanceUnit.MILES
    val zoneColors = remember(isRedNv) { wearPowerZoneColors(isRedNv) }

    val targetFraction = if (isTracking) {
        (liveMetrics.currentPowerWatts / WEAR_MAX_POWER_GAUGE_WATTS).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 240),
        label = "wearTopArcPower",
    )
    val activeZoneIndex = (animatedFraction * zoneColors.size).toInt().coerceIn(0, zoneColors.lastIndex)
    val livePowerColor = zoneColors[activeZoneIndex]
    val powerText = formatWearPowerLabel(
        watts = if (isTracking) liveMetrics.currentPowerWatts else 0.0,
        useImperialHp = useImperialHp,
    )

    var showLocalTime by remember { mutableStateOf(false) }
    val localTimeText = rememberLocalClockPeek(
        showLocalTime = showLocalTime,
        onDismiss = { showLocalTime = false },
    )
    val ruckTimeStr = formatElapsedRuckClock(liveMetrics.durationSeconds)
    val distStr = UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit)
    val curPaceStr = UnitFormatter.formatPace(liveMetrics.currentPaceSecPerMile, units.paceUnit)
    val avgPaceStr = UnitFormatter.formatPace(liveMetrics.avgPaceSecPerMile, units.paceUnit)
    val hasRealHr = liveMetrics.currentHeartRate > 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        // 5-zone Top-Arc Power Meter along the upper circular watch bezel (198° -> 342°)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 9.dp.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val startDeg = 198f
            val totalSweep = 144f
            val segments = 5
            val gapDeg = 2.6f
            val segSweep = (totalSweep - gapDeg * (segments - 1)) / segments

            for (i in 0 until segments) {
                val segStart = startDeg + i * (segSweep + gapDeg)
                drawArc(
                    color = zoneColors[i].copy(alpha = 0.24f),
                    startAngle = segStart,
                    sweepAngle = segSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                )
            }

            val activeSweepTotal = totalSweep * animatedFraction
            if (activeSweepTotal > 0.5f) {
                for (i in 0 until segments) {
                    val segOffset = i * (segSweep + gapDeg)
                    val fillInSeg = (activeSweepTotal - segOffset).coerceIn(0f, segSweep)
                    if (fillInSeg > 0.2f) {
                        drawArc(
                            color = zoneColors[i],
                            startAngle = startDeg + segOffset,
                            sweepAngle = fillInSeg,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                        )
                    }
                }

                val tipAngleRad = (startDeg + activeSweepTotal) * PI / 180.0
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = (size.minDimension / 2f) - inset
                val tipOffset = Offset(
                    x = cx + (cos(tipAngleRad) * r).toFloat(),
                    y = cy + (sin(tipAngleRad) * r).toFloat(),
                )
                drawCircle(
                    color = if (isRedNv) Color(0xFFFF8A80) else Color.White,
                    radius = strokePx * 0.52f,
                    center = tipOffset,
                )
                drawCircle(
                    color = livePowerColor,
                    radius = strokePx * 0.28f,
                    center = tipOffset,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 18.dp, top = 21.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Live Power readout tucked cleanly beneath the top-arc apex
            Text(
                text = if (isPaused) "PAUSED" else powerText,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isPaused) palette.pausedColor else livePowerColor,
                maxLines = 1,
            )

            // Hero Elapsed Time — double-tap to view Local Time for 10 seconds
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { showLocalTime = !showLocalTime },
                        )
                    }
                    .padding(horizontal = 6.dp)
                    .semantics {
                        contentDescription = if (showLocalTime) {
                            "Local time $localTimeText. Double tap for ruck time."
                        } else {
                            "Ruck time $ruckTimeStr. Double tap for local time."
                        }
                    },
            ) {
                if (showLocalTime) {
                    Text(
                        text = "LOCAL TIME",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryAccent,
                        maxLines = 1,
                    )
                }
                val displayedClock = if (showLocalTime) localTimeText else ruckTimeStr
                val clockFontSize = when {
                    showLocalTime -> 24.sp
                    displayedClock.length > 5 -> 25.sp
                    else -> 31.sp
                }
                Text(
                    text = displayedClock,
                    fontSize = clockFontSize,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (showLocalTime) palette.secondaryAccent else palette.textPrimary,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                )
            }

            // Widest equator: Large 2-column DIST | PACE card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface.copy(alpha = 0.92f))
                    .border(0.8.dp, palette.surfaceBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "DIST",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = distStr,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.distanceColor,
                        maxLines = 1,
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(palette.surfaceBorder),
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (liveMetrics.isPaceOffTarget) "⚠ PACE" else "PACE",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (liveMetrics.isPaceOffTarget) palette.alertColor else palette.textMuted,
                    )
                    Text(
                        text = curPaceStr,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (liveMetrics.isPaceOffTarget) palette.alertColor else palette.textPrimary,
                        maxLines = 1,
                    )
                }
            }

            // Secondary essential row: strictly HR-gated ♥ BPM + AVG pace
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasRealHr) {
                    Text(
                        text = "♥ ${liveMetrics.currentHeartRate}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.heartRateColor,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "AVG $avgPaceStr",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.avgPaceColor,
                    maxLines = 1,
                )
            }

            // Dedicated Pause / Resume & STOP controls (only screen with stop/pause while rucking)
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.74f)
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .border(1.dp, palette.surfaceBorder, CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = if (isTracking) onPause else onResume,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isTracking) "Pause" else "Resume",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(palette.dangerBg)
                        .clickable(
                            role = Role.Button,
                            onClick = onStop,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "STOP",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.dangerContent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun ActiveTrackingScreen(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    units: UnitPreferences = UnitPreferences(),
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

    var showLocalTime by remember { mutableStateOf(false) }
    val localTimeText = rememberLocalClockPeek(
        showLocalTime = showLocalTime,
        onDismiss = { showLocalTime = false },
    )
    val timeStr = formatElapsedRuckClock(liveMetrics.durationSeconds)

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
                .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 28.dp),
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
                    text = if (showLocalTime) localTimeText else timeStr,
                    fontSize = if (showLocalTime) 17.sp else 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (showLocalTime) palette.secondaryAccent else palette.textPrimary,
                    modifier = Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { showLocalTime = !showLocalTime },
                        )
                    },
                )
                Text(
                    text = distStr,
                    fontSize = 13.sp,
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
