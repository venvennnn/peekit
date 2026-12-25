package com.momentiko.core.media

import android.graphics.Bitmap

/**
 * Cheap 64-bit difference hash (dHash) for skipping near-identical video frames
 * before running ML Kit OCR.
 */
object ImageHash {
    fun dHash(bitmap: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(bitmap, 9, 8, false)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val left = luma(scaled.getPixel(x, y))
                val right = luma(scaled.getPixel(x + 1, y))
                if (left > right) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        if (scaled !== bitmap) scaled.recycle()
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun isNearDuplicate(a: Long, b: Long, maxDistance: Int = 5): Boolean =
        hammingDistance(a, b) <= maxDistance

    private fun luma(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
