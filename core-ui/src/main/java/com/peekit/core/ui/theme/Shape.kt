package com.peekit.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object PeekitRadius {
    val Thumbnail = 20.dp
    val ThumbnailCompact = 16.dp
    val Button = 17.dp
    val SearchBar = 22.dp
    val Card = 28.dp
    val Panel = 32.dp
    val Sheet = 36.dp
    val Pill = 999.dp
}

val PeekitShapes = Shapes(
    small = RoundedCornerShape(PeekitRadius.ThumbnailCompact),
    medium = RoundedCornerShape(PeekitRadius.Thumbnail),
    large = RoundedCornerShape(PeekitRadius.Card),
    extraLarge = RoundedCornerShape(PeekitRadius.Panel),
)
