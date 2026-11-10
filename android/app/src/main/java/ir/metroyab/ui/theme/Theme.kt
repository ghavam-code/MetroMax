package ir.metroyab.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metroyab.R
import ir.metroyab.data.settings.ThemeMode

/*
 * Design: metro signage. Ink black and signal yellow (the app icon), line colours for the
 * lines and nothing else. Fixed colours instead of the phone's dynamic palette, so the app
 * looks the same on a new phone and an old one; Vazirmatn is bundled because older phones
 * render Persian in a thin fallback font.
 */

/** Golden yellow of the icon, buttons and badges (every yellow of the app is this one). */
val MetroYellow = Color(0xFFF5B800)
/** The same gold, deeper: text and icons on the light theme's grey. */
private val DeepGold = Color(0xFF9A6B00)
/** Ink on yellow (buttons, the logo): black in both themes. */
val BoardInk = Color(0xFF141414)

/**
 * The "board" surfaces (station sign, cards in the sign style): dark signs in the dark
 * theme, white cards with black text in the light one. Yellow text is unreadable on
 * white, so the light theme's accent is a dark amber.
 */
data class BoardColors(val bg: Color, val soft: Color, val on: Color, val muted: Color, val accent: Color, val track: Color, val dark: Boolean)

private val DarkBoard = BoardColors(BoardInk, Color(0xFF242424), Color(0xFFF5F5F0), Color(0xFFB5B2A8), MetroYellow, Color(0xFF2B2B2B), dark = true)
private val LightBoard = BoardColors(Color.White, Color(0xFFF1F0EB), Color(0xFF111111), Color(0xFF55544D), DeepGold, Color(0xFFE2E1DB), dark = false)

val LocalBoard = staticCompositionLocalOf { DarkBoard }

val BoardBg: Color @Composable @ReadOnlyComposable get() = LocalBoard.current.bg
val BoardInkSoft: Color @Composable @ReadOnlyComposable get() = LocalBoard.current.soft
val OnBoard: Color @Composable @ReadOnlyComposable get() = LocalBoard.current.on
val OnBoardMuted: Color @Composable @ReadOnlyComposable get() = LocalBoard.current.muted
/** Accent text and icons on boards (yellow on dark, amber on light). */
val BoardAccent: Color @Composable @ReadOnlyComposable get() = LocalBoard.current.accent
val BoardTrack: Color @Composable @ReadOnlyComposable get() = LocalBoard.current.track
/** Stop tracking: the same strong red in light and dark. */
val StopRed = Color(0xFFD32F2F)

private val LightColors = lightColorScheme(
    // White cards on a soft warm off-white, ink text. Buttons are a rich gold with black text; links,
    // switches and icons take a deeper gold that still reads on white (yellow itself does not).
    primary = Color(0xFFB98500),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFFFFE9A8),
    onPrimaryContainer = Color(0xFF231A00),
    secondary = Color(0xFF2A2A2A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFEBE0),
    onSecondaryContainer = Color(0xFF1E1C17),
    tertiary = Color(0xFF00796B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD7F1EC),
    onTertiaryContainer = Color(0xFF00201C),
    background = Color(0xFFF5F4F0),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFF5F4F0),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFEAE9E4),
    onSurfaceVariant = Color(0xFF4A4943),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFAF7),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0EFEA),
    surfaceContainerHighest = Color(0xFFE7E6E0),
    outline = Color(0xFF8A8982),
    outlineVariant = Color(0xFFE0DFD9),
    error = Color(0xFFC62828),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColors = darkColorScheme(
    primary = MetroYellow,
    onPrimary = Color(0xFF1A1400),
    primaryContainer = Color(0xFF4D3A00),
    onPrimaryContainer = Color(0xFFFFE08A),
    secondary = Color(0xFFE6E2D7),
    onSecondary = Color(0xFF1B1B19),
    secondaryContainer = Color(0xFF34332F),
    onSecondaryContainer = Color(0xFFE9E5D9),
    tertiary = Color(0xFF6FD5C4),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF0D4F46),
    onTertiaryContainer = Color(0xFFD3EFEA),
    background = Color(0xFF0E0E0E),
    onBackground = Color(0xFFECEAE3),
    surface = Color(0xFF0E0E0E),
    onSurface = Color(0xFFECEAE3),
    surfaceVariant = Color(0xFF2A2927),
    onSurfaceVariant = Color(0xFFC8C5BB),
    surfaceContainerLowest = Color(0xFF090909),
    surfaceContainerLow = Color(0xFF151515),
    surfaceContainer = Color(0xFF1A1A1A),
    surfaceContainerHigh = Color(0xFF222221),
    surfaceContainerHighest = Color(0xFF2B2B29),
    outline = Color(0xFF85827A),
    outlineVariant = Color(0xFF3D3C38),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
)

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_black, FontWeight.Black),
)

private fun Typography.withFont(family: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = family)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f().copy(fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 44.sp),
        headlineMedium = headlineMedium.f().copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.f().copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.f().copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.f().copy(fontWeight = FontWeight.Bold),
        titleSmall = titleSmall.f().copy(fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f().copy(fontWeight = FontWeight.Bold),
        labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
    )
}

private val MetroShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Material 3 theme; always right-to-left because the UI is Persian, whatever the phone locale.
 * Light or dark follows the phone unless the user picked one in the settings.
 */
@Composable
fun MetroTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography().withFont(Vazirmatn),
        shapes = MetroShapes,
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalBoard provides if (dark) DarkBoard else LightBoard,
            content = content,
        )
    }
}

/** Metro line colours come from the reference data as ARGB longs. */
fun lineColor(argb: Long): Color = Color(argb.toInt())
