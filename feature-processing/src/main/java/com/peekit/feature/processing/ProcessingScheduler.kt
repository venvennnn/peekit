package com.peekit.feature.processing

import android.content.Context
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules background reading of the user's files.
 * [RunGate] makes sure only one of these workers reads files at a time.
 */
@Singleton
class ProcessingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    /** True while any worker is running. */
    val isWorking: Flow<Boolean>
        get() = workManager.getWorkInfosByTagFlow(TAG_PROCESSING)
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
            .distinctUntilChanged()

    /** The user asked for it, so start straight away, on battery too. */
    fun processNow() {
        val request = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
            .setInputData(workDataOf(MediaProcessingWorker.KEY_OVERRIDE_CHARGING to true))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG_PROCESSING)
            .build()
        workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /** Something changed (a folder, a shared file). Pick it up quietly, following the charging rule. */
    fun processInBackground() {
        val request = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG_PROCESSING)
            .build()
        workManager.enqueueUniqueWork(UNIQUE_BACKGROUND_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun registerMediaTriggers() {
        watchForNewFiles(context, afterCurrent = false)

        val periodic = PeriodicWorkRequestBuilder<MediaProcessingWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            // The first check is not due while the app is still opening.
            .setInitialDelay(1, TimeUnit.HOURS)
            .addTag(TAG_PROCESSING)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic,
        )
    }

    fun pauseProcessing() {
        RunGate.stopBackground = true
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "peekit_unique_processing"
        const val UNIQUE_BACKGROUND_WORK_NAME = "peekit_background_processing"
        const val UNIQUE_CHARGING_WORK_NAME = "peekit_when_charging"
        const val UNIQUE_TRIGGER_WORK_NAME = "peekit_media_trigger"
        const val UNIQUE_PERIODIC_WORK_NAME = "peekit_periodic_scan"
        const val TAG_PROCESSING = "processing"
        const val TAG_TRIGGER = "trigger"

        /**
         * Runs once when a photo or video is added. A trigger fires only once, so the worker calls
         * this again with [afterCurrent] when it finishes.
         */
        internal fun watchForNewFiles(context: Context, afterCurrent: Boolean) {
            val request = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
                        .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
                        .setTriggerContentUpdateDelay(10, TimeUnit.SECONDS)
                        .setTriggerContentMaxDelay(5, TimeUnit.MINUTES)
                        .build()
                )
                .addTag(TAG_PROCESSING)
                .addTag(TAG_TRIGGER)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_TRIGGER_WORK_NAME,
                // Replacing here would cancel a run that is already going.
                if (afterCurrent) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }

        internal fun continueWhenCharging(context: Context) {
            val request = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
                .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
                .addTag(TAG_PROCESSING)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_CHARGING_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
