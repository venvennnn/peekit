package com.momentiko.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Semantic design tokens for Momentiko.
 * Dynamic color is intentionally disabled because these colors carry meaning:
 * - Cobalt: primary actions & spoken audio matches
 * - Coral: on-screen text matches
 * - Mint: image matches & ready states
 * - Yellow: "found" highlights, playhead, and primary action on dark/cobalt surfaces
 */
object MomentikoColors {
    val Cobalt = Color(0xFF1F4BFF)
    val DeepCobalt = Color(0xFF1233C4)
    val Ink = Color(0xFF0C1B4D)
    val Yellow = Color(0xFFFFD23F)
    val Coral = Color(0xFFFF7A59)
    val Mint = Color(0xFF8FE0C0)
    val Ground = Color(0xFFEEF2FF)
    val PaleBlue = Color(0xFFDDE5FF)
    val PaleCoral = Color(0xFFFFE3DA)
    val MutedText = Color(0xFF4A5680)

    val SurfaceWhite = Color(0xFFFFFFFF)
    val InkSurface = Color(0xFF142766)
    val InkBorder = Color(0xFF263B85)
    val CardBorder = Color(0xFFD5DDF7)
    val PaleMint = Color(0xFFD9F6EA)
    val ErrorRed = Color(0xFFB3261E)
    val PaleRed = Color(0xFFFDECEB)
    val FocusRing = Coral
}
