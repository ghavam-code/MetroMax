package ir.metromax.ui.components.backgroundguide

import androidx.compose.ui.graphics.Color
import kotlin.Float
import kotlin.collections.minus
import kotlin.collections.plus
import kotlin.div
import kotlin.minus
import kotlin.plus
import kotlin.require
import kotlin.sequences.minus
import kotlin.sequences.plus
import kotlin.text.plus
import kotlin.times

val GuideRed = Color(0xFFD32F2F)
val GuideGreen = Color(0xFF2E7D32)

/** Millisecond boundaries share one clock, so replay cannot leave a switch or a touch running. */
internal object GuideTimeline {
    const val DURATION = 7_000
    const val FADE_END = 1_000f
    const val STEP_ONE_START = 1_000f
    const val STEP_ONE_END = 1_350f
    const val APPROACH_END = 1_800f
    const val APP_TAP_END = 2_300f
    const val APP_OFF_START = 1_900f
    const val APP_OFF_END = 2_600f
    const val APP_TOUCH_FADE = 2_700f
    const val APP_TOUCH_END = 3_000f
    const val SHEET_START = 3_000f
    const val SHEET_END = 4_000f
    const val STEP_TWO_END = 4_350f
    const val OPTION_START = 4_200f
    const val OPTION_GAP = 700f
    const val OPTION_DURATION = 450f
    const val OK_START = 6_500f
    const val OK_TAP = 6_700f
    const val OK_FADE = 6_900f
    const val END = 7_000f
}

/** Reference dimensions keep the moving touch aligned with the scaled Honor screen. */
internal object GuideGeometry {
    const val WIDTH = 360f
    const val HEIGHT = 600f
    const val INSET = 12f
    const val TOP_BAR = 52f
    const val SEARCH = 32f
    const val CAPTIONS = 60f
    const val DESCRIPTION = 76f
    const val CARD_GAP = 12f
    const val CARD_TOP = TOP_BAR + SEARCH + CAPTIONS + DESCRIPTION + CARD_GAP
    const val CARD_HEADER = 42f
    const val APP_ROW = 64f
    const val SWITCH_WIDTH = 38f
    const val SWITCH_HEIGHT = 22f
    const val SWITCH_X = WIDTH - INSET * 2 - SWITCH_WIDTH / 2
    const val APP_SWITCH_Y = CARD_TOP + CARD_HEADER + APP_ROW / 2
    const val SHEET_HEIGHT = 252f
    const val SHEET_HEADER = 44f
    const val OPTION_ROW = 54f
    const val OK_HEIGHT = 46f
    const val OK_Y = HEIGHT - INSET - OK_HEIGHT / 2
    const val TOUCH_RADIUS = 13f
    const val RIPPLE_GROWTH = 16f
    const val DIM_ALPHA = 0.58f
    const val MAX_CONTENT_HEIGHT = 560
    const val HINT_DURATION = 60_000L
    const val LOG_TAG = "BackgroundGuide"
}

/** The replica has its own dark palette even when MetroMax uses a light theme. */
internal object GuideColors {
    val Screen = Color(0xFF050505)
    val Search = Color(0xFF1A1A1A)
    val Card = Color(0xFF222222)
    val Sheet = Color(0xFF2D2D2D)
    val Text = Color(0xFFE7E7E7)
    val Muted = Color(0xFF9A9A9A)
    val Divider = Color(0xFF484848)
    val Blue = Color(0xFF2979FF)
    val Off = Color(0xFF606060)
    val Red = Color(0xFFFF7474)
    val Green = Color(0xFF70DB8C)
    val Yellow = Color(0xFFFFC400)
    val Teal = Color(0xFF00AD91)
    val Adobe = Color(0xFFD5160A)
}

/** Pure timing math lives apart from Compose state so ordinary JVM tests cover its boundaries. */
internal object GuidePhase {
    /** Maps a finite interval to a clamped fraction; invalid intervals indicate a timeline mistake. */
    fun phase(progress: Float, start: Float, end: Float): Float {
        require(end > start) { "A guide phase must have a positive duration" }
        return ((progress - start) / (end - start)).coerceIn(0f, 1f)
    }
}
