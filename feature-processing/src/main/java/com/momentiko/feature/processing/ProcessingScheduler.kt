package com.momentiko.feature.processing

import android.content.Context
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules unique background indexing work.
 * Guarantees at most one heavy processing job runs at a time.
 */
@Singleton
class ProcessingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun enqueueDiscoveryAndProcessing(
        overrideCharging: Boolean = true,
        chargeOnlyVideos: Boolean = false,
    ) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(!overrideCharging)
            .setRequiresCharging(false)
            .build()

        val request = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
            .setInputData(workDataOf(MediaProcessingWorker.KEY_OVERRIDE_CHARGING to overrideCharging))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .apply {
                if (overrideCharging) {
                    setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }
            }
            .addTag(TAG_PROCESSING)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            if (overrideCharging) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun enqueueImageOnlyQuickPass() {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
            .setInputData(
                workDataOf(
                    MediaProcessingWorker.KEY_IMAGES_ONLY to true,
                    MediaProcessingWorker.KEY_OVERRIDE_CHARGING to false,
                )
            )
            .setConstraints(constraints)
            .addTag(TAG_PROCESSING)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_IMAGE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun registerMediaTriggers() {
        val contentConstraints = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(10, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(5, TimeUnit.MINUTES)
            .setRequiresBatteryNotLow(true)
            .build()

        val triggerRequest = OneTimeWorkRequestBuilder<MediaProcessingWorker>()
            .setConstraints(contentConstraints)
            .setInputData(workDataOf(MediaProcessingWorker.KEY_OVERRIDE_CHARGING to false))
            .addTag(TAG_TRIGGER)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_TRIGGER_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            triggerRequest,
        )

        val periodic = PeriodicWorkRequestBuilder<MediaProcessingWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .addTag(TAG_PERIODIC)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic,
        )
    }

    fun pauseProcessing() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        workManager.cancelUniqueWork(UNIQUE_IMAGE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "momentiko_unique_processing"
        const val UNIQUE_IMAGE_WORK_NAME = "momentiko_unique_image_processing"
        const val UNIQUE_TRIGGER_WORK_NAME = "momentiko_media_trigger"
        const val UNIQUE_PERIODIC_WORK_NAME = "momentiko_periodic_scan"
        const val TAG_PROCESSING = "processing"
        const val TAG_TRIGGER = "trigger"
        const val TAG_PERIODIC = "periodic"
    }
}
