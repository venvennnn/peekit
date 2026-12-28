package com.peekit.feature.search

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.model.GroupedSearchResult
import com.peekit.core.data.model.MatchKind
import com.peekit.core.data.model.SearchFilter
import com.peekit.core.ui.R as UiR
import com.peekit.core.ui.character.CharacterMood
import com.peekit.core.ui.character.PeekitCharacter
import com.peekit.core.ui.character.rememberReducedMotion
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.formatTimestamp
import com.peekit.core.ui.motion.PeekitSprings
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.core.ui.theme.timestampTextStyle
import kotlinx.coroutines.delay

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
    val reducedMotion = rememberReducedMotion()
    val listState = rememberLazyListState()
    val docked = state.hasActiveQuery || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24
    val mood = when {
        state.hasActiveQuery && state.results.isEmpty() && !state.isSearching -> CharacterMood.LOST
        state.hasActiveQuery && state.results.isNotEmpty() -> CharacterMood.HAPPY
        state.hasActiveQuery -> CharacterMood.LOOKING
        else -> CharacterMood.IDLE
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PeekitCharacter(mood = CharacterMood.IDLE, size = 28.dp, reducedMotion = reducedMotion)
                Text(
                    text = stringResource(UiR.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = PeekitColors.Ink,
                )
            }
        }

        if (!state.hasActiveQuery) {
            item {
                Text(
                    text = "What did you see\nor hear?",
                    style = MaterialTheme.typography.displayLarge,
                    color = PeekitColors.Ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        stickyHeader {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PeekitColors.Ground)
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PeekSearchBar(
                    query = state.query,
                    mood = mood,
                    lookX = (state.query.length.coerceAtMost(12) - 6) * 0.6f,
                    reducedMotion = reducedMotion,
                    docked = docked,
                    onQueryChange = viewModel::onQueryChange,
                    onClear = viewModel::clearQuery,
                    onSubmit = viewModel::onSubmitQuery,
                )
            }
        }

        if (!state.hasActiveQuery) {
            if (state.recentSearches.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                    ) {
                        state.recentSearches.forEach { recent ->
                            Text(
                                text = recent.query,
                                style = MaterialTheme.typography.titleMedium,
                                color = PeekitColors.Cobalt,
                                modifier = Modifier
                                    .clickable { viewModel.applyRecentSearch(recent.query) }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            if (state.jumpBackIn.isNotEmpty()) {
                item {
                    Text(
                        text = "Jump back in",
                        style = MaterialTheme.typography.headlineMedium,
                        color = PeekitColors.Ink,
                    )
                }
                item {
                    JumpBackGrid(
                        items = state.jumpBackIn,
                        onOpen = { media -> onOpenPlayer(media.id, 0L, "") },
                    )
                }
            } else if (state.totalIndexedDone == 0) {
                item {
                    Text(
                        text = if (state.waitingCount > 0) {
                            "${state.waitingCount} files are waiting in Library."
                        } else {
                            "Nothing processed yet. Open Library to start."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = PeekitColors.MutedText,
                    )
                }
                if (state.waitingCount > 0) {
                    item {
                        PeekitPrimaryButton(
                            text = "Process them now",
                            onClick = onProcessNow,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            item {
                FilterRow(
                    filter = state.filter,
                    hasLinks = state.hasSavedLinks,
                    spokenEnabled = state.filterSpokenCount > 0 || state.filter == SearchFilter.SPOKEN,
                    onScreenEnabled = state.filterOnScreenCount > 0 || state.filter == SearchFilter.ON_SCREEN,
                    imagesEnabled = state.filterImageCount > 0 || state.filter == SearchFilter.IMAGES,
                    linksEnabled = state.filterLinkCount > 0 || state.filter == SearchFilter.LINKS,
                    onSelect = viewModel::selectFilter,
                )
            }

            if (state.results.isEmpty() && !state.isSearching) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PeekitCharacter(mood = CharacterMood.LOST, size = 88.dp, reducedMotion = reducedMotion)
                        Text(
                            text = "Nothing found",
                            style = MaterialTheme.typography.headlineLarge,
                            color = PeekitColors.Ink,
                        )
                        Text(
                            text = if (state.waitingCount > 0) {
                                "${state.waitingCount} videos are still waiting."
                            } else {
                                "Try another word."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = PeekitColors.MutedText,
                            textAlign = TextAlign.Center,
                        )
                        if (state.waitingCount > 0) {
                            PeekitPrimaryButton(text = "Process them now", onClick = onProcessNow)
                        }
                    }
                }
            } else if (state.results.isNotEmpty()) {
                val matchCount = state.results.sumOf { it.moments.size.coerceAtLeast(1) }
                item {
                    RollingMatchCount(matchCount = matchCount, fileCount = state.results.size, reducedMotion = reducedMotion)
                }
                item {
                    ResultMosaic(
                        results = state.results,
                        query = state.query,
                        reducedMotion = reducedMotion,
                        onOpen = { result, ts ->
                            if (result.mediaId != null) onOpenPlayer(result.mediaId!!, ts, state.query)
                            else result.linkUrl?.let(onOpenLink)
                        },
                    )
                }
            }

            if (state.lockedMatchCount > 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(PeekitRadius.Button))
                            .background(PeekitColors.Wash)
                            .clickable(role = Role.Button, onClick = onOpenUnlock)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = PeekitColors.DeepCobalt)
                        Text(
                            text = "${state.lockedMatchCount} more matches in older videos",
                            style = MaterialTheme.typography.titleMedium,
                            color = PeekitColors.DeepCobalt,
                            modifier = Modifier.weight(1f),
                        )
                        Text("Unlock", style = MaterialTheme.typography.labelLarge, color = PeekitColors.Cobalt)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun PeekSearchBar(
    query: String,
    mood: CharacterMood,
    lookX: Float,
    reducedMotion: Boolean,
    docked: Boolean,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
) {
    val peek = remember { Animatable(if (reducedMotion) 1f else 0f) }
    var peekLook by remember { mutableFloatStateOf(0f) }
    var peekMood by remember { mutableStateOf(CharacterMood.LOOKING) }
    var replay by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, reducedMotion, replay) {
        if (query.isNotEmpty()) {
            peek.snapTo(1f)
            peekMood = mood
            return@LaunchedEffect
        }
        if (reducedMotion) {
            peek.snapTo(1f)
            peekMood = CharacterMood.IDLE
            return@LaunchedEffect
        }
        peek.snapTo(0f)
        peekMood = CharacterMood.LOOKING
        peekLook = 0f
        peek.animateTo(0.12f, PeekitSprings.searchDock())
        delay(200)
        peek.animateTo(0.62f, PeekitSprings.cardAppear())
        delay(230)
        peekLook = -4.5f
        delay(330)
        peekLook = 4.5f
        delay(320)
        peekLook = 0f
        peekMood = CharacterMood.HAPPY
        peek.animateTo(1f, PeekitSprings.peekPop())
        delay(670)
        if (query.isEmpty()) peekMood = CharacterMood.IDLE
    }

    val visibleMood = if (query.isNotEmpty()) mood else peekMood
    val barHeight = if (docked) 52.dp else 58.dp
    val characterSize = if (docked) 32.dp else 72.dp
    val peekOffset = ((1f - peek.value) * 46f).dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (docked) 4.dp else 36.dp),
    ) {
        if (!docked && peek.value < 0.95f) {
            PeekHands(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 28.dp),
            )
        }
        if (!docked) {
            PeekitCharacter(
                mood = visibleMood,
                size = characterSize,
                lookX = if (query.isEmpty()) peekLook else lookX,
                reducedMotion = reducedMotion,
                onTap = {
                    if (query.isEmpty()) replay++
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = peekOffset)
                    .graphicsLayer { alpha = peek.value.coerceIn(0.15f, 1f) },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (docked) 0.dp else 52.dp)
                .height(barHeight)
                .clip(RoundedCornerShape(PeekitRadius.SearchBar))
                .border(
                    width = if (docked) 2.dp else 1.dp,
                    color = if (docked) PeekitColors.Cobalt else PeekitColors.Line,
                    shape = RoundedCornerShape(PeekitRadius.SearchBar),
                )
                .background(PeekitColors.Ground)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (docked) {
                PeekitCharacter(mood = mood, size = 32.dp, lookX = lookX, reducedMotion = reducedMotion)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = PeekitColors.Ink),
                cursorBrush = SolidColor(PeekitColors.Cobalt),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                text = "A word you heard or saw",
                                style = MaterialTheme.typography.bodyLarge,
                                color = PeekitColors.MutedText,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = PeekitColors.MutedText)
                }
            }
        }
    }
}

@Composable
private fun PeekHands(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 92.dp, height = 18.dp)) {
        val w = 18.dp.toPx()
        val h = 12.dp.toPx()
        drawRoundRect(
            color = PeekitColors.Yellow,
            topLeft = Offset(8.dp.toPx(), 2.dp.toPx()),
            size = Size(w, h),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
        drawRoundRect(
            color = PeekitColors.Yellow,
            topLeft = Offset(size.width - w - 8.dp.toPx(), 2.dp.toPx()),
            size = Size(w, h),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
    }
}

@Composable
private fun RollingMatchCount(matchCount: Int, fileCount: Int, reducedMotion: Boolean) {
    var shown by remember { mutableIntStateOf(matchCount) }
    LaunchedEffect(matchCount, reducedMotion) {
        if (reducedMotion) {
            shown = matchCount
            return@LaunchedEffect
        }
        val start = shown
        val steps = (matchCount - start).coerceIn(-12, 12)
        if (steps == 0) {
            shown = matchCount
            return@LaunchedEffect
        }
        val dir = if (steps > 0) 1 else -1
        repeat(kotlin.math.abs(steps)) {
            shown += dir
            delay(28)
        }
        shown = matchCount
    }
    Text(
        text = "$shown matches in $fileCount files",
        style = MaterialTheme.typography.bodyMedium,
        color = PeekitColors.MutedText,
    )
}

@Composable
private fun FilterRow(
    filter: SearchFilter,
    hasLinks: Boolean,
    spokenEnabled: Boolean,
    onScreenEnabled: Boolean,
    imagesEnabled: Boolean,
    linksEnabled: Boolean,
    onSelect: (SearchFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PeekitRadius.Pill))
            .background(PeekitColors.Wash)
            .padding(4.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterPill("All", filter == SearchFilter.ALL, enabled = true) { onSelect(SearchFilter.ALL) }
        FilterPill("Spoken", filter == SearchFilter.SPOKEN, enabled = spokenEnabled) { onSelect(SearchFilter.SPOKEN) }
        FilterPill("On screen", filter == SearchFilter.ON_SCREEN, enabled = onScreenEnabled) { onSelect(SearchFilter.ON_SCREEN) }
        FilterPill("Images", filter == SearchFilter.IMAGES, enabled = imagesEnabled) { onSelect(SearchFilter.IMAGES) }
        if (hasLinks) {
            FilterPill("Links", filter == SearchFilter.LINKS, enabled = linksEnabled) { onSelect(SearchFilter.LINKS) }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(PeekitRadius.Pill))
            .background(if (selected) PeekitColors.Ground else PeekitColors.Wash)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> PeekitColors.MutedText.copy(alpha = 0.45f)
                selected -> PeekitColors.Ink
                else -> PeekitColors.MutedText
            },
        )
    }
}

@Composable
private fun JumpBackGrid(
    items: List<MediaItemEntity>,
    onOpen: (MediaItemEntity) -> Unit,
) {
    val first = items.first()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MediaThumb(
            uri = first.contentUri,
            name = first.name,
            durationMs = first.durationMs,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clickable { onOpen(first) },
        )
        Text(first.name, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (items.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items.drop(1).take(2).forEach { media ->
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MediaThumb(
                            uri = media.contentUri,
                            name = media.name,
                            durationMs = media.durationMs,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clickable { onOpen(media) },
                        )
                        Text(media.name, style = MaterialTheme.typography.bodyMedium, color = PeekitColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultMosaic(
    results: List<GroupedSearchResult>,
    query: String,
    reducedMotion: Boolean,
    onOpen: (GroupedSearchResult, Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        results.forEachIndexed { index, result ->
            if (index == 0) {
                AnimatedResultCard(result, query, featured = true, index = 0, reducedMotion = reducedMotion, onOpen = onOpen)
            }
        }
        results.drop(1).chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { col, result ->
                    Box(modifier = Modifier.weight(1f)) {
                        AnimatedResultCard(
                            result,
                            query,
                            featured = false,
                            index = 1 + row * 2 + col,
                            reducedMotion = reducedMotion,
                            onOpen = onOpen,
                        )
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AnimatedResultCard(
    result: GroupedSearchResult,
    query: String,
    featured: Boolean,
    index: Int,
    reducedMotion: Boolean,
    onOpen: (GroupedSearchResult, Long) -> Unit,
) {
    val appear = remember(result.id) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(result.id, reducedMotion) {
        if (reducedMotion) {
            appear.snapTo(1f)
        } else {
            delay(index * PeekitSprings.CARD_STAGGER_MS)
            appear.animateTo(1f, PeekitSprings.cardAppear())
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            val t = appear.value
            alpha = t
            scaleX = 0.82f + 0.18f * t
            scaleY = 0.82f + 0.18f * t
            translationY = (1f - t) * 70f
        },
    ) {
        ResultCard(result, query, featured, reducedMotion, onOpen)
    }
}

@Composable
private fun ResultCard(
    result: GroupedSearchResult,
    query: String,
    featured: Boolean,
    reducedMotion: Boolean,
    onOpen: (GroupedSearchResult, Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(result, result.bestTimestampMs) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val thumbUri = result.contentUri
        if (thumbUri != null) {
            MediaThumb(
                uri = thumbUri,
                name = result.title,
                durationMs = result.durationMs,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (featured) 16f / 10f else 1f),
            )
        }
        HighlightedLine(result.bestSnippet.ifBlank { result.title }, query, reducedMotion)
        Text(
            text = result.title,
            style = MaterialTheme.typography.bodyMedium,
            color = PeekitColors.MutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            result.moments.take(4).forEach { moment ->
                Row(
                    modifier = Modifier
                        .clickable { onOpen(result, moment.timestampMs) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = when (moment.kind) {
                            MatchKind.SPOKEN -> Icons.Outlined.GraphicEq
                            MatchKind.IMAGE -> Icons.Outlined.Image
                            else -> Icons.Outlined.Subtitles
                        },
                        contentDescription = moment.kind.name,
                        tint = when (moment.kind) {
                            MatchKind.SPOKEN -> PeekitColors.Cobalt
                            MatchKind.IMAGE -> PeekitColors.Ink
                            else -> PeekitColors.Coral
                        },
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = formatTimestamp(moment.timestampMs),
                        style = timestampTextStyle(sizeSp = 14, weight = FontWeight.Bold),
                        color = PeekitColors.Ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaThumb(
    uri: String,
    name: String,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(PeekitRadius.Thumbnail))
            .background(PeekitColors.Ink),
    ) {
        AsyncImage(
            model = uri,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (durationMs > 0L) {
            Text(
                text = formatTimestamp(durationMs),
                style = timestampTextStyle(sizeSp = 13),
                color = PeekitColors.Ground,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PeekitColors.Ink.copy(alpha = 0.8f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun HighlightedLine(snippet: String, term: String, reducedMotion: Boolean) {
    val swipe = remember(term, snippet) { Animatable(if (reducedMotion || term.isBlank()) 1f else 0f) }
    LaunchedEffect(term, snippet, reducedMotion) {
        if (reducedMotion || term.isBlank()) {
            swipe.snapTo(1f)
        } else {
            swipe.snapTo(0f)
            swipe.animateTo(1f, androidx.compose.animation.core.tween(PeekitSprings.HIGHLIGHT_SWIPE_MS))
        }
    }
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
                        background = PeekitColors.Yellow.copy(alpha = swipe.value),
                        color = PeekitColors.Ink,
                        fontWeight = FontWeight.Bold,
                    ),
                ) {
                    append(snippet.substring(idx, idx + needle.length))
                }
                start = idx + needle.length
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.titleMedium,
        color = PeekitColors.Ink,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}
