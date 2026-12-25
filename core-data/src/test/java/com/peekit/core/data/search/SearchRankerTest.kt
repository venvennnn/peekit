package com.peekit.core.data.search

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchRankerTest {

    @Test
    fun `exact quoted phrase ranks above more matches`() {
        val phrase = SearchRanker.score(
            exactQuotedPhrase = true,
            exactQueryString = false,
            momentCount = 1,
            dateAddedSec = 10L,
        )
        val many = SearchRanker.score(
            exactQuotedPhrase = false,
            exactQueryString = false,
            momentCount = 8,
            dateAddedSec = 9_000L,
        )
        assertThat(phrase).isGreaterThan(many)
    }

    @Test
    fun `more matches rank above a newer file with fewer matches`() {
        val more = SearchRanker.score(false, true, momentCount = 4, dateAddedSec = 100L)
        val newer = SearchRanker.score(false, true, momentCount = 1, dateAddedSec = 9_000L)
        assertThat(more).isGreaterThan(newer)
    }

    @Test
    fun `newer files win when phrase and match counts are equal`() {
        val older = SearchRanker.score(false, false, momentCount = 2, dateAddedSec = 100L)
        val newer = SearchRanker.score(false, false, momentCount = 2, dateAddedSec = 200L)
        assertThat(newer).isGreaterThan(older)
        assertThat(
            SearchRanker.compare(older, 2, 100L, newer, 2, 200L),
        ).isGreaterThan(0)
    }
}
