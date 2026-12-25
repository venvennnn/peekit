package com.momentiko.engine.ocr

import android.graphics.Bitmap
import android.graphics.Rect

data class TextBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val languageHint: String = "und",
) {
    constructor(text: String, rect: Rect?, languageHint: String = "und") : this(
        text = text,
        left = rect?.left ?: 0,
        top = rect?.top ?: 0,
        right = rect?.right ?: 0,
        bottom = rect?.bottom ?: 0,
        languageHint = languageHint,
    )
}

interface TextEngine {
    suspend fun read(bitmap: Bitmap): List<TextBlock>
}

/**
 * Placeholder interface reserved for future on-device visual/scene search (Section 7).
 * Intentionally NOT implemented or exposed in v1 UI.
 */
interface VisualEngine {
    suspend fun embed(bitmap: Bitmap): FloatArray
}
