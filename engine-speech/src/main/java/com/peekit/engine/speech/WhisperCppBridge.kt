package com.peekit.engine.speech

import android.content.Context
import com.peekit.core.data.model.SpeechModelOption
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin JNI wrapper around whisper.cpp native code (libpeekit_whisper.so).
 */
object WhisperCppBridge {
    private val loaded: Boolean = runCatching {
        System.loadLibrary("peekit_whisper")
        true
    }.getOrDefault(false)

    val isLibraryLoaded: Boolean get() = loaded

    fun isWhisperCompiledIn(): Boolean = if (loaded) {
        runCatching { nativeIsCompiled() }.getOrDefault(false)
    } else {
        false
    }

    fun initContext(modelPath: String): Long = if (loaded) nativeInitContext(modelPath) else 0L

    fun freeContext(handle: Long) {
        if (loaded && handle != 0L) nativeFreeContext(handle)
    }

    fun transcribeChunk(
        handle: Long,
        pcmData: FloatArray,
        language: String?,
        numThreads: Int,
    ): List<SpeechSegment> {
        if (!loaded || handle == 0L) return emptyList()
        val raw = nativeTranscribeChunk(handle, pcmData, language ?: "auto", numThreads)
        return raw.mapNotNull { entry ->
            // Format: "startMs|endMs|noSpeechProb|language|text||wordStart,wordEnd,word\u001f..."
            val split = entry.split("||", limit = 2)
            val parts = split[0].split('|', limit = 5)
            if (parts.size < 5) return@mapNotNull null
            val start = parts[0].toLongOrNull() ?: return@mapNotNull null
            val end = parts[1].toLongOrNull() ?: return@mapNotNull null
            val noSpeech = parts[2].toFloatOrNull() ?: 0f
            val lang = parts[3].ifBlank { "und" }
            val text = parts[4].trim()
            if (text.isEmpty()) return@mapNotNull null
            val words = if (split.size == 2 && split[1].isNotBlank()) {
                split[1].split('\u001f').mapNotNull { token ->
                    val bits = token.split(',', limit = 3)
                    if (bits.size < 3) return@mapNotNull null
                    val wStart = bits[0].toLongOrNull() ?: return@mapNotNull null
                    val wEnd = bits[1].toLongOrNull() ?: return@mapNotNull null
                    val wText = bits[2].trim()
                    if (wText.isEmpty()) null else SpeechWord(wStart, wEnd, wText)
                }
            } else {
                emptyList()
            }
            SpeechSegment(start, end, text, lang, noSpeech, words)
        }
    }

    private external fun nativeIsCompiled(): Boolean
    private external fun nativeInitContext(modelPath: String): Long
    private external fun nativeFreeContext(handle: Long)
    private external fun nativeTranscribeChunk(
        handle: Long,
        pcmData: FloatArray,
        language: String,
        numThreads: Int,
    ): Array<String>
}

data class InstalledModelStatus(
    val option: SpeechModelOption,
    val file: File,
    val isPresent: Boolean,
    val actualSizeBytes: Long,
    val nativeReady: Boolean,
)

@Singleton
class WhisperModelManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    fun modelFile(option: SpeechModelOption): File = File(modelsDir, option.fileName)

    @Synchronized
    fun ensureModelAvailable(option: SpeechModelOption): File {
        val target = modelFile(option)
        if (target.exists() && target.length() > 1_000_000L) {
            return target
        }
        // Copy bundled model from assets/models/<fileName> if present.
        runCatching {
            val assetPath = "models/${option.fileName}"
            context.assets.open(assetPath).use { input ->
                val tmp = File(modelsDir, "${option.fileName}.tmp")
                tmp.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                if (tmp.length() > 1_000_000L) {
                    tmp.renameTo(target)
                } else {
                    tmp.delete()
                }
            }
        }
        return target
    }

    fun status(option: SpeechModelOption): InstalledModelStatus {
        val file = ensureModelAvailable(option)
        val present = file.exists() && file.length() > 1_000_000L
        return InstalledModelStatus(
            option = option,
            file = file,
            isPresent = present,
            actualSizeBytes = if (file.exists()) file.length() else 0L,
            nativeReady = WhisperCppBridge.isWhisperCompiledIn(),
        )
    }

    fun allStatuses(): List<InstalledModelStatus> =
        SpeechModelOption.entries.map { status(it) }
}
