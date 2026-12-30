package com.adawoodjee.notes.poc.ui.theme

import android.app.Activity
import android.content.Context
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Theme presets matching lib/theme/palette.ts and lib/theme/tints.ts,
 * plus the Phase 1 Midnight OLED preset.
 */
enum class ThemePreset(val label: String) {
    MOSS("Moss"),
    MINIMAL("Minimal"),
    LIME("Lime"),
    MIDNIGHT("Midnight"),
}

enum class AppearanceMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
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
    /** Primary accent for icons, links, and active labels (lib/theme/tints.ts). */
    val tint: Color,
    /** Translucent selection/toggle fill base (use with 0.20f–0.35f alpha). */
    val tintFill: Color,
    /** Soft solid accent circle fill (Done, New Note, Sync now, Swipe Pin). */
    val tintButton: Color,
    /** Subtle surface behind inline code and code blocks. */
    val codeBackground: Color,
    val isDark: Boolean,
) {
    /** Backwards-compatible alias used by editor color conversion. */
    val limeTint: Color get() = tint
}

// Moss (stored as `flat` in original app) — palette.ts + tints.ts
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
    onAccent = Color(0xFF2A2C26),
    tint = Color(0xFF5C7330),
    tintFill = Color(0xFF708C3A),
    tintButton = Color(0xFFB5C398),
    codeBackground = Color(0xFFF0F1EB),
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
    onAccent = Color(0xFFE4E6DD),
    tint = Color(0xFFAEBF7A),
    tintFill = Color(0xFFB0CA6A),
    tintButton = Color(0xFF55662E),
    codeBackground = Color(0xFF23251F),
    isDark = true,
)

// Minimal — plain neutral greys; list background matches note background.
val MinimalLightColors = NotesColors(
    background = Color(0xFFFBFBF9),
    foreground = Color(0xFF2A2A28),
    card = Color(0xFFF1F1EF),
    popover = Color(0xFFFDFDFC),
    popoverForeground = Color(0xFF2A2A28),
    secondary = Color(0xFFFBFBF9),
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
    onAccent = Color(0xFF2A2A28),
    tint = Color(0xFF536A2A),
    tintFill = Color(0xFF708C3A),
    tintButton = Color(0xFFB5C398),
    codeBackground = Color(0xFFE9E9E6),
    isDark = false,
)

val MinimalDarkColors = NotesColors(
    background = Color(0xFF141414),
    foreground = Color(0xFFE6E6E4),
    card = Color(0xFF242424),
    popover = Color(0xFF282828),
    popoverForeground = Color(0xFFE6E6E4),
    secondary = Color(0xFF141414),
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
    onAccent = Color(0xFFE6E6E4),
    tint = Color(0xFFAEBF7A),
    tintFill = Color(0xFFB0CA6A),
    tintButton = Color(0xFF55662E),
    codeBackground = Color(0xFF2B2B2B),
    isDark = true,
)

// Lime — bright original accents on neutral Moss greys (tints.ts `lime`).
val LimeLightColors = MossLightColors.copy(
    tint = Color(0xFF65A30D),
    tintFill = Color(0xFF84CC16),
    tintButton = Color(0xFFCEF096),
    codeBackground = Color(0xFFF0F0EE),
)

val LimeDarkColors = MossDarkColors.copy(
    tint = Color(0xFFA3E635),
    tintFill = Color(0xFF84CC16),
    tintButton = Color(0xFF4D6A1D),
    codeBackground = Color(0xFF242424),
)

// Midnight Mode — true OLED black with dimmed sage accents and window brightness floor.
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
    onAccent = Color(0xFF8C8E86),
    tint = Color(0xFF6F7F49),
    tintFill = Color(0xFF4E5E2D),
    tintButton = Color(0xFF2A3318),
    codeBackground = Color(0xFF0F100E),
    isDark = true,
)

val LocalNotesColors = staticCompositionLocalOf { MossLightColors }
val LocalReduceMotion = staticCompositionLocalOf { false }

private val NotesTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal),
)

fun NotesColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = tint,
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
        primary = tint,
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

internal fun lerpNotesColors(start: NotesColors, stop: NotesColors, fraction: Float): NotesColors {
    val t = fraction.coerceIn(0f, 1f)
    if (t <= 0f) return start
    if (t >= 1f) return stop
    return NotesColors(
        background = lerp(start.background, stop.background, t),
        foreground = lerp(start.foreground, stop.foreground, t),
        card = lerp(start.card, stop.card, t),
        popover = lerp(start.popover, stop.popover, t),
        popoverForeground = lerp(start.popoverForeground, stop.popoverForeground, t),
        secondary = lerp(start.secondary, stop.secondary, t),
        secondaryForeground = lerp(start.secondaryForeground, stop.secondaryForeground, t),
        muted = lerp(start.muted, stop.muted, t),
        mutedForeground = lerp(start.mutedForeground, stop.mutedForeground, t),
        primary = lerp(start.primary, stop.primary, t),
        primaryForeground = lerp(start.primaryForeground, stop.primaryForeground, t),
        accent = lerp(start.accent, stop.accent, t),
        accentForeground = lerp(start.accentForeground, stop.accentForeground, t),
        border = lerp(start.border, stop.border, t),
        input = lerp(start.input, stop.input, t),
        ring = lerp(start.ring, stop.ring, t),
        destructive = lerp(start.destructive, stop.destructive, t),
        onAccent = lerp(start.onAccent, stop.onAccent, t),
        tint = lerp(start.tint, stop.tint, t),
        tintFill = lerp(start.tintFill, stop.tintFill, t),
        tintButton = lerp(start.tintButton, stop.tintButton, t),
        codeBackground = lerp(start.codeBackground, stop.codeBackground, t),
        isDark = if (t < 0.5f) start.isDark else stop.isDark,
    )
}

@Composable
private fun rememberAnimatedNotesColors(
    target: NotesColors,
    reduceMotion: Boolean,
): NotesColors {
    if (reduceMotion) return target
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = lerpNotesColors(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = THEME_TRANSITION_MS, easing = FastOutSlowInEasing),
        )
    }

    return lerpNotesColors(from, to, progress.value)
}

private const val THEME_TRANSITION_MS: Int = 320
private const val MIDNIGHT_BRIGHTNESS: Float = 0.01f

private fun readSystemBrightnessFraction(context: Context): Float = try {
    val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 100)
    (raw / 255f).coerceIn(0.15f, 0.85f)
} catch (_: Exception) {
    0.35f
}

fun applyMidnightBrightness(activity: Activity, enabled: Boolean) {
    val attrs = activity.window.attributes
    attrs.screenBrightness = if (enabled) MIDNIGHT_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    activity.window.attributes = attrs
}

@Composable
fun NotesTheme(
    preset: ThemePreset = ThemePreset.MOSS,
    appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = isReduceMotionEnabled(context)
    val darkTheme = when (appearanceMode) {
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val targetColors = when (preset) {
        ThemePreset.MOSS -> if (darkTheme) MossDarkColors else MossLightColors
        ThemePreset.MINIMAL -> if (darkTheme) MinimalDarkColors else MinimalLightColors
        ThemePreset.LIME -> if (darkTheme) LimeDarkColors else LimeLightColors
        ThemePreset.MIDNIGHT -> MidnightColors
    }
    val colors = rememberAnimatedNotesColors(targetColors, reduceMotion)
    val isMidnight = preset == ThemePreset.MIDNIGHT

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !colors.isDark
            controller.isAppearanceLightNavigationBars = !colors.isDark
        }
        LaunchedEffect(isMidnight, reduceMotion) {
            val activity = view.context as? Activity ?: return@LaunchedEffect
            if (reduceMotion) {
                applyMidnightBrightness(activity, isMidnight)
                return@LaunchedEffect
            }
            val currentOverride = activity.window.attributes.screenBrightness
            val systemFrac = readSystemBrightnessFraction(activity)
            if (isMidnight) {
                val start = if (currentOverride > 0f) currentOverride else systemFrac
                val anim = Animatable(start)
                anim.animateTo(
                    targetValue = MIDNIGHT_BRIGHTNESS,
                    animationSpec = tween(durationMillis = THEME_TRANSITION_MS, easing = FastOutSlowInEasing),
                ) {
                    val attrs = activity.window.attributes
                    attrs.screenBrightness = value
                    activity.window.attributes = attrs
                }
            } else if (currentOverride > 0f) {
                val anim = Animatable(currentOverride)
                anim.animateTo(
                    targetValue = systemFrac,
                    animationSpec = tween(durationMillis = THEME_TRANSITION_MS, easing = FastOutSlowInEasing),
                ) {
                    val attrs = activity.window.attributes
                    attrs.screenBrightness = value
                    activity.window.attributes = attrs
                }
                applyMidnightBrightness(activity, false)
            } else {
                applyMidnightBrightness(activity, false)
            }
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
