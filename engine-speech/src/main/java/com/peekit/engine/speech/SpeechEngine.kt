package com.peekit.engine.speech

/**
 * Streaming source of 16 kHz mono PCM float audio samples in [-1f, 1f].
 * Never holds a full recording in memory.
 */
interface PcmSource {
    val sampleRateHz: Int get() = 16_000
    val durationMs: Long

    /**
     * Reads up to [buffer.size] samples starting at the current stream position.
     * Returns the number of samples read, or -1 at end of stream.
     */
    suspend fun read(buffer: FloatArray): Int

    /** Current offset in milliseconds from the beginning of the original video. */
    fun positionMs(): Long

    /** Seeks to the requested offset in milliseconds (for resuming interrupted jobs). */
    suspend fun seekToMs(ms: Long)

    fun close()
}

data class SpeechWord(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

data class SpeechSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val language: String,
    val noSpeechProb: Float = 0f,
    val words: List<SpeechWord> = emptyList(),
)

class ModelUnavailableException(
    val code: String,
    override val message: String,
) : Exception(message)

interface SpeechEngine {
    suspend fun transcribe(
        audio: PcmSource,
        language: String?,
        onSegment: suspend (SpeechSegment) -> Unit,
    )
}
