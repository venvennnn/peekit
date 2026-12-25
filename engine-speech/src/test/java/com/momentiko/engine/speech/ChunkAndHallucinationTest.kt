package com.momentiko.engine.speech

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sin

class ChunkAndHallucinationTest {

    @Test
    fun `deduplicator removes overlapping words at chunk join`() {
        val prev = "The landlord confirmed the security deposit will be returned"
        val next = "security deposit will be returned within fifteen days"
        val merged = ChunkOverlapDeduplicator.deduplicate(prev, next)
        assertThat(merged).isEqualTo("within fifteen days")
    }

    @Test
    fun `deduplicator leaves non overlapping chunks unchanged`() {
        val prev = "We walked through the kitchen"
        val next = "and then checked the balcony"
        assertThat(ChunkOverlapDeduplicator.deduplicate(prev, next)).isEqualTo(next)
    }

    @Test
    fun `hallucination filter drops high no speech probability and repetition loops`() {
        assertThat(
            HallucinationFilter.isLikelyHallucination(
                SpeechSegment(0, 1000, "hello world", "en", noSpeechProb = 0.8f)
            )
        ).isTrue()

        assertThat(
            HallucinationFilter.isLikelyHallucination(
                SpeechSegment(0, 2000, "yes yes yes yes yes", "en", noSpeechProb = 0.1f)
            )
        ).isTrue()

        assertThat(
            HallucinationFilter.isLikelyHallucination(
                SpeechSegment(0, 2000, "[MUSIC]", "en", noSpeechProb = 0.1f)
            )
        ).isTrue()

        assertThat(
            HallucinationFilter.isLikelyHallucination(
                SpeechSegment(0, 2000, "The deposit is twenty thousand rupees", "en", noSpeechProb = 0.12f)
            )
        ).isFalse()
    }

    @Test
    fun `vad skips silence and detects speech-like tone`() {
        val silence = FloatArray(16_000) { 0f }
        assertThat(VadFilter.hasSpeech(silence)).isFalse()

        val tone = FloatArray(16_000) { i ->
            (0.2 * sin(2.0 * Math.PI * 440.0 * i / 16_000.0)).toFloat()
        }
        assertThat(VadFilter.hasSpeech(tone)).isTrue()
    }
}
