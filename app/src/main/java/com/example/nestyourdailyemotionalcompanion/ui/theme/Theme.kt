package com.example.nestyourdailyemotionalcompanion.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.nestyourdailyemotionalcompanion.data.repository.AppearanceMode

private val NestLightColors = lightColorScheme(
    primary = NestBlue, onPrimary = NestSurface,
    primaryContainer = Color(0xFFE3E6FF), onPrimaryContainer = Color(0xFF29316F),
    secondary = Color(0xFF56806E), onSecondary = NestSurface,
    secondaryContainer = NestMint, onSecondaryContainer = Color(0xFF23483A),
    tertiary = Color(0xFF96624E), tertiaryContainer = NestPeach,
    onTertiaryContainer = Color(0xFF5B3021),
    background = NestWarmBackground, onBackground = NestCharcoal,
    surface = NestSurface, onSurface = NestCharcoal,
    surfaceVariant = Color(0xFFF0EEF3), onSurfaceVariant = NestMuted,
    outline = NestOutline, outlineVariant = Color(0xFFE9E6ED),
    error = NestError, onError = NestSurface
)

private val NestDarkColors = darkColorScheme(
    primary = NestBlueDark, onPrimary = Color(0xFF20285E),
    primaryContainer = Color(0xFF3C477F), onPrimaryContainer = Color(0xFFE1E4FF),
    secondary = Color(0xFFA9D4BF), secondaryContainer = Color(0xFF315545),
    onSecondaryContainer = NestDarkText,
    tertiary = Color(0xFFF0B9A0), tertiaryContainer = Color(0xFF704936),
    background = NestDarkBackground, onBackground = NestDarkText,
    surface = NestDarkSurface, onSurface = NestDarkText,
    surfaceVariant = NestDarkSurfaceVariant, onSurfaceVariant = NestDarkMuted,
    outline = Color(0xFF484951), error = Color(0xFFFFB3B4)
)

@Composable
fun NestYourDailyEmotionalCompanionTheme(
    appearanceMode: AppearanceMode = AppearanceMode.LIGHT,
    content: @Composable () -> Unit
) {
    val dark = when (appearanceMode) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) NestDarkColors else NestLightColors,
        typography = Typography,
        shapes = NestShapes,
        content = content
    )
}
