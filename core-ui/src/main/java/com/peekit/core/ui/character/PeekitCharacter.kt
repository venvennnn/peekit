package com.peekit.core.ui.character

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peekit.core.ui.motion.PeekitSprings
import com.peekit.core.ui.theme.PeekitColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.min
import kotlin.random.Random

enum class CharacterMood {
    IDLE,
    LOOKING,
    HAPPY,
    LOST,
    LISTENING,
    ASLEEP,
}

private val BodyPath: Path = PathParser().parsePathString(
    "M18 6h64a14 14 0 0 1 14 14v42a14 14 0 0 1-5 10.500L59 103a14 14 0 0 1-18 0L9 72.500A14 14 0 0 1 4 62V20A14 14 0 0 1 18 6z",
).toPath()

private val ShadePath: Path = PathParser().parsePathString(
    "M96 48v14a14 14 0 0 1-5 10.500L59 103a14 14 0 0 1-18 0L9 72.500A14 14 0 0 1 4 62V48c0 6 2 9 5 12l32 29a14 14 0 0 0 18 0l32-29c3-3 5-6 5-12z",
).toPath()

private val HappyEyes: Path = PathParser().parsePathString(
    "M22 45q11-15 22 0M56 45q11-15 22 0",
).toPath()

private val ShutEyes: Path = PathParser().parsePathString(
    "M23 42q10 8 20 0M57 42q10 8 20 0",
).toPath()

private val Smile: Path = PathParser().parsePathString("M43 63q7 6 14 0").toPath()
private val FlatMouth: Path = PathParser().parsePathString("M42 67q8-6 16 0").toPath()
private val Grin: Path = PathParser().parsePathString("M38 60h24c0 18-24 18-24 0z").toPath()
private val Tongue: Path = PathParser().parsePathString("M43 69c4-4 10-4 14 0-3 5-11 5-14 0z").toPath()

/**
 * Yellow playhead character drawn from the prototype SVG (`blip`).
 * Hidden from TalkBack. Reacts only to real events passed in by the caller.
 */
@Composable
fun PeekitCharacter(
    mood: CharacterMood,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    lookX: Float = 0f,
    lookY: Float = 0f,
    reducedMotion: Boolean = false,
    onTap: (() -> Unit)? = null,
) {
    val pupilX = remember { Animatable(0f) }
    val pupilY = remember { Animatable(0f) }
    var blink by remember { mutableFloatStateOf(1f) }
    val tiltTarget = when (mood) {
        CharacterMood.LOST -> -11f
        CharacterMood.ASLEEP -> 5f
        else -> 0f
    }
    val tilt = remember { Animatable(tiltTarget) }

    LaunchedEffect(lookX, lookY, mood, reducedMotion) {
        val spec = PeekitSprings.eyes<Float>()
        if (mood == CharacterMood.LOOKING && !reducedMotion) {
            pupilX.animateTo(lookX.coerceIn(-5.5f, 5.5f), spec)
            pupilY.animateTo(lookY.coerceIn(-5.5f, 5.5f), spec)
        } else {
            pupilX.animateTo(0f, spec)
            pupilY.animateTo(0f, spec)
        }
    }

    LaunchedEffect(tiltTarget, reducedMotion) {
        if (reducedMotion) tilt.snapTo(tiltTarget) else tilt.animateTo(tiltTarget, PeekitSprings.searchDock())
    }

    LaunchedEffect(mood, reducedMotion) {
        if (reducedMotion || mood != CharacterMood.IDLE) {
            blink = 1f
            return@LaunchedEffect
        }
        while (isActive) {
            delay(2300)
            if (Random.nextFloat() < 0.45f) {
                blink = 0.08f
                delay(110)
                blink = 1f
            }
        }
    }

    val tapModifier = if (onTap != null) {
        Modifier.pointerInput(onTap) { detectTapGestures { onTap() } }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .size(size)
            .aspectRatio(100f / 112f)
            .then(tapModifier)
            .clearAndSetSemantics { },
    ) {
        val sx = this.size.width / 100f
        val sy = this.size.height / 112f
        val s = min(sx, sy)
        withTransform({
            translate((this.size.width - 100f * s) / 2f, (this.size.height - 112f * s) / 2f)
            scale(s, s, pivot = Offset.Zero)
            rotate(tilt.value, pivot = Offset(50f, 56f))
        }) {
            drawPath(BodyPath, PeekitColors.Yellow)
            drawPath(ShadePath, Color(0xFFF0B51F))
            when (mood) {
                CharacterMood.HAPPY -> {
                    drawPath(
                        HappyEyes,
                        PeekitColors.Ink,
                        style = Stroke(width = 6f, cap = StrokeCap.Round),
                    )
                    drawPath(Grin, PeekitColors.Ink)
                    drawPath(Tongue, PeekitColors.Coral)
                }
                CharacterMood.LISTENING, CharacterMood.ASLEEP -> {
                    drawPath(
                        ShutEyes,
                        PeekitColors.Ink,
                        style = Stroke(width = 5.5f, cap = StrokeCap.Round),
                    )
                    drawPath(
                        Smile,
                        PeekitColors.Ink,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round),
                    )
                    if (mood == CharacterMood.ASLEEP) drawSleepMarks()
                }
                CharacterMood.LOST -> {
                    drawOpenEyes(0f, 0f, 1f)
                    drawPath(
                        FlatMouth,
                        PeekitColors.Ink,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round),
                    )
                }
                CharacterMood.IDLE, CharacterMood.LOOKING -> {
                    drawOpenEyes(pupilX.value, pupilY.value, blink)
                    drawPath(
                        Smile,
                        PeekitColors.Ink,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawOpenEyes(px: Float, py: Float, lid: Float) {
    val eyeH = 26f * lid
    val top = 42f - eyeH / 2f
    drawOval(Color.White, topLeft = Offset(20f, top), size = Size(26f, eyeH))
    drawOval(Color.White, topLeft = Offset(54f, top), size = Size(26f, eyeH))
    if (lid > 0.2f) {
        drawCircle(PeekitColors.Ink, radius = 7.5f, center = Offset(33f + px, 42f + py))
        drawCircle(PeekitColors.Ink, radius = 7.5f, center = Offset(67f + px, 42f + py))
        drawCircle(Color.White, radius = 2.4f, center = Offset(35.5f + px, 39.5f + py))
        drawCircle(Color.White, radius = 2.4f, center = Offset(69.5f + px, 39.5f + py))
    }
}

private fun DrawScope.drawSleepMarks() {
    val z = PathParser().parsePathString("M88-6h13L88 9h13").toPath()
    val z2 = PathParser().parsePathString("M106-28h9l-9 10h9").toPath()
    drawPath(z, PeekitColors.Cobalt, style = Stroke(width = 5f, cap = StrokeCap.Round))
    drawPath(z2, PeekitColors.Cobalt, style = Stroke(width = 5f, cap = StrokeCap.Round))
}

@Composable
fun rememberReducedMotion(): Boolean {
    val view = androidx.compose.ui.platform.LocalView.current
    val durationScale = android.provider.Settings.Global.getFloat(
        view.context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    return durationScale == 0f
}
