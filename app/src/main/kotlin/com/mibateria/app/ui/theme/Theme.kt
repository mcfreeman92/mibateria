package com.mibateria.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Brand = Color(0xFF1E88C7)
private val BrandLight = Color(0xFF5CB8EA)

private val LightColors = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6ECF9),
    onPrimaryContainer = Color(0xFF0B3A57),
    background = Color(0xFFF3F7FA),
    onBackground = Color(0xFF14202A),
    surface = Color.White,
    onSurface = Color(0xFF14202A),
    surfaceVariant = Color(0xFFE6EDF2),
    onSurfaceVariant = Color(0xFF52606B),
    outline = Color(0xFFB8C4CD),
)

private val DarkColors = darkColorScheme(
    primary = BrandLight,
    onPrimary = Color(0xFF05293D),
    primaryContainer = Color(0xFF12425F),
    onPrimaryContainer = Color(0xFFD6ECF9),
    background = Color(0xFF0D1319),
    onBackground = Color(0xFFE3EAF0),
    surface = Color(0xFF17212A),
    onSurface = Color(0xFFE3EAF0),
    surfaceVariant = Color(0xFF243039),
    onSurfaceVariant = Color(0xFFA6B3BD),
    outline = Color(0xFF4A5A66),
)

/** Colors with a fixed meaning that do not come from the Material scheme. */
object BatteryColors {
    val Charging = Color(0xFF2E9E5B)
    val Discharging = Color(0xFFE08A00)
    val Warning = Color(0xFFD64545)
    val CellHigh = Color(0xFF6FD34B)
    val CellLow = Color(0xFFB5BBC0)
    val HeaderContent = Color.White
}

@Composable
fun MiBateriaTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
