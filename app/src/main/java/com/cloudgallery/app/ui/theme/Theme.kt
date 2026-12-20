package com.cloudgallery.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.cloudgallery.app.domain.model.ThemeMode

private val LightColors = lightColorScheme(
    primary = CloudGalleryColors.InkBlack,
    onPrimary = CloudGalleryColors.White,
    primaryContainer = CloudGalleryColors.SubtleSurface,
    onPrimaryContainer = CloudGalleryColors.InkBlack,
    secondary = CloudGalleryColors.AccentBlue,
    onSecondary = CloudGalleryColors.White,
    secondaryContainer = CloudGalleryColors.AccentBlueTint,
    onSecondaryContainer = CloudGalleryColors.AccentBlue,
    background = CloudGalleryColors.White,
    onBackground = CloudGalleryColors.InkBlack,
    surface = CloudGalleryColors.White,
    onSurface = CloudGalleryColors.InkBlack,
    surfaceVariant = CloudGalleryColors.OffWhite,
    onSurfaceVariant = CloudGalleryColors.InkSecondary,
    surfaceContainerLow = CloudGalleryColors.OffWhite,
    surfaceContainer = CloudGalleryColors.SubtleSurface,
    outline = CloudGalleryColors.DividerLight,
    outlineVariant = CloudGalleryColors.DividerLight,
    error = CloudGalleryColors.DangerRed,
    onError = CloudGalleryColors.White
)

private val ColorErrorDark = androidx.compose.ui.graphics.Color(0xFFF87171)

private val DarkColors = darkColorScheme(
    primary = CloudGalleryColors.DarkTextPrimary,
    onPrimary = CloudGalleryColors.DarkBackground,
    primaryContainer = CloudGalleryColors.DarkSurfaceVariant,
    onPrimaryContainer = CloudGalleryColors.DarkTextPrimary,
    secondary = CloudGalleryColors.DarkAccentBlue,
    onSecondary = CloudGalleryColors.DarkBackground,
    secondaryContainer = CloudGalleryColors.DarkSurfaceVariant,
    onSecondaryContainer = CloudGalleryColors.DarkAccentBlue,
    background = CloudGalleryColors.DarkBackground,
    onBackground = CloudGalleryColors.DarkTextPrimary,
    surface = CloudGalleryColors.DarkSurface,
    onSurface = CloudGalleryColors.DarkTextPrimary,
    surfaceVariant = CloudGalleryColors.DarkSurfaceVariant,
    onSurfaceVariant = CloudGalleryColors.DarkTextSecondary,
    surfaceContainerLow = CloudGalleryColors.DarkSurface,
    surfaceContainer = CloudGalleryColors.DarkSurfaceVariant,
    outline = CloudGalleryColors.DarkDivider,
    outlineVariant = CloudGalleryColors.DarkDivider,
    error = ColorErrorDark,
    onError = CloudGalleryColors.DarkBackground
)

@Composable
fun CloudGalleryTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = CloudGalleryTypography,
        content = content
    )
}
