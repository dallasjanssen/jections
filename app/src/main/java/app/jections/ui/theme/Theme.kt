package app.jections.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.jections.data.Accent
import app.jections.data.ThemeMode

/**
 * Seed colors for each accent.
 *
 * Two different contrast criteria apply to a seed and it is easy to check only the first:
 * white text ON the color (buttons), and the color used AS text on the page (section headers,
 * "Open today's entry", "Edit day", every text button). The second is the harder bar because
 * the page is #F6F8F8 rather than white, and the earlier note here claimed the seeds were
 * tuned for 4.5:1 while measuring only the first. Sampled from rendered frames, TIDE came to
 * 4.27:1 as text on the page -- a real 1.4.3 failure across roughly a dozen strings on six
 * screens -- while the other five measure 4.71:1 to 5.58:1 and needed no change.
 *
 * TIDE is 4% darker than it was, which clears 4.55:1 on the page and 4.85:1 on a card.
 * Any new accent must be checked against the page, not against white.
 */
fun Accent.seed(): Color = when (this) {
    Accent.TIDE, Accent.SYSTEM -> Color(0xFF167F75)
    Accent.OCEAN -> Color(0xFF2B66B8)
    Accent.VIOLET -> Color(0xFF6A4FC4)
    Accent.ROSE -> Color(0xFFB23C78)
    Accent.EMBER -> Color(0xFFB4522B)
    Accent.MOSS -> Color(0xFF4F7A23)
}

private val White = Color.White
private val Ink = Color(0xFF0E1415)

fun schemeFor(seed: Color, dark: Boolean): ColorScheme = if (!dark) {
    lightColorScheme(
        primary = seed,
        onPrimary = White,
        // 0.82 put the container at about 1.15:1 against the light surface, so the selected
        // calendar day, the navigation indicator and the slider track were all effectively
        // invisible as fills. A tonal container cannot reach the 3:1 a state indicator needs
        // without becoming a filled button, so the fill is only deepened here and the states
        // that must be perceivable carry an outline instead, which is what actually satisfies
        // WCAG 1.4.11.
        // Material 3 takes the navigation bar's selected indicator and the segmented button's
        // selected container from secondaryContainer, NOT primaryContainer. Deepening only the
        // latter left both of those at the old invisible 0.9 while the comment above claimed
        // they were fixed; they are the two states this scheme gets most wrong when pale.
        primaryContainer = lerp(seed, White, 0.70f),
        onPrimaryContainer = lerp(seed, Ink, 0.6f),
        secondary = lerp(seed, Color(0xFF55606A), 0.55f),
        onSecondary = White,
        secondaryContainer = lerp(seed, White, 0.72f),
        onSecondaryContainer = lerp(seed, Ink, 0.7f),
        tertiary = Color(0xFF9A5B13),
        tertiaryContainer = Color(0xFFFFE3C4),
        onTertiaryContainer = Color(0xFF3A2100),
        background = Color(0xFFF6F8F8),
        onBackground = Ink,
        surface = Color(0xFFF6F8F8),
        onSurface = Ink,
        surfaceVariant = Color(0xFFDDE4E3),
        onSurfaceVariant = Color(0xFF3F4948),
        surfaceContainerLowest = White,
        surfaceContainerLow = Color(0xFFF0F4F3),
        surfaceContainer = Color(0xFFEAEFEE),
        surfaceContainerHigh = Color(0xFFE4E9E8),
        surfaceContainerHighest = Color(0xFFDEE4E3),
        outline = Color(0xFF6F7978),
        // Chip borders are drawn in this, and at #BEC9C7 they measured about 1.5:1 -- the only
        // thing marking an unselected chip as a control at all. Text-field outlines on the same
        // screen were 6-8:1, so the app was already inconsistent with itself.
        //
        // Raised again, from #8E9B99: that measured 2.70:1 on this surface, which is better than
        // 1.5 and still under the 3:1 that WCAG asks of a control's boundary. The border is the
        // whole of what marks an unselected chip, and these cards are clickable, so it is a
        // control boundary rather than decoration. #7E8B89 measures 3.32:1.
        outlineVariant = Color(0xFF7E8B89),
        error = Color(0xFFB3261E),
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
    )
} else {
    val light = lerp(seed, White, 0.45f)
    darkColorScheme(
        primary = light,
        onPrimary = lerp(seed, Ink, 0.7f),
        primaryContainer = lerp(seed, Ink, 0.55f),
        onPrimaryContainer = lerp(seed, White, 0.8f),
        secondary = lerp(light, Color(0xFFB8C2C8), 0.5f),
        onSecondary = Ink,
        secondaryContainer = lerp(seed, Ink, 0.7f),
        onSecondaryContainer = lerp(seed, White, 0.85f),
        tertiary = Color(0xFFF2B872),
        tertiaryContainer = Color(0xFF5A3A0F),
        onTertiaryContainer = Color(0xFFFFE3C4),
        background = Color(0xFF0F1414),
        onBackground = Color(0xFFDEE4E3),
        surface = Color(0xFF0F1414),
        onSurface = Color(0xFFDEE4E3),
        surfaceVariant = Color(0xFF3F4948),
        onSurfaceVariant = Color(0xFFBEC9C7),
        surfaceContainerLowest = Color(0xFF0A0F0F),
        surfaceContainerLow = Color(0xFF171D1D),
        surfaceContainer = Color(0xFF1B2121),
        surfaceContainerHigh = Color(0xFF252B2B),
        surfaceContainerHighest = Color(0xFF303636),
        outline = Color(0xFF899392),
        outlineVariant = Color(0xFF3F4948),
    )
}

// Denser than Material's defaults, which are tuned for reading prose, but not at the cost of the
// text that carries the record. An accessibility review found 13sp secondary was holding a shot's
// date, site and pain score -- clinical content, not decoration -- for an audience that skews older
// and includes diabetic retinopathy, so body and secondary sit at Material's sizes and only the
// genuinely ancillary captions are smaller. The density is taken from the chrome instead: a short
// top bar and 12dp card padding. All of it scales with the system font setting.
private val AppTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
        bodySmall = t.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp),
        labelLarge = t.labelLarge.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        labelMedium = t.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = t.labelSmall.copy(fontSize = 11.sp, lineHeight = 15.sp),
    )
}

private fun Context.findActivity(): ComponentActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is ComponentActivity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? ComponentActivity
}

@Composable
fun JectionsTheme(mode: ThemeMode, accent: Accent, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    DisposableEffect(view, dark) {
        if (!view.isInEditMode) {
            val barStyle = if (dark) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            }
            view.context.findActivity()?.enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle,
            )
        }
        onDispose {}
    }
    val context = LocalContext.current
    val scheme = if (accent == Accent.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // The contrast floor is re-applied over the wallpaper palette.
        //
        // Every outlineVariant fix in this file lands on the hand-built schemes and on nothing
        // else: picking System hands the whole palette to Android, including the token that draws
        // an unselected chip's only boundary. The wallpaper decides it, and the wallpaper has not
        // been asked to clear 3:1. A user who leaves the default accent alone -- which is the
        // default -- therefore gets none of the work done here.
        val base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        base.copy(outlineVariant = withMinContrast(base.outlineVariant, base.surface, 3.0))
    } else {
        schemeFor(accent.seed(), dark)
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}

/**
 * Darkens or lightens [color] against [against] until it reaches [ratio], or runs out of room.
 *
 * Used on tokens that draw a control's boundary rather than its text, where WCAG asks for 3:1 and
 * a generated palette makes no such promise. The hue is kept and only the lightness moves, so a
 * wallpaper-derived scheme still looks like itself.
 */
@androidx.annotation.VisibleForTesting
internal fun withMinContrast(color: Color, against: Color, ratio: Double): Color {
    if (contrastRatio(color, against) >= ratio) return color
    // Toward whichever end is further from the surface, so the adjustment can only increase the
    // separation: darkening a dark token against a dark surface would make it worse.
    val target = if (relativeLuminance(against) > 0.5) 0f else 1f
    var best = color
    for (step in 1..20) {
        val t = step / 20f
        val candidate = Color(
            red = color.red + (target - color.red) * t,
            green = color.green + (target - color.green) * t,
            blue = color.blue + (target - color.blue) * t,
            alpha = color.alpha,
        )
        best = candidate
        if (contrastRatio(candidate, against) >= ratio) return candidate
    }
    return best
}

/** WCAG relative luminance. */
@androidx.annotation.VisibleForTesting
internal fun relativeLuminance(c: Color): Double {
    fun channel(v: Float): Double {
        val d = v.toDouble()
        return if (d <= 0.03928) d / 12.92 else Math.pow((d + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
}

/** WCAG contrast ratio, always at least 1.0. */
@androidx.annotation.VisibleForTesting
internal fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}
