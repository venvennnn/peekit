package com.momentiko.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.momentiko.core.data.db.IndexJobDao
import com.momentiko.core.data.db.JobWithMedia
import com.momentiko.core.data.db.MediaDao
import com.momentiko.core.data.db.MediaItemEntity
import com.momentiko.core.data.db.RecentSearchDao
import com.momentiko.core.data.db.RecentSearchEntity
import com.momentiko.core.data.model.GroupedSearchResult
import com.momentiko.core.data.model.IndexStatus
import com.momentiko.core.data.model.SearchFilter
import com.momentiko.core.data.prefs.UserPreferencesRepository
import com.momentiko.core.data.search.MomentikoSearchEngine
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
) {
    val hasActiveQuery: Boolean get() = query.trim().isNotEmpty()
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchEngine: MomentikoSearchEngine,
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val recentSearchDao: RecentSearchDao,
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

    val uiState: StateFlow<SearchUiState> = combine(
        queryState,
        filterState,
        searchResults,
        queueExpanded,
        combine(homeStreams, preferencesRepository.settingsFlow) { h, s -> h to s },
    ) { query, filter, res, expanded, (home, settings) ->
        val done = home.jobs.count { it.status == IndexStatus.DONE }
        val waiting = home.jobs.count { it.status == IndexStatus.WAITING || it.status == IndexStatus.PAUSED }
        val preview = home.jobs.filter { it.status != IndexStatus.DONE }.take(3)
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
            jumpBackIn = home.jumpBack,
            recentSearches = home.recents,
            screenRecordingCount = home.screenRecs,
            imageCount = home.images,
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
            searchResults.value = SearchResultBundle(
                isSearching = false,
                results = response.results,
                lockedMatchCount = response.lockedMatchCount,
                usedTypoFallback = response.usedTypoFallback,
                queryDurationMs = response.queryDurationMs,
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
