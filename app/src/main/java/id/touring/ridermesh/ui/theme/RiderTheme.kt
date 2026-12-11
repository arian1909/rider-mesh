package id.touring.ridermesh.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import id.touring.ridermesh.ui.i18n.AppThemeMode

/**
 * Rich, multi-accent automotive cockpit palette supporting System, Light, and Dark themes.
 * Designed to be vibrant, modern, and highly legible in both bright daylight and night touring.
 */
@Immutable
data class RiderPalette(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgTopGlow: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    // Vibrant Multi-Hue Accents (Not monochrome!)
    val brandOrange: Color,
    val brandCrimson: Color,
    val electricBlue: Color,
    val electricCyan: Color,
    val vividViolet: Color,
    val liveEmerald: Color,
    val amberAlert: Color,
    val dangerRed: Color,
    // Tinted Soft Containers (Adapt cleanly to Light & Dark!)
    val emeraldSoftBg: Color,
    val blueSoftBg: Color,
    val orangeSoftBg: Color,
    val violetSoftBg: Color,
    val dangerSoftBg: Color,
    // Eye-Catching Gradients
    val heroCtaGradient: Brush,
    val activeMicGradient: Brush,
    val mutedMicGradient: Brush,
    val radarAccentGradient: Brush,
    val readyBannerGradient: Brush,
    val riderAvatarGradients: List<List<Color>>
)

private val AvatarColorPairs = listOf(
    listOf(Color(0xFFFF6B00), Color(0xFFFF2E63)), // Sunset Racing Orange -> Crimson
    listOf(Color(0xFF2563EB), Color(0xFF06B6D4)), // Cobalt -> Electric Cyan
    listOf(Color(0xFF7C3AED), Color(0xFFEC4899)), // Royal Violet -> Magenta
    listOf(Color(0xFF059669), Color(0xFF14B8A6)), // Emerald -> Teal
    listOf(Color(0xFFD97706), Color(0xFFF59E0B)), // Amber Gold
    listOf(Color(0xFF4F46E5), Color(0xFF38BDF8))  // Indigo -> Sky
)

val DarkRiderPalette = RiderPalette(
    isDark = true,
    bgCanvas = Color(0xFF080C18),
    bgTopGlow = Color(0xFF152244),
    cardSurface = Color(0xFF11192E),
    cardElevated = Color(0xFF192440),
    cardBorder = Color(0xFF273659),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF9FB0CC),
    brandOrange = Color(0xFFFF7A18),
    brandCrimson = Color(0xFFFF3366),
    electricBlue = Color(0xFF3B82F6),
    electricCyan = Color(0xFF06B6D4),
    vividViolet = Color(0xFF8B5CF6),
    liveEmerald = Color(0xFF10B981),
    amberAlert = Color(0xFFF59E0B),
    dangerRed = Color(0xFFEF4444),
    emeraldSoftBg = Color(0xFF0A2E26),
    blueSoftBg = Color(0xFF102849),
    orangeSoftBg = Color(0xFF362010),
    violetSoftBg = Color(0xFF241845),
    dangerSoftBg = Color(0xFF3B131C),
    heroCtaGradient = Brush.linearGradient(
        listOf(Color(0xFFFF6B00), Color(0xFFFF2E63), Color(0xFF8B5CF6))
    ),
    activeMicGradient = Brush.linearGradient(
        listOf(Color(0xFF059669), Color(0xFF06B6D4), Color(0xFF2563EB))
    ),
    mutedMicGradient = Brush.linearGradient(
        listOf(Color(0xFFDC2626), Color(0xFFE11D48))
    ),
    radarAccentGradient = Brush.linearGradient(
        listOf(Color(0xFF2563EB), Color(0xFF06B6D4))
    ),
    readyBannerGradient = Brush.linearGradient(
        listOf(Color(0xFF064E3B), Color(0xFF0F3D5E))
    ),
    riderAvatarGradients = AvatarColorPairs
)

val LightRiderPalette = RiderPalette(
    isDark = false,
    bgCanvas = Color(0xFFF2F6FC),
    bgTopGlow = Color(0xFFDCE8FF),
    cardSurface = Color(0xFFFFFFFF),
    cardElevated = Color(0xFFF1F5FB),
    cardBorder = Color(0xFFD8E2F0),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    brandOrange = Color(0xFFEA580C),
    brandCrimson = Color(0xFFE11D48),
    electricBlue = Color(0xFF2563EB),
    electricCyan = Color(0xFF0284C7),
    vividViolet = Color(0xFF7C3AED),
    liveEmerald = Color(0xFF059669),
    amberAlert = Color(0xFFD97706),
    dangerRed = Color(0xFFDC2626),
    emeraldSoftBg = Color(0xFFD1FAE5),
    blueSoftBg = Color(0xFFDBEAFE),
    orangeSoftBg = Color(0xFFFFEDD5),
    violetSoftBg = Color(0xFFEDE9FE),
    dangerSoftBg = Color(0xFFFEE2E2),
    heroCtaGradient = Brush.linearGradient(
        listOf(Color(0xFFFF5E00), Color(0xFFFF2A6D), Color(0xFF7C3AED))
    ),
    activeMicGradient = Brush.linearGradient(
        listOf(Color(0xFF059669), Color(0xFF0284C7), Color(0xFF2563EB))
    ),
    mutedMicGradient = Brush.linearGradient(
        listOf(Color(0xFFDC2626), Color(0xFFE11D48))
    ),
    radarAccentGradient = Brush.linearGradient(
        listOf(Color(0xFF2563EB), Color(0xFF06B6D4))
    ),
    readyBannerGradient = Brush.linearGradient(
        listOf(Color(0xFFD1FAE5), Color(0xFFE0F2FE))
    ),
    riderAvatarGradients = AvatarColorPairs
)

val LocalRiderPalette = staticCompositionLocalOf { DarkRiderPalette }

private val MaterialDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF001F2A),
    secondary = Color(0xFFFF7A18),
    tertiary = Color(0xFF10B981),
    background = DarkRiderPalette.bgCanvas,
    onBackground = DarkRiderPalette.textPrimary,
    surface = DarkRiderPalette.cardSurface,
    onSurface = DarkRiderPalette.textPrimary,
    surfaceVariant = DarkRiderPalette.cardElevated,
    onSurfaceVariant = DarkRiderPalette.textSecondary,
    error = DarkRiderPalette.dangerRed,
    outline = DarkRiderPalette.cardBorder
)

private val MaterialLightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    secondary = Color(0xFFEA580C),
    tertiary = Color(0xFF059669),
    background = LightRiderPalette.bgCanvas,
    onBackground = LightRiderPalette.textPrimary,
    surface = LightRiderPalette.cardSurface,
    onSurface = LightRiderPalette.textPrimary,
    surfaceVariant = LightRiderPalette.cardElevated,
    onSurfaceVariant = LightRiderPalette.textSecondary,
    error = LightRiderPalette.dangerRed,
    outline = LightRiderPalette.cardBorder
)

@Composable
fun RiderMeshTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val riderPalette = if (useDark) DarkRiderPalette else LightRiderPalette
    val materialScheme = if (useDark) MaterialDarkColors else MaterialLightColors

    CompositionLocalProvider(LocalRiderPalette provides riderPalette) {
        MaterialTheme(
            colorScheme = materialScheme,
            content = content
        )
    }
}
