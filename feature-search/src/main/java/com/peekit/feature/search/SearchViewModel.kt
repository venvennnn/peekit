package com.peekit.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.JobWithMedia
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.RecentSearchDao
import com.peekit.core.data.db.RecentSearchEntity
import com.peekit.core.data.db.SavedLinkDao
import com.peekit.core.data.model.GroupedSearchResult
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.SearchFilter
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.data.search.PeekitSearchEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val isSearching: Boolean = false,
    val results: List<GroupedSearchResult> = emptyList(),
    val lockedMatchCount: Int = 0,
    val usedTypoFallback: Boolean = false,
    val queryDurationMs: Long = 0L,
    val queueExpanded: Boolean = false,
    val totalIndexedDone: Int = 0,
    val totalTracked: Int = 0,
    val waitingCount: Int = 0,
    val previewQueueJobs: List<JobWithMedia> = emptyList(),
    val chargeOnlyVideos: Boolean = true,
    val jumpBackIn: List<MediaItemEntity> = emptyList(),
    val recentSearches: List<RecentSearchEntity> = emptyList(),
    val screenRecordingCount: Int = 0,
    val imageCount: Int = 0,
    val hasSavedLinks: Boolean = false,
    val jumpBackIsRecentWatch: Boolean = false,
    val filterSpokenCount: Int = 0,
    val filterOnScreenCount: Int = 0,
    val filterImageCount: Int = 0,
    val filterLinkCount: Int = 0,
) {
    val hasActiveQuery: Boolean get() = query.trim().isNotEmpty()
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchEngine: PeekitSearchEngine,
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val recentSearchDao: RecentSearchDao,
    private val savedLinkDao: SavedLinkDao,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val queryState = MutableStateFlow("")
    private val filterState = MutableStateFlow(SearchFilter.ALL)
    private val searchResults = MutableStateFlow(SearchResultBundle())
    private val queueExpanded = MutableStateFlow(false)
    private var searchJob: Job? = null

    private data class SearchResultBundle(
        val isSearching: Boolean = false,
        val results: List<GroupedSearchResult> = emptyList(),
        val lockedMatchCount: Int = 0,
        val usedTypoFallback: Boolean = false,
        val queryDurationMs: Long = 0L,
        val spokenCount: Int = 0,
        val onScreenCount: Int = 0,
        val imageCount: Int = 0,
        val linkCount: Int = 0,
    )

    private val homeStreams = combine(
        indexJobDao.observeAllWithMedia(),
        mediaDao.observeJumpBackIn(4),
        recentSearchDao.observeRecent(6),
        mediaDao.observeScreenRecordingCount(),
        mediaDao.observeImageCount(),
    ) { jobs, jumpBack, recents, screenRecs, images ->
        HomeData(jobs, jumpBack, recents, screenRecs, images)
    }

    private data class HomeData(
        val jobs: List<JobWithMedia>,
        val jumpBack: List<MediaItemEntity>,
        val recents: List<RecentSearchEntity>,
        val screenRecs: Int,
        val images: Int,
    )

    private val extraHome = combine(
        mediaDao.observeNewest(4),
        savedLinkDao.observeAll(),
    ) { newest, links -> newest to links.isNotEmpty() }

    val uiState: StateFlow<SearchUiState> = combine(
        queryState,
        filterState,
        searchResults,
        queueExpanded,
        combine(homeStreams, preferencesRepository.settingsFlow, extraHome) { h, s, extra -> Triple(h, s, extra) },
    ) { query, filter, res, expanded, packed ->
        val home = packed.first
        val settings = packed.second
        val newest = packed.third.first
        val hasLinks = packed.third.second
        val done = home.jobs.count { it.status == IndexStatus.DONE }
        val waiting = home.jobs.count { it.status == IndexStatus.WAITING || it.status == IndexStatus.PAUSED }
        val preview = home.jobs.filter { it.status != IndexStatus.DONE }.take(3)
        val jump = home.jumpBack.ifEmpty { newest }
        SearchUiState(
            query = query,
            filter = filter,
            isSearching = res.isSearching,
            results = res.results,
            lockedMatchCount = res.lockedMatchCount,
            usedTypoFallback = res.usedTypoFallback,
            queryDurationMs = res.queryDurationMs,
            queueExpanded = expanded,
            totalIndexedDone = done,
            totalTracked = home.jobs.size,
            waitingCount = waiting,
            previewQueueJobs = preview,
            chargeOnlyVideos = settings.chargeOnlyVideos,
            jumpBackIn = jump,
            recentSearches = home.recents,
            screenRecordingCount = home.screenRecs,
            imageCount = home.images,
            hasSavedLinks = hasLinks,
            jumpBackIsRecentWatch = home.jumpBack.isNotEmpty(),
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
        queryState.value = newQuery
        scheduleSearch(newQuery, filterState.value, saveRecent = false)
    }

    fun onSubmitQuery() {
        scheduleSearch(queryState.value, filterState.value, saveRecent = true)
    }

    fun selectFilter(filter: SearchFilter) {
        filterState.value = filter
        if (queryState.value.isNotBlank()) {
            scheduleSearch(queryState.value, filter, saveRecent = false)
        }
    }

    fun toggleQueueExpanded() {
        queueExpanded.update { !it }
    }

    fun clearQuery() {
        queryState.value = ""
        searchJob?.cancel()
        searchResults.value = SearchResultBundle()
    }

    fun applyRecentSearch(q: String) {
        queryState.value = q
        scheduleSearch(q, filterState.value, saveRecent = true)
    }

    private fun scheduleSearch(query: String, filter: SearchFilter, saveRecent: Boolean) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchResults.value = SearchResultBundle()
            return
        }
        searchJob = viewModelScope.launch {
            searchResults.update { it.copy(isSearching = true) }
            // Debounce ~150ms per section 9
            delay(150L)
            val unlocked = preferencesRepository.settingsFlow.first().isUnlockedOffline
            val response = searchEngine.search(trimmed, filter, isUnlocked = unlocked)
            val allResponse = if (filter == SearchFilter.ALL) {
                response
            } else {
                searchEngine.search(trimmed, SearchFilter.ALL, isUnlocked = unlocked)
            }
            searchResults.value = SearchResultBundle(
                isSearching = false,
                results = response.results,
                lockedMatchCount = response.lockedMatchCount,
                usedTypoFallback = response.usedTypoFallback,
                queryDurationMs = response.queryDurationMs,
                spokenCount = allResponse.results.count { result ->
                    result.moments.any { it.kind == com.peekit.core.data.model.MatchKind.SPOKEN }
                },
                onScreenCount = allResponse.results.count { result ->
                    result.moments.any { it.kind == com.peekit.core.data.model.MatchKind.ON_SCREEN }
                },
                imageCount = allResponse.results.count { result ->
                    result.moments.any { it.kind == com.peekit.core.data.model.MatchKind.IMAGE } ||
                        result.mediaType == com.peekit.core.data.model.MediaType.IMAGE
                },
                linkCount = allResponse.results.count { it.linkId != null },
            )
            if (saveRecent) {
                recentSearchDao.upsert(
                    RecentSearchEntity(
                        query = trimmed,
                        searchedAtMs = System.currentTimeMillis(),
                        resultCount = response.results.size,
                    )
                )
            }
        }
    }
}
