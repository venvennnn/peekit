package com.peekit.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.svg.SvgDecoder
import coil3.video.VideoFrameDecoder
import com.peekit.feature.processing.ProcessingScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PeekitApp : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var processingScheduler: ProcessingScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(context: android.content.Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(PhoneThumbnailFetcher.Factory(context.applicationContext))
                add(VideoFrameDecoder.Factory())
                add(SvgDecoder.Factory())
            }
            .build()

    override fun onCreate() {
        super.onCreate()
        runCatching { processingScheduler.registerMediaTriggers() }
    }
}
