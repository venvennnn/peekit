package com.peekit.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.peekit.core.data.model.IndexStage
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaType
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: MediaItemEntity): Long

    @Update
    suspend fun update(item: MediaItemEntity)

    @Query("SELECT * FROM media_items WHERE content_uri = :uri LIMIT 1")
    suspend fun findByUri(uri: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE available = 1 ORDER BY date_added_sec DESC, date_modified_sec DESC")
    fun observeAllAvailable(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE available = 1 ORDER BY date_added_sec DESC, date_modified_sec DESC")
    suspend fun getAllAvailable(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE source = 'LOCAL'")
    suspend fun getAllLocal(): List<MediaItemEntity>

    @Query("SELECT content_uri FROM media_items WHERE source = 'LOCAL' AND available = 1")
    fun observeLocalUris(): Flow<List<String>>

    @Query("UPDATE media_items SET duration_ms = :durationMs WHERE id = :mediaId")
    suspend fun updateDuration(mediaId: Long, durationMs: Long)

    @Query("SELECT * FROM media_items WHERE available = 1 AND type = :type ORDER BY date_added_sec DESC, date_modified_sec DESC")
    suspend fun getAvailableByType(type: MediaType): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE available = 1 AND last_opened_ms > 0 ORDER BY last_opened_ms DESC LIMIT :limit")
    fun observeJumpBackIn(limit: Int = 5): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE available = 1 ORDER BY date_added_sec DESC, date_modified_sec DESC LIMIT :limit")
    fun observeNewest(limit: Int = 4): Flow<List<MediaItemEntity>>

    @Query("SELECT COUNT(*) FROM media_items WHERE available = 1 AND type = 'VIDEO'")
    fun observeVideoCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_items WHERE available = 1 AND type = 'IMAGE'")
    fun observeImageCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_items WHERE available = 1 AND folder LIKE '%Screen%' AND type = 'VIDEO'")
    fun observeScreenRecordingCount(): Flow<Int>

    @Query("UPDATE media_items SET waveform_levels = :levels WHERE id = :mediaId")
    suspend fun updateWaveform(mediaId: Long, levels: String)

    @Query("UPDATE media_items SET last_opened_ms = :timestampMs WHERE id = :mediaId")
    suspend fun markOpened(mediaId: Long, timestampMs: Long)

    @Query("UPDATE media_items SET available = 0 WHERE id = :mediaId")
    suspend fun markUnavailable(mediaId: Long)

    @Query("DELETE FROM media_items WHERE id = :mediaId")
    suspend fun deleteById(mediaId: Long)

    @Query("DELETE FROM media_items")
    suspend fun deleteAll()
}

/** Totals for the Library and Search screens, counted by the database instead of loading every row. */
data class IndexCounts(
    val done: Int = 0,
    val waiting: Int = 0,
    val failed: Int = 0,
    val waitingPhotos: Int = 0,
    val waitingVideos: Int = 0,
    val waitingVideoMs: Long = 0L,
) {
    val total: Int get() = done + waiting
}

data class JobWithMedia(
    val jobId: Long,
    val mediaId: Long,
    val stage: IndexStage,
    val status: IndexStatus,
    val positionMs: Long,
    val durationMs: Long,
    val errorCode: String?,
    val errorMessage: String?,
    val attempts: Int,
    val engineVersion: Int,
    val updatedAtMs: Long,
    val name: String,
    val contentUri: String,
    val type: MediaType,
    val folder: String,
    val dateAddedSec: Long,
    val sizeBytes: Long,
)

@Dao
interface IndexJobDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: IndexJobEntity): Long

    @Query("SELECT * FROM index_jobs WHERE media_id = :mediaId LIMIT 1")
    suspend fun findByMediaId(mediaId: Long): IndexJobEntity?

    @Query(
        """
        SELECT j.id AS jobId, j.media_id AS mediaId, j.stage, j.status,
               j.position_ms AS positionMs, j.duration_ms AS durationMs,
               j.error_code AS errorCode, j.error_message AS errorMessage,
               j.attempts, j.engine_version AS engineVersion, j.updated_at_ms AS updatedAtMs,
               m.name, m.content_uri AS contentUri, m.type, m.folder,
               m.date_added_sec AS dateAddedSec, m.size_bytes AS sizeBytes
        FROM index_jobs j
        INNER JOIN media_items m ON m.id = j.media_id
        WHERE m.available = 1
        ORDER BY
            CASE j.status
                WHEN 'RUNNING' THEN 0
                WHEN 'WAITING' THEN 1
                WHEN 'PAUSED' THEN 2
                WHEN 'FAILED' THEN 3
                ELSE 4
            END,
            CASE m.type WHEN 'IMAGE' THEN 0 ELSE 1 END,
            m.date_added_sec DESC
        LIMIT :limit
        """
    )
    fun observeQueue(limit: Int): Flow<List<JobWithMedia>>

    @Query(
        """
        SELECT
            COALESCE(SUM(j.status = 'DONE'), 0) AS done,
            COALESCE(SUM(j.status IN ('WAITING', 'PAUSED', 'RUNNING')), 0) AS waiting,
            COALESCE(SUM(j.status = 'FAILED'), 0) AS failed,
            COALESCE(SUM(j.status IN ('WAITING', 'PAUSED', 'RUNNING') AND m.type = 'IMAGE'), 0) AS waitingPhotos,
            COALESCE(SUM(j.status IN ('WAITING', 'PAUSED', 'RUNNING') AND m.type = 'VIDEO'), 0) AS waitingVideos,
            COALESCE(SUM(CASE WHEN j.status IN ('WAITING', 'PAUSED', 'RUNNING') AND m.type = 'VIDEO'
                THEN m.duration_ms ELSE 0 END), 0) AS waitingVideoMs
        FROM index_jobs j
        INNER JOIN media_items m ON m.id = j.media_id
        WHERE m.available = 1
        """
    )
    fun observeCounts(): Flow<IndexCounts>

    /** A job can be left as RUNNING when Android closes the app. Nothing is running before a worker starts. */
    @Query("UPDATE index_jobs SET status = 'PAUSED' WHERE status = 'RUNNING'")
    suspend fun pauseInterrupted()

    @Query("UPDATE index_jobs SET status = 'WAITING', error_code = NULL, error_message = NULL, updated_at_ms = :nowMs WHERE status = 'FAILED'")
    suspend fun retryAllFailed(nowMs: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM index_jobs WHERE engine_version < :engineVersion")
    suspend fun countFromOlderVersions(engineVersion: Int): Int

    /** Files that an older version could not read get another try after an update, also shared ones. */
    @Query("UPDATE index_jobs SET status = 'WAITING', error_code = NULL, error_message = NULL, engine_version = :engineVersion WHERE status = 'FAILED' AND engine_version < :engineVersion")
    suspend fun retryAfterUpdate(engineVersion: Int)

    @Query("SELECT * FROM index_jobs")
    suspend fun getAll(): List<IndexJobEntity>

    @Query("SELECT COUNT(*) FROM index_jobs WHERE status = 'WAITING' OR status = 'PAUSED'")
    fun observePendingCount(): Flow<Int>

    @Query(
        """
        UPDATE index_jobs
        SET status = :status, stage = :stage, position_ms = :positionMs,
            error_code = :errorCode, error_message = :errorMessage, updated_at_ms = :updatedAtMs
        WHERE media_id = :mediaId
        """
    )
    suspend fun updateProgress(
        mediaId: Long,
        status: IndexStatus,
        stage: IndexStage,
        positionMs: Long,
        errorCode: String? = null,
        errorMessage: String? = null,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE index_jobs SET status = 'WAITING', error_code = NULL, error_message = NULL, updated_at_ms = :nowMs WHERE media_id = :mediaId")
    suspend fun retryJob(mediaId: Long, nowMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM index_jobs WHERE media_id = :mediaId")
    suspend fun deleteByMediaId(mediaId: Long)

    @Query("DELETE FROM index_jobs")
    suspend fun deleteAll()
}

@Dao
interface SpeechSegmentDao {
    @Insert
    suspend fun insert(segment: SpeechSegmentEntity): Long

    @Insert
    suspend fun insertWords(words: List<SpeechWordEntity>)

    @Query("SELECT * FROM speech_words WHERE media_id = :mediaId ORDER BY start_ms ASC, position ASC")
    suspend fun getWordsForMedia(mediaId: Long): List<SpeechWordEntity>

    @Query("DELETE FROM speech_words WHERE media_id = :mediaId")
    suspend fun deleteWordsForMedia(mediaId: Long)

    @Insert
    suspend fun insertAll(segments: List<SpeechSegmentEntity>)

    @Query("SELECT * FROM speech_segments WHERE media_id = :mediaId ORDER BY start_ms ASC")
    fun observeForMedia(mediaId: Long): Flow<List<SpeechSegmentEntity>>

    @Query("SELECT * FROM speech_segments WHERE media_id = :mediaId ORDER BY start_ms ASC")
    suspend fun getForMedia(mediaId: Long): List<SpeechSegmentEntity>

    @Query(
        """
        SELECT s.* FROM speech_segments s
        INNER JOIN speech_segments_fts fts ON s.id = fts.rowid
        WHERE speech_segments_fts MATCH :ftsQuery
        LIMIT :limit
        """
    )
    suspend fun searchFts(ftsQuery: String, limit: Int = 500): List<SpeechSegmentEntity>

    @Query("SELECT * FROM speech_segments ORDER BY id DESC LIMIT :limit")
    suspend fun getRecentForTypoFallback(limit: Int = 2000): List<SpeechSegmentEntity>

    @Query("DELETE FROM speech_segments WHERE media_id = :mediaId")
    suspend fun deleteForMedia(mediaId: Long)

    @Query("DELETE FROM speech_segments")
    suspend fun deleteAll()

    @Query("DELETE FROM speech_words")
    suspend fun deleteAllWords()
}

@Dao
interface ScreenTextDao {
    @Insert
    suspend fun insert(entry: ScreenTextEntity): Long

    @Insert
    suspend fun insertAll(entries: List<ScreenTextEntity>)

    @Query("SELECT * FROM screen_texts WHERE media_id = :mediaId ORDER BY start_ms ASC")
    fun observeForMedia(mediaId: Long): Flow<List<ScreenTextEntity>>

    @Query("SELECT * FROM screen_texts WHERE media_id = :mediaId ORDER BY start_ms ASC")
    suspend fun getForMedia(mediaId: Long): List<ScreenTextEntity>

    @Query(
        """
        SELECT t.* FROM screen_texts t
        INNER JOIN screen_texts_fts fts ON t.id = fts.rowid
        WHERE screen_texts_fts MATCH :ftsQuery
        LIMIT :limit
        """
    )
    suspend fun searchFts(ftsQuery: String, limit: Int = 500): List<ScreenTextEntity>

    @Query("SELECT * FROM screen_texts ORDER BY id DESC LIMIT :limit")
    suspend fun getRecentForTypoFallback(limit: Int = 2000): List<ScreenTextEntity>

    @Query("DELETE FROM screen_texts WHERE media_id = :mediaId")
    suspend fun deleteForMedia(mediaId: Long)

    @Query("DELETE FROM screen_texts")
    suspend fun deleteAll()
}

@Dao
interface SavedLinkDao {
    @Insert
    suspend fun insert(link: SavedLinkEntity): Long

    @Query("SELECT * FROM saved_links ORDER BY created_at_ms DESC")
    fun observeAll(): Flow<List<SavedLinkEntity>>

    @Query(
        """
        SELECT l.* FROM saved_links l
        INNER JOIN saved_links_fts fts ON l.id = fts.rowid
        WHERE saved_links_fts MATCH :ftsQuery
        LIMIT :limit
        """
    )
    suspend fun searchFts(ftsQuery: String, limit: Int = 200): List<SavedLinkEntity>

    @Query("DELETE FROM saved_links WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_links")
    suspend fun deleteAll()
}

@Dao
interface RecentSearchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: RecentSearchEntity)

    @Query("SELECT * FROM recent_searches ORDER BY searched_at_ms DESC LIMIT :limit")
    fun observeRecent(limit: Int = 8): Flow<List<RecentSearchEntity>>

    @Query("DELETE FROM recent_searches")
    suspend fun deleteAll()
}
