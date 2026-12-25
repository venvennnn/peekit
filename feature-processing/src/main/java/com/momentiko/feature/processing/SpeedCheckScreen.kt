package com.momentiko.feature.processing

import android.content.Context
import android.net.Uri
import android.os.Debug
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.momentiko.core.data.model.SpeechModelOption
import com.momentiko.core.media.DeviceHealthMonitor
import com.momentiko.core.media.MediaExtractorPcmSource
import com.momentiko.core.ui.components.MomentikoPrimaryButton
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoRadius
import com.momentiko.engine.speech.WhisperSpeechEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ModelBenchmarkResult(
    val model: SpeechModelOption,
    val elapsedMs: Long,
    val peakPssMb: Long,
    val batteryDeltaPercent: Int,
    val thermalLabel: String,
    val transcript: String,
    val errorMessage: String? = null,
)

data class SpeedCheckUiState(
    val running: Boolean = false,
    val selectedUri: String? = null,
    val statusText: String = "Pick a video on this phone to measure both Whisper models (tiny & base).",
    val results: List<ModelBenchmarkResult> = emptyList(),
)

@HiltViewModel
class SpeedCheckViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val speechEngine: WhisperSpeechEngine,
    private val healthMonitor: DeviceHealthMonitor,
) : ViewModel() {

    private val _state = MutableStateFlow(SpeedCheckUiState())
    val state: StateFlow<SpeedCheckUiState> = _state

    fun runBenchmark(uri: Uri) {
        if (_state.value.running) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    running = true,
                    selectedUri = uri.toString(),
                    results = emptyList(),
                    statusText = "Running speech benchmark on device...",
                )
            }

            val measured = mutableListOf<ModelBenchmarkResult>()
            for (model in listOf(SpeechModelOption.TINY, SpeechModelOption.BASE)) {
                _state.update { it.copy(statusText = "Testing ${model.displayName}...") }
                val beforeHealth = healthMonitor.snapshot()
                val startMs = System.currentTimeMillis()
                val sb = StringBuilder()
                var err: String? = null

                val pcm = MediaExtractorPcmSource(context, uri, durationMs = 0L)
                val opened = pcm.open()
                if (!opened) {
                    err = "No readable audio track found in the selected video."
                } else {
                    try {
                        speechEngine.transcribeWithModel(pcm, "auto", model) { seg ->
                            sb.append(seg.text).append(' ')
                        }
                    } catch (t: Throwable) {
                        err = t.message ?: "Model run failed."
                    } finally {
                        pcm.close()
                    }
                }

                val elapsed = System.currentTimeMillis() - startMs
                val afterHealth = healthMonitor.snapshot()
                val pssMb = Debug.getPss() / 1024L
                measured.add(
                    ModelBenchmarkResult(
                        model = model,
                        elapsedMs = elapsed,
                        peakPssMb = pssMb,
                        batteryDeltaPercent = afterHealth.batteryPercent - beforeHealth.batteryPercent,
                        thermalLabel = afterHealth.thermalLabel(),
                        transcript = sb.toString().trim(),
                        errorMessage = err,
                    )
                )
            }

            _state.update {
                it.copy(
                    running = false,
                    results = measured,
                    statusText = "Finished real-device run.",
                )
            }
        }
    }
}

/**
 * Debug-only Speed Check screen (Section 13).
 * Never ships in release navigation.
 */
@Composable
fun SpeedCheckScreen(
    onBack: () -> Unit,
    viewModel: SpeedCheckViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.runBenchmark(uri)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MomentikoColors.Ground),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = MomentikoColors.Ink)
                }
                Text(
                    text = "Speed check (Debug)",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MomentikoColors.Ink,
                )
            }
        }
        item {
            Text(
                text = state.statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MomentikoColors.MutedText,
            )
        }
        item {
            MomentikoPrimaryButton(
                text = if (state.running) "Running..." else "Pick video & run both models",
                onClick = { picker.launch("video/*") },
                enabled = !state.running,
                leadingIcon = Icons.Outlined.Speed,
            )
        }
        items(state.results.size) { idx ->
            val r = state.results[idx]
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MomentikoColors.SurfaceWhite,
                shape = RoundedCornerShape(MomentikoRadius.Card),
                border = BorderStroke(1.dp, MomentikoColors.CardBorder),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(r.model.displayName, style = MaterialTheme.typography.titleLarge, color = MomentikoColors.Ink)
                    Text(
                        text = "Time: ${r.elapsedMs} ms · PSS: ${r.peakPssMb} MB · Battery: ${r.batteryDeltaPercent}% · Thermal: ${r.thermalLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MomentikoColors.MutedText,
                    )
                    if (r.errorMessage != null) {
                        Text(r.errorMessage, style = MaterialTheme.typography.bodyMedium, color = MomentikoColors.ErrorRed)
                    } else {
                        Text(
                            text = r.transcript.ifBlank { "(No speech detected)" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MomentikoColors.Ink,
                        )
                    }
                }
            }
        }
    }
}
