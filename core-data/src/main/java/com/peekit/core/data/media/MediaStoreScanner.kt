package com.peekit.core.data.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.IndexJobEntity
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.SpeechSegmentDao
import com.peekit.core.data.model.FolderSummary
import com.peekit.core.data.model.IndexStage
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaSource
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.search.TextNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queries real device folders, videos, screen recordings, and images via MediaStore.
 * Supports Android 14+ partial access (only granted items are returned by the platform).
 * Never modifies, moves, or deletes the user's original files.
 */
@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val speechSegmentDao: SpeechSegmentDao,
    private val screenTextDao: ScreenTextDao,
) {
    /**
     * Lists real folders visible under current permission grant with counts & newest thumbnail URI.
     */
    suspend fun loadFolderSummaries(): List<FolderSummary> = withContext(Dispatchers.IO) {
        data class MutableFolder(
            var videos: Int = 0,
            var images: Int = 0,
            var latestAdded: Long = -1L,
            var latestUri: String? = null,
        )

        val buckets = mutableMapOf<String, MutableFolder>()
        scanUri(
            uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isVideo = true,
        ) { _, folder, dateAdded, contentUri, _, _, _, _ ->
            val f = buckets.getOrPut(folder) { MutableFolder() }
            f.videos++
            if (dateAdded >= f.latestAdded) {
                f.latestAdded = dateAdded
                f.latestUri = contentUri.toString()
            }
        }
        scanUri(
            uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false,
        ) { _, folder, dateAdded, contentUri, _, _, _, _ ->
            val f = buckets.getOrPut(folder) { MutableFolder() }
            f.images++
            if (dateAdded >= f.latestAdded) {
                f.latestAdded = dateAdded
                f.latestUri = contentUri.toString()
            }
        }

        buckets.entries
            .map { (name, info) ->
                FolderSummary(
                    name = name,
                    videoCount = info.videos,
                    imageCount = info.images,
                    latestThumbnailUri = info.latestUri,
                )
            }
            .sortedByDescending { it.totalCount }
    }

    /**
     * Synchronizes MediaStore items from [selectedFolders] into Room.
     * - New files are inserted with a WAITING job.
     * - Changed files (size or dateModified changed) have stale index cleared and are queued again.
     * - Deleted local files are removed from the search index and marked unavailable.
     */
    suspend fun syncSelectedFolders(
        selectedFolders: Set<String>,
        engineVersion: Int,
    ): SyncResult = withContext(Dispatchers.IO) {
        val seenUris = mutableSetOf<String>()
        var added = 0
        var updated = 0

        suspend fun handleEntry(
            id: Long,
            folder: String,
            dateAdded: Long,
            contentUri: Uri,
            displayName: String,
            durationMs: Long,
            sizeBytes: Long,
            dateModified: Long,
            type: MediaType,
        ) {
            if (selectedFolders.isNotEmpty() && folder !in selectedFolders) return
            val uriString = contentUri.toString()
            seenUris.add(uriString)

            val existing = mediaDao.findByUri(uriString)
            if (existing == null) {
                val insertedId = mediaDao.insert(
                    MediaItemEntity(
                        mediaStoreId = id,
                        volume = MediaStore.VOLUME_EXTERNAL_PRIMARY,
                        contentUri = uriString,
                        name = displayName,
                        nameNormalized = TextNormalizer.toLatinTransliteration(displayName),
                        folder = folder,
                        type = type,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        dateAddedSec = dateAdded,
                        dateModifiedSec = dateModified,
                        source = MediaSource.LOCAL,
                        available = true,
                    )
                )
                if (insertedId > 0L) {
                    val startStage = if (type == MediaType.IMAGE) IndexStage.OCR else IndexStage.SPEECH
                    indexJobDao.upsert(
                        IndexJobEntity(
                            mediaId = insertedId,
                            stage = startStage,
                            status = IndexStatus.WAITING,
                            durationMs = durationMs,
                            engineVersion = engineVersion,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    )
                    added++
                }
            } else {
                val changed = existing.sizeBytes != sizeBytes || existing.dateModifiedSec != dateModified
                val needsUpgrade = (indexJobDao.findByMediaId(existing.id)?.engineVersion ?: 0) < engineVersion
                if (changed || needsUpgrade || !existing.available) {
                    mediaDao.update(
                        existing.copy(
                            name = displayName,
                            nameNormalized = TextNormalizer.toLatinTransliteration(displayName),
                            folder = folder,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            dateAddedSec = dateAdded,
                            dateModifiedSec = dateModified,
                            available = true,
                            waveformLevels = if (changed) "" else existing.waveformLevels,
                        )
                    )
                    if (changed) {
                        speechSegmentDao.deleteWordsForMedia(existing.id)
                        speechSegmentDao.deleteForMedia(existing.id)
                        screenTextDao.deleteForMedia(existing.id)
                    }
                    if (changed || needsUpgrade) {
                        val startStage = if (type == MediaType.IMAGE) IndexStage.OCR else IndexStage.SPEECH
                        indexJobDao.upsert(
                            IndexJobEntity(
                                mediaId = existing.id,
                                stage = startStage,
                                status = IndexStatus.WAITING,
                                positionMs = 0L,
                                durationMs = durationMs,
                                attempts = 0,
                                engineVersion = engineVersion,
                                updatedAtMs = System.currentTimeMillis(),
                            )
                        )
                        updated++
                    }
                }
            }
        }

        val pendingVideos = mutableListOf<Triple<MediaType, Uri, VideoMeta>>()
        scanUri(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true) { id, folder, dateAdded, uri, name, dur, size, mod ->
            pendingVideos.add(Triple(MediaType.VIDEO, uri, VideoMeta(id, folder, dateAdded, name, dur, size, mod)))
        }
        scanUri(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) { id, folder, dateAdded, uri, name, dur, size, mod ->
            pendingVideos.add(Triple(MediaType.IMAGE, uri, VideoMeta(id, folder, dateAdded, name, dur, size, mod)))
        }

        for ((type, uri, meta) in pendingVideos) {
            handleEntry(
                id = meta.id,
                folder = meta.folder,
                dateAdded = meta.dateAdded,
                contentUri = uri,
                displayName = meta.name,
                durationMs = meta.durationMs,
                sizeBytes = meta.sizeBytes,
                dateModified = meta.dateModified,
                type = type,
            )
        }

        // Remove deleted local files' text from the index
        var removed = 0
        val allLocal = mediaDao.getAllAvailable().filter { it.source == MediaSource.LOCAL }
        for (item in allLocal) {
            if (item.contentUri !in seenUris) {
                speechSegmentDao.deleteWordsForMedia(item.id)
                speechSegmentDao.deleteForMedia(item.id)
                screenTextDao.deleteForMedia(item.id)
                indexJobDao.deleteByMediaId(item.id)
                mediaDao.deleteById(item.id)
                removed++
            }
        }

        SyncResult(added = added, updated = updated, removed = removed)
    }

    private fun scanUri(
        uri: Uri,
        isVideo: Boolean,
        onItem: (
            id: Long,
            folder: String,
            dateAdded: Long,
            contentUri: Uri,
            displayName: String,
            durationMs: Long,
            sizeBytes: Long,
            dateModified: Long,
        ) -> Unit,
    ) {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            if (isVideo) add(MediaStore.Video.VideoColumns.DURATION)
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucketCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val durCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Untitled"
                    val folder = if (bucketCol >= 0) cursor.getString(bucketCol) ?: "Device" else "Device"
                    val size = cursor.getLong(sizeCol)
                    val added = cursor.getLong(addedCol)
                    val mod = cursor.getLong(modCol)
                    val duration = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    onItem(id, folder, added, contentUri, name, duration, size, mod)
                }
            }
        }
    }

    private data class VideoMeta(
        val id: Long,
        val folder: String,
        val dateAdded: Long,
        val name: String,
        val durationMs: Long,
        val sizeBytes: Long,
        val dateModified: Long,
    )
}

data class SyncResult(
    val added: Int,
    val updated: Int,
    val removed: Int,
)
