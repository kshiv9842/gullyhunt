package com.gullyhunt.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = OnTerracottaContainer,
    secondary = IndigoSecondary,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = OnIndigoContainer,
    tertiary = MarigoldTertiary,
    onTertiary = Color.White,
    tertiaryContainer = MarigoldContainer,
    onTertiaryContainer = OnMarigoldContainer,
    background = SandstoneBackground,
    onBackground = InkOnBackground,
    surface = SandstoneSurface,
    onSurface = InkOnBackground,
    surfaceVariant = SandstoneSurfaceVariant,
    onSurfaceVariant = MutedInk,
    outline = SandstoneOutline,
    error = Color(0xFFB91C1C),
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = TerracottaLight,
    onPrimary = Color(0xFF4A1300),
    primaryContainer = Color(0xFF7A2608),
    onPrimaryContainer = TerracottaContainer,
    secondary = IndigoLight,
    onSecondary = Color(0xFF0A2444),
    secondaryContainer = Color(0xFF1F3A5F),
    onSecondaryContainer = IndigoContainer,
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF3A2200),
    tertiaryContainer = Color(0xFF5C3800),
    onTertiaryContainer = MarigoldContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkMutedInk,
    outline = DarkOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

val GullyHuntShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun GullyHuntTheme(
    // The game uses its warm light look everywhere (redesign, 20 Nov 2026); dark kept for later.
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GullyHuntTypography,
        shapes = GullyHuntShapes,
        content = content
    )
}
