package com.momentiko.core.media

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Creates a temporary 15-second clip around a matching moment using Media3 Transformer.
 */
@Singleton
class ClipExporter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun exportAroundMatch(
        sourceUri: Uri,
        centerMs: Long,
        durationMs: Long,
        clipLengthMs: Long = 15_000L,
    ): File = withContext(Dispatchers.Main) {
        val half = clipLengthMs / 2L
        val startMs = (centerMs - half).coerceAtLeast(0L)
        val endMs = if (durationMs > 0L) {
            (startMs + clipLengthMs).coerceAtMost(durationMs)
        } else {
            startMs + clipLengthMs
        }

        val clipsDir = File(context.cacheDir, "shared_clips").apply { mkdirs() }
        // Clean stale temp clips older than 24h
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        clipsDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }

        val outFile = File(clipsDir, "momentiko_clip_${System.currentTimeMillis()}.mp4")
        val mediaItem = MediaItem.Builder()
            .setUri(sourceUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()
        val edited = EditedMediaItem.Builder(mediaItem).build()

        suspendCancellableCoroutine { cont ->
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(outFile)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        outFile.delete()
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()

            cont.invokeOnCancellation {
                transformer.cancel()
                outFile.delete()
            }
            transformer.start(edited, outFile.absolutePath)
        }
    }
}
