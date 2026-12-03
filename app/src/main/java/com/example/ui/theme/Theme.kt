package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.domain.ThemeMode

private val FloraLightColorScheme = lightColorScheme(
    primary = DeepSage,
    onPrimary = Color.White,
    primaryContainer = SageContainerLight,
    onPrimaryContainer = Color(0xFF142819),
    secondary = TerracottaRose,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainerLight,
    onSecondaryContainer = Color(0xFF4A1B12),
    tertiary = SoftClay,
    onTertiary = Color.White,
    tertiaryContainer = ClayContainerLight,
    onTertiaryContainer = Color(0xFF3A2714),
    background = WarmAlabaster,
    onBackground = CharcoalEspresso,
    surface = WarmAlabaster,
    onSurface = CharcoalEspresso,
    surfaceVariant = SoftLinen,
    onSurfaceVariant = MutedMoss,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = SoftLinen,
    surfaceContainer = WarmParchment,
    surfaceContainerHigh = Color(0xFFE3D8C8),
    outline = HairlineLinen,
    outlineVariant = Color(0xFFE7DFD3),
    error = UrgentRedLight,
    onError = Color.White,
    errorContainer = UrgentRedContainerLight,
    onErrorContainer = Color(0xFF410E0B)
)

private val FloraDarkColorScheme = darkColorScheme(
    primary = LuminousSage,
    onPrimary = Color(0xFF122819),
    primaryContainer = SageContainerDark,
    onPrimaryContainer = Color(0xFFD5ECD9),
    secondary = WarmCoralRose,
    onSecondary = Color(0xFF3D1610),
    secondaryContainer = TerracottaContainerDark,
    onSecondaryContainer = Color(0xFFFFDAD3),
    tertiary = MutedSand,
    onTertiary = Color(0xFF2D2216),
    tertiaryContainer = ClayContainerDark,
    onTertiaryContainer = Color(0xFFF2DFC9),
    background = DeepMossObsidian,
    onBackground = SoftIvory,
    surface = DeepMossObsidian,
    onSurface = SoftIvory,
    surfaceVariant = ElevatedPineSlate,
    onSurfaceVariant = MistSage,
    surfaceContainerLowest = Color(0xFF0D110E),
    surfaceContainerLow = ElevatedPineSlate,
    surfaceContainer = PineContainerDark,
    surfaceContainerHigh = Color(0xFF2B3830),
    outline = HairlinePine,
    outlineVariant = Color(0xFF232C26),
    error = UrgentRedDark,
    onError = Color(0xFF601410),
    errorContainer = UrgentRedContainerDark,
    onErrorContainer = Color(0xFFF9DEDC)
)

val FloraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FloraWellTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (useDarkTheme) FloraDarkColorScheme else FloraLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FloraTypography,
        shapes = FloraShapes,
        content = content
    )
}
