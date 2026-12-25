package com.peekit.core.data.search

/**
 * Ranking rules from section 9: exact phrases first, then more matches, then newer files.
 */
object SearchRanker {
    fun score(
        exactQuotedPhrase: Boolean,
        exactQueryString: Boolean,
        momentCount: Int,
        dateAddedSec: Long,
    ): Double {
        val phraseBonus = when {
            exactQuotedPhrase -> 1000.0
            exactQueryString -> 250.0
            else -> 0.0
        }
        return phraseBonus + (momentCount * 12.0) + (dateAddedSec / 1e10)
    }

    fun compare(
        leftScore: Double,
        leftMoments: Int,
        leftDateAddedSec: Long,
        rightScore: Double,
        rightMoments: Int,
        rightDateAddedSec: Long,
    ): Int {
        val byScore = rightScore.compareTo(leftScore)
        if (byScore != 0) return byScore
        val byMoments = rightMoments.compareTo(leftMoments)
        if (byMoments != 0) return byMoments
        return rightDateAddedSec.compareTo(leftDateAddedSec)
    }
}
