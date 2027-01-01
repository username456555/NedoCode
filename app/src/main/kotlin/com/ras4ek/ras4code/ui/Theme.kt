package com.ras4ek.ras4code.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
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

// Pure #000000 everywhere: AMOLED pixels switch off completely.
private val AmoledScheme = darkColorScheme(
    primary = Ras4Accent, onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF0B3B35), onPrimaryContainer = Color(0xFFB8FFF5),
    secondary = Color(0xFF9FD8CF), secondaryContainer = Color(0xFF11302C), onSecondaryContainer = Color(0xFFD0F6F0),
    tertiary = Color(0xFFB9C8FF), tertiaryContainer = Color(0xFF1C2A52), onTertiaryContainer = Color(0xFFDDE4FF),
    background = Color.Black, onBackground = Color(0xFFE8ECEB),
    surface = Color.Black, onSurface = Color(0xFFE8ECEB),
    surfaceVariant = Color(0xFF191B1E), onSurfaceVariant = Color(0xFF9BA3A8),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF08090A),
    surfaceContainer = Color(0xFF0E0F11), surfaceContainerHigh = Color(0xFF141518),
    surfaceContainerHighest = Color(0xFF1B1C20),
    outline = Color(0xFF3D4046), outlineVariant = Color(0xFF222428),
    error = Color(0xFFFF8A8A), onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF3A1414), onErrorContainer = Color(0xFFFFDAD6),
)

// New Year: deep sapphire night with gold, coral and mint lights.
private val NewYearScheme = darkColorScheme(
    primary = Color(0xFFFFD166), onPrimary = Color(0xFF2A1B00),
    primaryContainer = Color(0xFF5A3D00), onPrimaryContainer = Color(0xFFFFE9A8),
    secondary = Color(0xFFFF8FA3), secondaryContainer = Color(0xFF5A1A2E), onSecondaryContainer = Color(0xFFFFD9E0),
    tertiary = Color(0xFF7CFFCB), tertiaryContainer = Color(0xFF0E4A38), onTertiaryContainer = Color(0xFFB8FFE4),
    background = Color(0xFF070A18), onBackground = Color(0xFFF2F4FF),
    surface = Color(0xFF070A18), onSurface = Color(0xFFF2F4FF),
    surfaceVariant = Color(0xFF2B3354), onSurfaceVariant = Color(0xFFBFC6E4),
    surfaceContainerLowest = Color(0xFF04060F), surfaceContainerLow = Color(0xFF0D1224),
    surfaceContainer = Color(0xFF131A32), surfaceContainerHigh = Color(0xFF1B2444),
    surfaceContainerHighest = Color(0xFF253057),
    outline = Color(0xFF5A6690), outlineVariant = Color(0xFF2A3458),
    error = Color(0xFFFF8A8A), onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF5A1020), onErrorContainer = Color(0xFFFFDAD6),
)

// Neon: electric cyan and hot pink over deep violet.
private val NeonScheme = darkColorScheme(
    primary = Color(0xFF00F0FF), onPrimary = Color(0xFF002B33),
    primaryContainer = Color(0xFF003840), onPrimaryContainer = Color(0xFFB8FAFF),
    secondary = Color(0xFFFF6BDA), secondaryContainer = Color(0xFF4A0B45), onSecondaryContainer = Color(0xFFFFD6F7),
    tertiary = Color(0xFFB26BFF), tertiaryContainer = Color(0xFF321A5C), onTertiaryContainer = Color(0xFFEAD9FF),
    background = Color(0xFF08020F), onBackground = Color(0xFFF4E9FF),
    surface = Color(0xFF08020F), onSurface = Color(0xFFF4E9FF),
    surfaceVariant = Color(0xFF2A1840), onSurfaceVariant = Color(0xFFC9B8E0),
    surfaceContainerLowest = Color(0xFF0F0619), surfaceContainerLow = Color(0xFF150A22),
    surfaceContainer = Color(0xFF1D0F30), surfaceContainerHigh = Color(0xFF281542),
    surfaceContainerHighest = Color(0xFF361D58),
    outline = Color(0xFF4A2E70), outlineVariant = Color(0xFF2B1843),
    error = Color(0xFFFF8A8A), onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF4A0B1E), onErrorContainer = Color(0xFFFFDAD6),
)

// NedoCode Signature: deep navy with cyan and violet like the app icon.
private val SignatureScheme = darkColorScheme(
    primary = Color(0xFF22D3EE), onPrimary = Color(0xFF002B33),
    primaryContainer = Color(0xFF0B3B4A), onPrimaryContainer = Color(0xFFB8F4FF),
    secondary = Color(0xFFA78BFA), secondaryContainer = Color(0xFF2D1B5E), onSecondaryContainer = Color(0xFFE9DDFF),
    tertiary = Color(0xFFF472B6), tertiaryContainer = Color(0xFF4A1235), onTertiaryContainer = Color(0xFFFFD9EC),
    background = Color(0xFF050814), onBackground = Color(0xFFE8EDFF),
    surface = Color(0xFF050814), onSurface = Color(0xFFE8EDFF),
    surfaceVariant = Color(0xFF1B2440), onSurfaceVariant = Color(0xFFB8C4E6),
    surfaceContainerLowest = Color(0xFF02040C), surfaceContainerLow = Color(0xFF0A1022),
    surfaceContainer = Color(0xFF101830), surfaceContainerHigh = Color(0xFF17213F),
    surfaceContainerHighest = Color(0xFF1F2B50),
    outline = Color(0xFF4A5A8A), outlineVariant = Color(0xFF222E52),
    error = Color(0xFFFF8A8A), onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF4A0B1E), onErrorContainer = Color(0xFFFFDAD6),
)

// Emerald: deep forest green with mint, gold and cool sky.
private val EmeraldScheme = darkColorScheme(
    primary = Color(0xFF34D399), onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF0A4A34), onPrimaryContainer = Color(0xFFB8FFE0),
    secondary = Color(0xFFFBBF24), secondaryContainer = Color(0xFF4A3600), onSecondaryContainer = Color(0xFFFFE9A8),
    tertiary = Color(0xFF7DD3FC), tertiaryContainer = Color(0xFF0C3A55), onTertiaryContainer = Color(0xFFBFE9FF),
    background = Color(0xFF04120D), onBackground = Color(0xFFE4F2EA),
    surface = Color(0xFF04120D), onSurface = Color(0xFFE4F2EA),
    surfaceVariant = Color(0xFF19332B), onSurfaceVariant = Color(0xFFB6CCC0),
    surfaceContainerLowest = Color(0xFF020A07), surfaceContainerLow = Color(0xFF081C14),
    surfaceContainer = Color(0xFF0D251C), surfaceContainerHigh = Color(0xFF132F25),
    surfaceContainerHighest = Color(0xFF193B2F),
    outline = Color(0xFF3E6657), outlineVariant = Color(0xFF214638),
    error = Color(0xFFFF8A8A), onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF4A0B1E), onErrorContainer = Color(0xFFFFDAD6),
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

/** Picks the theme and lets surfaces go slightly see-through when a live background is behind them. */
@Composable
fun Ras4Theme(prefs: Prefs, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (prefs.theme) {
        "light" -> false
        "dark", "amoled", "newyear", "neon", "signature", "emerald" -> true
        else -> systemDark
    }
    val context = LocalContext.current
    val base = when {
        prefs.theme == "amoled" -> AmoledScheme
        prefs.theme == "newyear" -> NewYearScheme
        prefs.theme == "neon" -> NeonScheme
        prefs.theme == "signature" -> SignatureScheme
        prefs.theme == "emerald" -> EmeraldScheme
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
            surface = themed.surface.copy(alpha = 0.74f),
            surfaceContainerLowest = themed.surfaceContainerLowest.copy(alpha = 0.64f),
            surfaceContainerLow = themed.surfaceContainerLow.copy(alpha = 0.72f),
            surfaceContainer = themed.surfaceContainer.copy(alpha = 0.78f),
            surfaceContainerHigh = themed.surfaceContainerHigh.copy(alpha = 0.84f),
            surfaceContainerHighest = themed.surfaceContainerHighest.copy(alpha = 0.90f),
        )
    }
    MaterialTheme(colorScheme = colours, typography = Ras4Typography, content = content)
}
