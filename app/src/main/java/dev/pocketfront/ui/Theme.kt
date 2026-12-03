package dev.pocketfront.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.pocketfront.LibraryViewModel
import dev.pocketfront.Prefs

/** Colors and shapes for the current theme and accent. */
data class Palette(
    val bg: Color,
    val panel: Color,
    val tile: Color,
    val text: Color,
    val dim: Color,
    val accent: Color,
    val onAccent: Color,
    val light: Boolean,
    val glass: Boolean,
    val corner: RoundedCornerShape,
    val cardCorner: RoundedCornerShape,
) {
    /** A panel color: see-through for glass, solid otherwise. */
    fun surface(strength: Float = 1f): Color =
        if (glass) panel.copy(alpha = (if (light) 0.72f else 0.58f) * strength) else panel
}

fun paletteFor(prefs: Prefs, dynamicAccent: Long?): Palette {
    val base = Color(LibraryViewModel.Accents[prefs.accent.coerceIn(0, LibraryViewModel.Accents.lastIndex)].second)
    val raw = if (prefs.accentFromArt && dynamicAccent != null && !prefs.lowPower) Color(dynamicAccent) else base
    val corner = RoundedCornerShape(listOf(3.dp, 10.dp, 18.dp)[prefs.corners.coerceIn(0, 2)])
    val cardCorner = RoundedCornerShape(listOf(4.dp, 16.dp, 26.dp)[prefs.corners.coerceIn(0, 2)])
    val glass = prefs.surface == "glass" && !prefs.lowPower
    return when (prefs.theme) {
        "light" -> Palette(
            bg = Color(0xFFF1F1F4), panel = Color(0xFFFFFFFF), tile = Color(0xFFE2E2E8),
            text = Color(0xFF121216), dim = Color(0xFF5E5E68),
            accent = lerp(raw, Color.Black, 0.35f), onAccent = Color.White, light = true,
            glass = glass, corner = corner, cardCorner = cardCorner,
        )
        "dark" -> Palette(
            bg = Color(0xFF15151A), panel = Color(0xFF1F1F26), tile = Color(0xFF2A2A32),
            text = Color(0xFFF2F2F5), dim = Color(0xFF9A9AA6),
            accent = raw, onAccent = Color.Black, light = false, glass = glass, corner = corner, cardCorner = cardCorner,
        )
        "midnight" -> Palette(
            bg = Color(0xFF070A18), panel = Color(0xFF111633), tile = Color(0xFF1A2046),
            text = Color(0xFFEDEFFF), dim = Color(0xFF8E95C4),
            accent = raw, onAccent = Color.Black, light = false, glass = glass, corner = corner, cardCorner = cardCorner,
        )
        else -> Palette(
            bg = Color(0xFF000000), panel = Color(0xFF0B0B10), tile = Color(0xFF16161C),
            text = Color(0xFFF2F2F5), dim = Color(0xFF8B8B97),
            accent = raw, onAccent = Color.Black, light = false, glass = glass, corner = corner, cardCorner = cardCorner,
        )
    }
}

/** Motion settings, shared by every animated part of the UI. */
data class Motion(val enabled: Boolean, val bouncy: Boolean, val speed: Float, val breathing: Boolean) {
    fun <T> spec(): AnimationSpec<T> = when {
        !enabled -> snap()
        bouncy -> spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow / speed)
        else -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium / speed)
    }

    fun <T> tweenSpec(ms: Int): AnimationSpec<T> = if (!enabled) snap() else tween((ms * speed).toInt())
    fun ms(ms: Int): Int = if (!enabled) 0 else (ms * speed).toInt()
}

fun motionFor(prefs: Prefs) = Motion(
    enabled = prefs.animations != "off" && !prefs.lowPower,
    bouncy = prefs.animations == "bouncy",
    speed = listOf(0.6f, 1f, 1.6f)[prefs.animSpeed.coerceIn(0, 2)],
    breathing = prefs.idleAnimation && prefs.animations != "off" && !prefs.lowPower,
)

val LocalPalette = staticCompositionLocalOf { paletteFor(Prefs(), null) }
val LocalMotion = staticCompositionLocalOf { motionFor(Prefs()) }
