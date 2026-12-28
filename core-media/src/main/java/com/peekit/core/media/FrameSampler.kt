package com.peekit.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Extracts readable video frames (~1 fps) and full useful resolution still images
 * while respecting EXIF orientation.
 */
@Singleton
class FrameSampler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun loadOrientedImage(uri: Uri, maxSidePx: Int = 1920): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val maxDim = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > maxSidePx) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@runCatching null

            val rotation = context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f

            if (rotation == 0f) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotation) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            }
        }.getOrNull()
    }

    /** Length of a video in milliseconds, or 0 if it cannot be read. */
    suspend fun videoDurationMs(uri: Uri): Long = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun sampleFrameAtMs(
        uri: Uri,
        timestampMs: Long,
        maxSidePx: Int = 960,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val raw = retriever.getFrameAtTime(
                timestampMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            ) ?: return@withContext null

            val maxDim = max(raw.width, raw.height)
            if (maxDim <= maxSidePx) return@withContext raw
            val scale = maxSidePx.toFloat() / maxDim.toFloat()
            val w = (raw.width * scale).toInt().coerceAtLeast(1)
            val h = (raw.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(raw, w, h, true).also {
                if (it !== raw) raw.recycle()
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Keeps a single MediaMetadataRetriever open for the entire OCR pass over one video.
     * Avoids reopening and parsing the container on every single frame (5x-10x faster).
     */
    fun openVideoSession(uri: Uri): VideoFrameSession = VideoFrameSession(context, uri)

    class VideoFrameSession(context: Context, uri: Uri) : AutoCloseable {
        private val retriever = MediaMetadataRetriever()
        private val opened: Boolean = runCatching {
            retriever.setDataSource(context, uri)
            true
        }.getOrDefault(false)

        fun frameAtMs(timestampMs: Long, maxSidePx: Int = 640): Bitmap? {
            if (!opened) return null
            return try {
                val raw = retriever.getFrameAtTime(
                    timestampMs.coerceAtLeast(0L) * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                ) ?: return null
                val maxDim = max(raw.width, raw.height)
                if (maxDim <= maxSidePx) return raw
                val scale = maxSidePx.toFloat() / maxDim.toFloat()
                val w = (raw.width * scale).toInt().coerceAtLeast(1)
                val h = (raw.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, w, h, true).also {
                    if (it !== raw) raw.recycle()
                }
            } catch (_: Throwable) {
                null
            }
        }

        override fun close() {
            runCatching { retriever.release() }
        }
    }
}
