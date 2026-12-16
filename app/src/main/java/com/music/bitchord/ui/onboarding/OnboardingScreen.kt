package com.music.bitchord.ui.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_google_g
import com.music.bitchord.sharedui.resources.ic_logo
import com.music.bitchord.ui.player.MESH_CYCLE_MILLIS
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.MeshPalette
import com.music.bitchord.ui.player.cyclingMeshPalette
import org.jetbrains.compose.resources.painterResource

/**
 * The welcome page: the GuiltyEars mark over an optional YouTube sign-in.
 *
 * Shown once — to new installs and, because the flag it sets is new, to anyone
 * updating from a build without it. Sign-in is optional: skipping goes
 * straight in anonymously, and an account that is already signed in finishes
 * the welcome on its own instead of being asked to connect what is connected.
 *
 * Always drawn dark, whatever the theme, for the same reason Replay is: the
 * mesh is colour, and white type is what sits on colour. The mesh stays in
 * GuiltyEars' own magenta-on-plum family rather than cycling the rainbow.
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    /** Opens the Google sign-in. The caller finishes onboarding once it lands. */
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // "Sign in with Google" goes through the app's own sign-in WebView, raised
    // over this page; the account landing is what ends the welcome.
    LaunchedEffect(signedIn) {
        if (signedIn) onFinish()
    }

    val palette = cyclingMeshPalette(GuiltyEarsPalettes)

    Box(
        modifier
            .fillMaxSize()
            .background(Color(0xFF0A0509)),
    ) {
        MeshGradientBackground(
            palette = palette,
            trackKey = "onboarding",
            continuous = true,
            driftMillis = 6_000,
            colorFadeMillis = MESH_CYCLE_MILLIS,
        )
        // The mesh carries its own light scrim for a player's controls; two
        // full-width buttons and a paragraph want the foot of it a shade deeper.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.05f),
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.45f),
                    ),
                ),
        )

        Box(
            Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 28.dp),
            ) {
                Spacer(Modifier.height(64.dp))
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier.size(width = 76.dp, height = 91.dp),
                )
                Spacer(Modifier.height(28.dp))
                Title(stringResource(R.string.onboarding_title))
                Spacer(Modifier.height(18.dp))
                Text(
                    text = stringResource(R.string.onboarding_connect_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.W700,
                    color = Color.White,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.onboarding_connect_body),
                    style = MaterialTheme.typography.bodyLarge,
                    fontSize = 17.sp,
                    lineHeight = 23.sp,
                    color = Color.White.copy(alpha = 0.72f),
                )

                Spacer(Modifier.weight(1f))

                PillButton(
                    label = stringResource(R.string.onboarding_sign_in_google),
                    onClick = onSignIn,
                    primary = true,
                    leading = {
                        Image(
                            painter = painterResource(Res.drawable.ic_google_g),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                PillButton(
                    label = stringResource(R.string.onboarding_skip_sign_in),
                    onClick = onFinish,
                    primary = false,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Replay's heading, scaled up: the one line the page exists to say. */
@Composable
private fun Title(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge.copy(
            fontSize = 40.sp,
            lineHeight = 44.sp,
            letterSpacing = (-1.2).sp,
        ),
        color = Color.White,
    )
}

/**
 * A full-width capsule. Primary is white on the mesh; secondary is the same
 * shape in frosted white, so the pair reads as a choice rather than a button
 * and an afterthought.
 */
@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 17.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/** Mommy magenta over plum-black, breathing between close shades of itself. */
private val GuiltyEarsPalettes = listOf(
    MeshPalette(listOf(Color(0xFFE91E8C), Color(0xFFB30F68), Color(0xFF7A1E5C), Color(0xFF25121E))),
    MeshPalette(listOf(Color(0xFFFF4FA3), Color(0xFFD81B7A), Color(0xFF5C1440), Color(0xFF160A12))),
    MeshPalette(listOf(Color(0xFFC2187A), Color(0xFF8E1455), Color(0xFFE91E8C), Color(0xFF2E0F22))),
    MeshPalette(listOf(Color(0xFFF06292), Color(0xFFB30F68), Color(0xFF4A1030), Color(0xFF0A0509))),
)
