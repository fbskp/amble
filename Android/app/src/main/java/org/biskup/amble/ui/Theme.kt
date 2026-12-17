package org.biskup.amble.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

/** Colours taken from the app icon (teal to green), the same as on iOS. */
object Brand {
    val teal = Color(0.04f, 0.35f, 0.40f)
    val green = Color(0.30f, 0.78f, 0.45f)
    /** Mid tone that stays readable on both light and dark backgrounds; the app tint. */
    val accent = Color(0.10f, 0.60f, 0.48f)
    val textTeal = Color(0.10f, 0.55f, 0.58f)
    val mint = Color(0.55f, 0.90f, 0.62f)

    val gradient = Brush.linearGradient(listOf(teal, green))
    val textGradient = Brush.horizontalGradient(listOf(textTeal, green))
}

private val light = lightColorScheme(
    primary = Brand.accent, onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFE3), onPrimaryContainer = Color(0xFF00382D),
    secondary = Brand.teal, onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E8EA), onSecondaryContainer = Color(0xFF05262B),
    tertiary = Brand.green,
    background = Color(0xFFF6FAF8), surface = Color(0xFFF6FAF8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF5F2), surfaceContainer = Color(0xFFE9F0ED),
    surfaceContainerHigh = Color(0xFFE3EBE8), surfaceContainerHighest = Color(0xFFDDE5E2),
)

private val dark = darkColorScheme(
    primary = Color(0xFF4FD1AE), onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF0C5444), onPrimaryContainer = Color(0xFFCDEFE3),
    secondary = Color(0xFF8FCBD3), onSecondary = Color(0xFF00363C),
    secondaryContainer = Color(0xFF1C4A52), onSecondaryContainer = Color(0xFFD3E8EA),
    tertiary = Brand.green,
    background = Color(0xFF0E1513), surface = Color(0xFF0E1513),
    surfaceContainerLowest = Color(0xFF090F0E),
    surfaceContainerLow = Color(0xFF151D1B), surfaceContainer = Color(0xFF19211F),
    surfaceContainerHigh = Color(0xFF232B29), surfaceContainerHighest = Color(0xFF2E3634),
)

@Composable
fun AmbleTheme(content: @Composable () -> Unit) {
    val scheme: ColorScheme = if (isSystemInDarkTheme()) dark else light
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}
