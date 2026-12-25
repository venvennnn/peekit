package com.momentiko.core.data.search

import java.text.Normalizer
import java.util.Locale

/**
 * Normalizes text for indexing and FTS4 search:
 * - case-folds
 * - strips Latin accents/diacritics
 * - transliterates non-Latin scripts (e.g. Devanagari Hindi) into Latin letters so
 *   English-letter queries can find Hindi speech/OCR text
 * - safely escapes all special FTS4 operators so no user input can ever crash a query
 */
object TextNormalizer {

    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}\\s\"]+")
    private val whitespaceRegex = Regex("\\s+")

    /**
     * Lazy Android ICU transliterator lookup so pure-JVM unit tests also run smoothly.
     */
    private val icuTransliterator: Any? by lazy {
        runCatching {
            val clazz = Class.forName("android.icu.text.Transliterator")
            val getInstance = clazz.getMethod("getInstance", String::class.java)
            getInstance.invoke(null, "Any-Latin; Latin-ASCII")
        }.getOrNull()
    }

    private val icuTransliterateMethod by lazy {
        icuTransliterator?.let { instance ->
            runCatching {
                instance.javaClass.getMethod("transliterate", String::class.java)
            }.getOrNull()
        }
    }

    fun normalizeForIndex(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return diacriticsRegex.replace(decomposed, "")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    /**
     * Produces a Latin-letter version of text containing non-Latin scripts (e.g., Devanagari).
     * Uses Android's built-in ICU Transliterator on device, and a lightweight Devanagari fallback
     * table when running pure-JVM unit tests.
     */
    fun toLatinTransliteration(text: String): String {
        if (text.isBlank()) return ""
        val hasNonLatin = text.any { ch -> ch.code > 0x024F && ch.isLetter() }
        if (!hasNonLatin) return normalizeForIndex(text)

        val icuResult = try {
            val instance = icuTransliterator
            val method = icuTransliterateMethod
            if (instance != null && method != null) {
                method.invoke(instance, text) as? String
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }

        val rawLatin = icuResult ?: devanagariFallback(text)
        return normalizeForIndex(rawLatin)
    }

    /**
     * Parses a raw user query into quoted phrases and prefix tokens,
     * and returns a crash-proof SQLite FTS4 MATCH expression.
     */
    fun parseQuery(rawQuery: String): ParsedQuery {
        val cleaned = rawQuery.trim()
        if (cleaned.isBlank()) return ParsedQuery(emptyList(), emptyList(), "")

        val phrases = mutableListOf<String>()
        val phraseRegex = Regex("\"([^\"]+)\"")
        val withoutPhrases = phraseRegex.replace(cleaned) { match ->
            val phrase = sanitizeTokenText(match.groupValues[1])
            if (phrase.isNotBlank()) phrases.add(phrase)
            " "
        }

        val terms = sanitizeTokenText(withoutPhrases)
            .split(whitespaceRegex)
            .filter { it.isNotBlank() }
            .distinct()

        val parts = buildList {
            phrases.forEach { add("\"$it\"") }
            terms.forEach { term ->
                // Safe prefix query for FTS4; avoid single-char wildcards that match too broadly
                if (term.length >= 2) {
                    add("$term*")
                } else {
                    add(term)
                }
            }
        }

        return ParsedQuery(
            phrases = phrases,
            terms = terms,
            ftsMatchExpression = parts.joinToString(" "),
        )
    }

    private fun sanitizeTokenText(input: String): String {
        val normalized = normalizeForIndex(input)
        // Strip SQL/FTS4 syntax chars: * : - ^ ( ) " ' + [ ] { } ~ ? ! / \
        return nonWordRegex.replace(normalized, " ")
            .replace("\"", " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    /**
     * Simple phonetic Devanagari -> Latin fallback used only when Android ICU isn't present
     * (such as local JVM unit tests).
     */
    private fun devanagariFallback(input: String): String {
        val map = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
            'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
            'क' to "ka", 'ख' to "kha", 'ग' to "ga", 'घ' to "gha", 'ङ' to "ng",
            'च' to "cha", 'छ' to "chha", 'ज' to "ja", 'झ' to "jha", 'ञ' to "ny",
            'ट' to "ta", 'ठ' to "tha", 'ड' to "da", 'ढ' to "dha", 'ण' to "na",
            'त' to "ta", 'थ' to "tha", 'द' to "da", 'ध' to "dha", 'न' to "na",
            'प' to "pa", 'फ' to "pha", 'ब' to "ba", 'भ' to "bha", 'म' to "ma",
            'य' to "ya", 'र' to "ra", 'ल' to "la", 'व' to "va",
            'श' to "sha", 'ष' to "sha", 'स' to "sa", 'ह' to "ha",
            'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
            '्' to "", 'ं' to "n", 'ँ' to "n", 'ः' to "h",
        )
        val sb = StringBuilder(input.length * 2)
        for (i in input.indices) {
            val ch = input[i]
            val mapped = map[ch]
            if (mapped != null) {
                // If followed by virama or matra, drop inherent 'a' from consonant
                val next = input.getOrNull(i + 1)
                val isMatraNext = next != null && next in listOf('ा', 'ि', 'ी', 'ु', 'ू', 'े', 'ै', 'ो', 'ौ', '्')
                if (isMatraNext && mapped.length >= 2 && mapped.endsWith('a')) {
                    sb.append(mapped.dropLast(1))
                } else {
                    sb.append(mapped)
                }
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Damerau-Levenshtein-lite edit distance (max 1-2 edits) for light typo tolerance fallback.
     */
    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost,
                )
            }
            for (j in prev.indices) prev[j] = curr[j]
        }
        return prev[b.length]
    }
}

data class ParsedQuery(
    val phrases: List<String>,
    val terms: List<String>,
    val ftsMatchExpression: String,
) {
    val isEmpty: Boolean get() = phrases.isEmpty() && terms.isEmpty()
}
