package com.peekit.feature.processing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peekit.core.data.db.IndexCounts
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.JobWithMedia
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.media.MediaStoreScanner
import com.peekit.core.data.model.FolderSummary
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.data.scope.LibraryLoad
import com.peekit.core.data.scope.LibrarySnapshot
import com.peekit.core.data.scope.TimeEstimate
import com.peekit.core.media.DeviceHealthMonitor
import com.peekit.core.media.DeviceHealthSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProcessingUiState(
    val loaded: Boolean = false,
    val counts: IndexCounts = IndexCounts(),
    /** The file being read, then what comes next, then what is ready. Capped at [QUEUE_LIMIT]. */
    val queue: List<JobWithMedia> = emptyList(),
    /** Files that are not in [queue]. */
    val moreCount: Int = 0,
    val failedJobs: List<JobWithMedia> = emptyList(),
    val isRunning: Boolean = false,
    val includeEverything: Boolean = false,
    /** Files on the phone that Peekit has not added. */
    val notAdded: LibraryLoad = LibraryLoad(),
    val everythingEstimate: TimeEstimate? = null,
    val waitingEstimate: TimeEstimate? = null,
    val health: DeviceHealthSnapshot? = null,
    val folders: List<FolderSummary> = emptyList(),
    val selectedFolders: Set<String> = emptySet(),
) {
    val activeId: Long? get() = queue.firstOrNull { it.status == IndexStatus.RUNNING }?.mediaId?.takeIf { isRunning }

    companion object {
        const val QUEUE_LIMIT = 60
    }
}

@HiltViewModel
class ProcessingViewModel @Inject constructor(
    private val indexJobDao: IndexJobDao,
    mediaDao: MediaDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val scheduler: ProcessingScheduler,
    private val healthMonitor: DeviceHealthMonitor,
    private val mediaStoreScanner: MediaStoreScanner,
) : ViewModel() {

    private val folders = MutableStateFlow<List<FolderSummary>>(emptyList())
    private val snapshot = MutableStateFlow<LibrarySnapshot?>(null)

    private val work = combine(
        indexJobDao.observeCounts().calm(),
        indexJobDao.observeQueue(ProcessingUiState.QUEUE_LIMIT).calm(),
        scheduler.isWorking,
    ) { counts, queue, working -> Triple(counts, queue, working) }

    private val outside = combine(
        snapshot,
        mediaDao.observeLocalUris().distinctUntilChanged().calm(),
        preferencesRepository.settingsFlow,
    ) { snap, uris, settings ->
        snap?.notYetAdded(settings.selectedFolders, uris.toHashSet()) ?: LibraryLoad()
    }.distinctUntilChanged()

    private val health = flow {
        while (true) {
            emit(healthMonitor.snapshot())
            delay(10_000L)
        }
    }

    val uiState: StateFlow<ProcessingUiState> = combine(
        combine(work, outside, health) { w, o, h -> Triple(w, o, h) },
        preferencesRepository.settingsFlow,
        preferencesRepository.speedFlow,
        folders,
    ) { (work, outside, health), settings, speed, folderSummaries ->
        val (counts, queue, working) = work
        val running = working && counts.waiting > 0
        val shown = steadyPage(queue, running)
        val waiting = LibraryLoad(counts.waitingPhotos, counts.waitingVideos, counts.waitingVideoMs)
        ProcessingUiState(
            loaded = true,
            counts = counts,
            queue = shown,
            moreCount = (if (running) counts.waiting - shown.count { it.isUnread } else counts.total - shown.size).coerceAtLeast(0),
            failedJobs = queue.filter { it.status == IndexStatus.FAILED },
            isRunning = running,
            includeEverything = settings.includeEverything,
            notAdded = outside,
            everythingEstimate = if (outside.isEmpty) null else TimeEstimate.of(outside, speed),
            waitingEstimate = if (waiting.isEmpty) null else TimeEstimate.of(waiting, speed),
            health = health,
            folders = folderSummaries,
            selectedFolders = settings.selectedFolders,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProcessingUiState(),
    )

    /** Looks at the phone again, for files added while this screen was away. */
    fun refresh() {
        viewModelScope.launch {
            folders.value = mediaStoreScanner.loadFolderSummaries()
            snapshot.value = mediaStoreScanner.loadSnapshot()
        }
    }

    fun processNow() = scheduler.processNow()

    fun pause() = scheduler.pauseProcessing()

    fun setIncludeEverything(everything: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setIncludeEverything(everything)
            scheduler.processNow()
        }
    }

    fun retryJob(mediaId: Long) {
        viewModelScope.launch {
            indexJobDao.retryJob(mediaId)
            scheduler.processNow()
        }
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            indexJobDao.retryAllFailed()
            scheduler.processNow()
        }
    }

    fun toggleFolder(name: String) {
        viewModelScope.launch {
            val state = uiState.value
            val current = state.selectedFolders.ifEmpty { state.folders.map { it.name }.toSet() }
            val next = if (name in current) current - name else current + name
            // No folders at all is stored as "all folders", so the last one has to stay on.
            if (next.isEmpty()) return@launch
            preferencesRepository.setSelectedFolders(next)
            scheduler.processInBackground()
        }
    }

    private var page: List<JobWithMedia> = emptyList()

    /**
     * While files are being read, the pictures stay where they are and get a tick one by one.
     * A new page is shown only when the whole page is done, so nothing jumps around.
     */
    private fun steadyPage(queue: List<JobWithMedia>, running: Boolean): List<JobWithMedia> {
        if (!running) {
            page = emptyList()
            return queue.filter { it.status != IndexStatus.FAILED }
        }
        val latest = queue.associateBy { it.mediaId }
        page = page.map { latest[it.mediaId] ?: it.copy(status = IndexStatus.DONE) }
        if (page.none { it.isUnread }) page = queue.filter { it.isUnread }.take(PAGE_SIZE)
        return page
    }

    private val JobWithMedia.isUnread: Boolean
        get() = status != IndexStatus.DONE && status != IndexStatus.FAILED

    /** The worker saves progress many times a second. The screen needs it about twice a second. */
    private fun <T> Flow<T>.calm(): Flow<T> = conflate().transform {
        emit(it)
        delay(450L)
    }

    private companion object {
        const val PAGE_SIZE = 12
    }
}
