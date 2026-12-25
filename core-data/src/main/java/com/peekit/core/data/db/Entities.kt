package com.peekit.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import com.peekit.core.data.model.IndexStage
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaSource
import com.peekit.core.data.model.MediaType

@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["content_uri"], unique = true),
        Index(value = ["media_store_id", "volume"]),
        Index(value = ["folder"]),
        Index(value = ["type", "available", "date_added_sec"]),
    ],
)
data class MediaItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "media_store_id")
    val mediaStoreId: Long?,
    @ColumnInfo(name = "volume")
    val volume: String,
    @ColumnInfo(name = "content_uri")
    val contentUri: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "name_normalized")
    val nameNormalized: String,
    @ColumnInfo(name = "folder")
    val folder: String,
    @ColumnInfo(name = "type")
    val type: MediaType,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "date_added_sec")
    val dateAddedSec: Long,
    @ColumnInfo(name = "date_modified_sec")
    val dateModifiedSec: Long,
    @ColumnInfo(name = "source")
    val source: MediaSource,
    @ColumnInfo(name = "available")
    val available: Boolean = true,
    /** Comma-separated normalized real audio amplitude levels (0f..1f) extracted during processing. */
    @ColumnInfo(name = "waveform_levels")
    val waveformLevels: String = "",
    @ColumnInfo(name = "last_opened_ms")
    val lastOpenedMs: Long = 0L,
)

@Entity(
    tableName = "index_jobs",
    indices = [
        Index(value = ["media_id"], unique = true),
        Index(value = ["status", "stage"]),
    ],
)
data class IndexJobEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "stage")
    val stage: IndexStage,
    @ColumnInfo(name = "status")
    val status: IndexStatus,
    @ColumnInfo(name = "position_ms")
    val positionMs: Long = 0L,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,
    @ColumnInfo(name = "error_code")
    val errorCode: String? = null,
    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,
    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,
    @ColumnInfo(name = "engine_version")
    val engineVersion: Int = 1,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long = 0L,
)

@Entity(
    tableName = "speech_segments",
    indices = [Index(value = ["media_id", "start_ms"])],
)
data class SpeechSegmentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "start_ms")
    val startMs: Long,
    @ColumnInfo(name = "end_ms")
    val endMs: Long,
    @ColumnInfo(name = "text")
    val text: String,
    @ColumnInfo(name = "latin_text")
    val latinText: String,
    @ColumnInfo(name = "language")
    val language: String,
)

@Entity(
    tableName = "speech_words",
    indices = [Index(value = ["segment_id", "position"])],
)
data class SpeechWordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "segment_id")
    val segmentId: Long,
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "start_ms")
    val startMs: Long,
    @ColumnInfo(name = "end_ms")
    val endMs: Long,
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "text")
    val text: String,
)

@Fts4(
    contentEntity = SpeechSegmentEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
)
@Entity(tableName = "speech_segments_fts")
data class SpeechSegmentFts(
    @ColumnInfo(name = "text")
    val text: String,
    @ColumnInfo(name = "latin_text")
    val latinText: String,
)

@Entity(
    tableName = "screen_texts",
    indices = [Index(value = ["media_id", "start_ms"])],
)
data class ScreenTextEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "start_ms")
    val startMs: Long,
    @ColumnInfo(name = "end_ms")
    val endMs: Long,
    @ColumnInfo(name = "text")
    val text: String,
    @ColumnInfo(name = "latin_text")
    val latinText: String,
    @ColumnInfo(name = "bounding_boxes_json")
    val boundingBoxesJson: String = "[]",
)

@Fts4(
    contentEntity = ScreenTextEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
)
@Entity(tableName = "screen_texts_fts")
data class ScreenTextFts(
    @ColumnInfo(name = "text")
    val text: String,
    @ColumnInfo(name = "latin_text")
    val latinText: String,
)

@Entity(tableName = "saved_links")
data class SavedLinkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "note")
    val note: String,
    @ColumnInfo(name = "latin_text")
    val latinText: String,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
)

@Fts4(
    contentEntity = SavedLinkEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
)
@Entity(tableName = "saved_links_fts")
data class SavedLinkFts(
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "note")
    val note: String,
    @ColumnInfo(name = "latin_text")
    val latinText: String,
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey
    @ColumnInfo(name = "query")
    val query: String,
    @ColumnInfo(name = "searched_at_ms")
    val searchedAtMs: Long,
    @ColumnInfo(name = "result_count")
    val resultCount: Int = 0,
)
