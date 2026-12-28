package com.peekit.engine.speech

import com.peekit.core.data.model.SpeechModelOption
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.data.util.PrivacyLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Production SpeechEngine backed by whisper.cpp via NDK.
 * Streams 30-second chunks with 2-second overlap from [PcmSource].
 * Never fabricates transcripts when the native library or model binary is missing.
 */
@Singleton
class WhisperSpeechEngine @Inject constructor(
    private val modelManager: WhisperModelManager,
    private val preferencesRepository: UserPreferencesRepository,
) : SpeechEngine {

    override suspend fun transcribe(
        audio: PcmSource,
        language: String?,
        onSegment: suspend (SpeechSegment) -> Unit,
    ) {
        val settings = preferencesRepository.settingsFlow.first()
        transcribeWithModel(
            audio = audio,
            language = language ?: settings.preferredLanguage,
            modelOption = settings.speechModel,
            onSegment = onSegment,
        )
    }

    private var cachedModelPath: String? = null
    private var cachedHandle: Long = 0L

    private fun getOrLoadHandle(modelPath: String): Long {
        if (cachedHandle != 0L && cachedModelPath == modelPath) {
            return cachedHandle
        }
        if (cachedHandle != 0L) {
            WhisperCppBridge.freeContext(cachedHandle)
            cachedHandle = 0L
            cachedModelPath = null
        }
        val handle = WhisperCppBridge.initContext(modelPath)
        if (handle != 0L) {
            cachedHandle = handle
            cachedModelPath = modelPath
        }
        return handle
    }

    suspend fun transcribeWithModel(
        audio: PcmSource,
        language: String?,
        modelOption: SpeechModelOption,
        onSegment: suspend (SpeechSegment) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val status = modelManager.status(modelOption)
        if (!status.nativeReady) {
            throw ModelUnavailableException(
                code = "NATIVE_ENGINE_MISSING",
                message = "Speech engine native library (whisper.cpp) is not bundled in this build.",
            )
        }
        if (!status.isPresent) {
            throw ModelUnavailableException(
                code = "MODEL_FILE_MISSING",
                message = "${modelOption.displayName} (${modelOption.fileName}) is not installed on this phone yet.",
            )
        }

        val handle = getOrLoadHandle(status.file.absolutePath)
        if (handle == 0L) {
            throw ModelUnavailableException(
                code = "MODEL_LOAD_FAILED",
                message = "Could not load ${modelOption.displayName}. The model file may be corrupted or too large for available memory.",
            )
        }

        val threads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(4, 6)
        val chunkSamples = CHUNK_SECONDS * audio.sampleRateHz
        val overlapSamples = OVERLAP_SECONDS * audio.sampleRateHz
        val readBuf = FloatArray(chunkSamples)
        var tailOverlap = FloatArray(0)
        var lastEmittedText = ""

        while (true) {
            coroutineContext.ensureActive()
            val chunkStartMs = (audio.positionMs() - (tailOverlap.size * 1000L / audio.sampleRateHz))
                .coerceAtLeast(0L)
            val readCount = audio.read(readBuf)
            if (readCount <= 0) break

            val combined = if (tailOverlap.isEmpty()) {
                readBuf.copyOf(readCount)
            } else {
                FloatArray(tailOverlap.size + readCount).also { dst ->
                    System.arraycopy(tailOverlap, 0, dst, 0, tailOverlap.size)
                    System.arraycopy(readBuf, 0, dst, tailOverlap.size, readCount)
                }
            }

            // Prepare overlap tail for next chunk join
            tailOverlap = if (readCount > overlapSamples) {
                readBuf.copyOfRange(readCount - overlapSamples, readCount)
            } else {
                readBuf.copyOf(readCount)
            }

            // Skip silent chunks quickly via VAD
            if (!VadFilter.hasSpeech(combined)) {
                continue
            }

            val rawSegments = WhisperCppBridge.transcribeChunk(
                handle = handle,
                pcmData = combined,
                language = language,
                numThreads = threads,
            )

            for (seg in rawSegments) {
                coroutineContext.ensureActive()
                if (HallucinationFilter.isLikelyHallucination(seg)) {
                    PrivacyLogger.e("Speech left out", "UNSURE_${(seg.noSpeechProb * 100).toInt()}")
                    continue
                }
                val dedupedText = ChunkOverlapDeduplicator.deduplicate(lastEmittedText, seg.text)
                if (dedupedText.isBlank()) continue
                lastEmittedText = dedupedText
                onSegment(
                    seg.copy(
                        startMs = chunkStartMs + seg.startMs,
                        endMs = chunkStartMs + seg.endMs,
                        text = dedupedText,
                    )
                )
            }
        }
    }

    companion object {
        const val CHUNK_SECONDS = 30
        const val OVERLAP_SECONDS = 2
    }
}
