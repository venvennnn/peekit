package com.peekit.engine.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bundled offline ML Kit Text Recognition v2 engine supporting Latin and Devanagari scripts.
 * Does NOT support Tamil script; do not claim on-screen Tamil OCR support in UI.
 */
@Singleton
class MlKitTextEngine @Inject constructor() : TextEngine {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    override suspend fun read(bitmap: Bitmap): List<TextBlock> = withContext(Dispatchers.Default) {
        val input = InputImage.fromBitmap(bitmap, 0)
        val blocks = mutableListOf<TextBlock>()

        val latin = runCatching { latinRecognizer.process(input).await() }
        coroutineContext.ensureActive()
        val latinResult = latin.getOrNull()
        latinResult?.textBlocks?.forEach { block ->
            val cleaned = block.text.trim()
            if (cleaned.isNotEmpty()) {
                blocks.add(TextBlock(cleaned, block.boundingBox, languageHint = "latn"))
            }
        }

        val devanagari = runCatching { devanagariRecognizer.process(input).await() }
        coroutineContext.ensureActive()
        // One script can fail alone. When both fail, the file must not be marked as read.
        if (devanagari.isFailure) latin.getOrThrow()
        val devResult = devanagari.getOrNull()
        devResult?.textBlocks?.forEach { block ->
            val cleaned = block.text.trim()
            val hasDevanagari = cleaned.any { it.code in 0x0900..0x097F }
            if (cleaned.isNotEmpty() && hasDevanagari) {
                blocks.add(TextBlock(cleaned, block.boundingBox, languageHint = "hi"))
            }
        }

        // Deduplicate near-identical overlapping blocks from Latin/Devanagari passes
        blocks.distinctBy { it.text.lowercase().replace(Regex("\\s+"), " ") }
    }
}
