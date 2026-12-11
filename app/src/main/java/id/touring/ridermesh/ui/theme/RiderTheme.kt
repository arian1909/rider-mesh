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
 * Macho Automotive Metallic Palette: Silverstone Grey, Gunmetal, Brushed Titanium & Matte Black.
 * Zero loud/rainbow neon colors—subtle tactical status accents only.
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
    // Silverstone / Gunmetal / Tactical Steel Accents (macho & understated)
    val accentPrimary: Color,      // Silverstone / Carbon Titanium primary action tint
    val accentSilver: Color,       // Brushed Silverstone metallic highlight
    val accentSlate: Color,        // Cool Gunmetal Steel for relay / secondary actions
    val accentGraphite: Color,     // Deep Graphite for subtle badges
    val liveTactical: Color,       // Muted Tactical Sage Green (no neon)
    val amberTactical: Color,      // Muted Bronze / Amber for standby & warnings
    val dangerTactical: Color,     // Muted Tactical Crimson for mute / stop
    val heroOnAccent: Color,       // High-contrast text on metallic hero CTA
    // Subtle Tinted Containers
    val tacticalGreenBg: Color,
    val slateSoftBg: Color,
    val bronzeSoftBg: Color,
    val silverSoftBg: Color,
    val dangerSoftBg: Color,
    // Sleek Metallic Gradients (Silverstone Grey <-> Matte Black)
    val heroCtaGradient: Brush,
    val activeMicGradient: Brush,
    val mutedMicGradient: Brush,
    val silverPillGradient: Brush,
    val readyBannerGradient: Brush,
    val riderAvatarGradients: List<List<Color>>
)

private val MachoAvatarPairs = listOf(
    listOf(Color(0xFF4B5563), Color(0xFF1F2937)), // Silverstone Charcoal
    listOf(Color(0xFF64748B), Color(0xFF334155)), // Titanium Steel
    listOf(Color(0xFF52525B), Color(0xFF27272A)), // Gunmetal Zinc
    listOf(Color(0xFF3F4E4F), Color(0xFF2C3639)), // Dark Tactical Slate
    listOf(Color(0xFF57534E), Color(0xFF292524)), // Smoked Bronze Stone
    listOf(Color(0xFF475569), Color(0xFF1E293B))  // Matte Iron
)

val DarkRiderPalette = RiderPalette(
    isDark = true,
    bgCanvas = Color(0xFF0A0B0E),       // Matte Carbon Black
    bgTopGlow = Color(0xFF171A21),      // Subtle Silverstone Top Metallic Sheen
    cardSurface = Color(0xFF13161C),    // Dark Gunmetal Card
    cardElevated = Color(0xFF1B1F27),   // Brushed Graphite Surface
    cardBorder = Color(0xFF2B313D),     // Steel Hairline Border
    textPrimary = Color(0xFFF1F3F6),    // Brushed Silver White
    textSecondary = Color(0xFF9CA3AF),  // Silverstone Grey Text
    accentPrimary = Color(0xFFD1D5DB),  // Bright Silverstone Metallic
    accentSilver = Color(0xFFAEB6C2),   // Satin Silverstone
    accentSlate = Color(0xFF7D899B),    // Brushed Steel
    accentGraphite = Color(0xFF374151), // Dark Graphite
    liveTactical = Color(0xFF4E9F76),   // Muted Sage Olive (macho, readable, non-neon)
    amberTactical = Color(0xFFC8963E),  // Muted Bronze Gold
    dangerTactical = Color(0xFFC95454), // Muted Tactical Red
    heroOnAccent = Color(0xFF0D0F13),
    tacticalGreenBg = Color(0xFF12231B),
    slateSoftBg = Color(0xFF1E242E),
    bronzeSoftBg = Color(0xFF272014),
    silverSoftBg = Color(0xFF222731),
    dangerSoftBg = Color(0xFF2B1719),
    heroCtaGradient = Brush.linearGradient(
        listOf(Color(0xFFD8DEE9), Color(0xFF9AA3B2), Color(0xFF6E7785)) // Brushed Silverstone Titanium
    ),
    activeMicGradient = Brush.linearGradient(
        listOf(Color(0xFF2A313D), Color(0xFF1C212A), Color(0xFF12151B)) // Gunmetal Stealth Cockpit
    ),
    mutedMicGradient = Brush.linearGradient(
        listOf(Color(0xFF5A2529), Color(0xFF3A181B)) // Dark Matte Crimson
    ),
    silverPillGradient = Brush.linearGradient(
        listOf(Color(0xFF4B5563), Color(0xFF303642))
    ),
    readyBannerGradient = Brush.linearGradient(
        listOf(Color(0xFF181D25), Color(0xFF12151B))
    ),
    riderAvatarGradients = MachoAvatarPairs
)

val LightRiderPalette = RiderPalette(
    isDark = false,
    bgCanvas = Color(0xFFE7EAEF),       // Silverstone Mist Grey
    bgTopGlow = Color(0xFFD7DCE4),      // Brushed Alloy Sheen
    cardSurface = Color(0xFFF6F7F9),    // Clean Titanium Light Card
    cardElevated = Color(0xFFEBEEF3),   // Satin Silverstone Surface
    cardBorder = Color(0xFFCBD2DC),     // Crisp Steel Border
    textPrimary = Color(0xFF111318),    // Deep Carbon Black
    textSecondary = Color(0xFF4B5563),  // Slate Grey
    accentPrimary = Color(0xFF1F242D),  // Carbon Gunmetal Primary
    accentSilver = Color(0xFF525B6B),   // Brushed Pewter
    accentSlate = Color(0xFF3E4959),    // Dark Steel
    accentGraphite = Color(0xFF6B7280), // Medium Graphite
    liveTactical = Color(0xFF2E7D58),   // Deep Tactical Green
    amberTactical = Color(0xFF9A6B21),  // Deep Bronze
    dangerTactical = Color(0xFFB33939), // Deep Matte Crimson
    heroOnAccent = Color(0xFFF8FAFC),
    tacticalGreenBg = Color(0xFFDCEBE2),
    slateSoftBg = Color(0xFFDDE2EA),
    bronzeSoftBg = Color(0xFFEFE5D3),
    silverSoftBg = Color(0xFFE1E5EC),
    dangerSoftBg = Color(0xFFF2DCDC),
    heroCtaGradient = Brush.linearGradient(
        listOf(Color(0xFF2D333E), Color(0xFF1B1F27), Color(0xFF101217)) // Matte Black -> Gunmetal
    ),
    activeMicGradient = Brush.linearGradient(
        listOf(Color(0xFF2C333F), Color(0xFF1C212A), Color(0xFF12151B))
    ),
    mutedMicGradient = Brush.linearGradient(
        listOf(Color(0xFF8C2D32), Color(0xFF642024))
    ),
    silverPillGradient = Brush.linearGradient(
        listOf(Color(0xFF374151), Color(0xFF1F2937))
    ),
    readyBannerGradient = Brush.linearGradient(
        listOf(Color(0xFFF0F2F5), Color(0xFFE4E8EE))
    ),
    riderAvatarGradients = MachoAvatarPairs
)

val LocalRiderPalette = staticCompositionLocalOf { DarkRiderPalette }

private val MaterialDarkColors = darkColorScheme(
    primary = Color(0xFFD1D5DB),
    onPrimary = Color(0xFF111318),
    secondary = Color(0xFF9CA3AF),
    tertiary = Color(0xFF4E9F76),
    background = DarkRiderPalette.bgCanvas,
    onBackground = DarkRiderPalette.textPrimary,
    surface = DarkRiderPalette.cardSurface,
    onSurface = DarkRiderPalette.textPrimary,
    surfaceVariant = DarkRiderPalette.cardElevated,
    onSurfaceVariant = DarkRiderPalette.textSecondary,
    error = DarkRiderPalette.dangerTactical,
    outline = DarkRiderPalette.cardBorder
)

private val MaterialLightColors = lightColorScheme(
    primary = Color(0xFF1F242D),
    onPrimary = Color.White,
    secondary = Color(0xFF4B5563),
    tertiary = Color(0xFF2E7D58),
    background = LightRiderPalette.bgCanvas,
    onBackground = LightRiderPalette.textPrimary,
    surface = LightRiderPalette.cardSurface,
    onSurface = LightRiderPalette.textPrimary,
    surfaceVariant = LightRiderPalette.cardElevated,
    onSurfaceVariant = LightRiderPalette.textSecondary,
    error = LightRiderPalette.dangerTactical,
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
