package com.peekit.core.ui.motion

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Spring values converted from the Peekit prototype.
 * stiffness = (2π ÷ response)²
 */
object PeekitSprings {
    fun <T> cardsMove(): SpringSpec<T> = spring(dampingRatio = 0.78f, stiffness = 187f)
    fun <T> cardAppear(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 273f)
    fun <T> cardLeave(): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = 987f)
    fun <T> searchDock(): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = 224f)
    fun <T> pictureOpen(): SpringSpec<T> = spring(dampingRatio = 0.80f, stiffness = 187f)
    fun <T> pictureClose(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 305f)
    fun <T> playheadSeek(): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = 504f)
    fun <T> leap(stiffness: Float): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = stiffness.coerceIn(110f, 305f))
    fun <T> transcriptFollow(): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = 158f)
    fun <T> selectorPill(): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = 584f)
    fun <T> unlockSheet(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 305f)
    fun <T> peekPop(): SpringSpec<T> = spring(dampingRatio = 0.42f, stiffness = 224f)
    fun <T> eyes(): SpringSpec<T> = spring(dampingRatio = 1.00f, stiffness = 400f)

    const val CARD_STAGGER_MS = 28L
    const val HIGHLIGHT_SWIPE_MS = 420
}
