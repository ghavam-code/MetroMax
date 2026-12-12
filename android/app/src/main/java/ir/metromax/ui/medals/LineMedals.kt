package ir.metromax.ui.medals

import androidx.annotation.DrawableRes
import ir.metromax.R

/** One line's medal: lit once the line is conquered, locked until then. */
data class LineMedal(@param:DrawableRes val unlocked: Int, @param:DrawableRes val locked: Int)

/**
 * The medal of every metro line: the owner's art (work/Metro_Max_Medals, made into drawables by
 * tools/line_medals_build.py). A new line needs a medal here (`MetroCatalogTest` says so).
 */
object LineMedals {
    private val byLine: Map<String, LineMedal> = mapOf(
        "tehran-1" to LineMedal(
            R.drawable.line_medal_tehran_1,
            R.drawable.line_medal_tehran_1_locked
        ),
        "tehran-1p" to LineMedal(
            R.drawable.line_medal_tehran_parand,
            R.drawable.line_medal_tehran_parand_locked
        ),
        "tehran-2" to LineMedal(
            R.drawable.line_medal_tehran_2,
            R.drawable.line_medal_tehran_2_locked
        ),
        "tehran-3" to LineMedal(
            R.drawable.line_medal_tehran_3,
            R.drawable.line_medal_tehran_3_locked
        ),
        "tehran-4" to LineMedal(
            R.drawable.line_medal_tehran_4,
            R.drawable.line_medal_tehran_4_locked
        ),
        "tehran-4m" to LineMedal(
            R.drawable.line_medal_tehran_mehrabad,
            R.drawable.line_medal_tehran_mehrabad_locked
        ),
        "tehran-5" to LineMedal(
            R.drawable.line_medal_tehran_5,
            R.drawable.line_medal_tehran_5_locked
        ),
        "tehran-5g" to LineMedal(
            R.drawable.line_medal_tehran_hashtgerd,
            R.drawable.line_medal_tehran_hashtgerd_locked
        ),
        "tehran-6" to LineMedal(
            R.drawable.line_medal_tehran_6,
            R.drawable.line_medal_tehran_6_locked
        ),
        "tehran-7" to LineMedal(
            R.drawable.line_medal_tehran_7,
            R.drawable.line_medal_tehran_7_locked
        ),
        "karaj-2" to LineMedal(R.drawable.line_medal_karaj_2, R.drawable.line_medal_karaj_2_locked),
        "mashhad-1" to LineMedal(
            R.drawable.line_medal_mashhad_1,
            R.drawable.line_medal_mashhad_1_locked
        ),
        "mashhad-2" to LineMedal(
            R.drawable.line_medal_mashhad_2,
            R.drawable.line_medal_mashhad_2_locked
        ),
        "mashhad-3" to LineMedal(
            R.drawable.line_medal_mashhad_3,
            R.drawable.line_medal_mashhad_3_locked
        ),
        "isfahan-1" to LineMedal(
            R.drawable.line_medal_isfahan_1,
            R.drawable.line_medal_isfahan_1_locked
        ),
        "shiraz-1" to LineMedal(
            R.drawable.line_medal_shiraz_1,
            R.drawable.line_medal_shiraz_1_locked
        ),
        "shiraz-2" to LineMedal(
            R.drawable.line_medal_shiraz_2,
            R.drawable.line_medal_shiraz_2_locked
        ),
        "tabriz-1" to LineMedal(
            R.drawable.line_medal_tabriz_1,
            R.drawable.line_medal_tabriz_1_locked
        ),
    )

    /** Null for a line with no medal yet. */
    fun of(lineId: String): LineMedal? = byLine[lineId]
}
