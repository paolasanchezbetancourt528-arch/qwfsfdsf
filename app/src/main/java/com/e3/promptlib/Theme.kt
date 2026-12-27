package com.e3.promptlib

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

fun parseHex(h: String): Color = try {
    Color(android.graphics.Color.parseColor(h))
} catch (e: Exception) {
    Color(0xFF5B3DF5)
}

val AccentPresets = listOf(
    "#5B3DF5", "#0F6CBD", "#038387", "#107C10", "#C19C00", "#CA5010",
    "#D13438", "#E3008C", "#C239B3", "#486860", "#69797E",
)

private fun blend(a: Color, b: Color, t: Float): Color = lerp(a, b, t)

private fun buildScheme(dark: Boolean, amoled: Boolean, accent: Color): ColorScheme {
    if (!dark) {
        val p = accent
        val onP = if (p.luminance() > 0.55f) Color.Black else Color.White
        val pc = blend(accent, Color.White, 0.84f)
        val onPc = blend(accent, Color.Black, 0.62f)
        val bg = Color(0xFFFBF9FF)
        return lightColorScheme(
            primary = p, onPrimary = onP, primaryContainer = pc, onPrimaryContainer = onPc,
            secondary = p, onSecondary = onP, secondaryContainer = pc, onSecondaryContainer = onPc,
            tertiary = p, onTertiary = onP,
            background = bg, onBackground = Color(0xFF1B1A22),
            surface = bg, onSurface = Color(0xFF1B1A22),
            surfaceVariant = Color(0xFFEDEAF5), onSurfaceVariant = Color(0xFF55525F),
            outline = Color(0xFF8A8796), outlineVariant = Color(0xFFD9D5E3),
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F4FC),
            surfaceContainer = Color(0xFFF1EFF8), surfaceContainerHigh = Color(0xFFEBE9F3),
            surfaceContainerHighest = Color(0xFFE5E3ED),
            error = Color(0xFFB3261E),
        )
    }
    val p = if (accent.luminance() < 0.35f) blend(accent, Color.White, 0.38f) else blend(accent, Color.White, 0.12f)
    val onP = if (p.luminance() > 0.5f) Color.Black else Color.White
    val bg = if (amoled) Color.Black else Color(0xFF14131A)
    val pc = blend(accent, bg, 0.62f)
    val onPc = blend(accent, Color.White, 0.8f)
    return darkColorScheme(
        primary = p, onPrimary = onP, primaryContainer = pc, onPrimaryContainer = onPc,
        secondary = p, onSecondary = onP, secondaryContainer = pc, onSecondaryContainer = onPc,
        tertiary = p, onTertiary = onP,
        background = bg, onBackground = Color(0xFFE8E6F0),
        surface = bg, onSurface = Color(0xFFE8E6F0),
        surfaceVariant = Color(0xFF2A2833), onSurfaceVariant = Color(0xFFB0ADBC),
        outline = Color(0xFF8A8796), outlineVariant = Color(0xFF3A3846),
        surfaceContainerLowest = if (amoled) Color.Black else Color(0xFF0F0E14),
        surfaceContainerLow = if (amoled) Color(0xFF0B0B0E) else Color(0xFF1B1A22),
        surfaceContainer = if (amoled) Color(0xFF121116) else Color(0xFF201F28),
        surfaceContainerHigh = if (amoled) Color(0xFF19181E) else Color(0xFF2A2933),
        surfaceContainerHighest = if (amoled) Color(0xFF211F27) else Color(0xFF34333E),
        error = Color(0xFFFFB4AB),
    )
}

@Composable
fun PromptTheme(content: @Composable () -> Unit) {
    val sys = isSystemInDarkTheme()
    val mode = Settings.theme
    val dark = mode == "dark" || mode == "amoled" || (mode == "system" && sys)
    val accent = parseHex(Settings.accent)
    val scheme = remember(dark, mode, accent) { buildScheme(dark, mode == "amoled", accent) }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val act = view.context as? Activity
            if (act != null) {
                val c = WindowCompat.getInsetsController(act.window, view)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(32.dp),
        ),
        content = content,
    )
}
