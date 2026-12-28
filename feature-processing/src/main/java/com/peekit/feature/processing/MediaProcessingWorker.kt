package com.peekit.feature.processing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.IndexJobEntity
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.ScreenTextEntity
import com.peekit.core.data.db.SpeechSegmentDao
import com.peekit.core.data.db.SpeechSegmentEntity
import com.peekit.core.data.media.MediaStoreScanner
import com.peekit.core.data.model.IndexStage
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.data.prefs.UserSettings
import com.peekit.core.data.search.TextNormalizer
import com.peekit.core.data.util.PrivacyLogger
import com.peekit.core.media.DeviceHealthMonitor
import com.peekit.core.media.FrameSampler
import com.peekit.core.media.ImageHash
import com.peekit.core.media.MediaExtractorPcmSource
import com.peekit.engine.ocr.TextEngine
import com.peekit.engine.speech.ModelUnavailableException
import com.peekit.engine.speech.PcmSource
import com.peekit.engine.speech.SpeechEngine
import com.peekit.engine.speech.VadFilter
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

/**
 * BroadcastReceiver wired to the notification Pause action.
 */
class PauseProcessingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        RunGate.stopBackground = true
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork(ProcessingScheduler.UNIQUE_WORK_NAME)
    }
}

/**
 * Resumable, checkpointed media processing worker.
 * - Images first, then newest videos.
 * - Reads the latest photos and videos, or everything if the user asked for it.
 * - Only one worker reads files at a time ([RunGate]).
 * - Checks battery (<15% stops unless charging), thermal status, and free storage before each step.
 * - Saves each speech segment and OCR entry immediately so interrupted work resumes cleanly.
 * - Handles Android 15+ mediaProcessing foreground service type and timeout gracefully.
 */
@HiltWorker
class MediaProcessingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val scanner: MediaStoreScanner,
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val speechSegmentDao: SpeechSegmentDao,
    private val screenTextDao: ScreenTextDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val healthMonitor: DeviceHealthMonitor,
    private val frameSampler: FrameSampler,
    private val speechEngine: SpeechEngine,
    private val textEngine: TextEngine,
) : CoroutineWorker(appContext, params) {

    private var activeStage: IndexStage = IndexStage.SPEECH
    private var activePositionMs: Long = 0L
    private var lastNotifiedMs: Long = 0L

    /** Needed on Android 10 and 11, where user-started work must be able to show a notification at once. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureNotificationChannel()
        return buildForegroundInfo("Getting ready", 0, 0)
    }

    override suspend fun doWork(): Result {
        val overrideCharging = inputData.getBoolean(KEY_OVERRIDE_CHARGING, false)
        val settings = preferencesRepository.settingsFlow.first()

        if (!overrideCharging && !settings.autoIndexingEnabled) {
            return Result.success()
        }

        val result = if (overrideCharging) {
            ensureNotificationChannel()
            runCatching { setForeground(buildForegroundInfo("Getting ready", 0, 0)) }
            // The user asked for this, so a background run gives way.
            RunGate.stopBackground = true
            RunGate.mutex.withLock {
                RunGate.stopBackground = false
                processQueue(settings, userStarted = true)
            }
        } else if (RunGate.mutex.tryLock()) {
            try {
                RunGate.stopBackground = false
                processQueue(settings, userStarted = false)
            } finally {
                RunGate.mutex.unlock()
            }
        } else {
            Result.success() // Another worker is already doing this.
        }

        if (ProcessingScheduler.TAG_TRIGGER in tags && result == Result.success()) {
            ProcessingScheduler.watchForNewFiles(applicationContext, afterCurrent = true)
        }
        return result
    }

    private suspend fun processQueue(settings: UserSettings, userStarted: Boolean): Result {
        indexJobDao.pauseInterrupted()
        indexJobDao.retryAfterUpdate(settings.currentEngineVersion)

        // 1. Discover any new/changed/deleted files
        try {
            scanner.syncSelectedFolders(
                selectedFolders = settings.selectedFolders,
                engineVersion = settings.currentEngineVersion,
                includeEverything = settings.includeEverything,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PrivacyLogger.e("Could not look for new files", "SYNC")
        }

        // 2. Check health before starting heavy work
        val health = healthMonitor.snapshot()
        if (health.isLowStorage) {
            PrivacyLogger.e("Paused: low device storage", "LOW_STORAGE")
            return Result.retry()
        }
        if (health.isLowBattery) {
            PrivacyLogger.e("Paused: battery below 15% and not charging", "LOW_BATTERY")
            return Result.retry()
        }
        if (health.isHot) {
            PrivacyLogger.e("Paused: device thermal status severe", "THERMAL_HOT")
            return Result.retry()
        }

        val mediaById = mediaDao.getAllAvailable().associateBy { it.id }
        val candidates = indexJobDao.getAll()
            .filter { it.status == IndexStatus.WAITING || it.status == IndexStatus.PAUSED }
            .mapNotNull { job -> mediaById[job.mediaId]?.let { it to job } }
            .sortedWith(
                compareBy<Pair<MediaItemEntity, IndexJobEntity>> {
                    if (it.first.type == MediaType.IMAGE) 0 else 1
                }.thenByDescending { it.first.dateAddedSec }
            )

        val startTime = System.currentTimeMillis()
        val speed = SpeedLog()
        try {
            for ((index, candidate) in candidates.withIndex()) {
                val (media, job) = candidate
                coroutineContext.ensureActive()
                if (!userStarted && RunGate.stopBackground) return Result.success()

                // Respect ordinary worker runtime limit by checkpointing and rescheduling.
                if (!userStarted && (System.currentTimeMillis() - startTime) > ORDINARY_RUN_BUDGET_MS) {
                    return Result.retry()
                }

                val loopHealth = healthMonitor.snapshot()
                if (loopHealth.isLowStorage || loopHealth.isLowBattery || loopHealth.isHot) {
                    indexJobDao.updateProgress(
                        mediaId = media.id,
                        status = IndexStatus.PAUSED,
                        stage = job.stage,
                        positionMs = job.positionMs,
                        errorCode = when {
                            loopHealth.isLowStorage -> "LOW_STORAGE"
                            loopHealth.isLowBattery -> "LOW_BATTERY"
                            else -> "THERMAL_HOT"
                        },
                        errorMessage = when {
                            loopHealth.isLowStorage -> "Paused because storage is low. Free up space to continue."
                            loopHealth.isLowBattery -> "Paused below 15% battery until charging."
                            else -> "Paused while the phone cools down."
                        },
                    )
                    return Result.retry()
                }

                if (media.type == MediaType.VIDEO && !userStarted && settings.chargeOnlyVideos && !loopHealth.isCharging) {
                    // Photos come first in the queue, so only videos are left. They wait for the charger.
                    ProcessingScheduler.continueWhenCharging(applicationContext)
                    return Result.success()
                }

                activeStage = job.stage
                activePositionMs = job.positionMs

                if (userStarted) notifyProgress("${index + 1} of ${candidates.size}: ${media.name}", index, candidates.size)
                val startedAt = SystemClock.elapsedRealtime()

                val ok = try {
                    if (media.type == MediaType.IMAGE) {
                        processImage(media)
                    } else {
                        processVideo(media, job.stage, job.positionMs, settings.preferredLanguage)
                    }
                } catch (e: ModelUnavailableException) {
                    indexJobDao.updateProgress(
                        mediaId = media.id,
                        status = IndexStatus.FAILED,
                        stage = activeStage,
                        positionMs = activePositionMs,
                        errorCode = e.code,
                        errorMessage = e.message,
                    )
                    false
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // This run is already cancelled, so the save must be protected or it would be skipped
                    // and the file would look busy forever.
                    withContext(NonCancellable) {
                        indexJobDao.updateProgress(
                            mediaId = media.id,
                            status = IndexStatus.PAUSED,
                            stage = activeStage,
                            positionMs = activePositionMs,
                        )
                    }
                    throw e
                } catch (t: Throwable) {
                    PrivacyLogger.e("Processing failed", t.javaClass.simpleName)
                    indexJobDao.updateProgress(
                        mediaId = media.id,
                        status = IndexStatus.FAILED,
                        stage = activeStage,
                        positionMs = activePositionMs,
                        errorCode = "PROCESSING_ERROR",
                        errorMessage = "Peekit could not read this file.",
                    )
                    false
                }

                if (ok) {
                    indexJobDao.updateProgress(
                        mediaId = media.id,
                        status = IndexStatus.DONE,
                        stage = IndexStage.DONE,
                        positionMs = media.durationMs,
                    )
                    speed.add(media, job, SystemClock.elapsedRealtime() - startedAt)
                }
            }
        } finally {
            withContext(NonCancellable) { speed.save() }
        }

        return Result.success()
    }

    /** Remembers how fast this phone is, so the time shown to the user is real. */
    private inner class SpeedLog {
        private var photos = 0
        private var photoTotalMs = 0L
        private var videoTotalMs = 0L
        private var videoLengthMs = 0L

        suspend fun add(media: MediaItemEntity, job: IndexJobEntity, tookMs: Long) {
            if (media.type == MediaType.IMAGE) {
                photos++
                photoTotalMs += tookMs
            } else if (job.stage == IndexStage.SPEECH && job.positionMs == 0L && media.durationMs > 1_000L) {
                videoTotalMs += tookMs
                videoLengthMs += media.durationMs
            }
            if (photos >= 25 || videoLengthMs >= 60_000L) save()
        }

        suspend fun save() {
            preferencesRepository.recordSpeed(
                photoMs = if (photos >= 5) photoTotalMs.toFloat() / photos else null,
                videoRatio = if (videoLengthMs >= 10_000L) videoTotalMs.toFloat() / videoLengthMs else null,
            )
            photos = 0
            photoTotalMs = 0L
            videoTotalMs = 0L
            videoLengthMs = 0L
        }
    }

    /** Android drops notifications that change too often, so update at most about once a second. */
    private suspend fun notifyProgress(title: String, progress: Int, max: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastNotifiedMs < 1_000L) return
        lastNotifiedMs = now
        try {
            setForeground(buildForegroundInfo(title, progress, max))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Android can refuse a foreground notification while the app is in the background.
        }
    }

    private suspend fun processImage(media: MediaItemEntity): Boolean {
        indexJobDao.updateProgress(media.id, IndexStatus.RUNNING, IndexStage.OCR, 0L)
        val bitmap = frameSampler.loadOrientedImage(Uri.parse(media.contentUri)) ?: run {
            indexJobDao.updateProgress(
                mediaId = media.id,
                status = IndexStatus.FAILED,
                stage = IndexStage.OCR,
                positionMs = 0L,
                errorCode = "FILE_UNREADABLE",
                errorMessage = "Could not open this image. It may have been moved or removed.",
            )
            return false
        }
        try {
            val blocks = textEngine.read(bitmap)
            screenTextDao.deleteForMedia(media.id)
            if (blocks.isNotEmpty()) {
                val combined = blocks.joinToString(" ") { it.text }
                screenTextDao.insert(
                    ScreenTextEntity(
                        mediaId = media.id,
                        startMs = 0L,
                        endMs = 0L,
                        text = combined,
                        latinText = TextNormalizer.toLatinTransliteration(combined),
                        boundingBoxesJson = "[]",
                    )
                )
            }
        } finally {
            bitmap.recycle()
        }
        return true
    }

    private suspend fun processVideo(
        media: MediaItemEntity,
        startStage: IndexStage,
        resumeMs: Long,
        preferredLanguage: String,
    ): Boolean {
        val uri = Uri.parse(media.contentUri)

        // Stage 1: Speech (if not already past speech stage)
        if (startStage == IndexStage.DISCOVER || startStage == IndexStage.SPEECH) {
            activeStage = IndexStage.SPEECH
            activePositionMs = resumeMs
            indexJobDao.updateProgress(media.id, IndexStatus.RUNNING, IndexStage.SPEECH, resumeMs)
            if (resumeMs == 0L) {
                speechSegmentDao.deleteWordsForMedia(media.id)
                speechSegmentDao.deleteForMedia(media.id)
            }

            val pcm = MediaExtractorPcmSource(applicationContext, uri, media.durationMs)
            val hasAudio = pcm.open()
            if (hasAudio) {
                try {
                    if (resumeMs > 0L) {
                        pcm.seekToMs(resumeMs)
                    }
                    val waveformSamples = mutableListOf<Float>()
                    val trackingSource = object : PcmSource {
                        override val durationMs: Long get() = pcm.durationMs
                        override val sampleRateHz: Int get() = pcm.sampleRateHz
                        override suspend fun read(buffer: FloatArray): Int {
                            val n = pcm.read(buffer)
                            if (n > 0 && waveformSamples.size < 120) {
                                val buckets = VadFilter.computeWaveformBuckets(buffer, n, 4)
                                waveformSamples.addAll(buckets)
                            }
                            return n
                        }
                        override fun positionMs(): Long = pcm.positionMs()
                        override suspend fun seekToMs(ms: Long) = pcm.seekToMs(ms)
                        override fun close() = pcm.close()
                    }

                    try {
                        speechEngine.transcribe(trackingSource, preferredLanguage) { seg ->
                            activePositionMs = seg.endMs
                            val segmentId = speechSegmentDao.insert(
                                SpeechSegmentEntity(
                                    mediaId = media.id,
                                    startMs = seg.startMs,
                                    endMs = seg.endMs,
                                    text = seg.text,
                                    latinText = TextNormalizer.toLatinTransliteration(seg.text),
                                    language = seg.language,
                                )
                            )
                            if (seg.words.isNotEmpty()) {
                                speechSegmentDao.insertWords(
                                    seg.words.mapIndexed { index, word ->
                                        com.peekit.core.data.db.SpeechWordEntity(
                                            segmentId = segmentId,
                                            mediaId = media.id,
                                            startMs = word.startMs,
                                            endMs = word.endMs,
                                            position = index,
                                            text = word.text,
                                        )
                                    }
                                )
                            }
                            indexJobDao.updateProgress(
                                mediaId = media.id,
                                status = IndexStatus.RUNNING,
                                stage = IndexStage.SPEECH,
                                positionMs = seg.endMs,
                            )
                        }
                    } catch (e: ModelUnavailableException) {
                        // Record warning but still run on-screen text OCR so video is searchable!
                        PrivacyLogger.e("Speech unavailable, continuing with OCR", e.code)
                    }

                    if (waveformSamples.isNotEmpty()) {
                        val serialized = waveformSamples.take(120).joinToString(",") {
                            String.format(java.util.Locale.US, "%.2f", it)
                        }
                        mediaDao.updateWaveform(media.id, serialized)
                    }
                } finally {
                    pcm.close()
                }
            }
            // Note: A video with no audio track is normal, not a failure — move straight to OCR.
        }

        // Stage 2: On-screen text (single MediaMetadataRetriever session for 5x-10x speedup)
        val ocrResumeMs = if (startStage == IndexStage.OCR) resumeMs else 0L
        activeStage = IndexStage.OCR
        activePositionMs = ocrResumeMs
        indexJobDao.updateProgress(media.id, IndexStatus.RUNNING, IndexStage.OCR, ocrResumeMs)
        if (ocrResumeMs == 0L) screenTextDao.deleteForMedia(media.id)

        // Files shared into Peekit arrive without a length, so read it from the video itself.
        val duration = if (media.durationMs > 0L) {
            media.durationMs
        } else {
            frameSampler.videoDurationMs(uri).also { if (it > 0L) mediaDao.updateDuration(media.id, it) }
        }
        if (duration > 0L) {
            var lastHash: Long? = null
            var activeText: String? = null
            var activeStartMs = 0L
            var t = ocrResumeMs
            val stepMs = if (duration > 30_000L) 3000L else 2000L
            frameSampler.openVideoSession(uri).use { session ->
                while (t < duration) {
                    coroutineContext.ensureActive()
                    val frame = session.frameAtMs(t, maxSidePx = 640)
                if (frame != null) {
                    try {
                        val hash = ImageHash.dHash(frame)
                        val prevHash = lastHash
                        if (prevHash == null || !ImageHash.isNearDuplicate(prevHash, hash)) {
                            lastHash = hash
                            val blocks = textEngine.read(frame)
                            val text = blocks.joinToString(" ") { it.text }.trim()
                            if (text.isNotEmpty()) {
                                if (activeText != null && activeText.equals(text, ignoreCase = true)) {
                                    // Same text stayed on screen; extend span
                                } else {
                                    if (activeText != null) {
                                        screenTextDao.insert(
                                            ScreenTextEntity(
                                                mediaId = media.id,
                                                startMs = activeStartMs,
                                                endMs = t,
                                                text = activeText,
                                                latinText = TextNormalizer.toLatinTransliteration(activeText),
                                            )
                                        )
                                    }
                                    activeText = text
                                    activeStartMs = t
                                }
                            } else if (activeText != null) {
                                screenTextDao.insert(
                                    ScreenTextEntity(
                                        mediaId = media.id,
                                        startMs = activeStartMs,
                                        endMs = t,
                                        text = activeText,
                                        latinText = TextNormalizer.toLatinTransliteration(activeText),
                                    )
                                )
                                activeText = null
                            }
                        }
                    } finally {
                        frame.recycle()
                    }
                }
                activePositionMs = t
                if ((t / 1000L) % 5L == 0L) {
                    indexJobDao.updateProgress(media.id, IndexStatus.RUNNING, IndexStage.OCR, t)
                }
                t += stepMs
            }
            }

            if (activeText != null) {
                screenTextDao.insert(
                    ScreenTextEntity(
                        mediaId = media.id,
                        startMs = activeStartMs,
                        endMs = duration,
                        text = activeText,
                        latinText = TextNormalizer.toLatinTransliteration(activeText),
                    )
                )
            }
        }
        return true
    }

    private fun ensureNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media processing",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shows progress while Peekit indexes videos and images on this phone."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundInfo(title: String, progress: Int, max: Int): ForegroundInfo {
        val pauseIntent = PendingIntent.getBroadcast(
            applicationContext,
            1001,
            Intent(applicationContext, PauseProcessingReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_peekit)
            .setColor(0xFF1F4BFF.toInt())
            .setContentTitle(title)
            .setContentText("Processed on this phone")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, max == 0)
            .addAction(android.R.drawable.ic_media_pause, "Pause", pauseIntent)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING,
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_OVERRIDE_CHARGING = "override_charging"
        const val CHANNEL_ID = "peekit_processing"
        const val NOTIFICATION_ID = 4201
        private const val ORDINARY_RUN_BUDGET_MS = 8L * 60L * 1000L // 8 min checkpoints
    }
}
