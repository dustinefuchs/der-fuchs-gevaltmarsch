package com.example.derfuchsgewaltmarsch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgewaltmarsch.core.calculations.HealthConnectSyncBadgeState
import com.example.derfuchsgewaltmarsch.core.calculations.OverlapCluster
import com.example.derfuchsgewaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutMergeOverride
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgewaltmarsch.core.models.NightModePreference
import com.example.derfuchsgewaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.ui.theme.LocalNightMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Compact status icon/badge indicating whether a workout has been sent to Google Health Connect,
 * sent as a merged union, held back for user approval (short ruck / conflict), or not yet sent.
 */
@Composable
fun HealthConnectSyncBadge(
    state: HealthConnectSyncBadgeState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION

    val (iconText, label, bgColor, fgColor, borderColor) = when (state) {
        HealthConnectSyncBadgeState.SENT -> Quint(
            "✓",
            "HC",
            if (isRedNv) Color(0xFF2A0808) else Color(0x2600C853),
            if (isRedNv) Color(0xFFFF6E66) else Color(0xFF00C853),
            if (isRedNv) Color(0x77CC3333) else Color(0x8800C853),
        )
        HealthConnectSyncBadgeState.SENT_MERGED -> Quint(
            "✓",
            "HC ⊕",
            if (isRedNv) Color(0xFF2A0808) else Color(0x2600BFA5),
            if (isRedNv) Color(0xFFFF6E66) else Color(0xFF00BFA5),
            if (isRedNv) Color(0x77CC3333) else Color(0x8800BFA5),
        )
        HealthConnectSyncBadgeState.HELD_CONFLICT -> Quint(
            "⚠",
            "HC Conflict",
            if (isRedNv) Color(0xFF3A0606) else Color(0x2EFF9800),
            if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF9800),
            if (isRedNv) Color(0xBBFF3B30) else Color(0xBBFF9800),
        )
        HealthConnectSyncBadgeState.HELD_SHORT -> Quint(
            "⏸",
            "HC Short",
            if (isRedNv) Color(0xFF2B0606) else Color(0x26FFB300),
            if (isRedNv) Color(0xFFFF7043) else Color(0xFFFFB300),
            if (isRedNv) Color(0x88FF5252) else Color(0x88FFB300),
        )
        HealthConnectSyncBadgeState.NOT_SENT -> Quint(
            "○",
            "Not Sent",
            if (isRedNv) Color(0xFF1A0404) else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            if (isRedNv) Color(0xFFAA4444) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            if (isRedNv) Color(0x55AA3333) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        )
    }

    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = iconText,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = fgColor,
        )
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1,
        )
    }
}

private data class Quint<A, B, C, D, E>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E,
)

/**
 * Dialog that notifies the user when an export to Health Connect was held back due to:
 * - Pack weight or terrain mismatch between overlapping Phone/Watch recordings, OR
 * - An unusually short ruck (< 2 min or < 100 m), OR
 * - Manual one-tap send from an unsent workout card.
 *
 * Lets the user rectify conflicts and explicitly approve export before anything is sent.
 */
@Composable
fun HealthConnectApprovalDialog(
    cluster: OverlapCluster,
    units: UnitPreferences,
    isSending: Boolean = false,
    onApproveAndSend: (WorkoutMergeOverride?) -> Unit,
    onDismiss: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d • HH:mm", Locale.US) }
    val dateStr = dateFormat.format(Date(cluster.startTimeEpochMillis))
    val hasConflict = cluster.conflict.hasConflict
    val primary = cluster.primaryGpsWorkout

    var selectedPackKg by remember(cluster.primaryId) { mutableDoubleStateOf(primary.packWeightKg) }
    var selectedTerrain by remember(cluster.primaryId) { mutableStateOf(primary.terrain) }

    val title = when {
        hasConflict -> "Resolve Health Connect Conflict"
        cluster.isUnusuallyShort -> "Approve Short Ruck Export?"
        cluster.isOverlappingGroup -> "Send Merged Ruck to Health Connect?"
        else -> "Send Ruck to Health Connect?"
    }

    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = dateStr,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (hasConflict) {
                    Text(
                        text = "${cluster.workouts.size} overlapping rucks have conflicting settings. Choose the values to use for the combined Health Connect export (your local workouts stay separate):",
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                } else if (cluster.isUnusuallyShort) {
                    val durSec = primary.durationSeconds
                    val distStr = UnitFormatter.formatDistance(primary.distanceMeters, units.distanceUnit)
                    Text(
                        text = "This ruck is unusually short (${durSec}s • $distStr), so it was not sent automatically. Approve below if you still want to send it to Health Connect.",
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                } else if (cluster.isOverlappingGroup) {
                    Text(
                        text = "${cluster.workouts.size} overlapping recordings will be combined into one duplicate-free Health Connect workout (both stay separate in Workout History).",
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                } else {
                    val distStr = UnitFormatter.formatDistance(primary.distanceMeters, units.distanceUnit)
                    val durMin = primary.durationSeconds / 60L
                    Text(
                        text = "Export this $distStr ($durMin min) ruck to Google Health Connect?",
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                }

                if (cluster.isOverlappingGroup) {
                    Text(
                        text = "GPS selection: ${cluster.primaryGpsSelectionReason}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isRedNv) Color(0xFFFF6E66) else MaterialTheme.colorScheme.primary,
                    )
                }

                // Pack weight rectification chips
                if (cluster.conflict.packWeightMismatch) {
                    HorizontalDivider()
                    Text(
                        text = "SELECT PACK WEIGHT",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        cluster.conflict.distinctPackWeightsKg.forEach { weightKg ->
                            FilterChip(
                                selected = abs(selectedPackKg - weightKg) < 0.05,
                                onClick = { selectedPackKg = weightKg },
                                label = {
                                    Text(
                                        text = UnitFormatter.formatWeight(weightKg, units.weightUnit),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                            )
                        }
                    }
                }

                // Terrain rectification chips
                if (cluster.conflict.terrainMismatch) {
                    HorizontalDivider()
                    Text(
                        text = "SELECT TERRAIN",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        cluster.conflict.distinctTerrains.forEach { terrainOption ->
                            FilterChip(
                                selected = selectedTerrain == terrainOption,
                                onClick = { selectedTerrain = terrainOption },
                                label = {
                                    Text(
                                        text = terrainOption.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                            )
                        }
                    }
                }

                // Compact list of included recordings
                if (cluster.workouts.size >= 2) {
                    HorizontalDivider()
                    Text(
                        text = "INCLUDED RECORDINGS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    cluster.workouts.forEach { w ->
                        val hasHr = w.avgHeartRate > 0 || w.samples.any { it.heartRate > 0 }
                        val distStr = UnitFormatter.formatDistance(w.distanceMeters, units.distanceUnit)
                        val packStr = UnitFormatter.formatWeight(w.packWeightKg, units.weightUnit)
                        val hrTag = if (hasHr) " • ♥ ${w.avgHeartRate} bpm" else ""
                        Text(
                            text = "• $distStr (${w.durationSeconds / 60}m) • $packStr • ${w.terrain.displayName}$hrTag",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSending,
                onClick = {
                    val override = if (hasConflict) {
                        WorkoutMergeOverride(
                            packWeightKg = selectedPackKg,
                            terrain = selectedTerrain,
                        )
                    } else {
                        null
                    }
                    onApproveAndSend(override)
                },
            ) {
                Text(if (isSending) "Sending..." else if (hasConflict) "Resolve & Send" else "Send to HC")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSending,
                onClick = onDismiss,
            ) {
                Text("Skip")
            }
        },
    )
}

/**
 * Two-step dialog launched from the "Merge with another" button under Delete Workout:
 * 1. Pick a second workout to combine with [sourceWorkout] (overlapping/same-day rucks sorted first).
 * 2. Preview the union result (GPS FOM/sample choice, HR/step fusion) and rectify any pack-weight
 *    or terrain mismatch before creating the merged workout while keeping originals separate.
 */
@Composable
fun MergeWorkoutDialog(
    sourceWorkout: Workout,
    allWorkouts: List<Workout>,
    units: UnitPreferences,
    onConfirmMerge: (Workout, Workout, WorkoutMergeOverride?) -> Unit,
    onDismiss: () -> Unit,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d • HH:mm", Locale.US) }

    val candidates = remember(sourceWorkout.id, allWorkouts) {
        allWorkouts
            .filter { it.id != sourceWorkout.id }
            .sortedWith(
                compareByDescending<Workout> { WorkoutUnionMerger.workoutsOverlap(sourceWorkout, it) }
                    .thenBy { abs(it.startTimeEpochMillis - sourceWorkout.startTimeEpochMillis) },
            )
    }

    var selectedTarget by remember(sourceWorkout.id) { mutableStateOf<Workout?>(null) }

    if (selectedTarget == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = "Merge with Another Ruck",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val srcDist = UnitFormatter.formatDistance(sourceWorkout.distanceMeters, units.distanceUnit)
                    Text(
                        text = "Select a ruck to combine with ${dateFormat.format(Date(sourceWorkout.startTimeEpochMillis))} ($srcDist). Both originals stay in your history.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (candidates.isEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No other workouts available to merge.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        candidates.forEach { candidate ->
                            val overlaps = WorkoutUnionMerger.workoutsOverlap(sourceWorkout, candidate)
                            val distStr = UnitFormatter.formatDistance(candidate.distanceMeters, units.distanceUnit)
                            val packStr = UnitFormatter.formatWeight(candidate.packWeightKg, units.weightUnit)
                            val hasHr = candidate.avgHeartRate > 0 || candidate.samples.any { it.heartRate > 0 }
                            val shape = RoundedCornerShape(10.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(
                                        width = if (overlaps) 1.5.dp else 1.dp,
                                        color = if (overlaps) {
                                            if (isRedNv) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                        },
                                        shape = shape,
                                    )
                                    .clickable { selectedTarget = candidate }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = dateFormat.format(Date(candidate.startTimeEpochMillis)),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (overlaps) {
                                        Text(
                                            text = "OVERLAPS",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isRedNv) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = "$distStr • ${candidate.durationSeconds / 60} min • $packStr • ${candidate.terrain.displayName}" +
                                        if (hasHr) " • ♥ ${candidate.avgHeartRate}" else "",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            },
        )
    } else {
        val target = selectedTarget!!
        val pair = remember(sourceWorkout.id, target.id) { listOf(sourceWorkout, target) }
        val conflict = remember(pair) { WorkoutUnionMerger.detectConflict(pair) }
        val (primary, gpsReason) = remember(pair) { WorkoutUnionMerger.selectPrimaryGpsWorkout(pair) }
        var resolvedPackKg by remember(pair) { mutableDoubleStateOf(primary.packWeightKg) }
        var resolvedTerrain by remember(pair) { mutableStateOf(primary.terrain) }

        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = "Confirm Ruck Union",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Combines both rucks without duplicating overlapping time, calories, or distance. Both original rucks stay separate in History.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                    Text(
                        text = "GPS Backbone: $gpsReason",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isRedNv) Color(0xFFFF6E66) else MaterialTheme.colorScheme.primary,
                    )

                    if (conflict.packWeightMismatch) {
                        HorizontalDivider()
                        Text(
                            text = "PACK WEIGHT MISMATCH — CHOOSE VALUE",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF9800),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            conflict.distinctPackWeightsKg.forEach { wKg ->
                                FilterChip(
                                    selected = abs(resolvedPackKg - wKg) < 0.05,
                                    onClick = { resolvedPackKg = wKg },
                                    label = { Text(UnitFormatter.formatWeight(wKg, units.weightUnit), fontSize = 12.sp) },
                                )
                            }
                        }
                    }

                    if (conflict.terrainMismatch) {
                        HorizontalDivider()
                        Text(
                            text = "TERRAIN MISMATCH — CHOOSE VALUE",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF9800),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            conflict.distinctTerrains.forEach { t ->
                                FilterChip(
                                    selected = resolvedTerrain == t,
                                    onClick = { resolvedTerrain = t },
                                    label = { Text(t.displayName, fontSize = 12.sp) },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val override = if (conflict.hasConflict) {
                            WorkoutMergeOverride(packWeightKg = resolvedPackKg, terrain = resolvedTerrain)
                        } else {
                            null
                        }
                        onConfirmMerge(sourceWorkout, target, override)
                    },
                ) {
                    Text("Merge Rucks")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { selectedTarget = null }) {
                        Text("Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                }
            },
        )
    }
}
