package id.guiltyears.ui.guiltyears

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.guiltyears.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PlumBlack = Color(0xFF0A0509)
private val Magenta = Color(0xFFE91E8C)

/**
 * GuiltyEars splash: the complete horned-headphones mark (horns, ear cups,
 * devil-tail cable with arrow) plus wordmark, shown whole from the first
 * frame with a short fade/scale settle, then hands over to the app.
 *
 * Deliberately no VideoView and no draw-on animation: on Fide's phone the
 * animated system icon froze half-drawn (no horns, partial tail) and the
 * video surface that followed stayed black, so the splash looked broken
 * and hung. A static complete logo cannot freeze half-drawn, and the
 * handover below is a plain timed delay that does not depend on a decoder,
 * a completion listener, or the animation finishing.
 *
 * Total time on screen: ~1.2s. No tap-to-skip needed.
 */
@Composable
fun SplashOverlay(onDone: () -> Unit) {
    val currentOnDone by rememberUpdatedState(onDone)
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.92f) }

    LaunchedEffect(Unit) {
        // Handover first, animation second: even if the animation somehow
        // never runs, the splash still leaves on time.
        launch {
            delay(1_200)
            currentOnDone()
        }
        launch {
            alpha.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
        }
        scale.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(PlumBlack),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                this.alpha = alpha.value
                scaleX = scale.value
                scaleY = scale.value
            },
        ) {
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(width = 175.dp, height = 210.dp),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White)) { append("Guilty") }
                    withStyle(SpanStyle(color = Magenta)) { append("Ears") }
                },
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            )
        }
    }
}
