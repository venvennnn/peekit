package com.momentiko.core.data.billing

import com.momentiko.core.data.db.MediaItemEntity
import com.momentiko.core.data.model.IndexStatus
import com.momentiko.core.data.model.MediaType

/**
 * Single source of truth for the free-tier video window rule (Section 12).
 *
 * Rules:
 * - Free tier includes unlimited images + the [FREE_VIDEO_LIMIT] latest videos.
 * - "Latest" is a moving window ordered by dateAddedSec descending (tie-break dateModifiedSec).
 * - Failed or unavailable/deleted videos do NOT occupy a slot; the next newest video takes the slot.
 * - Unlocked state removes the limit permanently.
 */
object FreeTierPolicy {
    /** Single constant defining the free video limit. */
    const val FREE_VIDEO_LIMIT: Int = 20

    /** One-time non-consumable Play Billing product ID. */
    const val UNLOCK_PRODUCT_ID: String = "unlock_unlimited"

    data class WindowResult(
        val unlockedMediaIds: Set<Long>,
        val lockedVideoIds: Set<Long>,
        val activeFreeVideoCount: Int,
    )

    fun evaluateWindow(
        items: List<MediaItemEntity>,
        jobStatusesByMediaId: Map<Long, IndexStatus>,
        isUnlocked: Boolean,
    ): WindowResult {
        val available = items.filter { it.available }
        if (isUnlocked) {
            return WindowResult(
                unlockedMediaIds = available.map { it.id }.toSet(),
                lockedVideoIds = emptySet(),
                activeFreeVideoCount = available.count { it.type == MediaType.VIDEO },
            )
        }

        val unlockedIds = mutableSetOf<Long>()
        val lockedIds = mutableSetOf<Long>()

        // Images never lock and never occupy a video slot.
        available
            .filter { it.type == MediaType.IMAGE }
            .forEach { unlockedIds.add(it.id) }

        val sortedVideos = available
            .filter { it.type == MediaType.VIDEO }
            .sortedWith(
                compareByDescending<MediaItemEntity> { it.dateAddedSec }
                    .thenByDescending { it.dateModifiedSec }
                    .thenByDescending { it.id }
            )

        var usedSlots = 0
        for (video in sortedVideos) {
            val status = jobStatusesByMediaId[video.id]
            // Failed videos do not use up a free slot.
            if (status == IndexStatus.FAILED) {
                unlockedIds.add(video.id) // Not locked behind paywall; just failed.
                continue
            }
            if (usedSlots < FREE_VIDEO_LIMIT) {
                unlockedIds.add(video.id)
                usedSlots++
            } else {
                lockedIds.add(video.id)
            }
        }

        return WindowResult(
            unlockedMediaIds = unlockedIds,
            lockedVideoIds = lockedIds,
            activeFreeVideoCount = usedSlots,
        )
    }
}
