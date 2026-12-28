package com.peekit.feature.processing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.peekit.core.data.db.JobWithMedia
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.ui.R as UiR
import com.peekit.core.ui.character.CharacterMood
import com.peekit.core.ui.character.PeekitCharacter
import com.peekit.core.ui.character.rememberReducedMotion
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.PeekitSecondaryButton
import com.peekit.core.ui.components.StateNoticeCard
import com.peekit.core.ui.components.formatTimestamp
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius

@Composable
fun ProcessingScreen(
    onOpenUnlock: () -> Unit,
    onOpenSpeedCheck: (() -> Unit)? = null,
    viewModel: ProcessingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = rememberReducedMotion()
    val readyVideos = state.doneJobs.count { true }
    val windowTotal = if (state.isUnlocked) {
        state.jobs.count { it.status != IndexStatus.FAILED }.coerceAtLeast(state.doneJobs.size)
    } else {
        state.freeVideoLimit
    }
    val readyInWindow = state.doneJobs.size.coerceAtMost(windowTotal)
    val mood = when {
        state.isRunning -> CharacterMood.LISTENING
        state.waitingJobs.isNotEmpty() && !state.isRunning -> CharacterMood.ASLEEP
        state.doneJobs.isNotEmpty() && state.waitingJobs.isEmpty() -> CharacterMood.HAPPY
        else -> CharacterMood.IDLE
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeekitCharacter(mood = CharacterMood.IDLE, size = 28.dp, reducedMotion = reducedMotion)
                Text(stringResource(UiR.string.app_name), style = MaterialTheme.typography.titleLarge, color = PeekitColors.Ink)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PeekitCharacter(mood = mood, size = 84.dp, reducedMotion = reducedMotion)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (state.isUnlocked) {
                            "$readyInWindow of your videos are ready"
                        } else {
                            "$readyInWindow of your $windowTotal latest videos are ready"
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        color = PeekitColors.Ink,
                    )
                    Text(
                        text = if (state.isRunning) "You can keep using your device." else "Processing stays on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PeekitColors.MutedText,
                    )
                    LibraryWave(jobs = state.jobs.take(20), activeId = state.activeJob?.mediaId)
                }
            }
        }

        item {
            if (state.isRunning) {
                PeekitPrimaryButton(
                    text = "Pause",
                    onClick = viewModel::pause,
                    onDarkOrCobalt = true,
                    leadingIcon = Icons.Outlined.Pause,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PeekitPrimaryButton(
                    text = "Process now",
                    onClick = viewModel::processNow,
                    onDarkOrCobalt = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (!state.isUnlocked && state.lockedVideoCount > 0) {
            item {
                Text(
                    text = "${state.lockedVideoCount} older videos stay locked until you unlock.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PeekitColors.DeepCobalt,
                    modifier = Modifier.clickable(onClick = onOpenUnlock),
                )
            }
        }

        state.health?.let { health ->
            if (health.isLowStorage) {
                item {
                    StateNoticeCard(
                        title = "Low storage",
                        message = "Processing is paused because free storage is low. Free up space on this phone to continue.",
                        icon = Icons.Outlined.Pause,
                    )
                }
            }
        }

        item {
            Text("Up next", style = MaterialTheme.typography.headlineMedium, color = PeekitColors.Ink)
        }

        val upNext = (listOfNotNull(state.activeJob) + state.waitingJobs + state.doneJobs).distinctBy { it.mediaId }
        if (upNext.isEmpty()) {
            item {
                Text(
                    text = "No videos or images from your folders yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PeekitColors.MutedText,
                )
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    upNext.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { job ->
                                LibraryTile(job = job, modifier = Modifier.weight(1f), onRetry = { viewModel.retryJob(job.mediaId) })
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (state.folders.isNotEmpty()) {
            item { Text("Folders", style = MaterialTheme.typography.headlineMedium, color = PeekitColors.Ink) }
            state.folders.forEach { folder ->
                item {
                    val enabled = state.selectedFolders.isEmpty() || folder.name in state.selectedFolders
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(folder.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink)
                            Text(
                                "${folder.videoCount} videos · ${folder.imageCount} images",
                                style = MaterialTheme.typography.bodySmall,
                                color = PeekitColors.MutedText,
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { viewModel.toggleFolder(folder.name) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PeekitColors.SurfaceWhite,
                                checkedTrackColor = PeekitColors.Cobalt,
                            ),
                        )
                    }
                }
            }
        }

        if (state.failedJobs.isNotEmpty()) {
            item { Text("Could not finish", style = MaterialTheme.typography.headlineMedium, color = PeekitColors.Ink) }
            state.failedJobs.forEach { job ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(job.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink)
                        Text(job.errorMessage ?: "Could not process this file.", style = MaterialTheme.typography.bodyMedium, color = PeekitColors.ErrorRed)
                        PeekitSecondaryButton(text = "Retry", onClick = { viewModel.retryJob(job.mediaId) })
                    }
                }
            }
        }

        if (BuildConfig.DEBUG && onOpenSpeedCheck != null) {
            item { PeekitSecondaryButton(text = "Speed check", onClick = onOpenSpeedCheck) }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun LibraryWave(jobs: List<JobWithMedia>, activeId: Long?) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
    ) {
        if (jobs.isEmpty()) {
            drawLine(PeekitColors.Line, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 4.dp.toPx())
            return@Canvas
        }
        val step = size.width / jobs.size
        jobs.forEachIndexed { index, job ->
            val done = job.status == IndexStatus.DONE
            val running = job.mediaId == activeId
            val h = size.height * if (done || running) 0.86f else 0.42f
            drawRoundRect(
                color = when {
                    done -> PeekitColors.Cobalt
                    running -> PeekitColors.Yellow
                    else -> PeekitColors.Line
                },
                topLeft = Offset(index * step + step * 0.22f, (size.height - h) / 2f),
                size = Size(step * 0.5f, h),
                cornerRadius = CornerRadius(8f, 8f),
            )
        }
    }
}

@Composable
private fun LibraryTile(
    job: JobWithMedia,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit,
) {
    val ready = job.status == IndexStatus.DONE
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(PeekitRadius.Thumbnail))
                .background(if (ready) PeekitColors.Ink else PeekitColors.Wash),
        ) {
            AsyncImage(
                model = job.contentUri,
                contentDescription = job.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                alpha = if (ready) 1f else 0.35f,
            )
            if (job.status == IndexStatus.RUNNING && job.durationMs > 0L) {
                val wipe = (job.positionMs.toFloat() / job.durationMs.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PeekitColors.Ink.copy(alpha = 0.28f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(wipe)
                        .fillMaxSize()
                        .background(PeekitColors.Cobalt.copy(alpha = 0.18f)),
                )
            }
            if (ready) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(PeekitColors.Mint),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = PeekitColors.Ink, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text(job.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = when (job.status) {
                IndexStatus.DONE -> "Ready to search"
                IndexStatus.RUNNING -> "Listening, ${formatTimestamp(job.positionMs)}"
                IndexStatus.FAILED -> job.errorMessage ?: "Could not process"
                IndexStatus.PAUSED -> "Paused at ${formatTimestamp(job.positionMs)}"
                IndexStatus.WAITING -> if (job.durationMs > 0) "${formatTimestamp(job.durationMs)} long" else "Waiting"
            },
            style = MaterialTheme.typography.bodySmall,
            color = PeekitColors.MutedText,
        )
        if (job.status == IndexStatus.FAILED) {
            Text("Retry", color = PeekitColors.Cobalt, modifier = Modifier.clickable(onClick = onRetry).padding(vertical = 8.dp))
        }
    }
}
