package id.guiltyears.ui.guiltyears

import android.net.Uri
import android.widget.VideoView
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import id.guiltyears.R
import kotlinx.coroutines.delay

private val PlumBlack = Color(0xFF0A0509)

/**
 * GuiltyEars splash: a short rendered video (res/raw/splash.mp4, ~1s, 42 KB)
 * of the horned-headphones mark drawing itself into its devil-tail arrow over
 * the wordmark. It replaced a Compose Canvas version that could freeze
 * half-drawn on a cold start, when the main thread was too busy for its
 * Animatable to advance — a video plays on the decoder, not the UI thread.
 *
 * No tap-to-skip: it finishes on its own in about a second. If playback
 * fails for any reason the static mark shows instead and a timeout still
 * hands over to the app, so the splash can never trap anyone.
 */
@Composable
fun SplashOverlay(onDone: () -> Unit) {
    var videoFailed by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val finish = {
        if (!done) {
            done = true
            onDone()
        }
    }

    // Hard ceiling whatever the decoder does: video is ~1.03s, so 1.6s is
    // generous without ever feeling stuck.
    LaunchedEffect(Unit) {
        delay(1_600)
        finish()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(PlumBlack),
        contentAlignment = Alignment.Center,
    ) {
        if (videoFailed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier.size(width = 175.dp, height = 210.dp),
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    "GuiltyEars",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                )
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    // The splash must never be the thing that crashes the
                    // launch: any decoder/View failure falls back to the
                    // static mark above, and the timeout still hands over.
                    val view = VideoView(ctx)
                    runCatching {
                        view.apply {
                            setOnPreparedListener { player ->
                                player.isLooping = false
                                runCatching { start() }
                                    .onFailure { videoFailed = true }
                            }
                            setOnCompletionListener { finish() }
                            setOnErrorListener { _, _, _ ->
                                videoFailed = true
                                true
                            }
                            setVideoURI(
                                Uri.parse("android.resource://${ctx.packageName}/${R.raw.splash}"),
                            )
                        }
                    }.onFailure { videoFailed = true }
                    view
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
