package com.momentiko.feature.processing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.momentiko.core.data.billing.FreeTierPolicy
import com.momentiko.core.data.db.IndexJobDao
import com.momentiko.core.data.db.JobWithMedia
import com.momentiko.core.data.db.MediaDao
import com.momentiko.core.data.model.IndexStatus
import com.momentiko.core.data.model.MediaType
import com.momentiko.core.data.prefs.UserPreferencesRepository
import com.momentiko.core.media.DeviceHealthMonitor
import com.momentiko.core.media.DeviceHealthSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class QueueTab { WAITING, DONE, FAILED }

data class ProcessingUiState(
    val jobs: List<JobWithMedia> = emptyList(),
    val waitingJobs: List<JobWithMedia> = emptyList(),
    val doneJobs: List<JobWithMedia> = emptyList(),
    val failedJobs: List<JobWithMedia> = emptyList(),
    val activeJob: JobWithMedia? = null,
    val selectedTab: QueueTab = QueueTab.WAITING,
    val isUnlocked: Boolean = false,
    val chargeOnlyVideos: Boolean = true,
    val lockedVideoCount: Int = 0,
    val lockedVideoIds: Set<Long> = emptySet(),
    val freeVideoLimit: Int = FreeTierPolicy.FREE_VIDEO_LIMIT,
    val health: DeviceHealthSnapshot? = null,
    val isStalledHintVisible: Boolean = false,
) {
    val totalActiveOrDone: Int get() = doneJobs.size + waitingJobs.size + failedJobs.size + if (activeJob != null) 1 else 0
    val progressFraction: Float
        get() {
            val total = totalActiveOrDone
            if (total == 0) return 0f
            return (doneJobs.size.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
    val isRunning: Boolean get() = activeJob != null
}

@HiltViewModel
class ProcessingViewModel @Inject constructor(
    private val indexJobDao: IndexJobDao,
    private val mediaDao: MediaDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val scheduler: ProcessingScheduler,
    private val healthMonitor: DeviceHealthMonitor,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(QueueTab.WAITING)

    val uiState: StateFlow<ProcessingUiState> = combine(
        indexJobDao.observeAllWithMedia(),
        mediaDao.observeAllAvailable(),
        preferencesRepository.settingsFlow,
        selectedTab,
    ) { jobs, allMedia, settings, tab ->
        val statusByMedia = jobs.associate { it.mediaId to it.status }
        val window = FreeTierPolicy.evaluateWindow(allMedia, statusByMedia, settings.isUnlockedOffline)

        val active = jobs.firstOrNull { it.status == IndexStatus.RUNNING }
        val waiting = jobs.filter {
            (it.status == IndexStatus.WAITING || it.status == IndexStatus.PAUSED) &&
                it.mediaId !in window.lockedVideoIds
        }
        val done = jobs.filter { it.status == IndexStatus.DONE }
        val failed = jobs.filter { it.status == IndexStatus.FAILED }

        val stalled = active != null && (System.currentTimeMillis() - active.updatedAtMs) > 5L * 60L * 1000L

        ProcessingUiState(
            jobs = jobs,
            waitingJobs = waiting,
            doneJobs = done,
            failedJobs = failed,
            activeJob = active,
            selectedTab = tab,
            isUnlocked = settings.isUnlockedOffline,
            chargeOnlyVideos = false,
            lockedVideoCount = window.lockedVideoIds.size,
            lockedVideoIds = window.lockedVideoIds,
            health = healthMonitor.snapshot(),
            isStalledHintVisible = stalled,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProcessingUiState(health = healthMonitor.snapshot()),
    )

    fun selectTab(tab: QueueTab) {
        selectedTab.value = tab
    }

    fun processNow() {
        scheduler.enqueueDiscoveryAndProcessing(overrideCharging = true, chargeOnlyVideos = false)
    }

    fun pause() {
        scheduler.pauseProcessing()
    }

    fun retryJob(mediaId: Long) {
        viewModelScope.launch {
            indexJobDao.retryJob(mediaId)
            scheduler.enqueueDiscoveryAndProcessing(overrideCharging = true, chargeOnlyVideos = false)
        }
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            uiState.value.failedJobs.forEach { indexJobDao.retryJob(it.mediaId) }
            scheduler.enqueueDiscoveryAndProcessing(overrideCharging = true, chargeOnlyVideos = false)
        }
    }

    fun isMediaLocked(mediaId: Long, type: MediaType): Boolean {
        if (type == MediaType.IMAGE || uiState.value.isUnlocked) return false
        return uiState.value.lockedVideoCount > 0 && uiState.value.waitingJobs.none { it.mediaId == mediaId }
    }
}
