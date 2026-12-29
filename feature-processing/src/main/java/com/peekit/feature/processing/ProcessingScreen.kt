package com.peekit.feature.processing

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.peekit.core.data.db.JobWithMedia
import com.peekit.core.data.model.FolderSummary
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.scope.LibraryLoad
import com.peekit.core.data.scope.LibraryScope
import com.peekit.core.media.DeviceHealthSnapshot
import com.peekit.core.ui.R as UiR
import com.peekit.core.ui.character.CharacterMood
import com.peekit.core.ui.character.PeekitCharacter
import com.peekit.core.ui.character.rememberReducedMotion
import com.peekit.core.ui.components.PeekitLogo
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.PeekitSecondaryButton
import com.peekit.core.ui.components.StateNoticeCard
import com.peekit.core.ui.components.YearCard
import com.peekit.core.ui.components.formatTimestamp
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius

@Composable
fun ProcessingScreen(
    onOpenYear: () -> Unit,
    onOpenSpeedCheck: (() -> Unit)? = null,
    viewModel: ProcessingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = rememberReducedMotion()
    var confirmEverything by rememberSaveable { mutableStateOf(false) }
    val counts = state.counts
    val mood = when {
        state.isRunning -> CharacterMood.LISTENING
        counts.waiting > 0 -> CharacterMood.ASLEEP
        counts.done > 0 -> CharacterMood.HAPPY
        else -> CharacterMood.IDLE
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ground)
            .testTag("library"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "brand") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeekitLogo()
                Text(stringResource(UiR.string.app_name), style = MaterialTheme.typography.titleLarge, color = PeekitColors.Ink)
            }
        }

        item(key = "status") {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PeekitCharacter(mood = mood, size = 84.dp, reducedMotion = reducedMotion)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = when {
                            !state.loaded -> "Looking at your library"
                            counts.total == 0 -> "Nothing added yet"
                            counts.waiting == 0 -> "All ${counts.done} are ready"
                            else -> "${counts.done} of ${counts.total} are ready"
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        color = PeekitColors.Ink,
                    )
                    val left = state.waitingEstimate
                    Text(
                        text = when {
                            left == null -> "Everything stays on this phone."
                            state.isRunning && left.measured -> "Time left: ${left.label()}. You can keep using your phone."
                            state.isRunning -> "Time left, first guess: ${left.label()}. You can keep using your phone."
                            else -> "Reading the rest takes ${left.label()}."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = PeekitColors.MutedText,
                    )
                    ReadyBar(done = counts.done, total = counts.total)
                }
            }
        }

        item(key = "action") {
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
                    text = if (counts.waiting > 0) "Process now" else "Check for new files",
                    onClick = viewModel::processNow,
                    onDarkOrCobalt = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        healthNotice(state.health)?.let { (title, message) ->
            item(key = "health") {
                StateNoticeCard(title = title, message = message, icon = Icons.Outlined.Pause)
            }
        }

        if (state.loaded) {
            item(key = "scope") {
                ScopeCard(
                    state = state,
                    onAddEverything = { confirmEverything = true },
                    onOnlyLatest = { viewModel.setIncludeEverything(false) },
                )
            }
        }

        item(key = "year") { YearCard(onOpen = onOpenYear) }

        if (state.queue.isNotEmpty()) {
            item(key = "queue-title") {
                Text(
                    text = if (counts.waiting > 0) "Up next" else "Ready to search",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PeekitColors.Ink,
                )
            }
            // One row per lazy item, so only the pictures on screen are drawn.
            items(state.queue.chunked(2), key = { row -> "row-${row.first().mediaId}" }) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { job ->
                        LibraryTile(job = job, active = job.mediaId == state.activeId, modifier = Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (state.moreCount > 0) {
                item(key = "queue-more") {
                    Text("And ${"%,d".format(state.moreCount)} more.", style = MaterialTheme.typography.bodyMedium, color = PeekitColors.MutedText)
                }
            }
        } else if (state.loaded) {
            item(key = "empty") {
                Text(
                    text = "No photos or videos from your folders yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PeekitColors.MutedText,
                )
            }
        }

        if (counts.failed > 0) {
            item(key = "failed-title") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Could not finish ${counts.failed}", style = MaterialTheme.typography.headlineMedium, color = PeekitColors.Ink)
                    PeekitSecondaryButton(text = "Try all of them again", onClick = viewModel::retryAllFailed)
                }
            }
            items(state.failedJobs.take(10), key = { "failed-${it.mediaId}" }) { job ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(job.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(job.friendlyError(), style = MaterialTheme.typography.bodyMedium, color = PeekitColors.ErrorRed)
                    PeekitSecondaryButton(text = "Try again", onClick = { viewModel.retryJob(job.mediaId) })
                }
            }
        }

        if (state.folders.isNotEmpty()) {
            item(key = "folders-title") {
                Text("Folders", style = MaterialTheme.typography.headlineMedium, color = PeekitColors.Ink)
            }
            val on = state.folders.count { state.selectedFolders.isEmpty() || it.name in state.selectedFolders }
            items(state.folders, key = { "folder-${it.name}" }) { folder ->
                val enabled = state.selectedFolders.isEmpty() || folder.name in state.selectedFolders
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(folder.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink)
                        Text(
                            folder.countLabel(),
                            style = MaterialTheme.typography.bodySmall,
                            color = PeekitColors.MutedText,
                        )
                    }
                    Switch(
                        checked = enabled,
                        // Peekit needs at least one folder.
                        enabled = !(enabled && on == 1),
                        onCheckedChange = { viewModel.toggleFolder(folder.name) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PeekitColors.SurfaceWhite,
                            checkedTrackColor = PeekitColors.Cobalt,
                        ),
                    )
                }
            }
        }

        if (BuildConfig.DEBUG && onOpenSpeedCheck != null) {
            item(key = "speed") { PeekitSecondaryButton(text = "Speed check", onClick = onOpenSpeedCheck) }
        }
    }

    if (confirmEverything) {
        val estimate = state.everythingEstimate
        AlertDialog(
            onDismissRequest = { confirmEverything = false },
            title = { Text("Add everything?") },
            text = {
                Text(
                    buildString {
                        append("Peekit will read ${state.notAdded.describe()} more. ")
                        if (estimate != null) {
                            append(
                                if (estimate.measured) "At the speed of this phone, that takes ${estimate.label()}. "
                                else "A first guess is ${estimate.label()}. Peekit knows better once it has read a few of yours. ",
                            )
                        }
                        append("Keep your phone plugged in for a big library. You can pause at any time, and search what is ready while it works.")
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEverything = false
                        viewModel.setIncludeEverything(true)
                    },
                ) { Text("Add everything") }
            },
            dismissButton = {
                TextButton(onClick = { confirmEverything = false }) { Text("Not now") }
            },
        )
    }
}

private fun healthNotice(health: DeviceHealthSnapshot?): Pair<String, String>? = when {
    health == null -> null
    health.isLowStorage -> "Low storage" to "Reading is paused. Free up some space on this phone to continue."
    health.isLowBattery -> "Low battery" to "Reading is paused below 15%. Plug in your phone to continue."
    health.isHot -> "Your phone is hot" to "Reading is paused until it cools down."
    else -> null
}

private fun plural(count: Int, noun: String): String = "%,d %s%s".format(count, noun, if (count == 1) "" else "s")

private fun LibraryLoad.describe(): String = listOfNotNull(
    plural(photos, "photo").takeIf { photos > 0 },
    plural(videos, "video").takeIf { videos > 0 },
).joinToString(" and ")

private fun FolderSummary.countLabel(): String = listOfNotNull(
    plural(videoCount, "video").takeIf { videoCount > 0 },
    plural(imageCount, "photo").takeIf { imageCount > 0 },
).joinToString(", ")

/** Says what Peekit reads now, what is left on the phone, and how long the rest would take. */
@Composable
private fun ScopeCard(
    state: ProcessingUiState,
    onAddEverything: () -> Unit,
    onOnlyLatest: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PeekitRadius.Card))
            .background(PeekitColors.PaleBlue)
            .padding(18.dp)
            .testTag("scope-card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (state.includeEverything) {
                "Reading everything"
            } else {
                "Your latest ${LibraryScope.LATEST_PHOTOS} photos and ${LibraryScope.LATEST_VIDEOS} videos"
            },
            style = MaterialTheme.typography.titleLarge,
            color = PeekitColors.Ink,
        )
        val estimate = state.everythingEstimate
        Text(
            text = when {
                state.includeEverything -> "Every photo and video in your folders is included."
                estimate == null -> "That is everything in your folders."
                else -> "There are ${state.notAdded.describe()} more on this phone. Adding them is free, it just takes longer: ${estimate.label()}" +
                    if (estimate.measured) "." else ", as a first guess."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PeekitColors.Ink,
        )
        if (state.includeEverything) {
            PeekitSecondaryButton(text = "Only read the latest", onClick = onOnlyLatest)
        } else if (estimate != null) {
            PeekitPrimaryButton(text = "Add everything", onClick = onAddEverything, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ReadyBar(done: Int, total: Int) {
    val fraction by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, label = "ready")
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp),
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(PeekitColors.Line, cornerRadius = radius)
        if (fraction > 0f) {
            drawRoundRect(
                color = PeekitColors.Cobalt,
                size = Size((size.width * fraction).coerceAtLeast(size.height), size.height),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun LibraryTile(
    job: JobWithMedia,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val ready = job.status == IndexStatus.DONE
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(PeekitRadius.Thumbnail))
                .background(PeekitColors.Wash),
        ) {
            AsyncImage(
                model = job.contentUri,
                contentDescription = job.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                alpha = if (ready || active) 1f else 0.45f,
            )
            if (active) {
                val read = if (job.durationMs > 0L) (job.positionMs.toFloat() / job.durationMs).coerceIn(0f, 1f) else 0f
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(read)
                        .background(PeekitColors.Cobalt.copy(alpha = 0.45f)),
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
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = PeekitColors.Ink, modifier = Modifier.size(15.dp))
                }
            }
        }
        Text(job.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = when {
                ready -> "Ready to search"
                active && job.type == MediaType.VIDEO -> "Reading, ${formatTimestamp(job.positionMs)}"
                active -> "Reading"
                job.positionMs > 0L -> "Paused at ${formatTimestamp(job.positionMs)}"
                job.durationMs > 0L -> "${formatTimestamp(job.durationMs)} long"
                else -> "Waiting"
            },
            style = MaterialTheme.typography.bodySmall,
            color = PeekitColors.MutedText,
            maxLines = 1,
        )
    }
}

/** Older versions saved technical messages, which help nobody on this screen. */
private fun com.peekit.core.data.db.JobWithMedia.friendlyError(): String =
    errorMessage?.takeIf { errorCode != "PROCESSING_ERROR" } ?: "Peekit could not read this file."
