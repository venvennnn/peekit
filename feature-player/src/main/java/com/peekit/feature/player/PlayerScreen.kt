package com.peekit.feature.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.view.LayoutInflater
import android.widget.Toast
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.peekit.core.data.db.SpeechWordEntity
import com.peekit.core.data.model.MediaType
import com.peekit.core.ui.character.CharacterMood
import com.peekit.core.ui.character.PeekitCharacter
import com.peekit.core.ui.character.rememberReducedMotion
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.RealWaveformBar
import com.peekit.core.ui.components.StateNoticeCard
import com.peekit.core.ui.components.formatTimestamp
import com.peekit.core.ui.motion.PeekitSprings
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.core.ui.theme.timestampTextStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val reducedMotion = rememberReducedMotion()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dragY = remember { Animatable(0f) }

    LaunchedEffect(mediaId, query) {
        viewModel.load(mediaId, query)
    }

    var resumeMs by rememberSaveable { mutableStateOf(startMs) } // Survives turning the phone.
    val position = remember { mutableLongStateOf(resumeMs) }
    var currentPositionMs by position
    var closing by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var firstFrameReady by remember { mutableStateOf(false) }
    var userScrollingTranscript by remember { mutableStateOf(false) }
    var leapTarget by remember { mutableFloatStateOf(-1f) }

    val media = state.media
    val exoPlayer = remember(media?.contentUri, media?.type) {
        if (media != null && media.type == MediaType.VIDEO) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(media.contentUri)))
                prepare()
                seekTo(resumeMs.coerceAtLeast(0L))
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

            override fun onRenderedFirstFrame() {
                firstFrameReady = true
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

    LaunchedEffect(state.actionNotice) {
        state.actionNotice?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.setNotice(null)
        }
    }

    // Stop the sound when the user leaves the app.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        exoPlayer?.let {
            resumeMs = it.currentPosition.coerceAtLeast(0L)
            it.pause()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (exoPlayer != null) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            delay(80L)
        }
    }

    fun closePlayer() {
        if (closing) return
        closing = true
        scope.launch {
            if (!reducedMotion) {
                dragY.animateTo(420f, PeekitSprings.pictureClose())
            }
            onBack()
        }
    }

    BackHandler { closePlayer() }

    if (state.missingFile) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PeekitColors.Ground)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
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

    val isImage = media?.type == MediaType.IMAGE
    val duration = (media?.durationMs?.takeIf { it > 0L } ?: exoPlayer?.duration?.takeIf { it > 0L } ?: 0L)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Player)
            .offset { IntOffset(0, dragY.value.roundToInt()) }
            .graphicsLayer {
                val t = (dragY.value / 420f).coerceIn(0f, 1f)
                alpha = 1f - t * 0.25f
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                scope.launch { dragY.snapTo((dragY.value + dragAmount).coerceAtLeast(0f)) }
                            },
                            onDragEnd = {
                                scope.launch {
                                    if (dragY.value > 120f) closePlayer()
                                    else dragY.animateTo(0f, PeekitSprings.pictureClose())
                                }
                            },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { closePlayer() }) {
                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Close player", tint = PeekitColors.SurfaceWhite)
                }
                Text(
                    text = media?.name ?: "",
                    style = MaterialTheme.typography.titleMedium,
                    color = PeekitColors.SurfaceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        when {
                            landscape || isImage && state.screenTexts.isEmpty() -> Modifier.weight(1f)
                            isImage -> Modifier.weight(1.6f)
                            else -> Modifier.height(240.dp)
                        },
                    )
                    .background(PeekitColors.InkSurface),
                contentAlignment = Alignment.Center,
            ) {
                if (playbackError != null) {
                    Text(
                        text = playbackError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PeekitColors.PaleCoral,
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
                            LayoutInflater.from(ctx).inflate(R.layout.peekit_player_view, FrameLayout(ctx), false) as PlayerView
                        },
                        update = { it.player = exoPlayer },
                        onRelease = { it.player = null },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!firstFrameReady && media != null) {
                        AsyncImage(
                            model = media.contentUri,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (landscape && media?.type == MediaType.VIDEO) {
                    WaveBlock(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        levels = state.waveformLevels,
                        durationMs = duration,
                        positionMs = position::longValue,
                        matchTimestampsMs = state.matchTimestampsMs,
                        reducedMotion = reducedMotion,
                        leapTarget = leapTarget,
                        onSeek = { target ->
                            exoPlayer?.seekTo(target)
                            currentPositionMs = target
                        },
                        onSnapMatch = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    )
                }
            }

            if (!landscape && media?.type == MediaType.VIDEO) {
                WaveBlock(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    levels = state.waveformLevels,
                    durationMs = duration,
                    positionMs = position::longValue,
                    matchTimestampsMs = state.matchTimestampsMs,
                    reducedMotion = reducedMotion,
                    leapTarget = leapTarget,
                    onSeek = { target ->
                        exoPlayer?.seekTo(target)
                        currentPositionMs = target
                    },
                    onSnapMatch = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PositionText(position::longValue)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoundIcon(Icons.Outlined.SkipPrevious, "Previous match") {
                            viewModel.prevMatch()?.let { ts ->
                                leapTarget = if (duration > 0) ts.toFloat() / duration else 0f
                                exoPlayer?.seekTo(ts)
                                currentPositionMs = ts
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(PeekitColors.Yellow)
                                .clickable {
                                    exoPlayer?.let { p -> if (p.isPlaying) p.pause() else p.play() }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = PeekitColors.Ink,
                            )
                        }
                        RoundIcon(Icons.Outlined.SkipNext, "Next match") {
                            viewModel.nextMatch()?.let { ts ->
                                leapTarget = if (duration > 0) ts.toFloat() / duration else 0f
                                exoPlayer?.seekTo(ts)
                                currentPositionMs = ts
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.size(48.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ActionPill(Icons.Outlined.ContentCopy, "Copy") {
                        val activeText = if (state.selectedTab == PlayerTab.SPOKEN) {
                            state.speechSegments.joinToString("\n") { it.text }
                        } else {
                            state.screenTexts.joinToString("\n") { it.text }
                        }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Peekit transcript", activeText))
                        viewModel.setNotice("Copied")
                    }
                    if (media.type == MediaType.VIDEO) {
                        ActionPill(Icons.Outlined.Share, if (state.isExportingClip) "Exporting..." else "Share clip") {
                            viewModel.shareClipAround(currentPositionMs) { file ->
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Share clip")) }
                                    .onFailure { viewModel.setNotice("No app available to share this clip.") }
                            }
                        }
                    }
                    ActionPill(Icons.Outlined.Folder, "Show file") {
                        media.let { m ->
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(m.contentUri), if (m.type == MediaType.VIDEO) "video/*" else "image/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(intent) }
                                .onFailure { viewModel.setNotice("No app available to open this file.") }
                        }
                    }
                }
            }

            if (!landscape && !(isImage && state.screenTexts.isEmpty())) {
                if (!isImage) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(PeekitRadius.Pill))
                        .background(PeekitColors.InkSurface)
                        .padding(4.dp),
                ) {
                    PlayerTabChip("Spoken", state.selectedTab == PlayerTab.SPOKEN, Modifier.weight(1f)) {
                        viewModel.selectTab(PlayerTab.SPOKEN)
                    }
                    PlayerTabChip("On screen", state.selectedTab == PlayerTab.ON_SCREEN, Modifier.weight(1f)) {
                        viewModel.selectTab(PlayerTab.ON_SCREEN)
                    }
                }

                val listState = rememberLazyListState()
                // The position changes many times a second. Only a new line needs the list to be drawn again.
                val activeSpeechIdx by remember(state.speechSegments) {
                    derivedStateOf { state.speechSegments.indexOfLast { it.startMs <= position.longValue } }
                }
                val activeOcrIdx by remember(state.screenTexts) {
                    derivedStateOf { state.screenTexts.indexOfLast { it.startMs <= position.longValue } }
                }
                val wordsBySegment = remember(state.speechWords) { state.speechWords.groupBy { it.segmentId } }

                // Only a finger counts. The list also scrolls by itself to follow the video.
                val draggingList by listState.interactionSource.collectIsDraggedAsState()
                LaunchedEffect(draggingList) {
                    if (draggingList) userScrollingTranscript = true
                }
                LaunchedEffect(activeSpeechIdx, activeOcrIdx, state.selectedTab, isPlaying, userScrollingTranscript, reducedMotion) {
                    if (!isPlaying || userScrollingTranscript) return@LaunchedEffect
                    val targetIdx = if (state.selectedTab == PlayerTab.SPOKEN) activeSpeechIdx else activeOcrIdx
                    if (targetIdx >= 0) {
                        withFrameNanos { } // Never scroll while the screen is still being laid out.
                        if (reducedMotion) listState.scrollToItem(targetIdx) else listState.animateScrollToItem(targetIdx)
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (state.selectedTab == PlayerTab.SPOKEN) {
                            if (state.speechSegments.isEmpty()) {
                                item {
                                    Text(
                                        text = "No spoken transcript saved for this file yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PeekitColors.PaleBlue,
                                    )
                                }
                            } else {
                                itemsIndexed(state.speechSegments, key = { _, seg -> seg.id }) { idx, seg ->
                                    LyricLine(
                                        timestampMs = seg.startMs,
                                        text = seg.text,
                                        words = wordsBySegment[seg.id].orEmpty(),
                                        query = state.query,
                                        isCurrent = idx == activeSpeechIdx,
                                        positionMs = position::longValue,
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
                                        color = PeekitColors.PaleBlue,
                                    )
                                }
                            } else {
                                itemsIndexed(state.screenTexts, key = { _, ocr -> ocr.id }) { idx, ocr ->
                                    LyricLine(
                                        timestampMs = ocr.startMs,
                                        text = ocr.text,
                                        words = emptyList(),
                                        query = state.query,
                                        isCurrent = idx == activeOcrIdx,
                                        positionMs = position::longValue,
                                        onClick = {
                                            exoPlayer?.seekTo(ocr.startMs)
                                            currentPositionMs = ocr.startMs
                                        },
                                    )
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(72.dp)) }
                    }

                    if (userScrollingTranscript) {
                        PeekitPrimaryButton(
                            text = "Back to now",
                            onClick = {
                                userScrollingTranscript = false
                                scope.launch {
                                    val targetIdx = if (state.selectedTab == PlayerTab.SPOKEN) activeSpeechIdx else activeOcrIdx
                                    if (targetIdx >= 0) listState.animateScrollToItem(targetIdx)
                                }
                            },
                            onDarkOrCobalt = true,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PositionText(positionMs: () -> Long) {
    Text(
        text = formatTimestamp(positionMs()),
        style = timestampTextStyle(sizeSp = 15),
        color = PeekitColors.PaleBlue,
    )
}

@Composable
private fun WaveBlock(
    levels: List<Float>,
    durationMs: Long,
    positionMs: () -> Long,
    matchTimestampsMs: List<Long>,
    reducedMotion: Boolean,
    leapTarget: Float,
    onSeek: (Long) -> Unit,
    onSnapMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playhead = remember { Animatable(0f) }
    var waveWidthPx by remember { mutableFloatStateOf(1f) }
    val progress = if (durationMs > 0L) (positionMs().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    LaunchedEffect(progress, reducedMotion, leapTarget) {
        if (reducedMotion) playhead.snapTo(progress)
        else playhead.animateTo(progress, PeekitSprings.playheadSeek())
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .onSizeChanged { waveWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(durationMs, matchTimestampsMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L) {
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        var target = (durationMs * frac).toLong()
                        val nearest = matchTimestampsMs.minByOrNull { abs(it - target) }
                        if (nearest != null && abs(nearest - target) < 1500L) {
                            target = nearest
                            onSnapMatch()
                        }
                        onSeek(target)
                    }
                }
            }
            .pointerInput(durationMs, matchTimestampsMs) {
                detectHorizontalDragGestures { change, _ ->
                    if (durationMs > 0L) {
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        var target = (durationMs * frac).toLong()
                        val nearest = matchTimestampsMs.minByOrNull { abs(it - target) }
                        if (nearest != null && abs(nearest - target) < 1500L) {
                            target = nearest
                            onSnapMatch()
                        }
                        onSeek(target)
                    }
                }
            },
    ) {
        RealWaveformBar(
            levels = levels,
            durationMs = durationMs,
            positionMs = (playhead.value * durationMs).toLong(),
            matchTimestampsMs = matchTimestampsMs,
            height = 56.dp,
            darkSurface = true,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        PeekitCharacter(
            mood = CharacterMood.IDLE,
            size = 28.dp,
            reducedMotion = reducedMotion,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset {
                    val travel = (waveWidthPx - 28.dp.toPx()).coerceAtLeast(0f)
                    IntOffset((playhead.value * travel).roundToInt(), 0)
                },
        )
    }
}

@Composable
private fun RoundIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(PeekitColors.InkSurface)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = PeekitColors.SurfaceWhite)
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(PeekitRadius.Pill))
            .background(PeekitColors.InkSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = null, tint = PeekitColors.SurfaceWhite, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = PeekitColors.SurfaceWhite, maxLines = 1)
    }
}

@Composable
private fun PlayerTabChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(PeekitRadius.Pill))
            .background(if (selected) PeekitColors.Player else PeekitColors.InkSurface)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) PeekitColors.SurfaceWhite else PeekitColors.PaleBlue,
        )
    }
}

@Composable
private fun LyricLine(
    timestampMs: Long,
    text: String,
    words: List<SpeechWordEntity>,
    query: String,
    isCurrent: Boolean,
    positionMs: () -> Long,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isCurrent) {
            Text(
                text = formatTimestamp(timestampMs),
                style = timestampTextStyle(sizeSp = 13),
                color = PeekitColors.Yellow,
            )
        }
        val annotated = buildAnnotatedString {
            if (words.isNotEmpty() && isCurrent) {
                val now = positionMs()
                words.forEachIndexed { index, word ->
                    val lit = word.startMs <= now
                    withStyle(
                        SpanStyle(
                            color = if (lit) PeekitColors.SurfaceWhite else PeekitColors.PaleBlue.copy(alpha = 0.55f),
                            background = if (query.isNotBlank() && word.text.contains(query, ignoreCase = true)) {
                                PeekitColors.DeepCobalt
                            } else {
                                PeekitColors.Player
                            },
                            fontWeight = if (lit) FontWeight.Bold else FontWeight.Medium,
                        ),
                    ) {
                        append(word.text)
                    }
                    if (index != words.lastIndex) append(" ")
                }
            } else {
                val baseColor = if (isCurrent) PeekitColors.SurfaceWhite else PeekitColors.PaleBlue.copy(alpha = 0.55f)
                if (query.isBlank()) {
                    withStyle(SpanStyle(color = baseColor, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium)) {
                        append(text)
                    }
                } else {
                    var start = 0
                    while (true) {
                        val idx = text.indexOf(query, start, ignoreCase = true)
                        if (idx < 0) {
                            withStyle(SpanStyle(color = baseColor)) { append(text.substring(start)) }
                            break
                        }
                        withStyle(SpanStyle(color = baseColor)) { append(text.substring(start, idx)) }
                        withStyle(
                            SpanStyle(
                                background = PeekitColors.Yellow,
                                color = PeekitColors.Ink,
                                fontWeight = FontWeight.Bold,
                            ),
                        ) {
                            append(text.substring(idx, idx + query.length))
                        }
                        start = idx + query.length
                    }
                }
            }
        }
        Text(
            text = annotated,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!isCurrent) {
            Text(
                text = formatTimestamp(timestampMs),
                style = timestampTextStyle(sizeSp = 13),
                color = PeekitColors.MutedText,
            )
        }
    }
}
