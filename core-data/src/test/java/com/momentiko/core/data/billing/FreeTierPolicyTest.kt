package com.momentiko.core.data.billing

import com.google.common.truth.Truth.assertThat
import com.momentiko.core.data.db.MediaItemEntity
import com.momentiko.core.data.model.IndexStatus
import com.momentiko.core.data.model.MediaSource
import com.momentiko.core.data.model.MediaType
import org.junit.Test

class FreeTierPolicyTest {

    private fun video(id: Long, dateAddedSec: Long, available: Boolean = true) = MediaItemEntity(
        id = id,
        mediaStoreId = id,
        volume = "external_primary",
        contentUri = "content://video/$id",
        name = "sample_video_$id.mp4",
        nameNormalized = "sample video $id mp4",
        folder = "Camera",
        type = MediaType.VIDEO,
        durationMs = 60_000L,
        sizeBytes = 1024L,
        dateAddedSec = dateAddedSec,
        dateModifiedSec = dateAddedSec,
        source = MediaSource.LOCAL,
        available = available,
    )

    private fun image(id: Long, dateAddedSec: Long) = video(id, dateAddedSec).copy(
        contentUri = "content://image/$id",
        name = "sample_image_$id.jpg",
        type = MediaType.IMAGE,
        durationMs = 0L,
    )

    @Test
    fun `free tier keeps 20 latest videos and locks older ones`() {
        val videos = (1L..25L).map { video(it, dateAddedSec = it * 100L) }
        val result = FreeTierPolicy.evaluateWindow(videos, emptyMap(), isUnlocked = false)

        assertThat(result.activeFreeVideoCount).isEqualTo(FreeTierPolicy.FREE_VIDEO_LIMIT)
        assertThat(result.lockedVideoIds).containsExactly(1L, 2L, 3L, 4L, 5L)
        assertThat(result.unlockedMediaIds).containsAtLeast(6L, 25L)
    }

    @Test
    fun `new video arriving shifts window and locks oldest free video`() {
        val initial = (1L..20L).map { video(it, dateAddedSec = it * 100L) }
        val first = FreeTierPolicy.evaluateWindow(initial, emptyMap(), isUnlocked = false)
        assertThat(first.lockedVideoIds).isEmpty()

        val withNew = initial + video(21L, dateAddedSec = 2100L)
        val second = FreeTierPolicy.evaluateWindow(withNew, emptyMap(), isUnlocked = false)
        assertThat(second.lockedVideoIds).containsExactly(1L)
        assertThat(second.unlockedMediaIds).contains(21L)
    }

    @Test
    fun `failed and deleted videos do not occupy free slots`() {
        val videos = (1L..22L).map {
            video(it, dateAddedSec = it * 100L, available = it != 19L)
        }
        val statuses = mapOf(20L to IndexStatus.FAILED)

        val result = FreeTierPolicy.evaluateWindow(videos, statuses, isUnlocked = false)
        assertThat(result.activeFreeVideoCount).isEqualTo(20)
        // Video 20 failed and video 19 is unavailable/deleted, so 1 and 2 enter the free window!
        assertThat(result.lockedVideoIds).isEmpty()
        assertThat(result.unlockedMediaIds).containsAtLeast(1L, 2L, 22L)
    }

    @Test
    fun `images never lock regardless of count or age`() {
        val items = (1L..30L).map { video(it, it * 100L) } +
            (101L..150L).map { image(it, it) }

        val result = FreeTierPolicy.evaluateWindow(items, emptyMap(), isUnlocked = false)
        (101L..150L).forEach { imgId ->
            assertThat(result.unlockedMediaIds).contains(imgId)
            assertThat(result.lockedVideoIds).doesNotContain(imgId)
        }
    }

    @Test
    fun `unlocking removes all video locks immediately`() {
        val videos = (1L..35L).map { video(it, it * 100L) }
        val result = FreeTierPolicy.evaluateWindow(videos, emptyMap(), isUnlocked = true)
        assertThat(result.lockedVideoIds).isEmpty()
        assertThat(result.unlockedMediaIds).hasSize(35)
    }
}
