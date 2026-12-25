package com.peekit.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peekit.core.ui.R
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.core.ui.theme.timestampTextStyle

enum class MatchBadgeKind {
    SPOKEN,
    ON_SCREEN,
    IMAGE,
    LINK,
    FILE_NAME,
}

@Composable
fun MatchTypeBadge(
    kind: MatchBadgeKind,
    modifier: Modifier = Modifier,
) {
    val (label, icon, bg, fg) = when (kind) {
        MatchBadgeKind.SPOKEN -> Quad(
            stringResource(R.string.match_spoken),
            Icons.Outlined.GraphicEq,
            PeekitColors.PaleBlue,
            PeekitColors.DeepCobalt,
        )
        MatchBadgeKind.ON_SCREEN -> Quad(
            stringResource(R.string.match_on_screen),
            Icons.Outlined.Subtitles,
            PeekitColors.PaleCoral,
            PeekitColors.Ink,
        )
        MatchBadgeKind.IMAGE -> Quad(
            stringResource(R.string.match_image),
            Icons.Outlined.Image,
            PeekitColors.PaleMint,
            PeekitColors.Ink,
        )
        MatchBadgeKind.LINK -> Quad(
            stringResource(R.string.match_link),
            Icons.Outlined.Link,
            PeekitColors.PaleBlue,
            PeekitColors.Ink,
        )
        MatchBadgeKind.FILE_NAME -> Quad(
            stringResource(R.string.match_filename),
            Icons.Outlined.Description,
            PeekitColors.Ground,
            PeekitColors.MutedText,
        )
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(PeekitRadius.Pill),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun PrivacyBadge(
    modifier: Modifier = Modifier,
    darkSurface: Boolean = false,
) {
    val bg = if (darkSurface) PeekitColors.InkSurface else PeekitColors.PaleMint
    val fg = if (darkSurface) PeekitColors.Mint else PeekitColors.Ink
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(PeekitRadius.Pill),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = stringResource(R.string.privacy_badge),
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun PeekitPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDarkOrCobalt: Boolean = false,
    leadingIcon: ImageVector? = null,
) {
    val containerColor = if (onDarkOrCobalt) PeekitColors.Yellow else PeekitColors.Cobalt
    val edgeColor = if (onDarkOrCobalt) PeekitColors.DeepYellow else PeekitColors.DeepCobalt
    val contentColor = if (onDarkOrCobalt) PeekitColors.Ink else PeekitColors.SurfaceWhite
    var pressed by remember { mutableStateOf(false) }
    val sink = if (pressed && enabled) 3.dp else 0.dp

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(PeekitRadius.Button))
            .background(edgeColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = {
                        if (!enabled) return@detectTapGestures
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp)
                .offset(y = sink)
                .clip(RoundedCornerShape(PeekitRadius.Button))
                .background(if (enabled) containerColor else containerColor.copy(alpha = 0.4f))
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
            )
        }
    }
}

@Composable
fun PeekitSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(PeekitRadius.Pill),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = PeekitColors.PaleBlue,
            contentColor = PeekitColors.DeepCobalt,
            disabledContainerColor = PeekitColors.PaleBlue.copy(alpha = 0.5f),
            disabledContentColor = PeekitColors.MutedText,
        ),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
fun TimestampChip(
    timestampMs: Long,
    matchLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val label = formatTimestamp(timestampMs)
    val a11y = "Play from ${formatTalkBackTime(timestampMs)}, $matchLabel match"
    val bg = if (highlighted) PeekitColors.Yellow else PeekitColors.PaleBlue
    val fg = if (highlighted) PeekitColors.Ink else PeekitColors.DeepCobalt

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics { contentDescription = a11y }
            .clip(RoundedCornerShape(PeekitRadius.Pill))
            .clickable(role = Role.Button, onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(PeekitRadius.Pill),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = timestampTextStyle(sizeSp = 13, weight = FontWeight.Bold),
                color = fg,
            )
        }
    }
}

/**
 * Draws real audio amplitude levels saved during processing.
 * Per spec: if no real levels exist yet, draws a plain horizontal baseline with match markers.
 * Never draws random or fake bars.
 */
@Composable
fun RealWaveformBar(
    levels: List<Float>,
    durationMs: Long,
    positionMs: Long,
    matchTimestampsMs: List<Long>,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    darkSurface: Boolean = false,
) {
    val baseTrackColor = if (darkSurface) PeekitColors.InkBorder else PeekitColors.CardBorder
    val playedColor = if (darkSurface) PeekitColors.Mint else PeekitColors.Cobalt
    val markerColor = PeekitColors.Yellow
    val playheadColor = if (darkSurface) PeekitColors.Yellow else PeekitColors.Ink

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val midY = size.height / 2f
        if (levels.isEmpty()) {
            // Plain line when real audio levels are not available yet.
            drawLine(
                color = baseTrackColor,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 4.dp.toPx(),
            )
            if (progress > 0f) {
                drawLine(
                    color = playedColor,
                    start = Offset(0f, midY),
                    end = Offset(size.width * progress, midY),
                    strokeWidth = 4.dp.toPx(),
                )
            }
        } else {
            val count = levels.size.coerceAtMost(120)
            val step = size.width / count.toFloat()
            val barWidth = (step * 0.62f).coerceAtLeast(2.dp.toPx())
            for (i in 0 until count) {
                val srcIndex = ((i.toFloat() / count) * levels.size).toInt().coerceIn(0, levels.lastIndex)
                val amp = levels[srcIndex].coerceIn(0.06f, 1f)
                val barHeight = amp * (size.height * 0.85f)
                val x = i * step + (step - barWidth) / 2f
                val fraction = i.toFloat() / count.toFloat()
                drawRoundRect(
                    color = if (fraction <= progress) playedColor else baseTrackColor,
                    topLeft = Offset(x, midY - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }

        // Draw real match markers
        if (durationMs > 0L) {
            matchTimestampsMs.forEach { ts ->
                val mx = ((ts.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)) * size.width
                drawCircle(
                    color = markerColor,
                    radius = 5.dp.toPx(),
                    center = Offset(mx, midY),
                )
            }
        }

        // Playhead indicator
        if (durationMs > 0L) {
            val px = progress * size.width
            drawRoundRect(
                color = playheadColor,
                topLeft = Offset((px - 2.dp.toPx()).coerceIn(0f, (size.width - 4.dp.toPx()).coerceAtLeast(0f)), 0f),
                size = Size(4.dp.toPx(), size.height),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

@Composable
fun StateNoticeCard(
    title: String,
    message: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    containerColor: Color = PeekitColors.SurfaceWhite,
    iconTint: Color = PeekitColors.DeepCobalt,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = RoundedCornerShape(PeekitRadius.Card),
        border = BorderStroke(1.dp, PeekitColors.CardBorder),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(PeekitColors.PaleBlue, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = PeekitColors.Ink,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = PeekitColors.MutedText,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                PeekitPrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                )
            }
        }
    }
}

enum class TopDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    SEARCH("search", R.string.nav_search, Icons.Outlined.Search),
    LIBRARY("library", R.string.nav_library, Icons.Outlined.VideoLibrary),
    SETTINGS("settings", R.string.nav_settings, Icons.Outlined.Settings),
}

@Composable
fun PeekitBottomBar(
    currentRoute: String,
    onSelect: (TopDestination) -> Unit,
    modifier: Modifier = Modifier,
    pendingCount: Int = 0,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = PeekitColors.SurfaceWhite,
        border = BorderStroke(1.dp, PeekitColors.CardBorder),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopDestination.entries.forEach { dest ->
                val selected = currentRoute == dest.route
                val bg = if (selected) PeekitColors.PaleBlue else Color.Transparent
                val fg = if (selected) PeekitColors.DeepCobalt else PeekitColors.MutedText
                val label = stringResource(dest.labelRes)
                Column(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 56.dp, minWidth = 92.dp)
                        .clip(RoundedCornerShape(PeekitRadius.Pill))
                        .clickable(role = Role.Tab) { onSelect(dest) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = dest.icon,
                        contentDescription = null,
                        tint = if (selected) PeekitColors.Cobalt else PeekitColors.MutedText,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (dest == TopDestination.LIBRARY && pendingCount > 0) {
                            "$label ($pendingCount)"
                        } else {
                            label
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) PeekitColors.Cobalt else PeekitColors.MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
