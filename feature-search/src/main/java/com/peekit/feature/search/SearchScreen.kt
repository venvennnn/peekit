package com.peekit.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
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
import com.peekit.core.ui.components.YearCard
import com.peekit.core.ui.components.formatTimestamp
import com.peekit.core.ui.motion.PeekitSprings
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.core.ui.theme.timestampTextStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    onOpenPlayer: (mediaId: Long, startMs: Long, query: String) -> Unit,
    onOpenProcessing: () -> Unit,
    onProcessNow: () -> Unit,
    onOpenYear: () -> Unit,
    onOpenLink: (url: String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = rememberReducedMotion()
    val listState = rememberLazyListState()
    val query = viewModel.query
    val keyboard = LocalSoftwareKeyboardController.current
    val searching = query.isNotBlank()
    // True once a search has finished and found nothing, not while the first letters are typed.
    val nothingFound = searching && state.searchedQuery.isNotEmpty() && state.results.isEmpty()
    val mood = when {
        nothingFound -> CharacterMood.LOST
        searching && state.results.isNotEmpty() -> CharacterMood.HAPPY
        searching -> CharacterMood.LOOKING
        else -> CharacterMood.IDLE
    }
    // Results that have already sprung into view do not do it again when scrolling back.
    val alreadyShown = remember { mutableSetOf<String>() }
    // Go to the top for new results only, not when coming back from a video.
    var listedFor by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.searchedQuery, state.filter) {
        val now = "${state.searchedQuery}/${state.filter}"
        if (listedFor != now) {
            listedFor = now
            // Not scrollToItem: this can run while the screen is being laid out, and that would crash.
            listState.requestScrollToItem(0)
        }
    }

    // The search box stays outside the scrolling list. Inside it, the box was built again when the
    // title above it disappeared, so typing the first letter could close the keyboard.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
        ) {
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
            // A short screen (a phone on its side) has no room for the big title.
            val roomForTitle = LocalConfiguration.current.screenHeightDp >= 480
            AnimatedVisibility(visible = !searching && roomForTitle) {
                Text(
                    text = "What did you see\nor hear?",
                    style = MaterialTheme.typography.displayLarge,
                    color = PeekitColors.Ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
            }
            PeekSearchBar(
                query = query,
                mood = mood,
                lookX = (query.length.coerceAtMost(12) - 6) * 0.6f,
                reducedMotion = reducedMotion,
                docked = searching || !roomForTitle,
                onQueryChange = viewModel::onQueryChange,
                onClear = viewModel::clearQuery,
                onSubmit = {
                    keyboard?.hide()
                    viewModel.onSubmitQuery()
                },
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("search-list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!searching) {
                homeItems(state, viewModel::applyRecentSearch, onOpenPlayer, onProcessNow, onOpenYear)
            } else {
                item(key = "filters") {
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
                if (nothingFound) {
                    item(key = "nothing") { NothingFound(state.waitingCount, reducedMotion, onProcessNow) }
                } else if (state.results.isNotEmpty()) {
                    val open: (GroupedSearchResult, Long) -> Unit = { result, ts ->
                        keyboard?.hide()
                        val id = result.mediaId
                        if (id != null) onOpenPlayer(id, ts, state.searchedQuery) else result.linkUrl?.let(onOpenLink)
                    }
                    item(key = "count") {
                        RollingMatchCount(
                            matchCount = state.results.sumOf { it.moments.size.coerceAtLeast(1) },
                            fileCount = state.results.size,
                            reducedMotion = reducedMotion,
                        )
                    }
                    item(key = "first") {
                        AnimatedResultCard(state.results.first(), state.searchedQuery, true, 0, reducedMotion, alreadyShown, open)
                    }
                    itemsIndexed(state.results.drop(1).chunked(2), key = { _, row -> row.first().id }) { index, pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEachIndexed { column, result ->
                                Box(modifier = Modifier.weight(1f)) {
                                    AnimatedResultCard(
                                        result, state.searchedQuery, false, 1 + index * 2 + column, reducedMotion, alreadyShown, open,
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.homeItems(
    state: SearchUiState,
    onRecent: (String) -> Unit,
    onOpenPlayer: (Long, Long, String) -> Unit,
    onProcessNow: () -> Unit,
    onOpenYear: () -> Unit,
) {
    if (state.recentSearches.isNotEmpty()) {
        item(key = "recent") {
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
                            .clickable { onRecent(recent.query) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
    }

    if (state.totalIndexedDone == 0 && state.waitingCount > 0) {
        item(key = "waiting") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (state.waitingCount == 1) "1 file is waiting to be read." else "${state.waitingCount} files are waiting to be read.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PeekitColors.MutedText,
                )
                PeekitPrimaryButton(text = "Process them now", onClick = onProcessNow, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    item(key = "year") { YearCard(onOpen = onOpenYear) }

    if (state.jumpBackIn.isNotEmpty()) {
        item(key = "jump") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = if (state.jumpBackIsRecentWatch) "Jump back in" else "Newest",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PeekitColors.Ink,
                )
                JumpBackGrid(items = state.jumpBackIn, onOpen = { media -> onOpenPlayer(media.id, 0L, "") })
            }
        }
    } else if (state.totalIndexedDone == 0 && state.waitingCount == 0) {
        item(key = "empty") {
            Text(
                text = "Nothing added yet. Open Library to start.",
                style = MaterialTheme.typography.bodyLarge,
                color = PeekitColors.MutedText,
            )
        }
    }
}

@Composable
private fun NothingFound(waitingCount: Int, reducedMotion: Boolean, onProcessNow: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PeekitCharacter(mood = CharacterMood.LOST, size = 88.dp, reducedMotion = reducedMotion)
        Text(text = "Nothing found", style = MaterialTheme.typography.headlineLarge, color = PeekitColors.Ink)
        Text(
            text = when (waitingCount) {
                0 -> "Try another word."
                1 -> "Try another word. 1 file has not been read yet."
                else -> "Try another word. $waitingCount files have not been read yet."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = PeekitColors.MutedText,
            textAlign = TextAlign.Center,
        )
        if (waitingCount > 0) PeekitPrimaryButton(text = "Process them now", onClick = onProcessNow)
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
    val barHeight by animateDpAsState(if (docked) 52.dp else 58.dp, label = "bar")
    val topSpace by animateDpAsState(if (docked) 8.dp else 36.dp, label = "top")
    val barTop by animateDpAsState(if (docked) 0.dp else 52.dp, label = "barTop")
    val showHands by remember { derivedStateOf { peek.value < 0.95f } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topSpace),
    ) {
        if (!docked && showHands) {
            PeekHands(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 28.dp),
            )
        }
        if (!docked) {
            PeekitCharacter(
                mood = visibleMood,
                size = 72.dp,
                lookX = if (query.isEmpty()) peekLook else lookX,
                reducedMotion = reducedMotion,
                onTap = {
                    if (query.isEmpty()) replay++
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, ((1f - peek.value) * 46.dp.toPx()).roundToInt()) }
                    .graphicsLayer { alpha = peek.value.coerceIn(0.15f, 1f) },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = barTop)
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
                    .padding(horizontal = 10.dp)
                    .testTag("search-box"),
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
        text = "$shown ${if (shown == 1) "match" else "matches"} in $fileCount ${if (fileCount == 1) "file" else "files"}",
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
private fun AnimatedResultCard(
    result: GroupedSearchResult,
    query: String,
    featured: Boolean,
    index: Int,
    reducedMotion: Boolean,
    alreadyShown: MutableSet<String>,
    onOpen: (GroupedSearchResult, Long) -> Unit,
) {
    val still = reducedMotion || index >= 8
    val appear = remember(result.id) { Animatable(if (still || result.id in alreadyShown) 1f else 0f) }
    LaunchedEffect(result.id, still) {
        if (still || !alreadyShown.add(result.id)) {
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
        HighlightedLine(aroundMatch(result.bestSnippet.ifBlank { result.title }, query), query, reducedMotion)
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
                        text = if (moment.kind == MatchKind.IMAGE) "Photo" else formatTimestamp(moment.timestampMs),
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
            var start = 0
            while (true) {
                val idx = snippet.indexOf(term, start, ignoreCase = true)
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
                    append(snippet.substring(idx, idx + term.length))
                }
                start = idx + term.length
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

/** A photo can hold a whole page of text. Start near the match, so the found word is on screen. */
private fun aroundMatch(text: String, term: String): String {
    val at = if (term.isBlank()) -1 else text.indexOf(term, ignoreCase = true)
    if (at < 60) return text
    val from = text.lastIndexOf(' ', at - 30).coerceAtLeast(0)
    return "\u2026" + text.substring(from).trimStart()
}
