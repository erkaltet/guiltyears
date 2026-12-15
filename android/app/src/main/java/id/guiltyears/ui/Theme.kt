package id.guiltyears.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.guiltyears.Track

val AccentMagenta = Color(0xFFFA2D48)
val AccentViolet = Color(0xFF8B5CF6)
val AccentAmber = Color(0xFFF59E0B)
val InkBlack = Color(0xFF0A0A0C)
val InkSurface = Color(0xFF161618)
val InkCard = Color(0xFF1E1E20)
val Hairline = Color.White.copy(alpha = 0.08f)
val GlassSurface = Color.White.copy(alpha = 0.10f)
val TextSecondary = Color.White.copy(alpha = 0.62f)

fun accentColor(name: String): Color = when (name) {
    "Violet" -> AccentViolet
    "Amber" -> AccentAmber
    else -> AccentMagenta
}

/** Deterministic artwork palette per track: muted, premium, never neon. */
private val ArtworkPalette = listOf(
    Color(0xFF6E2438), Color(0xFF274156), Color(0xFF2E4B3F),
    Color(0xFF5C4630), Color(0xFF3E3358), Color(0xFF54423A),
    Color(0xFF233D4D), Color(0xFF5A2E35),
)

fun artworkColor(track: Track): Color {
    val seed = (track.title + track.artist).hashCode()
    return ArtworkPalette[kotlin.math.abs(seed) % ArtworkPalette.size]
}

fun artworkColorSecondary(track: Track): Color {
    val seed = (track.artist + track.title).hashCode()
    return ArtworkPalette[kotlin.math.abs(seed / 7) % ArtworkPalette.size]
}

private val GuiltyTypography = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun GuiltyEarsTheme(accentName: String, content: @Composable () -> Unit) {
    val accent = accentColor(accentName)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = Color(0xFFB3B3B3),
            background = InkBlack,
            onBackground = Color.White,
            surface = InkSurface,
            onSurface = Color.White,
            surfaceVariant = InkCard,
            onSurfaceVariant = TextSecondary,
            outline = Color.White.copy(alpha = 0.16f),
        ),
        typography = GuiltyTypography,
        content = content,
    )
}
