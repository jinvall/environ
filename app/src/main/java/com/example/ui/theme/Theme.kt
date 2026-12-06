package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val EnvironDarkColorScheme = darkColorScheme(
    primary = TelemetryCyan,
    onPrimary = VoidBlack,
    primaryContainer = TelemetryCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = MagneticAmber,
    onSecondary = VoidBlack,
    secondaryContainer = MagneticAmberDim,
    onSecondaryContainer = TextPrimary,
    tertiary = AcousticViolet,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = ObservatoryNavy,
    onSurface = TextPrimary,
    surfaceVariant = InstrumentSlate,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = VoidBlack,
    surfaceContainerLow = ObservatoryNavy,
    surfaceContainer = InstrumentSlate,
    surfaceContainerHigh = ElevatedConsole,
    outline = BezelBorder,
    outlineVariant = Color(0xFF192736),
    error = AlertCoral,
    onError = Color.White
)

private val EnvironLightColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFFD97706),
    onSecondary = Color.White,
    tertiary = Color(0xFF7C3AED),
    background = Color(0xFFF4F7FA),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    onError = Color.White
)

val EnvironShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun EnvironTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) EnvironDarkColorScheme else EnvironLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = EnvironTypography,
        shapes = EnvironShapes,
        content = content
    )
}
