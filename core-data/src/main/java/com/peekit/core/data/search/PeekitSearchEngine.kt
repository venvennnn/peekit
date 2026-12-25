package com.peekit.core.data.search

import com.peekit.core.data.billing.FreeTierPolicy
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.SavedLinkDao
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.SpeechSegmentDao
import com.peekit.core.data.model.GroupedSearchResult
import com.peekit.core.data.model.MatchKind
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.model.SearchFilter
import com.peekit.core.data.model.SearchHitMoment
import com.peekit.core.data.model.SearchResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local full-text search engine across speech segments, on-screen text, images,
 * file names, and saved links.
 *
 * Ranking rules (Section 9):
 * 1. Exact phrase matches first
 * 2. More matching moments in the file
 * 3. Newer files (dateAddedSec)
 */
@Singleton
class PeekitSearchEngine @Inject constructor(
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val speechSegmentDao: SpeechSegmentDao,
    private val screenTextDao: ScreenTextDao,
    private val savedLinkDao: SavedLinkDao,
) {
    suspend fun search(
        rawQuery: String,
        filter: SearchFilter = SearchFilter.ALL,
        isUnlocked: Boolean,
    ): SearchResponse = withContext(Dispatchers.IO) {
        val startNanos = System.nanoTime()
        val parsed = TextNormalizer.parseQuery(rawQuery)
        if (parsed.isEmpty) {
            return@withContext SearchResponse(
                results = emptyList(),
                lockedMatchCount = 0,
                usedTypoFallback = false,
                queryDurationMs = 0L,
            )
        }

        val allMedia = mediaDao.getAllAvailable()
        val mediaById = allMedia.associateBy { it.id }
        val jobStatuses = indexJobDao.getAll().associate { it.mediaId to it.status }
        val window = FreeTierPolicy.evaluateWindow(allMedia, jobStatuses, isUnlocked)

        val momentsByMedia = mutableMapOf<Long, MutableList<SearchHitMoment>>()
        val lockedMatchingVideoIds = mutableSetOf<Long>()
        val linkResults = mutableListOf<GroupedSearchResult>()

        val latinQuery = TextNormalizer.toLatinTransliteration(rawQuery)
        val matchTerm = parsed.phrases.firstOrNull() ?: parsed.terms.firstOrNull() ?: rawQuery.trim()
        val ftsExpr = parsed.ftsMatchExpression

        // 1. Speech segments
        if (filter == SearchFilter.ALL || filter == SearchFilter.VIDEOS || filter == SearchFilter.SPOKEN) {
            val hits = runCatching { speechSegmentDao.searchFts(ftsExpr) }.getOrDefault(emptyList())
            for (seg in hits) {
                val media = mediaById[seg.mediaId] ?: continue
                if (!media.available) continue
                if (seg.mediaId in window.lockedVideoIds) {
                    lockedMatchingVideoIds.add(seg.mediaId)
                    continue
                }
                momentsByMedia.getOrPut(seg.mediaId) { mutableListOf() }.add(
                    SearchHitMoment(
                        timestampMs = seg.startMs,
                        endMs = seg.endMs,
                        kind = MatchKind.SPOKEN,
                        snippet = seg.text,
                        matchTerm = matchTerm,
                    )
                )
            }
        }

        // 2. On-screen text & image OCR
        if (
            filter == SearchFilter.ALL ||
            filter == SearchFilter.VIDEOS ||
            filter == SearchFilter.ON_SCREEN ||
            filter == SearchFilter.IMAGES
        ) {
            val hits = runCatching { screenTextDao.searchFts(ftsExpr) }.getOrDefault(emptyList())
            for (ocr in hits) {
                val media = mediaById[ocr.mediaId] ?: continue
                if (!media.available) continue
                if (filter == SearchFilter.VIDEOS && media.type != MediaType.VIDEO) continue
                if (filter == SearchFilter.IMAGES && media.type != MediaType.IMAGE) continue
                if (filter == SearchFilter.ON_SCREEN && media.type != MediaType.VIDEO) continue
                if (ocr.mediaId in window.lockedVideoIds) {
                    lockedMatchingVideoIds.add(ocr.mediaId)
                    continue
                }
                val kind = if (media.type == MediaType.IMAGE) MatchKind.IMAGE else MatchKind.ON_SCREEN
                momentsByMedia.getOrPut(ocr.mediaId) { mutableListOf() }.add(
                    SearchHitMoment(
                        timestampMs = ocr.startMs,
                        endMs = ocr.endMs,
                        kind = kind,
                        snippet = ocr.text,
                        matchTerm = matchTerm,
                    )
                )
            }
        }

        // 3. File names
        if (filter != SearchFilter.LINKS) {
            val needles = (parsed.phrases + parsed.terms).map { TextNormalizer.normalizeForIndex(it) }
            for (media in allMedia) {
                if (filter == SearchFilter.VIDEOS && media.type != MediaType.VIDEO) continue
                if (filter == SearchFilter.IMAGES && media.type != MediaType.IMAGE) continue
                if (filter == SearchFilter.SPOKEN || filter == SearchFilter.ON_SCREEN) continue
                val matched = needles.isNotEmpty() && needles.all { needle -> media.nameNormalized.contains(needle) }
                if (!matched) continue
                if (media.id in window.lockedVideoIds) {
                    lockedMatchingVideoIds.add(media.id)
                    continue
                }
                momentsByMedia.getOrPut(media.id) { mutableListOf() }.add(
                    SearchHitMoment(
                        timestampMs = 0L,
                        endMs = 0L,
                        kind = MatchKind.FILE_NAME,
                        snippet = media.name,
                        matchTerm = matchTerm,
                    )
                )
            }
        }

        // 4. Saved links
        if (filter == SearchFilter.ALL || filter == SearchFilter.LINKS) {
            val links = runCatching { savedLinkDao.searchFts(ftsExpr) }.getOrDefault(emptyList())
            for (link in links) {
                val combined = TextNormalizer.normalizeForIndex("${link.title} ${link.note} ${link.latinText}")
                val exactPhraseHit = parsed.phrases.isNotEmpty() && parsed.phrases.all { combined.contains(it) }
                val score = (if (exactPhraseHit) 100.0 else 0.0) + 10.0 + (link.createdAtMs / 1e13)
                linkResults.add(
                    GroupedSearchResult(
                        id = "link_${link.id}",
                        mediaId = null,
                        linkId = link.id,
                        title = link.title.ifBlank { link.url },
                        sourceLabel = "Saved link",
                        contentUri = null,
                        mediaType = null,
                        durationMs = 0L,
                        primaryKind = MatchKind.LINK,
                        bestTimestampMs = 0L,
                        bestSnippet = link.note.ifBlank { link.url },
                        matchTerm = matchTerm,
                        moments = emptyList(),
                        waveformLevels = emptyList(),
                        dateAddedSec = link.createdAtMs / 1000L,
                        score = score,
                        linkUrl = link.url,
                    )
                )
            }
        }

        var usedTypoFallback = false

        // 5. Light typo tolerance only when zero exact results were found
        if (momentsByMedia.isEmpty() && linkResults.isEmpty() && parsed.terms.size == 1 && parsed.phrases.isEmpty()) {
            val queryTerm = TextNormalizer.normalizeForIndex(latinQuery.ifBlank { parsed.terms.first() })
            if (queryTerm.length >= 4) {
                val maxEdits = if (queryTerm.length >= 7) 2 else 1
                if (filter == SearchFilter.ALL || filter == SearchFilter.VIDEOS || filter == SearchFilter.SPOKEN) {
                    val candidates = speechSegmentDao.getRecentForTypoFallback()
                    for (seg in candidates) {
                        val media = mediaById[seg.mediaId] ?: continue
                        if (!media.available) continue
                        if (hasFuzzyTokenMatch(seg.latinText.ifBlank { seg.text }, queryTerm, maxEdits)) {
                            if (seg.mediaId in window.lockedVideoIds) {
                                lockedMatchingVideoIds.add(seg.mediaId)
                                continue
                            }
                            usedTypoFallback = true
                            momentsByMedia.getOrPut(seg.mediaId) { mutableListOf() }.add(
                                SearchHitMoment(
                                    timestampMs = seg.startMs,
                                    endMs = seg.endMs,
                                    kind = MatchKind.SPOKEN,
                                    snippet = seg.text,
                                    matchTerm = queryTerm,
                                )
                            )
                        }
                    }
                }
                if (filter == SearchFilter.ALL || filter == SearchFilter.VIDEOS || filter == SearchFilter.ON_SCREEN || filter == SearchFilter.IMAGES) {
                    val candidates = screenTextDao.getRecentForTypoFallback()
                    for (ocr in candidates) {
                        val media = mediaById[ocr.mediaId] ?: continue
                        if (!media.available) continue
                        if (filter == SearchFilter.IMAGES && media.type != MediaType.IMAGE) continue
                        if (filter == SearchFilter.VIDEOS && media.type != MediaType.VIDEO) continue
                        if (hasFuzzyTokenMatch(ocr.latinText.ifBlank { ocr.text }, queryTerm, maxEdits)) {
                            if (ocr.mediaId in window.lockedVideoIds) {
                                lockedMatchingVideoIds.add(ocr.mediaId)
                                continue
                            }
                            usedTypoFallback = true
                            val kind = if (media.type == MediaType.IMAGE) MatchKind.IMAGE else MatchKind.ON_SCREEN
                            momentsByMedia.getOrPut(ocr.mediaId) { mutableListOf() }.add(
                                SearchHitMoment(
                                    timestampMs = ocr.startMs,
                                    endMs = ocr.endMs,
                                    kind = kind,
                                    snippet = ocr.text,
                                    matchTerm = queryTerm,
                                )
                            )
                        }
                    }
                }
            }
        }

        val mediaResults = momentsByMedia.mapNotNull { (mediaId, moments) ->
            val media = mediaById[mediaId] ?: return@mapNotNull null
            buildGroupedResult(media, moments, parsed)
        }

        val combinedResults = (mediaResults + linkResults).sortedWith(
            compareByDescending<GroupedSearchResult> { it.score }
                .thenByDescending { it.moments.size }
                .thenByDescending { it.dateAddedSec }
        )

        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
        SearchResponse(
            results = combinedResults,
            lockedMatchCount = lockedMatchingVideoIds.size,
            usedTypoFallback = usedTypoFallback,
            queryDurationMs = elapsedMs,
        )
    }

    private fun buildGroupedResult(
        media: MediaItemEntity,
        rawMoments: List<SearchHitMoment>,
        parsed: ParsedQuery,
    ): GroupedSearchResult {
        val sortedMoments = rawMoments.sortedBy { it.timestampMs }
        val primary = sortedMoments.firstOrNull { it.kind == MatchKind.SPOKEN }
            ?: sortedMoments.firstOrNull { it.kind == MatchKind.ON_SCREEN }
            ?: sortedMoments.firstOrNull { it.kind == MatchKind.IMAGE }
            ?: sortedMoments.first()

        val exactPhraseBonus = if (parsed.phrases.isNotEmpty()) {
            val anyExact = sortedMoments.any { m ->
                val norm = TextNormalizer.normalizeForIndex(m.snippet)
                parsed.phrases.all { norm.contains(it) }
            }
            if (anyExact) 1000.0 else 0.0
        } else {
            // Boost exact full query string even without quotes
            val needle = parsed.terms.joinToString(" ")
            val anyExact = needle.isNotBlank() && sortedMoments.any { m ->
                TextNormalizer.normalizeForIndex(m.snippet).contains(needle)
            }
            if (anyExact) 250.0 else 0.0
        }

        val score = SearchRanker.score(
            exactQuotedPhrase = parsed.phrases.isNotEmpty() && exactPhraseBonus >= 1000.0,
            exactQueryString = parsed.phrases.isEmpty() && exactPhraseBonus >= 250.0,
            momentCount = sortedMoments.size,
            dateAddedSec = media.dateAddedSec,
        )
        val levels = if (media.waveformLevels.isBlank()) {
            emptyList()
        } else {
            media.waveformLevels.split(',').mapNotNull { it.toFloatOrNull() }
        }

        return GroupedSearchResult(
            id = "media_${media.id}",
            mediaId = media.id,
            linkId = null,
            title = media.name,
            sourceLabel = media.folder,
            contentUri = media.contentUri,
            mediaType = media.type,
            durationMs = media.durationMs,
            primaryKind = primary.kind,
            bestTimestampMs = primary.timestampMs,
            bestSnippet = primary.snippet,
            matchTerm = primary.matchTerm,
            moments = sortedMoments.distinctBy { it.timestampMs / 1000L to it.kind },
            waveformLevels = levels,
            dateAddedSec = media.dateAddedSec,
            score = score,
        )
    }

    private fun hasFuzzyTokenMatch(text: String, queryTerm: String, maxEdits: Int): Boolean {
        val tokens = TextNormalizer.normalizeForIndex(text).split(Regex("[^\\p{L}\\p{N}]+"))
        return tokens.any { token ->
            token.length >= 3 &&
                kotlin.math.abs(token.length - queryTerm.length) <= maxEdits &&
                TextNormalizer.editDistance(token, queryTerm) <= maxEdits
        }
    }
}
