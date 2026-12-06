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

private val LightColorScheme = lightColorScheme(
  primary = Navy800,
  onPrimary = Color.White,
  primaryContainer = Navy50,
  onPrimaryContainer = Navy900,
  secondary = Emerald600,
  onSecondary = Color.White,
  secondaryContainer = Emerald100,
  onSecondaryContainer = Emerald700,
  tertiary = Amber600,
  onTertiary = Color.White,
  tertiaryContainer = Amber100,
  onTertiaryContainer = Amber700,
  error = Coral600,
  onError = Color.White,
  errorContainer = Coral100,
  onErrorContainer = Coral600,
  background = AlabasterBg,
  onBackground = SlateText,
  surface = SurfaceWhite,
  onSurface = SlateText,
  surfaceVariant = SurfaceMuted,
  onSurfaceVariant = SlateSubtext,
  outline = SlateBorder,
  outlineVariant = SlateBorder,
)

private val DarkColorScheme = darkColorScheme(
  primary = Navy300,
  onPrimary = Navy900,
  primaryContainer = Navy700,
  onPrimaryContainer = Navy100,
  secondary = Emerald300,
  onSecondary = Navy900,
  secondaryContainer = Color(0xFF0B3D2C),
  onSecondaryContainer = Emerald100,
  tertiary = Amber300,
  onTertiary = Navy900,
  tertiaryContainer = Color(0xFF422C06),
  onTertiaryContainer = Amber100,
  error = Coral300,
  onError = Navy900,
  errorContainer = Color(0xFF4C1414),
  onErrorContainer = Coral100,
  background = DarkBg,
  onBackground = DarkText,
  surface = DarkSurface,
  onSurface = DarkText,
  surfaceVariant = DarkSurfaceElevated,
  onSurfaceVariant = DarkSubtext,
  outline = DarkBorder,
  outlineVariant = DarkBorder,
)

val AppShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
)

@Composable
fun NominaProTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = AppTypography,
    shapes = AppShapes,
    content = content,
  )
}
