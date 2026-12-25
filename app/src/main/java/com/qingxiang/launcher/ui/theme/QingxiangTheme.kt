package com.qingxiang.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.qingxiang.launcher.data.prefs.FontScaleLevel
import com.qingxiang.launcher.data.prefs.ThemeMode

val WarmBackground = Color(0xFFF6F3EB)
val WarmSurface = Color(0xFFFFFFFF)
val WarmSurfaceVariant = Color(0xFFECE6D8)
val WarmBorder = Color(0xFFD0C7B5)
val JadePrimary = Color(0xFF146C43)
val JadeContainer = Color(0xFFD8F3E5)
val PhoneBlue = Color(0xFF1557B0)
val PhoneBlueContainer = Color(0xFFDBEAFE)
val AlertRed = Color(0xFFB91C1C)
val AlertRedContainer = Color(0xFFFEE2E2)
val WarmAmber = Color(0xFFB45309)
val InkDark = Color(0xFF111827)
val InkMuted = Color(0xFF4B5563)

private val WarmLightColorScheme = lightColorScheme(
    primary = JadePrimary,
    onPrimary = Color.White,
    primaryContainer = JadeContainer,
    onPrimaryContainer = Color(0xFF063B22),
    secondary = PhoneBlue,
    onSecondary = Color.White,
    secondaryContainer = PhoneBlueContainer,
    onSecondaryContainer = Color(0xFF0C2D5E),
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRedContainer,
    onErrorContainer = Color(0xFF7F1D1D),
    background = WarmBackground,
    onBackground = InkDark,
    surface = WarmSurface,
    onSurface = InkDark,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = InkMuted,
    outline = WarmBorder
)

private val HighContrastDarkColorScheme = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF0A2246),
    secondaryContainer = Color(0xFF1E3A8A),
    onSecondaryContainer = Color(0xFFDBEAFE),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFF9FAFB),
    surface = Color(0xFF161C24),
    onSurface = Color(0xFFF9FAFB),
    surfaceVariant = Color(0xFF232C38),
    onSurfaceVariant = Color(0xFFD1D5DB),
    outline = Color(0xFF4B5563)
)

/** Clean, compact modern typography specifically for Guardian Admin Console (neutralizes 1.3x senior scale). */
private val AdminCompactTypography = Typography(
    displayLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)

val LocalFontMultiplier = staticCompositionLocalOf { 1.15f }

fun buildSeniorTypography(scale: Float): Typography {
    return Typography(
        displayLarge = TextStyle(
            fontSize = (46 * scale).sp,
            lineHeight = (54 * scale).sp,
            fontWeight = FontWeight.Bold
        ),
        headlineLarge = TextStyle(
            fontSize = (30 * scale).sp,
            lineHeight = (38 * scale).sp,
            fontWeight = FontWeight.Bold
        ),
        headlineMedium = TextStyle(
            fontSize = (24 * scale).sp,
            lineHeight = (32 * scale).sp,
            fontWeight = FontWeight.Bold
        ),
        titleLarge = TextStyle(
            fontSize = (22 * scale).sp,
            lineHeight = (28 * scale).sp,
            fontWeight = FontWeight.Bold
        ),
        titleMedium = TextStyle(
            fontSize = (18 * scale).sp,
            lineHeight = (24 * scale).sp,
            fontWeight = FontWeight.SemiBold
        ),
        bodyLarge = TextStyle(
            fontSize = (18 * scale).sp,
            lineHeight = (26 * scale).sp,
            fontWeight = FontWeight.Normal
        ),
        bodyMedium = TextStyle(
            fontSize = (15 * scale).sp,
            lineHeight = (22 * scale).sp,
            fontWeight = FontWeight.Normal
        ),
        labelLarge = TextStyle(
            fontSize = (17 * scale).sp,
            lineHeight = (22 * scale).sp,
            fontWeight = FontWeight.Bold
        )
    )
}

@Composable
fun QingxiangTheme(
    themeMode: ThemeMode,
    fontScale: FontScaleLevel,
    content: @Composable () -> Unit
) {
    val colors = when (themeMode) {
        ThemeMode.WARM_LIGHT -> WarmLightColorScheme
        ThemeMode.HIGH_CONTRAST_DARK -> HighContrastDarkColorScheme
    }
    val typography = remember(fontScale) { buildSeniorTypography(fontScale.multiplier) }
    CompositionLocalProvider(LocalFontMultiplier provides fontScale.multiplier) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            content = content
        )
    }
}

/**
 * Normalizes Android system fontScale back to 1.0f inside the Guardian Admin Console
 * so children get a crisp, dense, fast management UI even when the phone uses 1.3x senior system font.
 */
@Composable
fun AdminCompactTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val colors = when (themeMode) {
        ThemeMode.WARM_LIGHT -> WarmLightColorScheme
        ThemeMode.HIGH_CONTRAST_DARK -> HighContrastDarkColorScheme
    }
    val currentDensity = LocalDensity.current
    val normalizedDensity = remember(currentDensity.density) {
        Density(density = currentDensity.density, fontScale = 1.0f)
    }
    CompositionLocalProvider(LocalDensity provides normalizedDensity) {
        MaterialTheme(
            colorScheme = colors,
            typography = AdminCompactTypography,
            content = content
        )
    }
}
