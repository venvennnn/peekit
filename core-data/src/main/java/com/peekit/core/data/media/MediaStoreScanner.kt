package com.peekit.core.data.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.room.withTransaction
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.IndexJobEntity
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.PeekitDatabase
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.SpeechSegmentDao
import com.peekit.core.data.model.FolderSummary
import com.peekit.core.data.model.IndexStage
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaSource
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.scope.LibraryRow
import com.peekit.core.data.scope.LibraryScope
import com.peekit.core.data.scope.LibrarySnapshot
import com.peekit.core.data.search.TextNormalizer
import com.peekit.core.data.util.PrivacyLogger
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
    private val database: PeekitDatabase,
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val speechSegmentDao: SpeechSegmentDao,
    private val screenTextDao: ScreenTextDao,
) {
    /**
     * Lists real folders visible under current permission grant with counts & newest thumbnail URI.
     */
    suspend fun loadFolderSummaries(): List<FolderSummary> = withContext(Dispatchers.IO) {
        val files = readAll() ?: return@withContext emptyList()
        files.groupBy { it.folder }
            .map { (name, inFolder) ->
                val videos = inFolder.count { it.type == MediaType.VIDEO }
                FolderSummary(
                    name = name,
                    videoCount = videos,
                    imageCount = inFolder.size - videos,
                    latestThumbnailUri = inFolder.maxByOrNull { it.dateAdded }?.uri?.toString(),
                )
            }
            .sortedByDescending { it.totalCount }
    }

    /** Everything the app may see, for counting and for time estimates. Nothing is saved. */
    suspend fun loadSnapshot(): LibrarySnapshot = withContext(Dispatchers.IO) {
        LibrarySnapshot(
            readAll().orEmpty().map { LibraryRow(it.uri.toString(), it.type, it.folder, it.durationMs) }
        )
    }

    /**
     * Synchronizes MediaStore items from [selectedFolders] into Room.
     * - Without [includeEverything], only the latest photos and videos are added ([LibraryScope]).
     * - New files are inserted with a WAITING job.
     * - Changed files (size or dateModified changed) have stale index cleared and are queued again.
     * - Files that were already read stay searchable, even when newer ones arrive.
     * - Deleted local files are removed from the search index.
     */
    suspend fun syncSelectedFolders(
        selectedFolders: Set<String>,
        engineVersion: Int,
        includeEverything: Boolean,
    ): SyncResult = withContext(Dispatchers.IO) {
        // If the phone could not be read, change nothing. An empty answer must never wipe the index.
        val files = readAll() ?: return@withContext SyncResult(0, 0, 0)

        val inFolders = files.filter { selectedFolders.isEmpty() || it.folder in selectedFolders }
        val chosen = MediaType.entries.flatMap { type ->
            LibraryScope.pick(inFolders.filter { it.type == type }, type, includeEverything)
        }
        val chosenUris = chosen.mapTo(HashSet()) { it.uri.toString() }
        val liveByUri = inFolders.associateBy { it.uri.toString() }
        val knownByUri = mediaDao.getAllLocal().associateBy { it.contentUri }
        val jobsByMedia = indexJobDao.getAll().associateBy { it.mediaId }

        var added = 0
        var updated = 0
        // Many small writes would make every open screen reload again and again, so write in groups.
        for (group in chosen.chunked(WRITE_GROUP)) {
            database.withTransaction {
                for (file in group) {
                    val existing = knownByUri[file.uri.toString()]
                    if (existing == null) {
                        if (insertNew(file, engineVersion)) added++
                    } else if (refresh(existing, file, jobsByMedia[existing.id], engineVersion)) {
                        updated++
                    }
                }
            }
        }

        val gone = knownByUri.values.filter { item ->
            val live = liveByUri[item.contentUri]
            when {
                live == null -> true
                item.contentUri in chosenUris -> false
                // Older than the latest ones: keep it only if it has been read and has not changed.
                else -> jobsByMedia[item.id]?.status != IndexStatus.DONE || isChanged(item, live)
            }
        }
        for (group in gone.chunked(WRITE_GROUP)) {
            database.withTransaction { group.forEach { remove(it.id) } }
        }

        SyncResult(added = added, updated = updated, removed = gone.size)
    }

    private fun isChanged(item: MediaItemEntity, file: PhoneFile): Boolean =
        item.sizeBytes != file.sizeBytes || item.dateModifiedSec != file.dateModified

    private suspend fun insertNew(file: PhoneFile, engineVersion: Int): Boolean {
        val id = mediaDao.insert(
            MediaItemEntity(
                mediaStoreId = file.id,
                volume = MediaStore.VOLUME_EXTERNAL_PRIMARY,
                contentUri = file.uri.toString(),
                name = file.name,
                nameNormalized = TextNormalizer.toLatinTransliteration(file.name),
                folder = file.folder,
                type = file.type,
                durationMs = file.durationMs,
                sizeBytes = file.sizeBytes,
                dateAddedSec = file.dateAdded,
                dateModifiedSec = file.dateModified,
                source = MediaSource.LOCAL,
                available = true,
            )
        )
        if (id <= 0L) return false
        indexJobDao.upsert(newJob(id, file, engineVersion))
        return true
    }

    /** Returns true when the file has to be read again. */
    private suspend fun refresh(
        existing: MediaItemEntity,
        file: PhoneFile,
        job: IndexJobEntity?,
        engineVersion: Int,
    ): Boolean {
        val changed = isChanged(existing, file)
        val readAgain = changed || (job?.engineVersion ?: 0) < engineVersion
        if (!readAgain && existing.available) return false
        mediaDao.update(
            existing.copy(
                name = file.name,
                nameNormalized = TextNormalizer.toLatinTransliteration(file.name),
                folder = file.folder,
                durationMs = file.durationMs,
                sizeBytes = file.sizeBytes,
                dateAddedSec = file.dateAdded,
                dateModifiedSec = file.dateModified,
                available = true,
                waveformLevels = if (changed) "" else existing.waveformLevels,
            )
        )
        if (changed) {
            speechSegmentDao.deleteWordsForMedia(existing.id)
            speechSegmentDao.deleteForMedia(existing.id)
            screenTextDao.deleteForMedia(existing.id)
        }
        if (readAgain) indexJobDao.upsert(newJob(existing.id, file, engineVersion))
        return readAgain
    }

    private fun newJob(mediaId: Long, file: PhoneFile, engineVersion: Int) = IndexJobEntity(
        mediaId = mediaId,
        stage = if (file.type == MediaType.IMAGE) IndexStage.OCR else IndexStage.SPEECH,
        status = IndexStatus.WAITING,
        durationMs = file.durationMs,
        engineVersion = engineVersion,
        updatedAtMs = System.currentTimeMillis(),
    )

    private suspend fun remove(mediaId: Long) {
        speechSegmentDao.deleteWordsForMedia(mediaId)
        speechSegmentDao.deleteForMedia(mediaId)
        screenTextDao.deleteForMedia(mediaId)
        indexJobDao.deleteByMediaId(mediaId)
        mediaDao.deleteById(mediaId)
    }

    /** Null when the phone's media list could not be read, which is different from an empty phone. */
    private fun readAll(): List<PhoneFile>? {
        val videos = readFiles(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaType.VIDEO) ?: return null
        val images = readFiles(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaType.IMAGE) ?: return null
        return videos + images
    }

    private fun readFiles(collection: Uri, type: MediaType): List<PhoneFile>? {
        val isVideo = type == MediaType.VIDEO
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            if (isVideo) add(MediaStore.MediaColumns.DURATION)
        }.toTypedArray()

        return try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val takenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val durCol = if (isVideo) cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION) else -1
                val files = ArrayList<PhoneFile>(cursor.count)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    files.add(
                        PhoneFile(
                            id = id,
                            uri = ContentUris.withAppendedId(collection, id),
                            type = type,
                            folder = cursor.getString(bucketCol) ?: "Device",
                            name = cursor.getString(nameCol) ?: "Untitled",
                            durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L,
                            sizeBytes = cursor.getLong(sizeCol),
                            dateAdded = cursor.getLong(addedCol),
                            dateModified = cursor.getLong(modCol),
                            newness = LibraryScope.newness(
                                takenMs = cursor.getLong(takenCol),
                                addedSec = cursor.getLong(addedCol),
                                modifiedSec = cursor.getLong(modCol),
                            ),
                        )
                    )
                }
                files.sortedByDescending { it.newness } // Keeps the order above when two are equal.
            }
        } catch (e: RuntimeException) {
            PrivacyLogger.e("Could not read the media list", "MEDIA_QUERY")
            null
        }
    }

    private data class PhoneFile(
        val id: Long,
        val uri: Uri,
        val type: MediaType,
        val folder: String,
        val name: String,
        val durationMs: Long,
        val sizeBytes: Long,
        val dateAdded: Long,
        val dateModified: Long,
        val newness: Long,
    )

    private companion object {
        const val WRITE_GROUP = 100
    }
}

data class SyncResult(
    val added: Int,
    val updated: Int,
    val removed: Int,
)
