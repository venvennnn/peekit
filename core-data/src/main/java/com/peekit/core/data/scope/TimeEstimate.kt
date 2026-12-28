package com.peekit.core.data.scope

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * How fast this phone has been so far. Null until something has been measured.
 *
 * @property photoMs milliseconds to read one photo.
 * @property videoRatio time spent on a video divided by the length of that video.
 */
data class ProcessingSpeed(
    val photoMs: Float? = null,
    val videoRatio: Float? = null,
)

data class TimeEstimate(
    val lowMs: Long,
    val highMs: Long,
    /** True when this comes from the real speed of this phone, not from a first guess. */
    val measured: Boolean,
) {
    /** For example "10 to 25 minutes", "about 3 hours" or "less than a minute". */
    fun label(): String {
        if (highMs < MINUTE) return "less than a minute"
        val unit: Long
        val name: String
        when {
            highMs < 100 * MINUTE -> { unit = MINUTE; name = "minute" }
            highMs < 60 * HOUR -> { unit = HOUR; name = "hour" }
            else -> { unit = DAY; name = "day" }
        }
        val high = tidy(ceil(highMs.toDouble() / unit).toLong(), up = true)
        val low = tidy(floor(lowMs.toDouble() / unit).toLong(), up = false).coerceIn(1L, high)
        return if (low == high) {
            "about $high $name${if (high == 1L) "" else "s"}"
        } else {
            "$low to $high ${name}s"
        }
    }

    /** 17 becomes 15 or 20: a guess should not look exact. */
    private fun tidy(value: Long, up: Boolean): Long {
        if (value <= 10L) return value.coerceAtLeast(1L)
        val step = 5L
        return if (up) (value + step - 1) / step * step else value / step * step
    }

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR

        // First guess, before this phone has done any work: from a fast phone to a slow one.
        private const val PHOTO_MS_FAST = 300f
        private const val PHOTO_MS_SLOW = 1_200f
        private const val VIDEO_RATIO_FAST = 0.3f
        private const val VIDEO_RATIO_SLOW = 1.2f

        // Once measured, leave room for a warm phone or longer videos.
        private const val MEASURED_LOW = 0.8f
        private const val MEASURED_HIGH = 1.35f

        fun of(load: LibraryLoad, speed: ProcessingSpeed): TimeEstimate {
            val photo = speed.photoMs
            val ratio = speed.videoRatio
            val photoLow = photo?.times(MEASURED_LOW) ?: PHOTO_MS_FAST
            val photoHigh = photo?.times(MEASURED_HIGH) ?: PHOTO_MS_SLOW
            val videoLow = ratio?.times(MEASURED_LOW) ?: VIDEO_RATIO_FAST
            val videoHigh = ratio?.times(MEASURED_HIGH) ?: VIDEO_RATIO_SLOW
            return TimeEstimate(
                lowMs = (load.photos * photoLow.toDouble() + load.videoMs * videoLow.toDouble()).roundToLong(),
                highMs = (load.photos * photoHigh.toDouble() + load.videoMs * videoHigh.toDouble()).roundToLong(),
                measured = (load.photos == 0 || photo != null) && (load.videoMs == 0L || ratio != null),
            )
        }
    }
}
