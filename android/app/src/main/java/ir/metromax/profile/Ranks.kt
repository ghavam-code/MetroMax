package ir.metromax.profile

import androidx.annotation.DrawableRes
import ir.metromax.profile.Ranks.CURVE
import kotlin.math.pow
import kotlin.math.roundToInt

/** What the user has done with the app; points come from here. */
data class RideStats(
    /** Rides with at least two stations. */
    val trips: Int = 0,
    /** Stations reached (every detected arrival). */
    val stations: Int = 0,
    /** Different stations ever reached. */
    val distinctStations: Int = 0,
    /** Survey marks and answers to "are you at X?" (they teach the app the cells). */
    val dataPoints: Int = 0,
    /** Shop reviews written. */
    val reviews: Int = 0,
    /** Own shops approved by the admins. */
    val shops: Int = 0,
    /** Points won in the train quizzes. */
    val quizPoints: Int = 0,
    /** Points claimed from finished missions. */
    val missionPoints: Int = 0,
    /** Lines all of whose stations were ridden to. */
    val lines: Int = 0,
    /** The rides' points as the server counts them ([RidePoints]: daily cap); null = the plain sum of the counts above. */
    val ridePoints: Int? = null,
)

/**
 * Points. A daily round trip of 30 stations in all gives 30 x 10 + 2 x 20 = 340 a day; rank 100
 * ([Ranks.TOP] = 750,000) then takes a little over six years.
 * Helping (data, reviews, shops) and the quizzes speed it up a little. Live notes earn
 * nothing: points must not reward spam.
 */
object Points {
    const val STATION = 10
    const val NEW_STATION = 30
    const val TRIP = 20
    const val DATA = 5
    const val REVIEW = 15
    const val SHOP = 100
    const val LINE = 300

    fun of(s: RideStats): Int = (s.ridePoints
        ?: (s.stations * STATION + s.distinctStations * NEW_STATION + s.trips * TRIP)) +
            s.dataPoints * DATA + s.reviews * REVIEW + s.shops * SHOP + s.quizPoints + s.missionPoints + s.lines * LINE
}

/** Ten tiers of ten ranks; each tier has its own trophy image and colours. */
enum class Tier(val title: String, val colors: Pair<Long, Long>) {
    BRONZE("برنز", 0xFF8D5524 to 0xFFE0A370),
    SILVER("نقره", 0xFF6E7B8B to 0xFFE3E8EE),
    GOLD("طلا", 0xFFB8860B to 0xFFFFE27A),
    PLATINUM("پلاتین", 0xFF3D8C95 to 0xFFB9F2F0),
    HONOR("افتخار", 0xFF1B5E20 to 0xFF9CE29F),
    CHAMPION("قهرمان", 0xFF0D47A1 to 0xFF8EC5FF),
    DIAMOND("الماس", 0xFF4A148C to 0xFFE1BEFF),
    ROYAL("پادشاهی", 0xFF8B0000 to 0xFFFFB199),
    COSMIC("کیهانی", 0xFF1A1A40 to 0xFF7F7FFF),
    ETERNAL("جاودان", 0xFF3E2723 to 0xFFFFD700)
}

/** [step] 1..10 inside the tier: drawn as stars, colours shift with it. */
data class Rank(val level: Int, val title: String, val minPoints: Int, val tier: Tier) {
    val step: Int get() = (level - 1) % 10 + 1

    /** This rank's own medal (one of 100 images, see [RankMedals]). */
    @get:DrawableRes
    val medal: Int get() = RankMedals.drawables[level - 1]
}

data class RankProgress(val rank: Rank, val next: Rank?, val points: Int) {
    /** 0..1 towards [next]. */
    val fraction: Float
        get() = next?.let {
            ((points - rank.minPoints).toFloat() / (it.minPoints - rank.minPoints)).coerceIn(
                0f,
                1f
            )
        } ?: 1f
    val pointsToNext: Int get() = next?.let { it.minPoints - points } ?: 0
}

/**
 * 100 champion titles; rank n needs TOP * ((n-1)/99)^[CURVE] points. With a daily round trip (about 340 points)
 * the first step takes about a week, the last ones about a month each, and the top a little over six years:
 * no rank comes from two or three days of use.
 */
object Ranks {
    const val COUNT = 100
    const val TOP = 750_000
    private const val CURVE = 1.25

    private val titles = listOf(
        // Bronze
        "مسافر تازه‌کار",
        "رهگذر کنجکاو",
        "بلیت‌به‌دست",
        "همسفر تونل",
        "کاشف سکوها",
        "رهنورد شهر",
        "یار ایستگاه‌ها",
        "شناسای خطوط",
        "گام‌زن زیرزمین",
        "مسافر پیگیر",
        // Silver
        "پیک مترو",
        "رهبلد",
        "دوست قطارها",
        "نقشه‌خوان",
        "پیشتاز ایستگاه",
        "سوار همیشگی",
        "رهنمای مسافران",
        "استاد تعویض خط",
        "سکونشین",
        "پیشگام نقره‌ای",
        // Gold
        "پهلوان سکو",
        "شوالیه تونل",
        "نگهبان خط",
        "سفیر مترو",
        "دلاور زیرزمین",
        "جهانگرد شهر",
        "تیزپای ایستگاه‌ها",
        "شهسوار ریل",
        "سردار سکوها",
        "زرین‌گام",
        // Platinum
        "یل مترو",
        "پولادین‌گام",
        "عقاب تونل",
        "شیر ایستگاه",
        "پیروز خطوط",
        "فاتح شهر زیرین",
        "گُرد پایتخت",
        "کماندار ریل",
        "بادپای مترو",
        "سپهبد سکوها",
        // Honor
        "کاوه ریل",
        "گیو تونل",
        "بیژن خطوط",
        "گردآفرید سکو",
        "سهراب ایستگاه",
        "زال زیرزمین",
        "سام راه‌آهن",
        "گرشاسب مترو",
        "اسفندیار ریل",
        "آرش رهپیما",
        // Champion
        "رستم ریل",
        "قهرمان ملی مترو",
        "جهان‌پهلوان",
        "پهلوان پایتخت",
        "قهرمان تقاطع‌ها",
        "قهرمان هفت خط",
        "قهرمان شبانه‌روز",
        "قهرمان بی‌وقفه",
        "قهرمان افسانه‌ای",
        "فرمانده قهرمانان",
        // Diamond
        "الماس خطوط",
        "نگین مترو",
        "گوهر تونل",
        "یاقوت سکو",
        "زمرد ریل",
        "فیروزه پایتخت",
        "مروارید زیرزمین",
        "لعل ایستگاه",
        "الماس درخشان",
        "الماس بی‌همتا",
        // Royal
        "شهزاده مترو",
        "امیر خطوط",
        "وزیر ریل",
        "سالار سکوها",
        "شهریار تونل",
        "خسرو ایستگاه‌ها",
        "جمشید مترو",
        "فریدون ریل",
        "کیخسرو خطوط",
        "شاهنشاه مترو",
        // Cosmic
        "ستاره تهران",
        "شهاب تونل",
        "دنباله‌دار ریل",
        "ماه سکوها",
        "خورشید خطوط",
        "کهکشان‌نورد",
        "ابرنواختر مترو",
        "سیمرغ کیهان",
        "پادشاه کهکشان",
        "فرمانروای کیهان",
        // Eternal
        "افسانه زیرزمین",
        "اسطوره ایستگاه‌ها",
        "سلطان ریل",
        "امپراتور مترو",
        "جاودانه خطوط",
        "نامیرای تونل",
        "اسطوره پایتخت",
        "افسانه هفت‌خوان",
        "اسطوره زنده",
        "اسطوره جاودان مترو",
    )

    val all: List<Rank> = titles.mapIndexed { i, title ->
        val min = (TOP * (i / 99.0).pow(CURVE) / 10).roundToInt() * 10
        Rank(i + 1, title, min, Tier.entries[i / 10])
    }

    fun titleEn(level: Int): String = titlesEn.getOrElse(level - 1) { all.getOrNull(level - 1)?.title.orEmpty() }

    fun tierEn(tier: Tier): String = when (tier) {
        Tier.BRONZE -> "Bronze"
        Tier.SILVER -> "Silver"
        Tier.GOLD -> "Gold"
        Tier.PLATINUM -> "Platinum"
        Tier.HONOR -> "Honor"
        Tier.CHAMPION -> "Champion"
        Tier.DIAMOND -> "Diamond"
        Tier.ROYAL -> "Royal"
        Tier.COSMIC -> "Cosmic"
        Tier.ETERNAL -> "Eternal"
    }

    private val titlesEn = listOf(
        "New passenger", "Curious passer-by", "Ticket in hand", "Tunnel companion", "Platform explorer",
        "City walker", "Station friend", "Line reader", "Underground walker", "Persistent rider",
        "Metro courier", "Pathfinder", "Train friend", "Map reader", "Station leader",
        "Regular rider", "Passenger guide", "Transfer master", "Platform regular", "Silver pioneer",
        "Platform champion", "Tunnel knight", "Line guardian", "Metro envoy", "Underground hero",
        "City traveller", "Station sprinter", "Rail rider", "Platform commander", "Golden step",
        "Metro champion", "Steel step", "Tunnel eagle", "Station lion", "Line victor",
        "Conqueror of the city below", "Capital hero", "Rail archer", "Metro runner", "Platform general",
        "Kaveh of the rails", "Giv of the tunnel", "Bizhan of the lines", "Gordafarid of the platform",
        "Sohrab of the station", "Zal of the underground", "Sam of the railway", "Garshasp of the metro",
        "Esfandiyar of the rails", "Arash the traveller",
        "Rostam of the rails", "National metro champion", "World champion", "Capital champion",
        "Interchange champion", "Champion of seven lines", "Day-and-night champion", "Unceasing champion",
        "Legendary champion", "Commander of champions",
        "Diamond of the lines", "Metro gem", "Tunnel jewel", "Platform ruby", "Rail emerald",
        "Capital turquoise", "Underground pearl", "Station garnet", "Shining diamond", "Matchless diamond",
        "Metro prince", "Line emir", "Rail vizier", "Platform lord", "Tunnel sovereign",
        "Khosrow of the stations", "Jamshid of the metro", "Fereydun of the rails", "Kaykhosrow of the lines",
        "Shahanshah of the metro",
        "Star of Tehran", "Tunnel meteor", "Rail comet", "Moon of the platforms", "Sun of the lines",
        "Galaxy walker", "Metro supernova", "Cosmic Simurgh", "King of the galaxy", "Ruler of the cosmos",
        "Legend of the underground", "Myth of the stations", "Sultan of the rails", "Emperor of the metro",
        "Eternal of the lines", "Immortal of the tunnel", "Myth of the capital", "Legend of the seven trials",
        "Living legend", "Eternal legend of the metro",
    )

    fun progress(points: Int): RankProgress {
        val i = all.indexOfLast { points >= it.minPoints }.coerceAtLeast(0)
        return RankProgress(all[i], all.getOrNull(i + 1), points)
    }
}
