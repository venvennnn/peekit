package com.momentiko.core.data.model

enum class MediaType {
    VIDEO,
    IMAGE,
}

enum class MediaSource {
    LOCAL,
    SHARED,
}

enum class IndexStage {
    DISCOVER,
    SPEECH,
    OCR,
    VISUAL, // Reserved for future visual search (not executed in v1)
    DONE,
}

enum class IndexStatus {
    WAITING,
    RUNNING,
    PAUSED,
    DONE,
    FAILED,
}

enum class SearchFilter {
    ALL,
    VIDEOS,
    SPOKEN,
    ON_SCREEN,
    IMAGES,
    LINKS,
}

enum class SpeechModelOption(val fileName: String, val displayName: String, val approximateBytes: Long) {
    BASE("ggml-base-q5_1.bin", "Whisper Base (multilingual)", 60L * 1024L * 1024L),
    TINY("ggml-tiny-q5_1.bin", "Whisper Tiny (lightweight)", 32L * 1024L * 1024L),
}

enum class MatchKind {
    SPOKEN,
    ON_SCREEN,
    IMAGE,
    FILE_NAME,
    LINK,
}

data class FolderSummary(
    val name: String,
    val videoCount: Int,
    val imageCount: Int,
    val latestThumbnailUri: String?,
) {
    val totalCount: Int get() = videoCount + imageCount
}

data class SearchHitMoment(
    val timestampMs: Long,
    val endMs: Long,
    val kind: MatchKind,
    val snippet: String,
    val matchTerm: String,
)

data class GroupedSearchResult(
    val id: String,
    val mediaId: Long?,
    val linkId: Long?,
    val title: String,
    val sourceLabel: String,
    val contentUri: String?,
    val mediaType: MediaType?,
    val durationMs: Long,
    val primaryKind: MatchKind,
    val bestTimestampMs: Long,
    val bestSnippet: String,
    val matchTerm: String,
    val moments: List<SearchHitMoment>,
    val waveformLevels: List<Float>,
    val dateAddedSec: Long,
    val score: Double,
    val linkUrl: String? = null,
)

data class SearchResponse(
    val results: List<GroupedSearchResult>,
    val lockedMatchCount: Int,
    val usedTypoFallback: Boolean,
    val queryDurationMs: Long,
)
