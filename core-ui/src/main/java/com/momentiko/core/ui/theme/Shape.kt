package com.momentiko.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object MomentikoRadius {
    val Thumbnail = 18.dp
    val ThumbnailCompact = 16.dp
    val Card = 28.dp
    val Panel = 32.dp
    val Sheet = 36.dp
    val Pill = 999.dp
}

val MomentikoShapes = Shapes(
    small = RoundedCornerShape(MomentikoRadius.ThumbnailCompact),
    medium = RoundedCornerShape(MomentikoRadius.Thumbnail),
    large = RoundedCornerShape(MomentikoRadius.Card),
    extraLarge = RoundedCornerShape(MomentikoRadius.Panel),
)
