package com.example.mpviptv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val SuritNavyDeep = Color(0xFF05132E)
val SuritNavyBar = Color(0xFF071C45)
val SuritNavyCard = Color(0xFF092456)
val SuritNavyElevated = Color(0xFF0E2E6B)
val SuritNavyBorder = Color(0xFF1D4185)

val SuritOrange = Color(0xFFFF8200)
val SuritOrangeLight = Color(0xFFFFA13D)
val SuritGlacierWhite = Color(0xFFF8FAFC)
val SuritIceMuted = Color(0xFFB3C5E6)

val SuritDarkColorScheme = darkColorScheme(
    primary = SuritOrange,
    onPrimary = Color(0xFF05132E),
    primaryContainer = SuritNavyCard,
    onPrimaryContainer = Color.White,
    secondary = SuritOrangeLight,
    onSecondary = Color(0xFF05132E),
    secondaryContainer = SuritNavyElevated,
    onSecondaryContainer = SuritGlacierWhite,
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF04132B),
    background = SuritNavyDeep,
    onBackground = SuritGlacierWhite,
    surface = SuritNavyDeep,
    onSurface = SuritGlacierWhite,
    surfaceVariant = SuritNavyCard,
    onSurfaceVariant = SuritIceMuted,
    surfaceContainerLowest = Color(0xFF030D21),
    surfaceContainerLow = Color(0xFF071A3E),
    surfaceContainer = SuritNavyCard,
    surfaceContainerHigh = SuritNavyElevated,
    surfaceContainerHighest = Color(0xFF143B85),
    outline = Color(0xFF3A5E9E),
    outlineVariant = SuritNavyBorder,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0000),
    errorContainer = Color(0xFF5C1414),
    onErrorContainer = Color(0xFFFFDAD6)
)

val SuritShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun SuritTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SuritDarkColorScheme,
        shapes = SuritShapes,
        content = content
    )
}
