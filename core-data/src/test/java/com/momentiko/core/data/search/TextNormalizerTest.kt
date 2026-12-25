package com.momentiko.core.data.search

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun `normalize strips accents and folds case`() {
        assertThat(TextNormalizer.normalizeForIndex("Café   RÉSUMÉ")).isEqualTo("cafe resume")
    }

    @Test
    fun `parseQuery handles exact phrases and prefix terms`() {
        val parsed = TextNormalizer.parseQuery("\"security deposit\" rent ag")
        assertThat(parsed.phrases).containsExactly("security deposit")
        assertThat(parsed.terms).containsExactly("rent", "ag")
        assertThat(parsed.ftsMatchExpression).isEqualTo("\"security deposit\" rent* ag*")
    }

    @Test
    fun `parseQuery safely escapes special FTS characters`() {
        val evilQueries = listOf(
            "\"unclosed quote",
            "foo*bar:baz^2 (OR) NOT -x",
            "'; DROP TABLE media_items; --",
            "*** ??? /// \\\\",
            "   ",
        )
        evilQueries.forEach { q ->
            val parsed = TextNormalizer.parseQuery(q)
            assertThat(parsed.ftsMatchExpression).doesNotContain("'")
            assertThat(parsed.ftsMatchExpression).doesNotContain(";")
            assertThat(parsed.ftsMatchExpression).doesNotContain("(")
            assertThat(parsed.ftsMatchExpression).doesNotContain(")")
        }
    }

    @Test
    fun `devanagari transliteration produces searchable latin text`() {
        val latin = TextNormalizer.toLatinTransliteration("किराया जमा")
        assertThat(latin).isNotEmpty()
        assertThat(latin).contains("kira")
        assertThat(latin).contains("jama")
    }

    @Test
    fun `edit distance handles light typos`() {
        assertThat(TextNormalizer.editDistance("deposit", "depost")).isEqualTo(1)
        assertThat(TextNormalizer.editDistance("deposit", "diposit")).isEqualTo(1)
        assertThat(TextNormalizer.editDistance("deposit", "kitchen")).isGreaterThan(3)
    }
}
