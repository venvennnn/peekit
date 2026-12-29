package com.peekit.core.data.scope

import com.google.common.truth.Truth.assertThat
import com.peekit.core.data.model.MediaType
import org.junit.Test

class LibraryScopeTest {
    private val minute = 60_000L

    private fun rows(photos: Int, videos: Int, folder: String = "Camera") =
        List(photos) { LibraryRow("p/$folder/$it", MediaType.IMAGE, folder, 0L) } +
            List(videos) { LibraryRow("v/$folder/$it", MediaType.VIDEO, folder, minute) }

    @Test
    fun startsWithLatest250PhotosAnd50Videos() {
        val load = LibrarySnapshot(rows(900, 120)).load(emptySet(), everything = false)
        assertThat(load).isEqualTo(LibraryLoad(250, 50, 50 * minute))
    }

    @Test
    fun everythingHasNoLimit() {
        val load = LibrarySnapshot(rows(900, 120)).load(emptySet(), everything = true)
        assertThat(load).isEqualTo(LibraryLoad(900, 120, 120 * minute))
    }

    @Test
    fun picksTheNewestOnes() {
        val picked = LibraryScope.pick((1..400).toList(), MediaType.VIDEO, everything = false)
        assertThat(picked).isEqualTo((1..50).toList())
    }

    @Test
    fun onlyChosenFoldersCount() {
        val snapshot = LibrarySnapshot(rows(10, 2) + rows(5, 1, "WhatsApp"))
        assertThat(snapshot.load(setOf("WhatsApp"), true)).isEqualTo(LibraryLoad(5, 1, minute))
    }

    @Test
    fun notYetAddedLeavesOutWhatPeekitHas() {
        val all = rows(300, 60)
        val known = LibraryScope.pick(all.filter { it.type == MediaType.IMAGE }, MediaType.IMAGE, false).map { it.uri }
        val left = LibrarySnapshot(all).notYetAdded(emptySet(), known.toSet())
        assertThat(left).isEqualTo(LibraryLoad(50, 60, 60 * minute))
    }

    @Test
    fun firstGuessIsAWideRangeAndSaysSo() {
        val e = TimeEstimate.of(LibraryLoad(250, 50, 50 * minute), ProcessingSpeed())
        assertThat(e.measured).isFalse()
        assertThat(e.lowMs).isLessThan(e.highMs)
        assertThat(e.label()).isEqualTo("15 to 65 minutes")
    }

    @Test
    fun measuredSpeedIsUsed() {
        val e = TimeEstimate.of(LibraryLoad(1000, 0, 0L), ProcessingSpeed(photoMs = 600f))
        assertThat(e.measured).isTrue()
        assertThat(e.label()).isEqualTo("8 to 15 minutes")
    }

    @Test
    fun labelsReadNaturally() {
        assertThat(TimeEstimate(1_000, 30_000, true).label()).isEqualTo("less than a minute")
        assertThat(TimeEstimate(50_000, 60_000, true).label()).isEqualTo("about 1 minute")
        assertThat(TimeEstimate(3 * 60 * minute, 7 * 60 * minute, true).label()).isEqualTo("3 to 7 hours")
        assertThat(TimeEstimate(30 * 60 * minute, 80 * 60 * minute, true).label()).isEqualTo("1 to 4 days")
        assertThat(TimeEstimate(0, 100 * minute, true).label()).isEqualTo("1 to 2 hours")
    }

    @Test
    fun `newest means taken last, not copied last`() {
        val copiedToday = 1_800_000_000L
        assertThat(LibraryScope.newness(1_600_000_000_000L, copiedToday, copiedToday)).isEqualTo(1_600_000_000L)
        // No date taken: when the file was made.
        assertThat(LibraryScope.newness(0L, copiedToday, 1_700_000_000L)).isEqualTo(1_700_000_000L)
        // A camera clock in the future is not believed.
        assertThat(LibraryScope.newness(1_900_000_000_000L, copiedToday, 1_950_000_000L)).isEqualTo(copiedToday)
    }
}
