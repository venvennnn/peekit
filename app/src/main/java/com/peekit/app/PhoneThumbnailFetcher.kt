package com.peekit.app

import android.content.Context
import android.provider.MediaStore
import android.util.Size
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/**
 * Uses the small pictures Android already keeps for every photo and video. Without this, a grid
 * opens each full photo and decodes a frame of each video, which makes scrolling stutter.
 */
class PhoneThumbnailFetcher private constructor(
    private val context: Context,
    private val uri: android.net.Uri,
    private val sidePx: Int,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = runInterruptible(Dispatchers.IO) {
        try {
            val bitmap = context.contentResolver.loadThumbnail(uri, Size(sidePx, sidePx), null)
            ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
        } catch (e: IOException) {
            null // No thumbnail for this file. Coil then opens the file itself.
        } catch (e: SecurityException) {
            null
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != "content" || data.authority != MediaStore.AUTHORITY) return null
            val side = maxOf(options.size.width.pxOrElse { Int.MAX_VALUE }, options.size.height.pxOrElse { Int.MAX_VALUE })
            if (side > LARGEST_THUMBNAIL_PX) return null
            return PhoneThumbnailFetcher(context, android.net.Uri.parse(data.toString()), side.coerceAtLeast(96))
        }
    }

    private companion object {
        const val LARGEST_THUMBNAIL_PX = 1024
    }
}
