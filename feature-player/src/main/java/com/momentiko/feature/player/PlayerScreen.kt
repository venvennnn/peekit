package com.momentiko.feature.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.momentiko.core.data.model.MediaType
import com.momentiko.core.ui.components.RealWaveformBar
import com.momentiko.core.ui.components.StateNoticeCard
import com.momentiko.core.ui.components.formatTimestamp
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoRadius
import com.momentiko.core.ui.theme.timestampTextStyle
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(
    mediaId: Long,
    startMs: Long,
    query: String,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(mediaId, query) {
        viewModel.load(mediaId, query)
    }

    var currentPositionMs by remember { mutableLongStateOf(startMs) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    val media = state.media
    val exoPlayer = remember(media?.contentUri, media?.type) {
        if (media != null && media.type == MediaType.VIDEO) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(media.contentUri)))
                prepare()
                seekTo(startMs.coerceAtLeast(0L))
                playWhenReady = true
            }
        } else {
            null
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = "This video could not be played (${error.errorCodeName})."
            }
        }
        exoPlayer?.addListener(listener)
        onDispose {
            exoPlayer?.removeListener(listener)
            exoPlayer?.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (exoPlayer != null) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            delay(250L)
        }
    }

    if (state.missingFile) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MomentikoColors.Ground)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = MomentikoColors.Ink)
            }
            StateNoticeCard(
                title = "File not found",
                message = "This video or image was moved or deleted from your phone.",
                icon = Icons.Outlined.BrokenImage,
                actionLabel = "Go back",
                onAction = onBack,
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MomentikoColors.Ground),
    ) {
        // Dark Ink Player Header
        Surface(
            color = MomentikoColors.Ink,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = MomentikoColors.SurfaceWhite)
                    }
                    Text(
                        text = media?.name ?: "",
                        style = MaterialTheme.typography.titleMedium,
                        color = MomentikoColors.SurfaceWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.matchTimestampsMs.isNotEmpty()) {
                        Text(
                            text = "${state.activeMatchIndex + 1} of ${state.matchTimestampsMs.size}",
                            style = timestampTextStyle(sizeSp = 13),
                            color = MomentikoColors.Yellow,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                }

                // Video / Image viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(MomentikoColors.InkSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playbackError != null) {
                        Text(
                            text = playbackError!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MomentikoColors.PaleCoral,
                            modifier = Modifier.padding(20.dp),
                        )
                    } else if (media?.type == MediaType.IMAGE) {
                        AsyncImage(
                            model = media.contentUri,
                            contentDescription = media.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (exoPlayer != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = false
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // Scrubber + transport controls (for videos)
                if (media?.type == MediaType.VIDEO) {
                    val duration = (media.durationMs.takeIf { it > 0L } ?: exoPlayer?.duration?.takeIf { it > 0L } ?: 0L)
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(duration) {
                                    detectTapGestures { offset ->
                                        if (duration > 0L) {
                                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            val target = (duration * frac).toLong()
                                            exoPlayer?.seekTo(target)
                                            currentPositionMs = target
                                        }
                                    }
                                },
                        ) {
                            RealWaveformBar(
                                levels = state.waveformLevels,
                                durationMs = duration,
                                positionMs = currentPositionMs,
                                matchTimestampsMs = state.matchTimestampsMs,
                                height = 44.dp,
                                darkSurface = true,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${formatTimestamp(currentPositionMs)} / ${formatTimestamp(duration)}",
                                style = timestampTextStyle(sizeSp = 13),
                                color = MomentikoColors.PaleBlue,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                IconButton(
                                    onClick = { viewModel.prevMatch()?.let { exoPlayer?.seekTo(it) } },
                                    enabled = state.matchTimestampsMs.isNotEmpty(),
                                ) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous match", tint = MomentikoColors.SurfaceWhite)
                                }
                                Surface(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(MomentikoRadius.Pill))
                                        .clickable {
                                            exoPlayer?.let { p ->
                                                if (p.isPlaying) p.pause() else p.play()
                                            }
                                        },
                                    color = MomentikoColors.Yellow,
                                    shape = RoundedCornerShape(MomentikoRadius.Pill),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                            contentDescription = if (isPlaying) "Pause" else "Play",
                                            tint = MomentikoColors.Ink,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { viewModel.nextMatch()?.let { exoPlayer?.seekTo(it) } },
                                    enabled = state.matchTimestampsMs.isNotEmpty(),
                                ) {
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Next match", tint = MomentikoColors.SurfaceWhite)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Action row: Copy, Share clip, Open original
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MomentikoColors.SurfaceWhite)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionPill(
                icon = Icons.Outlined.ContentCopy,
                label = "Copy text",
                onClick = {
                    val activeText = if (state.selectedTab == PlayerTab.SPOKEN) {
                        state.speechSegments.joinToString("\n") { "[${formatTimestamp(it.startMs)}] ${it.text}" }
                    } else {
                        state.screenTexts.joinToString("\n") { "[${formatTimestamp(it.startMs)}] ${it.text}" }
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Momentiko transcript", activeText))
                    viewModel.setNotice("Copied to clipboard")
                },
            )
            if (media?.type == MediaType.VIDEO) {
                ActionPill(
                    icon = Icons.Outlined.Share,
                    label = if (state.isExportingClip) "Exporting..." else "Share clip",
                    onClick = {
                        viewModel.shareClipAround(currentPositionMs) { file ->
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file,
                            )
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/mp4"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share clip"))
                        }
                    },
                )
            }
            ActionPill(
                icon = Icons.Outlined.OpenInNew,
                label = "Open original",
                onClick = {
                    media?.let { m ->
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(m.contentUri), if (m.type == MediaType.VIDEO) "video/*" else "image/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure { viewModel.setNotice("No app available to open this file.") }
                    }
                },
            )
        }

        state.actionNotice?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MomentikoColors.DeepCobalt,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MomentikoColors.PaleBlue)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // Tabs: Spoken Transcript / On-Screen Text
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlayerTabChip(
                label = "Spoken Transcript (${state.speechSegments.size})",
                selected = state.selectedTab == PlayerTab.SPOKEN,
                onClick = { viewModel.selectTab(PlayerTab.SPOKEN) },
            )
            PlayerTabChip(
                label = "On-Screen Text (${state.screenTexts.size})",
                selected = state.selectedTab == PlayerTab.ON_SCREEN,
                onClick = { viewModel.selectTab(PlayerTab.ON_SCREEN) },
            )
        }

        val listState = rememberLazyListState()
        val activeSpeechIdx = state.speechSegments.indexOfLast { it.startMs <= currentPositionMs }.coerceAtLeast(-1)
        val activeOcrIdx = state.screenTexts.indexOfLast { it.startMs <= currentPositionMs }.coerceAtLeast(-1)

        // Auto-scroll current line while playing; stops while user is scrolling
        LaunchedEffect(activeSpeechIdx, activeOcrIdx, state.selectedTab, isPlaying) {
            if (!isPlaying || listState.isScrollInProgress) return@LaunchedEffect
            val targetIdx = if (state.selectedTab == PlayerTab.SPOKEN) activeSpeechIdx else activeOcrIdx
            if (targetIdx >= 0) {
                listState.animateScrollToItem(targetIdx)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.selectedTab == PlayerTab.SPOKEN) {
                if (state.speechSegments.isEmpty()) {
                    item {
                        Text(
                            text = "No spoken transcript saved for this file yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MomentikoColors.MutedText,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    itemsIndexed(state.speechSegments, key = { _, seg -> seg.id }) { idx, seg ->
                        TranscriptLineCard(
                            timestampMs = seg.startMs,
                            text = seg.text,
                            query = state.query,
                            isCurrent = idx == activeSpeechIdx,
                            onClick = {
                                exoPlayer?.seekTo(seg.startMs)
                                currentPositionMs = seg.startMs
                            },
                        )
                    }
                }
            } else {
                if (state.screenTexts.isEmpty()) {
                    item {
                        Text(
                            text = "No on-screen text captured for this file yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MomentikoColors.MutedText,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    itemsIndexed(state.screenTexts, key = { _, ocr -> ocr.id }) { idx, ocr ->
                        TranscriptLineCard(
                            timestampMs = ocr.startMs,
                            text = ocr.text,
                            query = state.query,
                            isCurrent = idx == activeOcrIdx,
                            onClick = {
                                exoPlayer?.seekTo(ocr.startMs)
                                currentPositionMs = ocr.startMs
                            },
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(MomentikoRadius.Pill))
            .clickable(role = Role.Button, onClick = onClick),
        color = MomentikoColors.Ground,
        shape = RoundedCornerShape(MomentikoRadius.Pill),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MomentikoColors.Ink, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MomentikoColors.Ink, maxLines = 1)
        }
    }
}

@Composable
private fun PlayerTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(MomentikoRadius.Pill))
            .clickable(role = Role.Tab, onClick = onClick),
        color = if (selected) MomentikoColors.Ink else MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Pill),
        border = if (selected) null else BorderStroke(1.dp, MomentikoColors.CardBorder),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MomentikoColors.SurfaceWhite else MomentikoColors.Ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TranscriptLineCard(
    timestampMs: Long,
    text: String,
    query: String,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MomentikoRadius.Card))
            .clickable(onClick = onClick),
        color = if (isCurrent) MomentikoColors.PaleBlue else MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Card),
        border = BorderStroke(
            width = if (isCurrent) 2.dp else 1.dp,
            color = if (isCurrent) MomentikoColors.Cobalt else MomentikoColors.CardBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = formatTimestamp(timestampMs),
                style = timestampTextStyle(sizeSp = 13),
                color = MomentikoColors.DeepCobalt,
            )
            val annotated = buildAnnotatedString {
                if (query.isBlank()) {
                    append(text)
                } else {
                    val lower = text.lowercase()
                    var start = 0
                    while (true) {
                        val idx = lower.indexOf(query, start)
                        if (idx < 0) {
                            append(text.substring(start))
                            break
                        }
                        append(text.substring(start, idx))
                        withStyle(
                            SpanStyle(
                                background = MomentikoColors.Yellow,
                                color = MomentikoColors.Ink,
                                fontWeight = FontWeight.Bold,
                            )
                        ) {
                            append(text.substring(idx, idx + query.length))
                        }
                        start = idx + query.length
                    }
                }
            }
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyMedium,
                color = MomentikoColors.Ink,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
