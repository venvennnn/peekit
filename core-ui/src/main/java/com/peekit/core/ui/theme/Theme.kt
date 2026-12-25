package com.peekit.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val PeekitLightColorScheme = lightColorScheme(
    primary = PeekitColors.Cobalt,
    onPrimary = PeekitColors.SurfaceWhite,
    primaryContainer = PeekitColors.PaleBlue,
    onPrimaryContainer = PeekitColors.DeepCobalt,
    secondary = PeekitColors.Coral,
    onSecondary = PeekitColors.Ink,
    secondaryContainer = PeekitColors.PaleCoral,
    onSecondaryContainer = PeekitColors.Ink,
    tertiary = PeekitColors.Mint,
    onTertiary = PeekitColors.Ink,
    tertiaryContainer = PeekitColors.PaleMint,
    onTertiaryContainer = PeekitColors.Ink,
    background = PeekitColors.Ground,
    onBackground = PeekitColors.Ink,
    surface = PeekitColors.SurfaceWhite,
    onSurface = PeekitColors.Ink,
    surfaceVariant = PeekitColors.PaleBlue,
    onSurfaceVariant = PeekitColors.MutedText,
    outline = PeekitColors.CardBorder,
    error = PeekitColors.ErrorRed,
    onError = PeekitColors.SurfaceWhite,
    errorContainer = PeekitColors.PaleRed,
    onErrorContainer = PeekitColors.ErrorRed,
)

/**
 * Light-only Peekit theme with Material dynamic color intentionally disabled.
 */
@Composable
fun PeekitTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PeekitLightColorScheme,
        typography = PeekitTypography,
        shapes = PeekitShapes,
        content = content,
    )
}
