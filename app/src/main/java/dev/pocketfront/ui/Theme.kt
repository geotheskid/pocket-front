package dev.pocketfront.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.pocketfront.LibraryViewModel
import dev.pocketfront.Prefs

/** Colors for the current theme and accent. */
data class Palette(
    val bg: Color,
    val panel: Color,
    val tile: Color,
    val text: Color,
    val dim: Color,
    val accent: Color,
    val onAccent: Color,
    val light: Boolean,
    val corner: RoundedCornerShape,
)

fun paletteFor(prefs: Prefs): Palette {
    val raw = Color(LibraryViewModel.Accents[prefs.accent.coerceIn(0, LibraryViewModel.Accents.lastIndex)].second)
    val corner = RoundedCornerShape(listOf(3.dp, 10.dp, 18.dp)[prefs.corners.coerceIn(0, 2)])
    return when (prefs.theme) {
        "light" -> Palette(
            bg = Color(0xFFF1F1F4), panel = Color(0xFFFFFFFF), tile = Color(0xFFE2E2E8),
            text = Color(0xFF121216), dim = Color(0xFF66666F),
            // Darken the accent so it reads on a light background.
            accent = lerp(raw, Color.Black, 0.35f), onAccent = Color.White, light = true, corner = corner,
        )
        "dark" -> Palette(
            bg = Color(0xFF15151A), panel = Color(0xFF1D1D23), tile = Color(0xFF282830),
            text = Color(0xFFF2F2F5), dim = Color(0xFF9A9AA6),
            accent = raw, onAccent = Color.Black, light = false, corner = corner,
        )
        else -> Palette(
            bg = Color(0xFF000000), panel = Color(0xFF09090C), tile = Color(0xFF15151A),
            text = Color(0xFFF2F2F5), dim = Color(0xFF8B8B97),
            accent = raw, onAccent = Color.Black, light = false, corner = corner,
        )
    }
}

val LocalPalette = staticCompositionLocalOf { paletteFor(Prefs()) }
