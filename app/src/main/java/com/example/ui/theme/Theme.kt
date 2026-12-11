package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val MinimalDarkColorScheme = darkColorScheme(
    primary = AppleRose,
    onPrimary = Color.White,
    primaryContainer = AppleRoseContainerDark,
    onPrimaryContainer = Color(0xFFFFB4BE),
    secondary = AppleRoseSoft,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2B181E),
    onSecondaryContainer = Color(0xFFFFD6DC),
    tertiary = Color(0xFF64D2FF),
    onTertiary = Color(0xFF001F2A),
    background = ObsidianBlack,
    onBackground = PureWhite,
    surface = DeepMidnight,
    onSurface = PureWhite,
    surfaceVariant = GlassDarkSurface,
    onSurfaceVariant = SoftGrayDark,
    surfaceContainerLow = DeepMidnight,
    surfaceContainer = GlassDarkSurface,
    surfaceContainerHigh = GlassDarkElevated,
    outline = HairlineDark,
    outlineVariant = Color(0xFF1E1E25),
    error = ErrorRed,
    onError = Color.White
)

private val MinimalLightColorScheme = lightColorScheme(
    primary = AppleRoseLight,
    onPrimary = Color.White,
    primaryContainer = AppleRoseContainerLight,
    onPrimaryContainer = Color(0xFF5A0010),
    secondary = AppleRoseSoft,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFDECEF),
    onSecondaryContainer = Color(0xFF4A0814),
    tertiary = Color(0xFF0A84FF),
    onTertiary = Color.White,
    background = AlabasterCanvas,
    onBackground = InkBlack,
    surface = CrispWhite,
    onSurface = InkBlack,
    surfaceVariant = GlassLightElevated,
    onSurfaceVariant = SoftGrayLight,
    surfaceContainerLow = CrispWhite,
    surfaceContainer = GlassLightElevated,
    surfaceContainerHigh = Color(0xFFE4E4EC),
    outline = HairlineLight,
    outlineVariant = Color(0xFFEAEAEE),
    error = ErrorRed,
    onError = Color.White
)

val PulsePlayShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

@Composable
fun PulsePlayTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MinimalDarkColorScheme else MinimalLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PulsePlayTypography,
        shapes = PulsePlayShapes,
        content = content
    )
}
