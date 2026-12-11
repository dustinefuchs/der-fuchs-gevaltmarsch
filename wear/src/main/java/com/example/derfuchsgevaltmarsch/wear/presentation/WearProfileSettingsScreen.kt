package com.example.derfuchsgevaltmarsch.wear.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.OutlinedButton
import androidx.wear.compose.material.Text
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.ElevationUnit
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.WeightUnit
import kotlin.math.roundToInt

private enum class NameEditorMode {
    NONE,
    RENAME_ACTIVE,
    SAVE_AS_NEW,
}

@Composable
fun WearProfileSettingsScreen(
    profileState: ProfileStoreState,
    onSelectProfile: (String) -> Unit,
    onSetDefaultProfile: (String) -> Unit,
    onUpdateProfileUnits: (String, (UnitPreferences) -> UnitPreferences) -> Unit,
    onUpdateProfileBiometrics: (profileId: String, bodyWeightKg: Double?, heightCm: Double?) -> Unit = { _, _, _ -> },
    onRenameProfile: (profileId: String, newName: String) -> Unit = { _, _ -> },
    onUpdatePackWeightPreset: (index: Int, weightKg: Double) -> Unit = { _, _ -> },
    onResetPackWeightPresets: () -> Unit = {},
    onUpdateNightMode: (NightModePreference) -> Unit = {},
    onUpdateMapType: (MapTypePreference) -> Unit = {},
    onUpdatePaceDriftVibrationEnabled: (Boolean) -> Unit = {},
    onUpdateAutoPauseEnabled: (Boolean) -> Unit = {},
    onCreateCustomProfile: (name: String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalWearColors.current
    val activeProfile = profileState.activeProfile
    val units = activeProfile.units
    val isDefault = activeProfile.id == profileState.defaultProfileId
    val nightMode = profileState.nightMode
    val mapType = profileState.mapType

    var nameEditorMode by remember { mutableStateOf(NameEditorMode.NONE) }
    var draftName by remember { mutableStateOf("") }

    if (nameEditorMode != NameEditorMode.NONE) {
        WearProfileNameEditorOverlay(
            title = if (nameEditorMode == NameEditorMode.SAVE_AS_NEW) "SAVE PROFILE AS" else "RENAME PROFILE",
            value = draftName,
            onValueChange = { draftName = it },
            onCancel = { nameEditorMode = NameEditorMode.NONE },
            onSave = {
                val trimmed = draftName.trim()
                if (trimmed.isNotEmpty()) {
                    when (nameEditorMode) {
                        NameEditorMode.RENAME_ACTIVE -> onRenameProfile(activeProfile.id, trimmed)
                        NameEditorMode.SAVE_AS_NEW -> onCreateCustomProfile(trimmed)
                        NameEditorMode.NONE -> Unit
                    }
                }
                nameEditorMode = NameEditorMode.NONE
            },
        )
        return
    }

    ScalingLazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        autoCentering = null,
        contentPadding = PaddingValues(top = 24.dp, bottom = 32.dp, start = 12.dp, end = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Appearance, Night Mode, Alerts & Map Style section
        item {
            Text(
                text = "DISPLAY & ALERTS",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryAccent,
            )
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.surfaceBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Map Style • Synced",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textMuted,
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    MapTypePreference.entries.forEach { option ->
                        val isSelected = mapType == option
                        if (isSelected) {
                            Button(
                                onClick = { onUpdateMapType(option) },
                                colors = ButtonDefaults.primaryButtonColors(
                                    backgroundColor = palette.primaryAccent,
                                    contentColor = palette.onPrimaryAccent,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp),
                            ) {
                                Text(
                                    text = option.shortLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.onPrimaryAccent,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onUpdateMapType(option) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = palette.textPrimary,
                                ),
                                border = ButtonDefaults.outlinedButtonBorder(
                                    borderColor = palette.surfaceBorder,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp),
                            ) {
                                Text(
                                    text = option.shortLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Chip(
                onClick = { onUpdateNightMode(nightMode.next()) },
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = if (nightMode == NightModePreference.RED_NIGHT_VISION) {
                        palette.surfaceSelected
                    } else {
                        palette.surface
                    },
                    contentColor = palette.textPrimary,
                ),
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Night Mode",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = nightMode.shortLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.primaryAccent,
                        )
                    }
                },
                secondaryLabel = {
                    Text(
                        text = "${nightMode.displayName} • Tap to switch",
                        fontSize = 9.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        item {
            val vibrationOn = profileState.isPaceDriftVibrationEnabled
            Chip(
                onClick = { onUpdatePaceDriftVibrationEnabled(!vibrationOn) },
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = if (vibrationOn) palette.surfaceSelected else palette.surface,
                    contentColor = palette.textPrimary,
                ),
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Pace Drift Vibrate",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = if (vibrationOn) "ON" else "OFF",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (vibrationOn) palette.primaryAccent else palette.textMuted,
                        )
                    }
                },
                secondaryLabel = {
                    Text(
                        text = if (vibrationOn) {
                            "Vibrates when off target pace"
                        } else {
                            "Off — silent pace drift alerts"
                        },
                        fontSize = 9.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        item {
            val autoPauseOn = profileState.isAutoPauseEnabled
            Chip(
                onClick = { onUpdateAutoPauseEnabled(!autoPauseOn) },
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = if (autoPauseOn) palette.surfaceSelected else palette.surface,
                    contentColor = palette.textPrimary,
                ),
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Auto-Pause",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = if (autoPauseOn) "ON" else "OFF",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (autoPauseOn) palette.primaryAccent else palette.textMuted,
                        )
                    }
                },
                secondaryLabel = {
                    Text(
                        text = if (autoPauseOn) {
                            "30s avg <0.35 m/s • resumes on move"
                        } else {
                            "Off — manual pause only"
                        },
                        fontSize = 9.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        // User Body Weight & Height saved under active profile
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "USER PROFILE",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryAccent,
            )
        }

        item {
            Chip(
                onClick = {
                    draftName = activeProfile.name
                    nameEditorMode = NameEditorMode.RENAME_ACTIVE
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = palette.surface,
                    contentColor = palette.textPrimary,
                ),
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Name",
                            fontSize = 11.sp,
                            color = palette.textMuted,
                        )
                        Text(
                            text = activeProfile.name,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.primaryAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                secondaryLabel = {
                    Text(
                        text = "Tap to rename • Syncs with Phone",
                        fontSize = 9.sp,
                        color = palette.textMuted,
                    )
                },
            )
        }

        // Body Weight stepper (1 lb or 1 kg increments)
        item {
            val weightInUnit = UnitFormatter.convertWeight(activeProfile.userBodyWeightKg, units.weightUnit).roundToInt()
            val minWeight = if (units.weightUnit == WeightUnit.POUNDS) 70 else 32
            val maxWeight = if (units.weightUnit == WeightUnit.POUNDS) 450 else 210

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Wt",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textMuted,
                )
                OutlinedButton(
                    onClick = {
                        val nextVal = (weightInUnit - 1).coerceAtLeast(minWeight)
                        onUpdateProfileBiometrics(
                            activeProfile.id,
                            UnitFormatter.weightToKg(nextVal.toDouble(), units.weightUnit),
                            null,
                        )
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("-", fontSize = 12.sp)
                }
                Text(
                    text = "$weightInUnit ${units.weightUnit.shortLabel}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryAccent,
                )
                OutlinedButton(
                    onClick = {
                        val nextVal = (weightInUnit + 1).coerceAtMost(maxWeight)
                        onUpdateProfileBiometrics(
                            activeProfile.id,
                            UnitFormatter.weightToKg(nextVal.toDouble(), units.weightUnit),
                            null,
                        )
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("+", fontSize = 12.sp)
                }
            }
        }

        // Height stepper (1 in when Feet, 1 cm when Meters)
        item {
            val useImperialHeight = units.elevationUnit == ElevationUnit.FEET
            val formattedHeight = UnitFormatter.formatHeight(activeProfile.userHeightCm, units.elevationUnit)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Ht",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textMuted,
                )
                OutlinedButton(
                    onClick = {
                        val nextCm = if (useImperialHeight) {
                            val totalIn = (UnitFormatter.cmToTotalInches(activeProfile.userHeightCm).roundToInt() - 1)
                                .coerceIn(48, 92)
                            UnitFormatter.inchesToCm(totalIn.toDouble())
                        } else {
                            (activeProfile.userHeightCm.roundToInt() - 1)
                                .coerceIn(
                                    SettingsProfile.MIN_USER_HEIGHT_CM.toInt(),
                                    SettingsProfile.MAX_USER_HEIGHT_CM.toInt(),
                                ).toDouble()
                        }
                        onUpdateProfileBiometrics(activeProfile.id, null, nextCm)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("-", fontSize = 12.sp)
                }
                Text(
                    text = formattedHeight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryAccent,
                )
                OutlinedButton(
                    onClick = {
                        val nextCm = if (useImperialHeight) {
                            val totalIn = (UnitFormatter.cmToTotalInches(activeProfile.userHeightCm).roundToInt() + 1)
                                .coerceIn(48, 92)
                            UnitFormatter.inchesToCm(totalIn.toDouble())
                        } else {
                            (activeProfile.userHeightCm.roundToInt() + 1)
                                .coerceIn(
                                    SettingsProfile.MIN_USER_HEIGHT_CM.toInt(),
                                    SettingsProfile.MAX_USER_HEIGHT_CM.toInt(),
                                ).toDouble()
                        }
                        onUpdateProfileBiometrics(activeProfile.id, null, nextCm)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("+", fontSize = 12.sp)
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "SAVED PROFILES",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryAccent,
            )
        }

        // Selectable profiles
        items(profileState.profiles, key = { it.id }) { profile ->
            val selected = profile.id == activeProfile.id
            val isDef = profile.id == profileState.defaultProfileId
            val bioSummary = "${UnitFormatter.formatWeight(profile.userBodyWeightKg, profile.units.weightUnit)} • ${
                UnitFormatter.formatHeight(profile.userHeightCm, profile.units.elevationUnit)
            }"
            Chip(
                onClick = { onSelectProfile(profile.id) },
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.chipColors(
                    backgroundColor = if (selected) palette.surfaceSelected else palette.surface,
                    contentColor = palette.textPrimary,
                ),
                label = {
                    Text(
                        text = if (isDef) "★ ${profile.name}" else profile.name,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) palette.primaryAccent else palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                secondaryLabel = {
                    Text(
                        text = "$bioSummary • ${profile.units.distanceUnit.shortLabel}/${profile.units.weightUnit.shortLabel}",
                        fontSize = 9.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        // Default profile button / indicator
        item {
            if (isDefault) {
                Text(
                    text = "★ Default on Startup",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.successColor,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                Chip(
                    onClick = { onSetDefaultProfile(activeProfile.id) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.primaryChipColors(
                        backgroundColor = palette.primaryAccent,
                        contentColor = palette.onPrimaryAccent,
                    ),
                    label = {
                        Text(
                            text = "★ Set as Default",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                )
            }
        }

        // Measurement unit customization section
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "TAP TO CHANGE UNITS",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textMuted,
            )
        }

        item {
            WearUnitCycleChip(
                measurement = "Distance",
                valueLabel = "${units.distanceUnit.displayName} (${units.distanceUnit.shortLabel})",
                onClick = {
                    onUpdateProfileUnits(activeProfile.id) { it.copy(distanceUnit = it.distanceUnit.next()) }
                },
            )
        }

        item {
            WearUnitCycleChip(
                measurement = "Pace",
                valueLabel = units.paceUnit.displayName,
                onClick = {
                    onUpdateProfileUnits(activeProfile.id) { it.copy(paceUnit = it.paceUnit.next()) }
                },
            )
        }

        item {
            WearUnitCycleChip(
                measurement = "Weight",
                valueLabel = "${units.weightUnit.displayName} (${units.weightUnit.shortLabel})",
                onClick = {
                    onUpdateProfileUnits(activeProfile.id) { it.copy(weightUnit = it.weightUnit.next()) }
                },
            )
        }

        item {
            WearUnitCycleChip(
                measurement = "Elevation",
                valueLabel = "${units.elevationUnit.displayName} (${units.elevationUnit.shortLabel})",
                onClick = {
                    onUpdateProfileUnits(activeProfile.id) { it.copy(elevationUnit = it.elevationUnit.next()) }
                },
            )
        }

        item {
            WearUnitCycleChip(
                measurement = "Energy",
                valueLabel = units.energyUnit.displayName,
                onClick = {
                    onUpdateProfileUnits(activeProfile.id) { it.copy(energyUnit = it.energyUnit.next()) }
                },
            )
        }

        item {
            WearUnitCycleChip(
                measurement = "Sweat / Fluid",
                valueLabel = "${units.fluidUnit.displayName} (${units.fluidUnit.shortLabel})",
                onClick = {
                    onUpdateProfileUnits(activeProfile.id) { it.copy(fluidUnit = it.fluidUnit.next()) }
                },
            )
        }

        // 4 Default Pack Weight Presets section
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "DEFAULT PACK WEIGHTS",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textMuted,
            )
        }

        items(ProfileStoreState.PRESET_COUNT) { idx ->
            val currentKg = profileState.packWeightPresetsKg.getOrElse(idx) {
                ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG[idx]
            }
            val currentInUnit = UnitFormatter.convertWeight(currentKg, units.weightUnit).roundToInt()
            val minVal = 1
            val maxVal = if (units.weightUnit == WeightUnit.POUNDS) 150 else 70

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "W${idx + 1}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textMuted,
                )
                OutlinedButton(
                    onClick = {
                        val nextVal = (currentInUnit - 1).coerceAtLeast(minVal)
                        onUpdatePackWeightPreset(
                            idx,
                            UnitFormatter.weightToKg(nextVal.toDouble(), units.weightUnit),
                        )
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("-", fontSize = 12.sp)
                }
                Text(
                    text = "$currentInUnit ${units.weightUnit.shortLabel}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryAccent,
                )
                OutlinedButton(
                    onClick = {
                        val nextVal = (currentInUnit + 1).coerceAtMost(maxVal)
                        onUpdatePackWeightPreset(
                            idx,
                            UnitFormatter.weightToKg(nextVal.toDouble(), units.weightUnit),
                        )
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("+", fontSize = 12.sp)
                }
            }
        }

        item {
            Chip(
                onClick = onResetPackWeightPresets,
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.secondaryChipColors(backgroundColor = palette.surface),
                label = {
                    Text(
                        text = "Reset Default Weights",
                        fontSize = 10.sp,
                        color = palette.textMuted,
                    )
                },
            )
        }

        // Save current biometrics + units under a new named profile
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Chip(
                onClick = {
                    val nextNum = profileState.profiles.count { !it.isBuiltIn } + 1
                    draftName = "Rucker $nextNum"
                    nameEditorMode = NameEditorMode.SAVE_AS_NEW
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.secondaryChipColors(backgroundColor = palette.customProfileBg),
                label = {
                    Text(
                        text = "+ Save as New Profile",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.customProfileText,
                    )
                },
            )
        }

        if (!activeProfile.isBuiltIn) {
            item {
                Chip(
                    onClick = { onDeleteProfile(activeProfile.id) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = palette.dangerBg),
                    label = {
                        Text(
                            text = "Delete ${activeProfile.name}",
                            fontSize = 11.sp,
                            color = palette.dangerContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }

        item {
            Chip(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
                colors = ChipDefaults.primaryChipColors(
                    backgroundColor = palette.primaryAccent,
                    contentColor = palette.onPrimaryAccent,
                ),
                label = {
                    Text(
                        text = "DONE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                },
            )
        }
    }
}

@Composable
private fun WearProfileNameEditorOverlay(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    val palette = LocalWearColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = palette.primaryAccent,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.surface)
                .border(1.dp, palette.primaryAccent, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                cursorBrush = SolidColor(palette.primaryAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onCancel,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                border = ButtonDefaults.outlinedButtonBorder(borderColor = palette.surfaceBorder),
                modifier = Modifier.height(30.dp),
            ) {
                Text("Cancel", fontSize = 10.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onSave,
                colors = ButtonDefaults.primaryButtonColors(
                    backgroundColor = palette.primaryAccent,
                    contentColor = palette.onPrimaryAccent,
                ),
                modifier = Modifier.height(30.dp),
            ) {
                Text("Save", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WearUnitCycleChip(
    measurement: String,
    valueLabel: String,
    onClick: () -> Unit,
) {
    val palette = LocalWearColors.current
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ChipDefaults.chipColors(
            backgroundColor = palette.surface,
            contentColor = palette.textPrimary,
        ),
        label = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = measurement,
                    fontSize = 11.sp,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = valueLabel,
                    fontSize = 11.sp,
                    color = palette.primaryAccent,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
    )
}
