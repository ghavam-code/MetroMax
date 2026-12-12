package ir.metromax.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The colour of text written on a line's colour, one rule for the line badges and the map's signs: dark on the light
 * lines (line 3's blue, line 4's yellow, the Parand and Mehrabad branches' orange and lemon: owner, Nov 2026), white on
 * the others (red, dark blue, green, pink, purple, brown).
 */
fun lineInk(lineColor: Color): Color =
    if (lineColor.luminance() > LIGHT_LINE) LineInkDark else Color.White

val LineInkDark = Color(0xFF111111)

/** Relative luminance above which a line counts as light: line 3 (0.33) is, line 6's pink (0.30) is not. */
private const val LIGHT_LINE = 0.32f
