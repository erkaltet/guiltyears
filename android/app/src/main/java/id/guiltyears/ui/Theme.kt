package id.guiltyears.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AccentMagenta = Color(0xFFD6336C)
val AccentViolet = Color(0xFF8B5CF6)
val AccentAmber = Color(0xFFF59E0B)
val InkBlack = Color(0xFF121212)
val InkSurface = Color(0xFF1A1A1A)
val InkCard = Color(0xFF232323)

fun accentColor(name: String): Color = when (name) {
    "Violet" -> AccentViolet
    "Amber" -> AccentAmber
    else -> AccentMagenta
}

@Composable
fun GuiltyEarsTheme(accentName: String, content: @Composable () -> Unit) {
    val accent = accentColor(accentName)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = Color(0xFFB3B3B3),
            background = InkBlack,
            onBackground = Color(0xFFF5F5F5),
            surface = InkSurface,
            onSurface = Color(0xFFF5F5F5),
            surfaceVariant = InkCard,
            onSurfaceVariant = Color(0xFFA7A7A7),
            outline = Color(0xFF333333),
        ),
        content = content,
    )
}
