package id.guiltyears.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.guiltyears.R
import id.guiltyears.data.settings.AppFont
import id.guiltyears.data.settings.AppThemePalette
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

// GuiltyEars identity: Mommy magenta over plum-black. The accent is the
// brand, not a borrowed music-app red; surfaces carry a faint plum tint so
// even artwork-free screens read as GuiltyEars rather than neutral black.
val GuiltyMagenta = Color(0xFFE91E8C)
val GuiltyMagentaDeep = Color(0xFFB30F68)
val AccentRed = GuiltyMagenta

private val DarkColors = darkColorScheme(
    primary = GuiltyMagenta,
    onPrimary = Color.White,
    secondary = Color(0xFFFF7AC0),
    onSecondary = Color(0xFF2B0018),
    tertiary = Color(0xFF9B5DE5),
    background = Color(0xFF160A14),
    onBackground = Color(0xFFF7EEF3),
    surface = Color(0xFF241222),
    onSurface = Color(0xFFF7EEF3),
    surfaceVariant = Color(0xFF38203A),
    onSurfaceVariant = Color(0xFFC9AEC0),
    outline = Color(0xFF3A1E2E),
)

private val LightColors = lightColorScheme(
    primary = GuiltyMagentaDeep,
    onPrimary = Color.White,
    secondary = Color(0xFF8E0C52),
    onSecondary = Color.White,
    tertiary = Color(0xFF6D28A8),
    background = Color(0xFFFFF7FB),
    onBackground = Color(0xFF22101A),
    surface = Color(0xFFFFEFF6),
    onSurface = Color(0xFF22101A),
    surfaceVariant = Color(0xFFF6DFEB),
    onSurfaceVariant = Color(0xFF715264),
    outline = Color(0xFFE3C3D4),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val GuiltyEarsTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 36.sp, letterSpacing = (-1.1).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 31.sp, letterSpacing = (-0.9).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

private val BlackDarkColors = darkColorScheme(
    primary = GuiltyMagenta,
    onPrimary = Color.White,
    secondary = Color(0xFFFF7AC0),
    onSecondary = Color(0xFF1A0010),
    tertiary = Color(0xFF9B5DE5),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF0A0A0C),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF18181C),
    onSurfaceVariant = Color(0xFFA8A8B3),
    outline = Color(0xFF28282E),
)

private val BlackLightColors = lightColorScheme(
    primary = Color(0xFF141418),
    onPrimary = Color.White,
    secondary = Color(0xFF3A3A44),
    onSecondary = Color.White,
    tertiary = Color(0xFF52525E),
    background = Color(0xFFFAFAFC),
    onBackground = Color(0xFF0E0E12),
    surface = Color(0xFFF2F2F5),
    onSurface = Color(0xFF0E0E12),
    surfaceVariant = Color(0xFFE4E4EA),
    onSurfaceVariant = Color(0xFF545460),
    outline = Color(0xFFD0D0DA),
)

private val MetallicDarkColors = darkColorScheme(
    primary = Color(0xFFB8C4D4),
    onPrimary = Color(0xFF10141A),
    secondary = Color(0xFF8EA0B8),
    onSecondary = Color(0xFF0E1318),
    tertiary = Color(0xFFD2DCE8),
    background = Color(0xFF111418),
    onBackground = Color(0xFFECEFF4),
    surface = Color(0xFF1B2028),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF29313D),
    onSurfaceVariant = Color(0xFFA7B3C2),
    outline = Color(0xFF3A4554),
)

private val MetallicLightColors = lightColorScheme(
    primary = Color(0xFF475569),
    onPrimary = Color.White,
    secondary = Color(0xFF64748B),
    onSecondary = Color.White,
    tertiary = Color(0xFF334155),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF12161C),
    surface = Color(0xFFEAEFF4),
    onSurface = Color(0xFF12161C),
    surfaceVariant = Color(0xFFDCE3EC),
    onSurfaceVariant = Color(0xFF4B5868),
    outline = Color(0xFFC2CCD8),
)

private val MikuTeal = Color(0xFF39C5BB)
private val MikuTealDeep = Color(0xFF137A7F)

private val MikuDarkColors = darkColorScheme(
    primary = MikuTeal,
    onPrimary = Color(0xFF002422),
    secondary = Color(0xFF7BE8DF),
    onSecondary = Color(0xFF002220),
    tertiary = Color(0xFFE12885),
    background = Color(0xFF0A1416),
    onBackground = Color(0xFFECF8F7),
    surface = Color(0xFF122124),
    onSurface = Color(0xFFECF8F7),
    surfaceVariant = Color(0xFF1D3338),
    onSurfaceVariant = Color(0xFF9FC7C4),
    outline = Color(0xFF28454B),
)

private val MikuLightColors = lightColorScheme(
    primary = MikuTealDeep,
    onPrimary = Color.White,
    secondary = Color(0xFF1F9D95),
    onSecondary = Color.White,
    tertiary = Color(0xFFC41E72),
    background = Color(0xFFF3FCFB),
    onBackground = Color(0xFF0D2022),
    surface = Color(0xFFE6F7F5),
    onSurface = Color(0xFF0D2022),
    surfaceVariant = Color(0xFFD1EFEA),
    onSurfaceVariant = Color(0xFF3C6366),
    outline = Color(0xFFAEDBD5),
)

private fun customColorScheme(seedArgb: Int, darkTheme: Boolean): ColorScheme {
    val seed = Color(seedArgb)
    val onSeed = if (seed.luminance() > 0.45f) Color(0xFF101014) else Color.White
    return if (darkTheme) {
        val bg = lerp(Color(0xFF0D0D10), seed, 0.08f)
        val surf = lerp(Color(0xFF18181E), seed, 0.12f)
        val surfVar = lerp(Color(0xFF262630), seed, 0.18f)
        val outline = lerp(Color(0xFF343440), seed, 0.22f)
        darkColorScheme(
            primary = seed,
            onPrimary = onSeed,
            secondary = lerp(seed, Color.White, 0.28f),
            onSecondary = Color(0xFF101014),
            tertiary = lerp(seed, Color(0xFF9B5DE5), 0.35f),
            background = bg,
            onBackground = Color(0xFFF5F3F6),
            surface = surf,
            onSurface = Color(0xFFF5F3F6),
            surfaceVariant = surfVar,
            onSurfaceVariant = lerp(Color(0xFFB8B4BC), seed, 0.15f),
            outline = outline,
        )
    } else {
        val primary = if (seed.luminance() > 0.6f) lerp(seed, Color.Black, 0.28f) else seed
        val onPrimary = if (primary.luminance() > 0.45f) Color(0xFF101014) else Color.White
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = lerp(primary, Color.Black, 0.15f),
            onSecondary = Color.White,
            tertiary = lerp(primary, Color(0xFF6D28A8), 0.35f),
            background = lerp(Color(0xFFFCFBFC), seed, 0.04f),
            onBackground = Color(0xFF18141A),
            surface = lerp(Color(0xFFF6F4F7), seed, 0.07f),
            onSurface = Color(0xFF18141A),
            surfaceVariant = lerp(Color(0xFFECE8EE), seed, 0.12f),
            onSurfaceVariant = lerp(Color(0xFF56505A), seed, 0.18f),
            outline = lerp(Color(0xFFD4CED8), seed, 0.18f),
        )
    }
}

@Composable
fun GuiltyEarsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    palette: AppThemePalette = AppThemePalette.DEFAULT,
    customColorArgb: Int = 0xFFE91E8C.toInt(),
    content: @Composable () -> Unit,
) {
    val colorScheme = when (palette) {
        AppThemePalette.DEFAULT -> if (darkTheme) DarkColors else LightColors
        AppThemePalette.BLACK -> if (darkTheme) BlackDarkColors else BlackLightColors
        AppThemePalette.METALLIC -> if (darkTheme) MetallicDarkColors else MetallicLightColors
        AppThemePalette.MIKU_TEAL -> if (darkTheme) MikuDarkColors else MikuLightColors
        AppThemePalette.CUSTOM -> customColorScheme(customColorArgb, darkTheme)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = when (font) {
            AppFont.DEFAULT -> GuiltyEarsTypography
            AppFont.LEGACY -> LegacyTypography
        },
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

