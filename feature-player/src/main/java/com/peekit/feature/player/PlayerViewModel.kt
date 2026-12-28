package com.peekit.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.ScreenTextEntity
import com.peekit.core.data.db.SpeechSegmentDao
import com.peekit.core.data.db.SpeechSegmentEntity
import com.peekit.core.data.db.SpeechWordEntity
import com.peekit.core.media.ClipExporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class PlayerTab { SPOKEN, ON_SCREEN }

data class PlayerUiState(
    val loading: Boolean = true,
    val media: MediaItemEntity? = null,
    val missingFile: Boolean = false,
    val speechSegments: List<SpeechSegmentEntity> = emptyList(),
    val speechWords: List<SpeechWordEntity> = emptyList(),
    val screenTexts: List<ScreenTextEntity> = emptyList(),
    val waveformLevels: List<Float> = emptyList(),
    val selectedTab: PlayerTab = PlayerTab.SPOKEN,
    val query: String = "",
    val matchTimestampsMs: List<Long> = emptyList(),
    val activeMatchIndex: Int = 0,
    val isExportingClip: Boolean = false,
    val actionNotice: String? = null,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val mediaDao: MediaDao,
    private val speechSegmentDao: SpeechSegmentDao,
    private val screenTextDao: ScreenTextDao,
    private val clipExporter: ClipExporter,
) : ViewModel() {

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    fun load(mediaId: Long, initialQuery: String) {
        viewModelScope.launch {
            val media = mediaDao.findById(mediaId)
            if (media == null) {
                _state.update { it.copy(loading = false, missingFile = true) }
                return@launch
            }
            mediaDao.markOpened(mediaId, System.currentTimeMillis())

            val speech = speechSegmentDao.getForMedia(mediaId)
            val words = speechSegmentDao.getWordsForMedia(mediaId)
            val ocr = screenTextDao.getForMedia(mediaId)
            val levels = if (media.waveformLevels.isBlank()) {
                emptyList()
            } else {
                media.waveformLevels.split(',').mapNotNull { it.toFloatOrNull() }
            }

            val needle = initialQuery.trim().lowercase().replace("\"", "")
            val matches = if (needle.isNotBlank()) {
                val sMatches = speech.filter { it.text.lowercase().contains(needle) || it.latinText.lowercase().contains(needle) }.map { it.startMs }
                val oMatches = ocr.filter { it.text.lowercase().contains(needle) || it.latinText.lowercase().contains(needle) }.map { it.startMs }
                (sMatches + oMatches).distinct().sorted()
            } else {
                emptyList()
            }

            val defaultTab = if (speech.isEmpty() && ocr.isNotEmpty()) PlayerTab.ON_SCREEN else PlayerTab.SPOKEN

            _state.update {
                it.copy(
                    loading = false,
                    media = media,
                    speechSegments = speech,
                    speechWords = words,
                    screenTexts = ocr,
                    waveformLevels = levels,
                    selectedTab = defaultTab,
                    query = needle,
                    matchTimestampsMs = matches,
                    activeMatchIndex = 0,
                )
            }
        }
    }

    fun selectTab(tab: PlayerTab) {
        _state.update { it.copy(selectedTab = tab) }
    }

    fun prevMatch(): Long? {
        val list = _state.value.matchTimestampsMs
        if (list.isEmpty()) return null
        val nextIdx = (_state.value.activeMatchIndex - 1 + list.size) % list.size
        _state.update { it.copy(activeMatchIndex = nextIdx) }
        return list[nextIdx]
    }

    fun nextMatch(): Long? {
        val list = _state.value.matchTimestampsMs
        if (list.isEmpty()) return null
        val nextIdx = (_state.value.activeMatchIndex + 1) % list.size
        _state.update { it.copy(activeMatchIndex = nextIdx) }
        return list[nextIdx]
    }

    fun shareClipAround(positionMs: Long, onReady: (File) -> Unit) {
        val media = _state.value.media ?: return
        if (_state.value.isExportingClip) return
        viewModelScope.launch {
            _state.update { it.copy(isExportingClip = true, actionNotice = "Preparing 15-second clip...") }
            try {
                val file = clipExporter.exportAroundMatch(
                    sourceUri = Uri.parse(media.contentUri),
                    centerMs = positionMs,
                    durationMs = media.durationMs,
                )
                _state.update { it.copy(isExportingClip = false, actionNotice = null) }
                onReady(file)
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isExportingClip = false,
                        actionNotice = "Could not create clip: ${t.message ?: "unsupported format"}",
                    )
                }
            }
        }
    }

    fun setNotice(message: String?) {
        _state.update { it.copy(actionNotice = message) }
    }
}
