package com.ras4ek.ras4code.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ras4ek.ras4code.R
import com.ras4ek.ras4code.data.Prefs

/** NedoCode accent: neon mint-cyan. */
val Ras4Accent = Color(0xFF5EEAD4)
/** Red for every copy control. */
val Ras4Copy = Color(0xFFFF3D5A)

// Rubik ships with NedoCode as static TTFs so headings stay bold on Android 11 too.
val Rubik = FontFamily(
    Font(R.font.rubik_regular, FontWeight.Normal),
    Font(R.font.rubik_medium, FontWeight.Medium),
    Font(R.font.rubik_bold, FontWeight.SemiBold),
    Font(R.font.rubik_bold, FontWeight.Bold),
    Font(R.font.rubik_black, FontWeight.ExtraBold),
    Font(R.font.rubik_black, FontWeight.Black),
)

private val Ras4Typography = Typography(
    displayLarge = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Black, fontSize = 54.sp, lineHeight = 62.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Black, fontSize = 44.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 23.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    bodyMedium = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodySmall = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.15.sp),
    labelLarge = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0F766E), onPrimary = Color.White,
    primaryContainer = Color(0xFFA7F3EA), onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A6360), secondaryContainer = Color(0xFFCCE8E4), onSecondaryContainer = Color(0xFF051F1D),
    tertiary = Color(0xFF4B607C), tertiaryContainer = Color(0xFFD3E4FF), onTertiaryContainer = Color(0xFF071D34),
    background = Color(0xFFF7FAF9), onBackground = Color(0xFF151D1B),
    surface = Color(0xFFF7FAF9), onSurface = Color(0xFF151D1B),
    surfaceVariant = Color(0xFFDDE5E2), onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0F5F3),
    surfaceContainer = Color(0xFFEAF0EE), surfaceContainerHigh = Color(0xFFE4EAE8),
    surfaceContainerHighest = Color(0xFFDFE5E3),
)

private val DarkScheme = darkColorScheme(
    primary = Ras4Accent, onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048), onPrimaryContainer = Color(0xFFA7F3EA),
    secondary = Color(0xFFB0CCC7), secondaryContainer = Color(0xFF324B47), onSecondaryContainer = Color(0xFFCCE8E4),
    tertiary = Color(0xFFB3C8E8), tertiaryContainer = Color(0xFF334863), onTertiaryContainer = Color(0xFFD3E4FF),
    background = Color(0xFF0B0F0E), onBackground = Color(0xFFE1E6E4),
    surface = Color(0xFF0B0F0E), onSurface = Color(0xFFE1E6E4),
    surfaceVariant = Color(0xFF3F4946), onSurfaceVariant = Color(0xFFBFC9C5),
    surfaceContainerLowest = Color(0xFF060909), surfaceContainerLow = Color(0xFF121716),
    surfaceContainer = Color(0xFF161C1A), surfaceContainerHigh = Color(0xFF202725),
    surfaceContainerHighest = Color(0xFF2A3230),
)

/** Normalises a user-entered accent colour to #RRGGBB, or null when it is not a valid hex colour. */
fun normalizeAccent(raw: String): String? {
    val cleaned = raw.trim().removePrefix("#")
    if (!Regex("^[0-9a-fA-F]{6}$").matches(cleaned)) return null
    return "#" + cleaned.uppercase()
}

/** Parses a #RRGGBB colour, or null when malformed. */
fun customColor(raw: String): Color? {
    val hex = normalizeAccent(raw) ?: return null
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
}

private fun accentColor(raw: String): Color? = customColor(raw)

/** Picks the light or dark theme and keeps cards and sheets readable over a live background. */
@Composable
fun Ras4Theme(prefs: Prefs, content: @Composable () -> Unit) {
    val dark = prefs.theme != "light"
    val context = LocalContext.current
    val base = when {
        prefs.dynamic && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkScheme
        else -> LightScheme
    }
    val accent = accentColor(prefs.accent)
    val themed = if (accent == null) {
        base
    } else {
        val lightBase = base.background.luminance() > 0.5f
        base.copy(
            primary = accent,
            onPrimary = if (accent.luminance() > 0.55f) Color(0xFF001D1A) else Color.White,
            primaryContainer = if (lightBase) lerp(accent, Color.White, 0.72f) else lerp(accent, Color.Black, 0.55f),
            onPrimaryContainer = if (lightBase) lerp(accent, Color.Black, 0.75f) else lerp(accent, Color.White, 0.80f),
        )
    }
    val colours = if (activeBackdrop(prefs) == null) {
        themed
    } else {
        themed.copy(
            surface = themed.surface.copy(alpha = 0.94f),
            surfaceContainerLowest = themed.surfaceContainerLowest.copy(alpha = 0.90f),
            surfaceContainerLow = themed.surfaceContainerLow.copy(alpha = 0.93f),
            surfaceContainer = themed.surfaceContainer.copy(alpha = 0.95f),
            surfaceContainerHigh = themed.surfaceContainerHigh.copy(alpha = 0.97f),
            surfaceContainerHighest = themed.surfaceContainerHighest.copy(alpha = 0.98f),
        )
    }
    MaterialTheme(colorScheme = colours, typography = Ras4Typography, content = content)
}
