package com.example.derfuchsgevaltmarsch.wear.presentation

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference

/**
 * Semantic color palette for Wear OS screens supporting:
 * - Standard Dark OLED (System / Dark)
 * - Daylight High-Contrast (Light)
 * - Tactical Red Night Vision (Red NV — zero blue/green/white glare)
 */
@Immutable
data class WearColorPalette(
    val background: Color,
    val surface: Color,
    val surfaceSelected: Color,
    val surfaceBorder: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val onPrimaryAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val distanceColor: Color,
    val avgPaceColor: Color,
    val heartRateColor: Color,
    val elevationColor: Color,
    val pandolfColor: Color,
    val metColor: Color,
    val vo2Color: Color,
    val hrEnergyColor: Color,
    val alertColor: Color,
    val pausedColor: Color,
    val successColor: Color,
    val dangerBg: Color,
    val dangerContent: Color,
    val customProfileBg: Color,
    val customProfileText: Color,
    // Map canvas tokens
    val mapBackground: Color,
    val mapGrid: Color,
    val mapRing: Color,
    val mapScrim: Color,
    val mapTrackGlow: Color,
    val mapTrackStroke: Color,
    val mapStartMarker: Color,
    val mapCurrentPos: Color,
    val mapCurrentPosHalo: Color,
    val mapMarkerOutline: Color,
)

private val WearDarkPalette = WearColorPalette(
    background = Color.Black,
    surface = Color(0xFF1A222A),
    surfaceSelected = Color(0xFF2E2110),
    surfaceBorder = Color(0xFF334452),
    primaryAccent = Color(0xFFFF9800),
    secondaryAccent = Color(0xFFFFB74D),
    onPrimaryAccent = Color.Black,
    textPrimary = Color.White,
    textMuted = Color(0xFF90A4AE),
    distanceColor = Color(0xFF00E5FF),
    avgPaceColor = Color(0xFFFFCC80),
    heartRateColor = Color(0xFFFF5252),
    elevationColor = Color(0xFF66BB6A),
    pandolfColor = Color(0xFFFFEB3B),
    metColor = Color(0xFFFFB74D),
    vo2Color = Color(0xFF4FC3F7),
    hrEnergyColor = Color(0xFFE040FB),
    alertColor = Color(0xFFFF5252),
    pausedColor = Color(0xFFFFEB3B),
    successColor = Color(0xFF66BB6A),
    dangerBg = Color(0xFFD32F2F),
    dangerContent = Color.White,
    customProfileBg = Color(0xFF1E2D3B),
    customProfileText = Color(0xFF4FC3F7),
    mapBackground = Color(0xFF0A1016),
    mapGrid = Color(0xFF172430),
    mapRing = Color(0xFF1D2D3C),
    mapScrim = Color.Black,
    mapTrackGlow = Color(0x55FF6D00),
    mapTrackStroke = Color(0xFFFF7A00),
    mapStartMarker = Color(0xFF4CAF50),
    mapCurrentPos = Color(0xFF00E5FF),
    mapCurrentPosHalo = Color(0x4400E5FF),
    mapMarkerOutline = Color.White,
)

private val WearLightPalette = WearColorPalette(
    background = Color(0xFFF3F6F9),
    surface = Color(0xFFE2E8F0),
    surfaceSelected = Color(0xFFFFE0B2),
    surfaceBorder = Color(0xFFB0BEC5),
    primaryAccent = Color(0xFFD85B00),
    secondaryAccent = Color(0xFFBF4E00),
    onPrimaryAccent = Color.White,
    textPrimary = Color(0xFF0F172A),
    textMuted = Color(0xFF475569),
    distanceColor = Color(0xFF006D77),
    avgPaceColor = Color(0xFF9A3412),
    heartRateColor = Color(0xFFC62828),
    elevationColor = Color(0xFF2E7D32),
    pandolfColor = Color(0xFF9A5B00),
    metColor = Color(0xFFB45309),
    vo2Color = Color(0xFF0369A1),
    hrEnergyColor = Color(0xFF86198F),
    alertColor = Color(0xFFC62828),
    pausedColor = Color(0xFFB45309),
    successColor = Color(0xFF2E7D32),
    dangerBg = Color(0xFFC62828),
    dangerContent = Color.White,
    customProfileBg = Color(0xFFD6E9F8),
    customProfileText = Color(0xFF0369A1),
    mapBackground = Color(0xFFEAF0F6),
    mapGrid = Color(0xFFD1DCE6),
    mapRing = Color(0xFFC0CFDC),
    mapScrim = Color(0xFFF3F6F9),
    mapTrackGlow = Color(0x44D85B00),
    mapTrackStroke = Color(0xFFD85B00),
    mapStartMarker = Color(0xFF2E7D32),
    mapCurrentPos = Color(0xFF0284C7),
    mapCurrentPosHalo = Color(0x440284C7),
    mapMarkerOutline = Color(0xFF0F172A),
)

private val WearRedNightVisionPalette = WearColorPalette(
    background = Color.Black,
    surface = Color(0xFF1A0404),
    surfaceSelected = Color(0xFF330808),
    surfaceBorder = Color(0xFF5C1111),
    primaryAccent = Color(0xFFFF2A2A),
    secondaryAccent = Color(0xFFE53935),
    onPrimaryAccent = Color.Black,
    textPrimary = Color(0xFFFF4D4D),
    textMuted = Color(0xFF9E3434),
    distanceColor = Color(0xFFFF5252),
    avgPaceColor = Color(0xFFEF5350),
    heartRateColor = Color(0xFFFF1744),
    elevationColor = Color(0xFFE53935),
    pandolfColor = Color(0xFFD32F2F),
    metColor = Color(0xFFFF5252),
    vo2Color = Color(0xFFEF5350),
    hrEnergyColor = Color(0xFFC62828),
    alertColor = Color(0xFFFF1744),
    pausedColor = Color(0xFFE53935),
    successColor = Color(0xFFE53935),
    dangerBg = Color(0xFF7F0000),
    dangerContent = Color(0xFFFF6659),
    customProfileBg = Color(0xFF240606),
    customProfileText = Color(0xFFFF5252),
    mapBackground = Color.Black,
    mapGrid = Color(0xFF220606),
    mapRing = Color(0xFF2F0909),
    mapScrim = Color.Black,
    mapTrackGlow = Color(0x55FF1717),
    mapTrackStroke = Color(0xFFFF2424),
    mapStartMarker = Color(0xFFB71C1C),
    mapCurrentPos = Color(0xFFFF4040),
    mapCurrentPosHalo = Color(0x44FF1717),
    mapMarkerOutline = Color(0xFFFF6659),
)

fun wearColorsFor(nightMode: NightModePreference): WearColorPalette = when (nightMode) {
    NightModePreference.LIGHT -> WearLightPalette
    NightModePreference.RED_NIGHT_VISION -> WearRedNightVisionPalette
    NightModePreference.SYSTEM, NightModePreference.DARK -> WearDarkPalette
}

val LocalWearColors = staticCompositionLocalOf { WearDarkPalette }
