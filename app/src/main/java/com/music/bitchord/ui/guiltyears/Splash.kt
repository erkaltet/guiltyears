package com.music.bitchord.ui.guiltyears

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val InkBlack = Color(0xFF0A0A0C)

private val SplashMagenta = Color(0xFFE91E8C)

private fun phase(progress: Float, start: Float, end: Float): Float =
    ((progress - start) / (end - start)).coerceIn(0f, 1f)

/**
 * GuiltyEars splash, drawn as a vector so it stays light: the horned
 * headphones appear, horns grow, the devil-tail cable draws itself
 * into its arrow, ear cups pulse once like bass, then it fades out.
 * Snappy (~1s total) and auto-finishing; system animator scale 0 skips it.
 */
@Composable
fun SplashOverlay(onDone: () -> Unit) {
    val context = LocalContext.current
    val animatorScale = remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    var finished by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (animatorScale == 0f) {
            onDone()
            return@LaunchedEffect
        }
        // Start on a real frame, not while the first composition is still
        // fighting cold-start work for the main thread: starting earlier
        // burned the animation behind dropped frames and the logo looked
        // static. Longer, too, so each phase is actually seen.
        withFrameNanos { }
        progress.animateTo(1f, tween(durationMillis = 750, easing = FastOutSlowInEasing))
        delay(60)
        fade.animateTo(0f, tween(durationMillis = 180))
        if (!finished) {
            finished = true
            onDone()
        }
    }

    if (animatorScale == 0f) return

    Box(
        Modifier
            .fillMaxSize()
            .background(InkBlack)
            .graphicsLayer { alpha = fade.value },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SplashMark({ progress.value }, Modifier.size(210.dp, 252.dp))
            Spacer(Modifier.height(18.dp))
            Text(
                "GuiltyEars",
                modifier = Modifier.graphicsLayer {
                    alpha = phase(progress.value, 0.55f, 0.9f)
                },
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            )
        }
    }
}

@Composable
private fun SplashMark(progressState: () -> Float, modifier: Modifier = Modifier) {
    // Progress is read inside the draw phase only: the splash redraws its
    // canvas per frame without recomposing, so cold-start work behind it
    // cannot starve the animation into looking static.
    Canvas(modifier) {
        val progress = progressState()
        // Design space: 200 x 240.
        val sx = size.width / 200f
        val sy = size.height / 240f
        fun p(x: Float, y: Float) = Offset(x * sx, y * sy)

        val bandPhase = phase(progress, 0f, 0.35f)
        val hornPhase = phase(progress, 0.25f, 0.5f)
        val cupPhase = phase(progress, 0.3f, 0.55f)
        val tailPhase = phase(progress, 0.5f, 0.88f)
        val pulsePhase = phase(progress, 0.85f, 1f)
        val pulse = 1f + 0.07f * kotlin.math.sin(pulsePhase * Math.PI).toFloat()

        // Headband.
        if (bandPhase > 0f) {
            drawArc(
                color = SplashMagenta,
                startAngle = 180f,
                sweepAngle = 180f * bandPhase,
                useCenter = false,
                topLeft = p(38f, 43f),
                size = Size(124f * sx, 124f * sy),
                style = Stroke(width = 13f * sx, cap = StrokeCap.Round),
            )
        }

        // Horns, growing from the band.
        if (hornPhase > 0f) {
            listOf(52f to -1f, 148f to 1f).forEach { (baseX, dir) ->
                scale(scaleX = hornPhase, scaleY = hornPhase, pivot = p(baseX, 58f)) {
                    val horn = Path().apply {
                        moveTo(baseX * sx, 62f * sy)
                        quadraticBezierTo(
                            (baseX + dir * 14f) * sx, 44f * sy,
                            (baseX + dir * 10f) * sx, 22f * sy,
                        )
                        quadraticBezierTo(
                            (baseX + dir * 2f) * sx, 42f * sy,
                            (baseX - dir * 8f) * sx, 56f * sy,
                        )
                        close()
                    }
                    drawPath(horn, SplashMagenta)
                }
            }
        }

        // Ear cups with one bass pulse at the end.
        if (cupPhase > 0f) {
            listOf(42f, 158f).forEach { centerX ->
                scale(
                    scaleX = cupPhase * pulse,
                    scaleY = cupPhase * pulse,
                    pivot = p(centerX, 128f),
                ) {
                    drawRoundRect(
                        color = SplashMagenta,
                        topLeft = p(centerX - 21f, 98f),
                        size = Size(42f * sx, 60f * sy),
                        cornerRadius = CornerRadius(20f * sx, 24f * sy),
                    )
                    drawOval(
                        color = InkBlack,
                        topLeft = p(centerX - 8f, 112f),
                        size = Size(16f * sx, 32f * sy),
                    )
                }
            }
        }

        // Devil-tail cable, drawn along its path into the arrow.
        if (tailPhase > 0f) {
            val tail = Path().apply {
                moveTo(158f * sx, 156f * sy)
                cubicTo(160f * sx, 196f * sy, 128f * sx, 222f * sy, 100f * sx, 210f * sy)
                cubicTo(76f * sx, 200f * sy, 82f * sx, 172f * sy, 102f * sx, 176f * sy)
                cubicTo(120f * sx, 180f * sy, 116f * sx, 204f * sy, 92f * sx, 214f * sy)
                cubicTo(70f * sx, 223f * sy, 52f * sx, 216f * sy, 42f * sx, 204f * sy)
            }
            val measure = PathMeasure()
            measure.setPath(tail, false)
            val segment = Path()
            measure.getSegment(0f, measure.length * tailPhase, segment, true)
            drawPath(
                segment,
                SplashMagenta,
                style = Stroke(width = 11f * sx, cap = StrokeCap.Round),
            )
            if (tailPhase > 0.92f) {
                val arrowScale = phase(tailPhase, 0.92f, 1f)
                scale(scaleX = arrowScale, scaleY = arrowScale, pivot = p(42f, 204f)) {
                    val arrow = Path().apply {
                        moveTo(24f * sx, 190f * sy)
                        lineTo(52f * sx, 196f * sy)
                        lineTo(40f * sx, 222f * sy)
                        lineTo(38f * sx, 206f * sy)
                        close()
                    }
                    drawPath(arrow, SplashMagenta)
                }
            }
        }
    }
}
