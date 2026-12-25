package com.momentiko.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.momentiko.core.data.model.GroupedSearchResult
import com.momentiko.core.data.model.MatchKind
import com.momentiko.core.data.model.MediaType
import com.momentiko.core.data.model.SearchFilter
import com.momentiko.core.ui.R as UiR
import com.momentiko.core.ui.components.MatchBadgeKind
import com.momentiko.core.ui.components.MatchTypeBadge
import com.momentiko.core.ui.components.MomentikoPrimaryButton
import com.momentiko.core.ui.components.PrivacyBadge
import com.momentiko.core.ui.components.RealWaveformBar
import com.momentiko.core.ui.components.StateNoticeCard
import com.momentiko.core.ui.components.TimestampChip
import com.momentiko.core.ui.components.formatTimestamp
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoRadius
import com.momentiko.core.ui.theme.timestampTextStyle

@Composable
fun SearchScreen(
    onOpenPlayer: (mediaId: Long, startMs: Long, query: String) -> Unit,
    onOpenProcessing: () -> Unit,
    onProcessNow: () -> Unit,
    onOpenUnlock: () -> Unit,
    onOpenLink: (url: String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MomentikoColors.Ground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.hasActiveQuery) "Search results" else stringResource(UiR.string.app_name),
                    style = MaterialTheme.typography.displayMedium,
                    color = MomentikoColors.Ink,
                )
                PrivacyBadge()
            }
        }

        // Search input
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = {
                    Text(
                        text = "What did you see or hear?",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MomentikoColors.MutedText,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MomentikoColors.Cobalt,
                    )
                },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearQuery) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = MomentikoColors.MutedText)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(MomentikoRadius.Pill),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.onSubmitQuery() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MomentikoColors.SurfaceWhite,
                    unfocusedContainerColor = MomentikoColors.SurfaceWhite,
                    focusedBorderColor = MomentikoColors.Cobalt,
                    unfocusedBorderColor = MomentikoColors.CardBorder,
                    focusedTextColor = MomentikoColors.Ink,
                    unfocusedTextColor = MomentikoColors.Ink,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChipPill("All", state.filter == SearchFilter.ALL) { viewModel.selectFilter(SearchFilter.ALL) }
                FilterChipPill("Videos", state.filter == SearchFilter.VIDEOS) { viewModel.selectFilter(SearchFilter.VIDEOS) }
                FilterChipPill("Spoken Audio", state.filter == SearchFilter.SPOKEN) { viewModel.selectFilter(SearchFilter.SPOKEN) }
                FilterChipPill("On-Screen Text", state.filter == SearchFilter.ON_SCREEN) { viewModel.selectFilter(SearchFilter.ON_SCREEN) }
                FilterChipPill("Images", state.filter == SearchFilter.IMAGES) { viewModel.selectFilter(SearchFilter.IMAGES) }
                FilterChipPill("Shared Links", state.filter == SearchFilter.LINKS) { viewModel.selectFilter(SearchFilter.LINKS) }
            }
        }

        if (!state.hasActiveQuery) {
            // Home Mode (Main & HomeQueue)
            if (state.waitingCount > 0) {
                item {
                    ExpandableQueueBanner(
                        doneCount = state.totalIndexedDone,
                        totalCount = state.totalTracked,
                        waitingCount = state.waitingCount,
                        chargeOnly = state.chargeOnlyVideos,
                        expanded = state.queueExpanded,
                        previewJobs = state.previewQueueJobs,
                        onToggleExpand = viewModel::toggleQueueExpanded,
                        onProcessNow = onProcessNow,
                        onSeeAll = onOpenProcessing,
                    )
                }
            }

            if (state.totalIndexedDone == 0 && state.waitingCount == 0) {
                item {
                    StateNoticeCard(
                        title = "Nothing indexed yet",
                        message = "Once videos or images from your folders are processed on this phone, every spoken word and screenshot becomes searchable here.",
                        icon = Icons.Outlined.VideoLibrary,
                        actionLabel = "Open Processing",
                        onAction = onOpenProcessing,
                    )
                }
            }

            if (state.jumpBackIn.isNotEmpty()) {
                item {
                    Text(
                        text = "Jump back in",
                        style = MaterialTheme.typography.titleLarge,
                        color = MomentikoColors.Ink,
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.jumpBackIn, key = { it.id }) { item ->
                            Surface(
                                modifier = Modifier
                                    .width(180.dp)
                                    .clip(RoundedCornerShape(MomentikoRadius.Card))
                                    .clickable { onOpenPlayer(item.id, 0L, "") },
                                color = MomentikoColors.SurfaceWhite,
                                shape = RoundedCornerShape(MomentikoRadius.Card),
                                border = BorderStroke(1.dp, MomentikoColors.CardBorder),
                            ) {
                                Column {
                                    AsyncImage(
                                        model = item.contentUri,
                                        contentDescription = item.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(104.dp)
                                            .background(MomentikoColors.Ink),
                                    )
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MomentikoColors.Ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (item.type == MediaType.VIDEO) formatTimestamp(item.durationMs) else "Image",
                                            style = timestampTextStyle(sizeSp = 13, weight = FontWeight.Medium),
                                            color = MomentikoColors.MutedText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.recentSearches.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent searches",
                        style = MaterialTheme.typography.titleLarge,
                        color = MomentikoColors.Ink,
                    )
                }
                items(state.recentSearches, key = { it.query }) { recent ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MomentikoRadius.Card))
                            .clickable { viewModel.applyRecentSearch(recent.query) },
                        color = MomentikoColors.SurfaceWhite,
                        shape = RoundedCornerShape(MomentikoRadius.Card),
                        border = BorderStroke(1.dp, MomentikoColors.CardBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, tint = MomentikoColors.MutedText)
                            Text(
                                text = recent.query,
                                style = MaterialTheme.typography.titleMedium,
                                color = MomentikoColors.Ink,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${recent.resultCount}",
                                style = timestampTextStyle(sizeSp = 13),
                                color = MomentikoColors.MutedText,
                            )
                        }
                    }
                }
            }

            // Real collections (only shown if non-empty)
            if (state.screenRecordingCount > 0 || state.imageCount > 0) {
                item {
                    Text(
                        text = "Collections",
                        style = MaterialTheme.typography.titleLarge,
                        color = MomentikoColors.Ink,
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.screenRecordingCount > 0) {
                            CollectionCard(
                                title = "Screen recordings",
                                count = "${state.screenRecordingCount} videos",
                                icon = Icons.Outlined.VideoLibrary,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.selectFilter(SearchFilter.ON_SCREEN) },
                            )
                        }
                        if (state.imageCount > 0) {
                            CollectionCard(
                                title = "Receipts & notes",
                                count = "${state.imageCount} images",
                                icon = Icons.Outlined.Image,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.selectFilter(SearchFilter.IMAGES) },
                            )
                        }
                    }
                }
            }
        } else {
            // Search Results Mode
            if (state.results.isEmpty() && !state.isSearching) {
                item {
                    val waiting = state.waitingCount
                    StateNoticeCard(
                        title = "No matches for \"${state.query.trim()}\"",
                        message = if (waiting > 0) {
                            "$waiting ${if (waiting == 1) "file is" else "files are"} still waiting to be processed, so the moment you want may be in one of them."
                        } else {
                            "Try fewer words, a prefix, or switch filters."
                        },
                        icon = Icons.Outlined.SearchOff,
                        actionLabel = if (waiting > 0) "Process now" else null,
                        onAction = if (waiting > 0) onProcessNow else null,
                    )
                }
            } else {
                item {
                    val countLabel = if (state.results.size == 1) "1 result" else "${state.results.size} results"
                    Text(
                        text = buildString {
                            append(countLabel)
                            if (state.usedTypoFallback) append(" · showing close spellings")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MomentikoColors.MutedText,
                    )
                }

                items(state.results.size, key = { state.results[it].id }) { idx ->
                    val result = state.results[idx]
                    if (idx == 0) {
                        FeaturedResultCard(
                            result = result,
                            onTapMoment = { ts ->
                                if (result.mediaId != null) {
                                    onOpenPlayer(result.mediaId!!, ts, state.query)
                                } else if (result.linkUrl != null) {
                                    onOpenLink(result.linkUrl!!)
                                }
                            },
                        )
                    } else {
                        CompactResultCard(
                            result = result,
                            onTapMoment = { ts ->
                                if (result.mediaId != null) {
                                    onOpenPlayer(result.mediaId!!, ts, state.query)
                                } else if (result.linkUrl != null) {
                                    onOpenLink(result.linkUrl!!)
                                }
                            },
                        )
                    }
                }
            }

            // Locked matches line (real count only, never reveals matching text)
            if (state.lockedMatchCount > 0) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MomentikoRadius.Card))
                            .clickable(role = Role.Button, onClick = onOpenUnlock),
                        color = MomentikoColors.PaleBlue,
                        shape = RoundedCornerShape(MomentikoRadius.Card),
                        border = BorderStroke(1.dp, MomentikoColors.Cobalt),
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = MomentikoColors.DeepCobalt)
                            Text(
                                text = "${state.lockedMatchCount} more ${if (state.lockedMatchCount == 1) "match" else "matches"} in older videos",
                                style = MaterialTheme.typography.titleMedium,
                                color = MomentikoColors.DeepCobalt,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "Unlock",
                                style = MaterialTheme.typography.labelLarge,
                                color = MomentikoColors.Cobalt,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun FilterChipPill(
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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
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
private fun ExpandableQueueBanner(
    doneCount: Int,
    totalCount: Int,
    waitingCount: Int,
    chargeOnly: Boolean,
    expanded: Boolean,
    previewJobs: List<com.momentiko.core.data.db.JobWithMedia>,
    onToggleExpand: () -> Unit,
    onProcessNow: () -> Unit,
    onSeeAll: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MomentikoColors.Cobalt,
        shape = RoundedCornerShape(MomentikoRadius.Panel),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Indexing $doneCount of $totalCount files",
                        style = MaterialTheme.typography.titleLarge,
                        color = MomentikoColors.SurfaceWhite,
                    )
                    Text(
                        text = "$waitingCount waiting in queue",
                        style = MaterialTheme.typography.bodySmall,
                        color = MomentikoColors.PaleBlue,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse queue" else "Expand queue",
                    tint = MomentikoColors.SurfaceWhite,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    previewJobs.forEach { job ->
                        Surface(
                            color = MomentikoColors.DeepCobalt,
                            shape = RoundedCornerShape(MomentikoRadius.ThumbnailCompact),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = job.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MomentikoColors.SurfaceWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = job.status.name.lowercase().replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MomentikoColors.Mint,
                                )
                            }
                        }
                    }
                    Text(
                        text = "See all $waitingCount waiting",
                        style = MaterialTheme.typography.labelLarge,
                        color = MomentikoColors.Yellow,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(onClick = onSeeAll)
                            .padding(vertical = 8.dp),
                    )
                }
            }

            MomentikoPrimaryButton(
                text = "Process now",
                onClick = onProcessNow,
                onDarkOrCobalt = true,
                leadingIcon = Icons.Outlined.PlayArrow,
            )
        }
    }
}

@Composable
private fun CollectionCard(
    title: String,
    count: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(MomentikoRadius.Card))
            .clickable(onClick = onClick),
        color = MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Card),
        border = BorderStroke(1.dp, MomentikoColors.CardBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = MomentikoColors.Cobalt)
            Text(title, style = MaterialTheme.typography.titleMedium, color = MomentikoColors.Ink)
            Text(count, style = MaterialTheme.typography.bodySmall, color = MomentikoColors.MutedText)
        }
    }
}

@Composable
private fun FeaturedResultCard(
    result: GroupedSearchResult,
    onTapMoment: (Long) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MomentikoRadius.Panel))
            .clickable { onTapMoment(result.bestTimestampMs) },
        color = MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Panel),
        border = BorderStroke(1.dp, MomentikoColors.CardBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (result.contentUri != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(MomentikoRadius.Thumbnail))
                        .background(MomentikoColors.Ink),
                ) {
                    AsyncImage(
                        model = result.contentUri,
                        contentDescription = result.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (result.durationMs > 0L) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            color = MomentikoColors.Ink.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(MomentikoRadius.Pill),
                        ) {
                            Text(
                                text = formatTimestamp(result.durationMs),
                                style = timestampTextStyle(sizeSp = 13),
                                color = MomentikoColors.SurfaceWhite,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MatchTypeBadge(result.primaryKind.toBadgeKind())
                Text(
                    text = result.sourceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MomentikoColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = result.title,
                style = MaterialTheme.typography.titleLarge,
                color = MomentikoColors.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            HighlightedSnippetText(
                snippet = result.bestSnippet,
                term = result.matchTerm,
            )

            if (result.mediaType == MediaType.VIDEO) {
                RealWaveformBar(
                    levels = result.waveformLevels,
                    durationMs = result.durationMs,
                    positionMs = result.bestTimestampMs,
                    matchTimestampsMs = result.moments.map { it.timestampMs },
                    height = 36.dp,
                )
            }

            if (result.moments.isNotEmpty() && result.mediaType == MediaType.VIDEO) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    result.moments.take(6).forEachIndexed { idx, moment ->
                        TimestampChip(
                            timestampMs = moment.timestampMs,
                            matchLabel = moment.kind.name.lowercase(),
                            highlighted = idx == 0,
                            onClick = { onTapMoment(moment.timestampMs) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactResultCard(
    result: GroupedSearchResult,
    onTapMoment: (Long) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MomentikoRadius.Card))
            .clickable { onTapMoment(result.bestTimestampMs) },
        color = MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Card),
        border = BorderStroke(1.dp, MomentikoColors.CardBorder),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (result.contentUri != null) {
                AsyncImage(
                    model = result.contentUri,
                    contentDescription = result.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(MomentikoRadius.ThumbnailCompact))
                        .background(MomentikoColors.Ink),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MatchTypeBadge(result.primaryKind.toBadgeKind())
                    if (result.durationMs > 0L) {
                        Text(
                            text = formatTimestamp(result.durationMs),
                            style = timestampTextStyle(sizeSp = 13, weight = FontWeight.Medium),
                            color = MomentikoColors.MutedText,
                        )
                    }
                }
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MomentikoColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HighlightedSnippetText(
                    snippet = result.bestSnippet,
                    term = result.matchTerm,
                    maxLines = 2,
                )
                if (result.moments.isNotEmpty() && result.mediaType == MediaType.VIDEO) {
                    TimestampChip(
                        timestampMs = result.bestTimestampMs,
                        matchLabel = result.primaryKind.name.lowercase(),
                        onClick = { onTapMoment(result.bestTimestampMs) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HighlightedSnippetText(
    snippet: String,
    term: String,
    maxLines: Int = 3,
) {
    val annotated = buildAnnotatedString {
        if (term.isBlank()) {
            append(snippet)
        } else {
            val lower = snippet.lowercase()
            val needle = term.lowercase()
            var start = 0
            while (true) {
                val idx = lower.indexOf(needle, start)
                if (idx < 0) {
                    append(snippet.substring(start))
                    break
                }
                append(snippet.substring(start, idx))
                withStyle(
                    SpanStyle(
                        background = MomentikoColors.Yellow,
                        color = MomentikoColors.Ink,
                        fontWeight = FontWeight.Bold,
                    )
                ) {
                    append(snippet.substring(idx, idx + needle.length))
                }
                start = idx + needle.length
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
        color = MomentikoColors.Ink,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun MatchKind.toBadgeKind(): MatchBadgeKind = when (this) {
    MatchKind.SPOKEN -> MatchBadgeKind.SPOKEN
    MatchKind.ON_SCREEN -> MatchBadgeKind.ON_SCREEN
    MatchKind.IMAGE -> MatchBadgeKind.IMAGE
    MatchKind.LINK -> MatchBadgeKind.LINK
    MatchKind.FILE_NAME -> MatchBadgeKind.FILE_NAME
}
