package com.peekit.core.data.scope

import com.peekit.core.data.model.MediaType

/**
 * How much of the phone Peekit reads.
 *
 * By default it reads the latest photos and videos, so the app is ready quickly.
 * Reading everything is free too, it just takes longer, and [TimeEstimate] says how long.
 */
object LibraryScope {
    const val LATEST_PHOTOS: Int = 250
    const val LATEST_VIDEOS: Int = 50

    fun limitFor(type: MediaType): Int =
        if (type == MediaType.IMAGE) LATEST_PHOTOS else LATEST_VIDEOS

    /**
     * When a file was made, in seconds. On a new phone every old photo was *added* on the same day,
     * so the day it was taken comes first. A camera with a wrong clock can say a day in the future.
     */
    fun newness(takenMs: Long, addedSec: Long, modifiedSec: Long): Long {
        val takenSec = takenMs / 1000L
        if (takenSec in 1..addedSec) return takenSec
        return if (modifiedSec in 1..addedSec) modifiedSec else addedSec
    }

    /** [newestFirst] must already be sorted, newest first. */
    fun <T> pick(newestFirst: List<T>, type: MediaType, everything: Boolean): List<T> =
        if (everything) newestFirst else newestFirst.take(limitFor(type))
}

/** An amount of work: how many photos, how many videos, and how long those videos are. */
data class LibraryLoad(
    val photos: Int = 0,
    val videos: Int = 0,
    val videoMs: Long = 0L,
) {
    val isEmpty: Boolean get() = photos <= 0 && videos <= 0

    operator fun minus(other: LibraryLoad) = LibraryLoad(
        photos = (photos - other.photos).coerceAtLeast(0),
        videos = (videos - other.videos).coerceAtLeast(0),
        videoMs = (videoMs - other.videoMs).coerceAtLeast(0L),
    )
}

/** One file on the phone, with only what is needed to count it. */
data class LibraryRow(
    val uri: String,
    val type: MediaType,
    val folder: String,
    val durationMs: Long,
)

/** Every photo and video the app may see, newest first within each type. */
class LibrarySnapshot(val rows: List<LibraryRow>) {
    fun load(selectedFolders: Set<String>, everything: Boolean): LibraryLoad {
        val inFolders = rows.filter { selectedFolders.isEmpty() || it.folder in selectedFolders }
        val photos = LibraryScope.pick(inFolders.filter { it.type == MediaType.IMAGE }, MediaType.IMAGE, everything)
        val videos = LibraryScope.pick(inFolders.filter { it.type == MediaType.VIDEO }, MediaType.VIDEO, everything)
        return LibraryLoad(photos.size, videos.size, videos.sumOf { it.durationMs })
    }

    /** What is in the chosen folders but not in Peekit yet. */
    fun notYetAdded(selectedFolders: Set<String>, knownUris: Set<String>): LibraryLoad {
        val left = rows.filter {
            (selectedFolders.isEmpty() || it.folder in selectedFolders) && it.uri !in knownUris
        }
        val videos = left.filter { it.type == MediaType.VIDEO }
        return LibraryLoad(left.size - videos.size, videos.size, videos.sumOf { it.durationMs })
    }
}
