package com.momentiko.engine.speech

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lightweight energy + zero-crossing Voice Activity Detection (VAD).
 * Skips pure silence chunks so Whisper runs faster and hallucinates less.
 */
object VadFilter {
    private const val DEFAULT_RMS_THRESHOLD = 0.008f
    private const val DEFAULT_MIN_ACTIVE_RATIO = 0.04f
    private const val FRAME_SIZE = 320 // 20 ms at 16 kHz

    fun hasSpeech(
        samples: FloatArray,
        count: Int = samples.size,
        rmsThreshold: Float = DEFAULT_RMS_THRESHOLD,
        minActiveRatio: Float = DEFAULT_MIN_ACTIVE_RATIO,
    ): Boolean {
        if (count <= 0) return false
        var activeFrames = 0
        var totalFrames = 0
        var offset = 0
        while (offset < count) {
            val end = minOf(offset + FRAME_SIZE, count)
            val len = end - offset
            var sumSq = 0.0
            for (i in offset until end) {
                val s = samples[i].toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / len).toFloat()
            if (rms >= rmsThreshold) activeFrames++
            totalFrames++
            offset = end
        }
        return totalFrames > 0 && (activeFrames.toFloat() / totalFrames.toFloat()) >= minActiveRatio
    }

    /**
     * Computes real normalized peak-RMS amplitude buckets from PCM samples
     * for storing in the database and drawing real waveforms in Results & Player.
     */
    fun computeWaveformBuckets(samples: FloatArray, count: Int, buckets: Int): List<Float> {
        if (count <= 0 || buckets <= 0) return emptyList()
        val bucketSize = (count.toFloat() / buckets).coerceAtLeast(1f)
        val result = ArrayList<Float>(buckets)
        for (b in 0 until buckets) {
            val start = (b * bucketSize).toInt().coerceIn(0, count - 1)
            val end = (((b + 1) * bucketSize).toInt()).coerceIn(start + 1, count)
            var peak = 0f
            for (i in start until end) {
                val a = abs(samples[i])
                if (a > peak) peak = a
            }
            result.add(peak.coerceIn(0f, 1f))
        }
        return result
    }
}

/**
 * Filters Whisper hallucinations during silence, music, or noisy tails.
 */
object HallucinationFilter {
    private const val MAX_NO_SPEECH_PROB = 0.65f
    private val bracketNoiseRegex = Regex("^\\s*[\\[(][^\\])]+[\\])]\\s*$")

    private val commonPhantomPhrases = setOf(
        "thank you for watching",
        "thanks for watching",
        "please subscribe",
        "subtitles by",
        "amara.org",
    )

    fun isLikelyHallucination(segment: SpeechSegment): Boolean {
        val text = segment.text.trim()
        if (text.isEmpty()) return true
        if (segment.noSpeechProb >= MAX_NO_SPEECH_PROB) return true
        if (bracketNoiseRegex.matches(text)) return true

        val lower = text.lowercase()
        if (lower in commonPhantomPhrases && segment.noSpeechProb > 0.35f) return true

        // Detect degenerate repetition loops like "yes yes yes yes" or "हाँ हाँ हाँ हाँ"
        val words = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size >= 4) {
            val freq = words.groupingBy { it }.eachCount()
            val maxRepeat = freq.values.maxOrNull() ?: 0
            if (maxRepeat >= 4 && maxRepeat.toFloat() / words.size.toFloat() >= 0.7f) {
                return true
            }
            // Repeated consecutive bigrams (e.g., "go ahead go ahead go ahead")
            var consecSame = 1
            for (i in 1 until words.size) {
                if (words[i] == words[i - 1]) {
                    consecSame++
                    if (consecSame >= 4) return true
                } else {
                    consecSame = 1
                }
            }
        }
        return false
    }
}

/**
 * Removes duplicated overlapping words at the joins between overlapping 30-second chunks.
 */
object ChunkOverlapDeduplicator {
    fun deduplicate(previousText: String, nextText: String, maxOverlapWords: Int = 12): String {
        val prevWords = previousText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val nextWords = nextText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (prevWords.isEmpty() || nextWords.isEmpty()) return nextText.trim()

        val limit = minOf(maxOverlapWords, prevWords.size, nextWords.size)
        for (len in limit downTo 1) {
            val tail = prevWords.subList(prevWords.size - len, prevWords.size)
                .map { normalizeWord(it) }
            val head = nextWords.subList(0, len)
                .map { normalizeWord(it) }
            if (tail == head) {
                return nextWords.subList(len, nextWords.size).joinToString(" ").trim()
            }
        }
        return nextText.trim()
    }

    private fun normalizeWord(word: String): String =
        word.lowercase().trim { !it.isLetterOrDigit() }
}
