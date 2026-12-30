package com.example.paintmusic.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Paleta Material Design 3 (Modo Oscuro) derivada de la identidad PaintMusic
 * (Primary: Violet, Secondary: Magenta, Tertiary: Cyan) con roles tonales completos.
 */
internal val PaintDarkColorScheme = darkColorScheme(
    primary = Color(0xFFCBB2FF),
    onPrimary = Color(0xFF340075),
    primaryContainer = Color(0xFF4D1BA4),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFFFFAFD6),
    onSecondary = Color(0xFF5D0036),
    secondaryContainer = Color(0xFF81104E),
    onSecondaryContainer = Color(0xFFFFD8E8),
    tertiary = Color(0xFF67E8F9),
    onTertiary = Color(0xFF00363F),
    tertiaryContainer = Color(0xFF004E5A),
    onTertiaryContainer = Color(0xFFA5F3FC),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E0E15),
    onBackground = Color(0xFFE6E1EE),
    surface = Color(0xFF0E0E15),
    onSurface = Color(0xFFE6E1EE),
    surfaceVariant = Color(0xFF282638),
    onSurfaceVariant = Color(0xFFC9C4D6),
    surfaceContainerLowest = Color(0xFF090910),
    surfaceContainerLow = Color(0xFF151520),
    surfaceContainer = Color(0xFF1A1A27),
    surfaceContainerHigh = Color(0xFF242434),
    surfaceContainerHighest = Color(0xFF2F2F42),
    outline = Color(0xFF938E9F),
    outlineVariant = Color(0xFF464354),
)

/**
 * Paleta Material Design 3 (Modo Claro) con jerarquía tonal limpia y contraste WCAG AA.
 */
internal val PaintLightColorScheme = lightColorScheme(
    primary = Color(0xFF6D28D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE9DDFF),
    onPrimaryContainer = Color(0xFF22005D),
    secondary = Color(0xFFBE185D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD8E8),
    onSecondaryContainer = Color(0xFF3E0021),
    tertiary = Color(0xFF0E7490),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCFFAFE),
    onTertiaryContainer = Color(0xFF002026),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF9F8FE),
    onBackground = Color(0xFF1B1A23),
    surface = Color(0xFFF9F8FE),
    onSurface = Color(0xFF1B1A23),
    surfaceVariant = Color(0xFFE6E1F0),
    onSurfaceVariant = Color(0xFF484554),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F1FA),
    surfaceContainer = Color(0xFFEDEAF5),
    surfaceContainerHigh = Color(0xFFE7E3F0),
    surfaceContainerHighest = Color(0xFFE1DDEA),
    outline = Color(0xFF797585),
    outlineVariant = Color(0xFFCAC4D5),
)

private val PaintTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
)

@Composable
fun PaintMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) PaintDarkColorScheme else PaintLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PaintTypography,
        content = content,
    )
}
