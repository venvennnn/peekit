package com.peekit.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.peekit.engine.speech.PcmSource
import com.peekit.core.data.util.PrivacyLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Streams decoded audio from a video URI as 16 kHz mono float PCM using MediaExtractor + MediaCodec.
 * Never buffers the full recording in memory.
 *
 * Returns [hasAudioTrack] = false cleanly when a video has no audio track (not an error).
 */
class MediaExtractorPcmSource(
    private val context: Context,
    private val uri: Uri,
    override val durationMs: Long,
) : PcmSource {

    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var inputSampleRate = 48_000
    private var channelCount = 1
    private var inputDone = false
    private var outputDone = false
    private var currentPosMs = 0L

    private var pendingMono: FloatArray = FloatArray(0)
    private var pendingOffset = 0
    private val bufferInfo = MediaCodec.BufferInfo()

    var hasAudioTrack: Boolean = false
        private set

    /** False when the video has no sound. A busy phone can refuse a decoder for a moment, so that is tried again. */
    suspend fun open(): Boolean {
        repeat(3) { attempt ->
            if (attempt > 0) delay(400L * attempt)
            openOnce()?.let { return it }
        }
        PrivacyLogger.e("Could not open the sound of a video", "AUDIO_UNREADABLE")
        return false
    }

    /** Null when something went wrong. */
    private fun openOnce(): Boolean? {
        val ext = MediaExtractor()
        var dec: MediaCodec? = null
        return try {
            ext.setDataSource(context, uri, null)
            val audioTrackIndex = (0 until ext.trackCount).firstOrNull { idx ->
                val mime = ext.getTrackFormat(idx).getString(MediaFormat.KEY_MIME) ?: ""
                mime.startsWith("audio/")
            }
            if (audioTrackIndex == null) {
                ext.release()
                hasAudioTrack = false
                return false
            }

            ext.selectTrack(audioTrackIndex)
            val format = ext.getTrackFormat(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            inputSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            dec = MediaCodec.createDecoderByType(mime)
            dec.configure(format, null, null, 0)
            dec.start()

            extractor = ext
            codec = dec
            hasAudioTrack = true
            true
        } catch (_: Throwable) {
            runCatching { dec?.release() }
            runCatching { ext.release() }
            hasAudioTrack = false
            null
        }
    }

    override suspend fun read(buffer: FloatArray): Int = withContext(Dispatchers.IO) {
        if (!hasAudioTrack) return@withContext -1
        val ext = extractor ?: return@withContext -1
        val dec = codec ?: return@withContext -1

        var written = 0
        while (written < buffer.size) {
            if (pendingOffset < pendingMono.size) {
                val copyCount = min(buffer.size - written, pendingMono.size - pendingOffset)
                System.arraycopy(pendingMono, pendingOffset, buffer, written, copyCount)
                pendingOffset += copyCount
                written += copyCount
                continue
            }

            if (outputDone) break

            if (!inputDone) {
                val inIdx = dec.dequeueInputBuffer(TIMEOUT_US)
                if (inIdx >= 0) {
                    val inBuf = dec.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        val size = ext.readSampleData(inBuf, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(
                                inIdx, 0, 0, 0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIdx, 0, size, ext.sampleTime, 0)
                            ext.advance()
                        }
                    }
                }
            }

            val outIdx = dec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            if (outIdx >= 0) {
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    outputDone = true
                }
                val outBuf = dec.getOutputBuffer(outIdx)
                if (outBuf != null && bufferInfo.size > 0) {
                    outBuf.position(bufferInfo.offset)
                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                    val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val totalShorts = shortBuf.remaining()
                    val frames = totalShorts / channelCount
                    if (frames > 0) {
                        val mono = FloatArray(frames)
                        for (f in 0 until frames) {
                            var sum = 0f
                            for (ch in 0 until channelCount) {
                                sum += shortBuf.get() / 32768f
                            }
                            mono[f] = (sum / channelCount).coerceIn(-1f, 1f)
                        }
                        pendingMono = resampleLinear(mono, inputSampleRate, sampleRateHz)
                        pendingOffset = 0
                    }
                    currentPosMs = (bufferInfo.presentationTimeUs / 1000L).coerceAtLeast(currentPosMs)
                }
                dec.releaseOutputBuffer(outIdx, false)
            }
        }

        if (written == 0 && outputDone) -1 else written
    }

    override fun positionMs(): Long = currentPosMs

    override suspend fun seekToMs(ms: Long) = withContext(Dispatchers.IO) {
        val ext = extractor ?: return@withContext
        val dec = codec ?: return@withContext
        val targetUs = ms.coerceAtLeast(0L) * 1000L
        ext.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        dec.flush()
        inputDone = false
        outputDone = false
        pendingMono = FloatArray(0)
        pendingOffset = 0
        currentPosMs = ms.coerceAtLeast(0L)
    }

    override fun close() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor?.release() }
        codec = null
        extractor = null
        hasAudioTrack = false
    }

    private fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        if (srcRate == dstRate || input.isEmpty()) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, input.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            out[i] = input[idx0] + (input[idx1] - input[idx0]) * frac
        }
        return out
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
    }
}
