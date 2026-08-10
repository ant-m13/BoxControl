package io.github.antm13.boxcontrol.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF315DA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E5FF),
    onPrimaryContainer = Color(0xFF0B3168),
    secondary = Color(0xFF506078),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E3F8),
    onSecondaryContainer = Color(0xFF0D1D33),
    tertiary = Color(0xFF765B00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE08B),
    onTertiaryContainer = Color(0xFF241A00),
    background = Color(0xFFF7F8FC),
    surface = Color(0xFFF7F8FC),
    surfaceVariant = Color(0xFFE2E7F0),
    surfaceContainer = Color(0xFFF0F2F7),
    onBackground = Color(0xFF1A1C20),
    onSurface = Color(0xFF1A1C20),
    onSurfaceVariant = Color(0xFF43474E),
    outline = Color(0xFF737780),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF003063),
    primaryContainer = Color(0xFF17467E),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFFB8C7E0),
    onSecondary = Color(0xFF223148),
    secondaryContainer = Color(0xFF394960),
    onSecondaryContainer = Color(0xFFD9E3F8),
    tertiary = Color(0xFFE9C44C),
    onTertiary = Color(0xFF3D2F00),
    tertiaryContainer = Color(0xFF594500),
    onTertiaryContainer = Color(0xFFFFE08B),
    background = Color(0xFF101318),
    surface = Color(0xFF101318),
    surfaceVariant = Color(0xFF42474F),
    surfaceContainer = Color(0xFF1C1F24),
    onBackground = Color(0xFFE2E2E8),
    onSurface = Color(0xFFE2E2E8),
    onSurfaceVariant = Color(0xFFC3C7D0),
    outline = Color(0xFF8D9199),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8),
    small = RoundedCornerShape(12),
    medium = RoundedCornerShape(16),
    large = RoundedCornerShape(20),
    extraLarge = RoundedCornerShape(28),
)

@Composable
fun BoxControlTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = Typography(),
        shapes = AppShapes,
        content = content,
    )
}
