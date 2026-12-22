package ir.metromax.ui.theme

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
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.AppLanguage

/*
 * Design: metro signage. Ocean blue and signal yellow (the app icon), line colours for the
 * lines and nothing else. Fixed colours instead of the phone's dynamic palette, so the app
 * looks the same on a new phone and an old one; Vazirmatn is bundled because older phones
 * render Persian in a thin fallback font.
 */

/** Golden yellow of the icon, buttons and badges (every yellow of the app is this one). */
val MetroYellow = Color(0xFFFFC43D)

/** The same gold, deeper: text and icons on the light theme's grey. */
private val DeepGold = Color(0xFF805500)

/** Ink on yellow (buttons, the logo): black in both themes. */
val BoardInk = Color(0xFF141414)

/**
 * The "board" surfaces (station sign, cards in the sign style): dark signs in the dark
 * theme, white cards with black text in the light one. Yellow text is unreadable on
 * white, so the light theme's accent is a dark amber.
 */
data class BoardColors(
    val bg: Color,
    val soft: Color,
    val on: Color,
    val muted: Color,
    val accent: Color,
    val track: Color,
    val dark: Boolean
)

private val DarkBoard = BoardColors(
    Color(0xFF102740),
    Color(0xFF1A3551),
    Color(0xFFF6FAFF),
    Color(0xFFC5D7EC),
    MetroYellow,
    Color(0xFF426082),
    dark = true
)
private val LightBoard = BoardColors(
    Color.White,
    Color(0xFFEAF3FF),
    Color(0xFF102641),
    Color(0xFF435B75),
    DeepGold,
    Color(0xFFD2E2F3),
    dark = false
)

val LocalBoard = staticCompositionLocalOf { DarkBoard }

/** Confirmed UI language; Persian until the passenger chooses otherwise. */
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.Default }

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
    // White cards on mist blue. The trip action keeps the logo gold; links,
    // switches and icons take a deeper blue that still reads on white (yellow itself does not).
    primary = Color(0xFF205A90),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFF0BF),
    onPrimaryContainer = Color(0xFF392B04),
    secondary = Color(0xFF274968),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0EDFB),
    onSecondaryContainer = Color(0xFF133555),
    tertiary = Color(0xFF00796B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD7F1EC),
    onTertiaryContainer = Color(0xFF00201C),
    background = Color(0xFFEDF5FE),
    onBackground = Color(0xFF102641),
    surface = Color(0xFFEDF5FE),
    onSurface = Color(0xFF102641),
    surfaceVariant = Color(0xFFDFEAFA),
    onSurfaceVariant = Color(0xFF415972),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6FAFF),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE6F0FC),
    surfaceContainerHighest = Color(0xFFDAE9FB),
    outline = Color(0xFF667E99),
    outlineVariant = Color(0xFFCEDFF0),
    error = Color(0xFFC62828),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColors = darkColorScheme(
    primary = MetroYellow,
    onPrimary = Color(0xFF1A1400),
    primaryContainer = Color(0xFF51421F),
    onPrimaryContainer = Color(0xFFFFE39A),
    secondary = Color(0xFFC9E2FF),
    onSecondary = Color(0xFF132940),
    secondaryContainer = Color(0xFF223E5D),
    onSecondaryContainer = Color(0xFFE2EFFF),
    tertiary = Color(0xFF6FD5C4),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF0D4F46),
    onTertiaryContainer = Color(0xFFD3EFEA),
    background = Color(0xFF08172A),
    onBackground = Color(0xFFF4F8FF),
    surface = Color(0xFF08172A),
    onSurface = Color(0xFFF4F8FF),
    surfaceVariant = Color(0xFF1C3654),
    onSurfaceVariant = Color(0xFFC4D7EF),
    surfaceContainerLowest = Color(0xFF051021),
    surfaceContainerLow = Color(0xFF0C1E33),
    surfaceContainer = Color(0xFF12283F),
    surfaceContainerHigh = Color(0xFF1A324F),
    surfaceContainerHighest = Color(0xFF223F5E),
    outline = Color(0xFF91AAC6),
    outlineVariant = Color(0xFF406083),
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
        displayLarge = displayLarge.f(),
        displayMedium = displayMedium.f(),
        displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f()
            .copy(fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 36.sp),
        headlineMedium = headlineMedium.f()
            .copy(fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 32.sp),
        headlineSmall = headlineSmall.f()
            .copy(fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 30.sp),
        titleLarge = titleLarge.f()
            .copy(fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 27.sp),
        titleMedium = titleMedium.f()
            .copy(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 24.sp),
        titleSmall = titleSmall.f().copy(fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.f(),
        bodyMedium = bodyMedium.f(),
        bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f()
            .copy(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 23.sp),
        labelMedium = labelMedium.f(),
        labelSmall = labelSmall.f(),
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
 * Material 3 theme. Layout direction follows the confirmed app language, not the phone locale.
 * Light or dark follows the phone unless the user picked one in the menu.
 */
@Composable
fun MetroTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    language: AppLanguage = AppLocale.current,
    content: @Composable () -> Unit
) {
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
            LocalLayoutDirection provides if (language.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalBoard provides if (dark) DarkBoard else LightBoard,
            LocalAppLanguage provides language,
            content = content,
        )
    }
}

/** Metro line colours come from the reference data as ARGB longs. */
fun lineColor(argb: Long): Color = Color(argb.toInt())
