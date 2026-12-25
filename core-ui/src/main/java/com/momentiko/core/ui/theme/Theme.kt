package com.momentiko.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val MomentikoLightColorScheme = lightColorScheme(
    primary = MomentikoColors.Cobalt,
    onPrimary = MomentikoColors.SurfaceWhite,
    primaryContainer = MomentikoColors.PaleBlue,
    onPrimaryContainer = MomentikoColors.DeepCobalt,
    secondary = MomentikoColors.Coral,
    onSecondary = MomentikoColors.Ink,
    secondaryContainer = MomentikoColors.PaleCoral,
    onSecondaryContainer = MomentikoColors.Ink,
    tertiary = MomentikoColors.Mint,
    onTertiary = MomentikoColors.Ink,
    tertiaryContainer = MomentikoColors.PaleMint,
    onTertiaryContainer = MomentikoColors.Ink,
    background = MomentikoColors.Ground,
    onBackground = MomentikoColors.Ink,
    surface = MomentikoColors.SurfaceWhite,
    onSurface = MomentikoColors.Ink,
    surfaceVariant = MomentikoColors.PaleBlue,
    onSurfaceVariant = MomentikoColors.MutedText,
    outline = MomentikoColors.CardBorder,
    error = MomentikoColors.ErrorRed,
    onError = MomentikoColors.SurfaceWhite,
    errorContainer = MomentikoColors.PaleRed,
    onErrorContainer = MomentikoColors.ErrorRed,
)

/**
 * Light-only Momentiko theme with Material dynamic color intentionally disabled.
 */
@Composable
fun MomentikoTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = MomentikoLightColorScheme,
        typography = MomentikoTypography,
        shapes = MomentikoShapes,
        content = content,
    )
}
