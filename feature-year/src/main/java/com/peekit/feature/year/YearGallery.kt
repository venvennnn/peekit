package com.peekit.feature.year

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hands the year page what it needs: when each photo or video was taken, and small pictures of them.
 * It reads the whole gallery's dates, not only the files Peekit has indexed, because dates are quick to read.
 */
@Singleton
class YearGallery @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /**
     * {"partial":false,"items":[[id, kind, time, seconds, exact], ...]}
     * kind: 0 photo, 1 screenshot, 2 video. exact: 1 when the camera saved the time.
     */
    fun json(): String {
        val out = StringBuilder(64 * 1024)
        out.append("{\"partial\":").append(isPartial()).append(",\"items\":[")
        var first = true
        for (video in listOf(false, true)) {
            read(video) { id, kind, timeMs, seconds, exact ->
                if (!first) out.append(',')
                first = false
                out.append('[').append(id).append(',').append(kind).append(',').append(timeMs).append(',')
                    .append(seconds).append(',').append(if (exact) 1 else 0).append(']')
            }
        }
        return out.append("]}").toString()
    }

    private fun read(video: Boolean, onItem: (id: Long, kind: Int, timeMs: Long, seconds: Long, exact: Boolean) -> Unit) {
        val columns = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            if (video) add(MediaStore.MediaColumns.DURATION)
        }.toTypedArray()
        context.contentResolver.query(collection(video), columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(4).orEmpty()
                if (path.startsWith(SAVE_FOLDER)) continue // Posters saved from here are not photos the user took.
                val taken = c.getLong(1)
                val exact = taken > OLDEST_REAL_DATE_MS
                val time = if (exact) taken else c.getLong(2) * 1000L
                if (time <= OLDEST_REAL_DATE_MS) continue
                val kind = when {
                    video -> 2
                    isScreenshot(c.getString(3).orEmpty(), path) -> 1
                    else -> 0
                }
                onItem(c.getLong(0), kind, time, if (video) c.getLong(5).coerceAtLeast(0L) / 1000L else 0L, exact)
            }
        }
    }

    /** A JPEG picture of one photo or video, or null when it is gone or cannot be read. */
    fun picture(video: Boolean, id: Long, sidePx: Int): ByteArray? = try {
        val bitmap = context.contentResolver.loadThumbnail(
            ContentUris.withAppendedId(collection(video), id),
            Size(sidePx, sidePx),
            null,
        )
        ByteArrayOutputStream(16 * 1024).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            bitmap.recycle()
            out.toByteArray()
        }
    } catch (e: IOException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    fun saveToGallery(name: String, png: ByteArray): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, SAVE_FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        var uri: Uri? = null
        return try {
            uri = resolver.insert(collection(video = false), values) ?: return false
            resolver.openOutputStream(uri)?.use { it.write(png) } ?: throw IOException("No output")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            true
        } catch (e: IOException) {
            uri?.let { discard(it) }
            false
        } catch (e: RuntimeException) {
            uri?.let { discard(it) }
            false
        }
    }

    private fun discard(uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
    }

    /** A copy other apps may read once, for the share sheet. */
    fun shareableCopy(name: String, png: ByteArray): Uri? = try {
        val folder = File(context.cacheDir, "shared_pictures").apply { mkdirs() }
        val file = File(folder, name)
        file.writeBytes(png)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (e: IOException) {
        null
    }

    private fun isPartial(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED

    private fun collection(video: Boolean): Uri =
        if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    companion object {
        internal const val SAVE_FOLDER = "Pictures/Peekit"
        private const val OLDEST_REAL_DATE_MS = 631_152_000_000L // 1990. Older dates come from broken files.
        private val SCREENSHOT = Regex("screen.?shot|^screen_", RegexOption.IGNORE_CASE)

        internal fun isScreenshot(name: String, path: String): Boolean =
            SCREENSHOT.containsMatchIn(name) || path.contains("screenshot", ignoreCase = true)
    }
}
