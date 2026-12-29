package com.adawoodjee.notes.poc.ui.theme

import android.app.Activity
import android.content.Context
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Theme presets matching lib/theme/palette.ts plus the Phase 1 Midnight Mode hook.
 */
enum class ThemePreset {
    MOSS,
    MINIMAL,
    MIDNIGHT,
}

@Immutable
data class NotesColors(
    val background: Color,
    val foreground: Color,
    val card: Color,
    val popover: Color,
    val popoverForeground: Color,
    val secondary: Color,
    val secondaryForeground: Color,
    val muted: Color,
    val mutedForeground: Color,
    val primary: Color,
    val primaryForeground: Color,
    val accent: Color,
    val accentForeground: Color,
    val border: Color,
    val input: Color,
    val ring: Color,
    val destructive: Color,
    val onAccent: Color,
    val limeTint: Color,
    val isDark: Boolean,
)

// Exact Moss grey palette from lib/theme/palette.ts
val MossLightColors = NotesColors(
    background = Color(0xFFFAFAF6),
    foreground = Color(0xFF2A2C26),
    card = Color(0xFFFDFDFA),
    popover = Color(0xFFFDFDFA),
    popoverForeground = Color(0xFF2A2C26),
    secondary = Color(0xFFF1F2EC),
    secondaryForeground = Color(0xFF2A2C26),
    muted = Color(0xFFE9EBE2),
    mutedForeground = Color(0xFF66695F),
    primary = Color(0xFF2A2C26),
    primaryForeground = Color(0xFFFAFAF6),
    accent = Color(0xFFEEF0E7),
    accentForeground = Color(0xFF2A2C26),
    border = Color(0xFFDFE1D7),
    input = Color(0xFFDFE1D7),
    ring = Color(0xFFC8CBBE),
    destructive = Color(0xFFD4000A),
    onAccent = Color(0xFFFAFAF6),
    limeTint = Color(0xFF6A8D29),
    isDark = false,
)

val MossDarkColors = NotesColors(
    background = Color(0xFF151612),
    foreground = Color(0xFFE4E6DD),
    card = Color(0xFF282A23),
    popover = Color(0xFF282A23),
    popoverForeground = Color(0xFFE4E6DD),
    secondary = Color(0xFF1E201A),
    secondaryForeground = Color(0xFFE4E6DD),
    muted = Color(0xFF33362D),
    mutedForeground = Color(0xFF9B9E92),
    primary = Color(0xFFE4E6DD),
    primaryForeground = Color(0xFF2A2C26),
    accent = Color(0xFF33362D),
    accentForeground = Color(0xFFE4E6DD),
    border = Color(0xFF363930),
    input = Color(0xFF363930),
    ring = Color(0xFF6F7366),
    destructive = Color(0xFFFF6467),
    onAccent = Color(0xFFFAFAF6),
    limeTint = Color(0xFF9EC44F),
    isDark = true,
)

// Exact Minimal palette from lib/theme/palette.ts
val MinimalLightColors = NotesColors(
    background = Color(0xFFFBFBF9),
    foreground = Color(0xFF2A2A28),
    card = Color(0xFFF1F1EF),
    popover = Color(0xFFFDFDFC),
    popoverForeground = Color(0xFF2A2A28),
    secondary = Color(0xFFF1F1EF),
    secondaryForeground = Color(0xFF2A2A28),
    muted = Color(0xFFE7E7E4),
    mutedForeground = Color(0xFF63635F),
    primary = Color(0xFF2A2A28),
    primaryForeground = Color(0xFFFBFBF9),
    accent = Color(0xFFECECEA),
    accentForeground = Color(0xFF2A2A28),
    border = Color(0xFFDEDEDB),
    input = Color(0xFFDEDEDB),
    ring = Color(0xFFC6C6C2),
    destructive = Color(0xFFCC000A),
    onAccent = Color(0xFFFBFBF9),
    limeTint = Color(0xFF6A8D29),
    isDark = false,
)

val MinimalDarkColors = NotesColors(
    background = Color(0xFF141414),
    foreground = Color(0xFFE6E6E4),
    card = Color(0xFF242424),
    popover = Color(0xFF282828),
    popoverForeground = Color(0xFFE6E6E4),
    secondary = Color(0xFF202020),
    secondaryForeground = Color(0xFFE6E6E4),
    muted = Color(0xFF343434),
    mutedForeground = Color(0xFFA0A09D),
    primary = Color(0xFFE6E6E4),
    primaryForeground = Color(0xFF2A2A28),
    accent = Color(0xFF343434),
    accentForeground = Color(0xFFE6E6E4),
    border = Color(0xFF363636),
    input = Color(0xFF363636),
    ring = Color(0xFF70706E),
    destructive = Color(0xFFFF6467),
    onAccent = Color(0xFFFBFBF9),
    limeTint = Color(0xFF9EC44F),
    isDark = true,
)

// Midnight Mode OLED black scaffold (Phase 1 wires schedule & dimming scrim).
val MidnightColors = NotesColors(
    background = Color(0xFF000000),
    foreground = Color(0xFF8C8E86),
    card = Color(0xFF0A0A09),
    popover = Color(0xFF0F100E),
    popoverForeground = Color(0xFF8C8E86),
    secondary = Color(0xFF060605),
    secondaryForeground = Color(0xFF8C8E86),
    muted = Color(0xFF141512),
    mutedForeground = Color(0xFF5A5D55),
    primary = Color(0xFF8C8E86),
    primaryForeground = Color(0xFF000000),
    accent = Color(0xFF141512),
    accentForeground = Color(0xFF8C8E86),
    border = Color(0xFF1E201C),
    input = Color(0xFF1E201C),
    ring = Color(0xFF3D4039),
    destructive = Color(0xFFA84A4C),
    onAccent = Color(0xFF101010),
    limeTint = Color(0xFF5A6F2E),
    isDark = true,
)

val LocalNotesColors = staticCompositionLocalOf { MossLightColors }
val LocalReduceMotion = staticCompositionLocalOf { false }

private val NotesTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal),
)

fun NotesColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = limeTint,
        onPrimary = onAccent,
        background = background,
        onBackground = foreground,
        surface = background,
        onSurface = foreground,
        surfaceVariant = card,
        onSurfaceVariant = mutedForeground,
        secondary = secondary,
        onSecondary = secondaryForeground,
        outline = border,
        error = destructive,
    )
} else {
    lightColorScheme(
        primary = limeTint,
        onPrimary = onAccent,
        background = background,
        onBackground = foreground,
        surface = background,
        onSurface = foreground,
        surfaceVariant = card,
        onSurfaceVariant = mutedForeground,
        secondary = secondary,
        onSecondary = secondaryForeground,
        outline = border,
        error = destructive,
    )
}

fun isReduceMotionEnabled(context: Context): Boolean = try {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (_: Exception) {
    false
}

/**
 * Midnight mode brightness helper (Decision 6): sets window brightness floor while
 * midnight mode is active and restores OS automatic brightness otherwise.
 * Default keyboard handling relies on dark IME + OLED black nav bar; an optional
 * SYSTEM_ALERT_WINDOW keyboard veil stays opt-in in Phase 1.
 */
fun applyMidnightBrightness(activity: Activity, enabled: Boolean) {
    val attrs = activity.window.attributes
    attrs.screenBrightness = if (enabled) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    activity.window.attributes = attrs
}

@Composable
fun NotesTheme(
    preset: ThemePreset = ThemePreset.MOSS,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = isReduceMotionEnabled(context)
    val colors = when (preset) {
        ThemePreset.MOSS -> if (darkTheme) MossDarkColors else MossLightColors
        ThemePreset.MINIMAL -> if (darkTheme) MinimalDarkColors else MinimalLightColors
        ThemePreset.MIDNIGHT -> MidnightColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = if (preset == ThemePreset.MIDNIGHT) {
                Color.Black.toArgb()
            } else {
                colors.background.toArgb()
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !colors.isDark
            controller.isAppearanceLightNavigationBars = !colors.isDark
            applyMidnightBrightness(activity, preset == ThemePreset.MIDNIGHT)
        }
    }

    CompositionLocalProvider(
        LocalNotesColors provides colors,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(),
            typography = NotesTypography,
            content = content,
        )
    }
}

object NotesThemeTokens {
    val colors: NotesColors
        @Composable get() = LocalNotesColors.current

    val reduceMotion: Boolean
        @Composable get() = LocalReduceMotion.current
}
