package com.peekit.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peekit.core.data.db.IndexCounts
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.RecentSearchDao
import com.peekit.core.data.db.RecentSearchEntity
import com.peekit.core.data.db.SavedLinkDao
import com.peekit.core.data.model.GroupedSearchResult
import com.peekit.core.data.model.MatchKind
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.model.SearchFilter
import com.peekit.core.data.search.PeekitSearchEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    /** The words that [results] belong to. Empty until a first search has finished. */
    val searchedQuery: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val results: List<GroupedSearchResult> = emptyList(),
    val totalIndexedDone: Int = 0,
    val waitingCount: Int = 0,
    val jumpBackIn: List<MediaItemEntity> = emptyList(),
    val jumpBackIsRecentWatch: Boolean = false,
    val recentSearches: List<RecentSearchEntity> = emptyList(),
    val hasSavedLinks: Boolean = false,
    val filterSpokenCount: Int = 0,
    val filterOnScreenCount: Int = 0,
    val filterImageCount: Int = 0,
    val filterLinkCount: Int = 0,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchEngine: PeekitSearchEngine,
    mediaDao: MediaDao,
    indexJobDao: IndexJobDao,
    private val recentSearchDao: RecentSearchDao,
    savedLinkDao: SavedLinkDao,
) : ViewModel() {

    /**
     * What is in the search box. The box reads this directly: sending each letter through a flow
     * and back made the cursor jump and could drop letters when typing fast.
     */
    var query by mutableStateOf("")
        private set

    private val filterState = MutableStateFlow(SearchFilter.ALL)
    private val found = MutableStateFlow(Found())
    private var searchJob: Job? = null

    private data class Found(
        val searchedQuery: String = "",
        val results: List<GroupedSearchResult> = emptyList(),
        val spokenCount: Int = 0,
        val onScreenCount: Int = 0,
        val imageCount: Int = 0,
        val linkCount: Int = 0,
    )

    private data class HomeData(
        val counts: IndexCounts,
        val opened: List<MediaItemEntity>,
        val newest: List<MediaItemEntity>,
        val recents: List<RecentSearchEntity>,
        val hasLinks: Boolean,
    )

    private val home = combine(
        indexJobDao.observeCounts().distinctUntilChanged(),
        mediaDao.observeJumpBackIn(3).distinctUntilChanged(),
        mediaDao.observeNewest(3).distinctUntilChanged(),
        recentSearchDao.observeRecent(6).distinctUntilChanged(),
        savedLinkDao.observeAll().map { it.isNotEmpty() }.distinctUntilChanged(),
    ) { counts, opened, newest, recents, hasLinks -> HomeData(counts, opened, newest, recents, hasLinks) }

    val uiState: StateFlow<SearchUiState> = combine(filterState, found, home) { filter, res, home ->
        SearchUiState(
            searchedQuery = res.searchedQuery,
            filter = filter,
            results = res.results,
            totalIndexedDone = home.counts.done,
            waitingCount = home.counts.waiting,
            jumpBackIn = home.opened.ifEmpty { home.newest },
            jumpBackIsRecentWatch = home.opened.isNotEmpty(),
            recentSearches = home.recents,
            hasSavedLinks = home.hasLinks,
            filterSpokenCount = res.spokenCount,
            filterOnScreenCount = res.onScreenCount,
            filterImageCount = res.imageCount,
            filterLinkCount = res.linkCount,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    fun onQueryChange(newQuery: String) {
        query = newQuery
        scheduleSearch(saveRecent = false)
    }

    fun onSubmitQuery() = scheduleSearch(saveRecent = true)

    fun selectFilter(filter: SearchFilter) {
        filterState.value = filter
        scheduleSearch(saveRecent = false)
    }

    fun clearQuery() = onQueryChange("")

    fun applyRecentSearch(q: String) {
        query = q
        scheduleSearch(saveRecent = true)
    }

    private fun scheduleSearch(saveRecent: Boolean) {
        searchJob?.cancel()
        val words = query.trim()
        val filter = filterState.value
        if (words.isEmpty()) {
            found.value = Found()
            return
        }
        searchJob = viewModelScope.launch {
            delay(150L) // Wait for a pause in typing.
            val shown = searchEngine.search(words, filter).results
            val all = if (filter == SearchFilter.ALL) shown else searchEngine.search(words, SearchFilter.ALL).results
            found.value = Found(
                searchedQuery = words,
                results = shown,
                spokenCount = all.count { it.has(MatchKind.SPOKEN) },
                onScreenCount = all.count { it.has(MatchKind.ON_SCREEN) },
                imageCount = all.count { it.mediaType == MediaType.IMAGE },
                linkCount = all.count { it.linkId != null },
            )
            if (saveRecent) {
                recentSearchDao.upsert(
                    RecentSearchEntity(query = words, searchedAtMs = System.currentTimeMillis(), resultCount = shown.size)
                )
            }
        }
    }

    private fun GroupedSearchResult.has(kind: MatchKind) = moments.any { it.kind == kind }
}
