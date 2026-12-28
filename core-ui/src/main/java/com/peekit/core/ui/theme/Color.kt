package com.peekit.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Semantic design tokens for Peekit.
 * Dynamic color is intentionally disabled because these colors carry meaning:
 * - Cobalt: primary actions & spoken audio matches
 * - Coral: on-screen text matches
 * - Mint: image matches & ready states
 * - Yellow: "found" highlights, playhead, and primary action on dark/cobalt surfaces
 */
object PeekitColors {
    val Cobalt = Color(0xFF1F4BFF)
    val DeepCobalt = Color(0xFF1233C4)
    val Ink = Color(0xFF0C1B4D)
    val Player = Color(0xFF081335)
    val Yellow = Color(0xFFFFD23F)
    val DeepYellow = Color(0xFFDDA800)
    val Coral = Color(0xFFFF7A59)
    val Mint = Color(0xFF8FE0C0)
    val Ground = Color(0xFFFFFFFF)
    val Wash = Color(0xFFF4F6FD)
    val Line = Color(0xFFE3E8F6)
    val PaleBlue = Color(0xFFE6ECFF)
    val PaleCoral = Color(0xFFFFE3DA)
    val MutedText = Color(0xFF56618A)

    val SurfaceWhite = Color(0xFFFFFFFF)
    val InkSurface = Color(0xFF142766)
    val InkBorder = Color(0xFF263B85)
    val CardBorder = Color(0xFFCFD7EE)
    val PaleMint = Color(0xFFD9F6EA)
    val ErrorRed = Color(0xFFB3261E)
    val PaleRed = Color(0xFFFDECEB)
    val FocusRing = Cobalt
}
