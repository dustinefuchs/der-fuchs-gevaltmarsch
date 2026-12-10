package com.example.derfuchsgevaltmarsch.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80,
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40,
)

/**
 * Tactical Red Night-Vision color scheme: pure OLED black background with strictly
 * red/crimson typography and surfaces to preserve scotopic (dark-adapted) vision.
 */
private val RedNightVisionColorScheme = darkColorScheme(
    primary = Color(0xFFFF3B30),
    onPrimary = Color(0xFF1A0000),
    primaryContainer = Color(0xFF3A0707),
    onPrimaryContainer = Color(0xFFFF7A70),
    secondary = Color(0xFFE53935),
    onSecondary = Color(0xFF1A0000),
    secondaryContainer = Color(0xFF280606),
    onSecondaryContainer = Color(0xFFFF6E66),
    tertiary = Color(0xFFD32F2F),
    onTertiary = Color(0xFF1A0000),
    tertiaryContainer = Color(0xFF2E0806),
    onTertiaryContainer = Color(0xFFFF8A80),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFF5C5C),
    surface = Color(0xFF0B0202),
    onSurface = Color(0xFFFF5C5C),
    surfaceVariant = Color(0xFF1A0505),
    onSurfaceVariant = Color(0xFFD9534F),
    outline = Color(0xFF6B1818),
    outlineVariant = Color(0xFF420D0D),
    error = Color(0xFFFF1744),
    onError = Color(0xFF1A0000),
)

val LocalNightMode = staticCompositionLocalOf { NightModePreference.SYSTEM }

@Composable
fun DerFuchsGevaltmarschTheme(
    nightMode: NightModePreference = NightModePreference.SYSTEM,
    darkTheme: Boolean? = null,
    // Dynamic color is available on Android 12+ (bypassed in Red Night Vision mode)
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val effectiveNightMode = when {
        darkTheme == true && nightMode == NightModePreference.SYSTEM -> NightModePreference.DARK
        darkTheme == false && nightMode == NightModePreference.SYSTEM -> NightModePreference.LIGHT
        else -> nightMode
    }

    val useDark = when (effectiveNightMode) {
        NightModePreference.LIGHT -> false
        NightModePreference.DARK, NightModePreference.RED_NIGHT_VISION -> true
        NightModePreference.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = when {
        effectiveNightMode == NightModePreference.RED_NIGHT_VISION -> RedNightVisionColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(LocalNightMode provides effectiveNightMode) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
