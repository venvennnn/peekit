package com.momentiko.feature.processing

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.momentiko.core.data.db.JobWithMedia
import com.momentiko.core.data.model.IndexStatus
import com.momentiko.core.ui.components.MomentikoPrimaryButton
import com.momentiko.core.ui.components.MomentikoSecondaryButton
import com.momentiko.core.ui.components.StateNoticeCard
import com.momentiko.core.ui.components.formatTimestamp
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoRadius
import com.momentiko.core.ui.theme.timestampTextStyle

@Composable
fun ProcessingScreen(
    onOpenUnlock: () -> Unit,
    onOpenSpeedCheck: (() -> Unit)? = null,
    viewModel: ProcessingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MomentikoColors.Ground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Processing",
                    style = MaterialTheme.typography.displayMedium,
                    color = MomentikoColors.Ink,
                )
                if (BuildConfig.DEBUG && onOpenSpeedCheck != null) {
                    MomentikoSecondaryButton(
                        text = "Speed check",
                        onClick = onOpenSpeedCheck,
                    )
                }
            }
        }

        // Progress Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MomentikoColors.Cobalt,
                shape = RoundedCornerShape(MomentikoRadius.Panel),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        ProgressRing(
                            progress = state.progressFraction,
                            label = "${state.doneJobs.size}/${state.totalActiveOrDone}",
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    state.activeJob != null -> "Processing now"
                                    state.waitingJobs.isNotEmpty() -> "${state.waitingJobs.size} waiting"
                                    state.doneJobs.isNotEmpty() -> "All caught up"
                                    else -> "Nothing in queue yet"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                color = MomentikoColors.SurfaceWhite,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = state.activeJob?.name
                                    ?: if (state.isUnlocked) {
                                        "Searching all your images and videos"
                                    } else {
                                        "Searching all your images and your ${state.freeVideoLimit} latest videos"
                                    },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MomentikoColors.PaleBlue,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.isRunning) {
                            MomentikoPrimaryButton(
                                text = "Pause",
                                onClick = viewModel::pause,
                                onDarkOrCobalt = true,
                                leadingIcon = Icons.Outlined.Pause,
                            )
                        } else if (state.waitingJobs.isNotEmpty() || state.failedJobs.isNotEmpty()) {
                            MomentikoPrimaryButton(
                                text = "Process now",
                                onClick = viewModel::processNow,
                                onDarkOrCobalt = true,
                                leadingIcon = Icons.Outlined.PlayArrow,
                            )
                        }
                        if (!state.isUnlocked && state.lockedVideoCount > 0) {
                            Surface(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(MomentikoRadius.Pill))
                                    .clickable(role = Role.Button, onClick = onOpenUnlock),
                                color = MomentikoColors.DeepCobalt,
                                shape = RoundedCornerShape(MomentikoRadius.Pill),
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${state.lockedVideoCount} older locked",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MomentikoColors.SurfaceWhite,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Device health warnings (real API values only)
        state.health?.let { health ->
            if (health.isLowStorage) {
                item {
                    StateNoticeCard(
                        title = "Low storage",
                        message = "Processing is paused because free storage is low. Free up space on this phone to continue.",
                        icon = Icons.Outlined.Storage,
                        containerColor = MomentikoColors.PaleRed,
                        iconTint = MomentikoColors.ErrorRed,
                    )
                }
            } else if (health.isLowBattery) {
                item {
                    StateNoticeCard(
                        title = "Battery is low (${health.batteryPercent}%)",
                        message = "Processing pauses below 15% unless the phone is charging.",
                        icon = Icons.Outlined.BatteryAlert,
                        containerColor = MomentikoColors.PaleCoral,
                        iconTint = MomentikoColors.Ink,
                    )
                }
            } else if (health.isHot) {
                item {
                    StateNoticeCard(
                        title = "Phone is warm (${health.thermalLabel()})",
                        message = "Momentiko paused processing so your phone can cool down.",
                        icon = Icons.Outlined.Thermostat,
                        containerColor = MomentikoColors.PaleCoral,
                        iconTint = MomentikoColors.Ink,
                    )
                }
            }
        }

        if (state.isStalledHintVisible) {
            item {
                StateNoticeCard(
                    title = "Background work looks paused",
                    message = "Some phones (Xiaomi, Oppo, Vivo, Realme, Samsung) stop background apps aggressively. Try Process now or allow unrestricted battery for Momentiko in system settings.",
                    icon = Icons.Outlined.ErrorOutline,
                    actionLabel = "Process now",
                    onAction = viewModel::processNow,
                )
            }
        }

        // Waiting / Done / Failed Tabs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QueueTabChip(
                    label = "Waiting (${state.waitingJobs.size})",
                    selected = state.selectedTab == QueueTab.WAITING,
                    onClick = { viewModel.selectTab(QueueTab.WAITING) },
                )
                QueueTabChip(
                    label = "Done (${state.doneJobs.size})",
                    selected = state.selectedTab == QueueTab.DONE,
                    onClick = { viewModel.selectTab(QueueTab.DONE) },
                )
                QueueTabChip(
                    label = "Failed (${state.failedJobs.size})",
                    selected = state.selectedTab == QueueTab.FAILED,
                    onClick = { viewModel.selectTab(QueueTab.FAILED) },
                )
            }
        }

        val listForTab = when (state.selectedTab) {
            QueueTab.WAITING -> state.waitingJobs
            QueueTab.DONE -> state.doneJobs
            QueueTab.FAILED -> state.failedJobs
        }

        if (listForTab.isEmpty()) {
            item {
                StateNoticeCard(
                    title = when (state.selectedTab) {
                        QueueTab.WAITING -> "No files waiting"
                        QueueTab.DONE -> "Nothing finished yet"
                        QueueTab.FAILED -> "No failures"
                    },
                    message = when (state.selectedTab) {
                        QueueTab.WAITING -> "New videos and images from your selected folders will appear here."
                        QueueTab.DONE -> "Processed files become searchable right away."
                        QueueTab.FAILED -> "Every attempted file completed cleanly."
                    },
                    icon = when (state.selectedTab) {
                        QueueTab.DONE -> Icons.Outlined.CheckCircle
                        QueueTab.FAILED -> Icons.Outlined.CheckCircle
                        QueueTab.WAITING -> Icons.Outlined.VideoLibrary
                    },
                )
            }
        } else {
            items(listForTab, key = { it.jobId }) { job ->
                JobRow(
                    job = job,
                    onRetry = { viewModel.retryJob(job.mediaId) },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun ProgressRing(progress: Float, label: String) {
    Box(
        modifier = Modifier.size(80.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(80.dp)) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = MomentikoColors.DeepCobalt,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke,
            )
            drawArc(
                color = MomentikoColors.Yellow,
                startAngle = -90f,
                sweepAngle = progress.coerceIn(0f, 1f) * 360f,
                useCenter = false,
                style = stroke,
            )
        }
        Text(
            text = label,
            style = timestampTextStyle(sizeSp = 13, weight = FontWeight.ExtraBold),
            color = MomentikoColors.SurfaceWhite,
        )
    }
}

@Composable
private fun QueueTabChip(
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
private fun JobRow(
    job: JobWithMedia,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Card),
        border = BorderStroke(1.dp, MomentikoColors.CardBorder),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = job.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MomentikoColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val info = when (job.status) {
                    IndexStatus.WAITING -> "${job.folder} · Waiting (${job.stage.name.lowercase()})"
                    IndexStatus.PAUSED -> job.errorMessage ?: "Paused at ${formatTimestamp(job.positionMs)}"
                    IndexStatus.RUNNING -> "Running at ${formatTimestamp(job.positionMs)}"
                    IndexStatus.DONE -> "${job.folder} · Ready to search"
                    IndexStatus.FAILED -> job.errorMessage ?: "Could not process (${job.errorCode ?: "error"})"
                }
                Text(
                    text = info,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (job.status == IndexStatus.FAILED) MomentikoColors.ErrorRed else MomentikoColors.MutedText,
                )
            }
            if (job.status == IndexStatus.FAILED) {
                Surface(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(MomentikoRadius.Pill))
                        .clickable(role = Role.Button, onClick = onRetry),
                    color = MomentikoColors.PaleBlue,
                    shape = RoundedCornerShape(MomentikoRadius.Pill),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = MomentikoColors.DeepCobalt,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelMedium,
                            color = MomentikoColors.DeepCobalt,
                        )
                    }
                }
            }
        }
    }
}
