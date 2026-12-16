package top.yogiczy.mytv.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme
import top.yogiczy.mytv.core.designsystem.theme.darkColors
import top.yogiczy.mytv.core.designsystem.theme.lightColors

val colorSchemeForDarkMode = darkColorScheme(
    primary = TvLive,
    onPrimary = TvInk,
    primaryContainer = TvFocus,
    onPrimaryContainer = TvText,
    secondary = TvText,
    onSecondary = TvInk,
    secondaryContainer = Color(0xFF214765),
    onSecondaryContainer = TvText,
    tertiary = TvLive,
    onTertiary = TvInk,
    tertiaryContainer = Color(0xFF153446),
    onTertiaryContainer = TvText,
    error = darkColors.error,
    onError = darkColors.onError,
    background = TvInk,
    onBackground = TvText,
    surface = TvPanel,
    onSurface = TvText,
    surfaceVariant = Color(0xFF1C3A55),
    onSurfaceVariant = TvQuiet,
    border = TvQuiet,
    borderVariant = Color(0x556DABD6),
    scrim = Color.Black,
    inverseSurface = TvText,
    inverseOnSurface = TvInk,
    inversePrimary = TvInk,
    errorContainer = darkColors.errorContainer,
    onErrorContainer = darkColors.onErrorContainer,
)

val colorSchemeForLightMode = lightColorScheme(
    primary = lightColors.primary,
    onPrimary = lightColors.onPrimary,
    primaryContainer = lightColors.primaryContainer,
    onPrimaryContainer = lightColors.onPrimaryContainer,
    secondary = lightColors.secondary,
    onSecondary = lightColors.onSecondary,
    secondaryContainer = lightColors.secondaryContainer,
    onSecondaryContainer = lightColors.onSecondaryContainer,
    tertiary = lightColors.tertiary,
    onTertiary = lightColors.onTertiary,
    tertiaryContainer = lightColors.tertiaryContainer,
    onTertiaryContainer = lightColors.onTertiaryContainer,
    error = lightColors.error,
    onError = lightColors.onError,
    background = lightColors.background,
    onBackground = lightColors.onBackground,
    surface = lightColors.surface,
    onSurface = lightColors.onSurface,
    surfaceVariant = lightColors.surfaceVariant,
    onSurfaceVariant = lightColors.onSurfaceVariant,
    border = lightColors.outline,
    borderVariant = lightColors.outlineVariant,
    scrim = lightColors.scrim,
    inverseSurface = lightColors.inverseSurface,
    inverseOnSurface = lightColors.inverseOnSurface,
    inversePrimary = lightColors.inversePrimary,
    errorContainer = lightColors.errorContainer,
    onErrorContainer = lightColors.onErrorContainer,
)
