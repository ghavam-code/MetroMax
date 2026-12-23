package ir.metromax.quiz

import ir.metromax.data.guide.GuideData
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownName
import ir.metromax.model.AppLanguage
import ir.metromax.model.MetroNetwork
import kotlin.random.Random

/**
 * The train quiz: one multiple-choice question a minute in the ride's chat room. Questions
 * are built from the app's own data (lines, termini, interchanges, stops, sights), so the
 * answers are always right, and from a seed of (room, minute), so every phone on the same
 * train gets the same question without a server. Points of a question are shared by those
 * who answer right, at least [MIN_SHARE] each.
 */
data class QuizQuestion(
    val minute: Long,
    val text: String,
    val options: List<String>,
    val correct: Int
) {
    companion object {
        const val POOL = 4
        const val MIN_SHARE = 1

        /** Answers count in the first part of the minute; the rest shows the answer. */
        const val ANSWER_SECONDS = 45

        /** Each right answerer's share: the pool split between them, at least one point. */
        fun share(rightAnswers: Int): Int =
            if (rightAnswers <= 0) 0 else maxOf(MIN_SHARE, POOL / rightAnswers)
    }
}

class QuizMaker(private val network: MetroNetwork, private val guide: GuideData?) {
    private val lines = network.lines.filter { l -> network.routes.any { it.lineId == l.id } }

    fun question(roomId: String, minute: Long): QuizQuestion? {
        val rnd = Random(roomId.hashCode().toLong() * 1_000_003 + minute)
        // A few tries: some kinds need data a given seed may not find.
        repeat(8) {
            val q = when (rnd.nextInt(7)) {
                0 -> lineOfStation(rnd)
                1 -> interchange(rnd)
                2 -> terminus(rnd)
                3 -> nextStop(rnd)
                4 -> sightNear(rnd)
                5 -> stationOfSight(rnd)
                else -> stopsBetween(rnd)
            }
            if (q != null) return shuffle(q, minute, rnd)
        }
        return null
    }

    private data class Draft(val text: String, val right: String, val wrong: List<String>)

    private fun shuffle(d: Draft, minute: Long, rnd: Random): QuizQuestion? {
        val wrong = d.wrong.distinct().filter { it != d.right }.shuffled(rnd).take(3)
        if (wrong.size < 3) return null
        val options = (wrong + d.right).shuffled(rnd)
        return QuizQuestion(minute, d.text, options, options.indexOf(d.right))
    }

    private val english get() = AppLocale.current == AppLanguage.ENGLISH

    private fun name(id: Int) = network.stationById[id]?.shown()
    private fun stops(lineId: String) =
        network.routes.firstOrNull { it.lineId == lineId }?.stopIds.orEmpty()

    private fun lineOfStation(rnd: Random): Draft? {
        val line = lines.random(rnd)
        val station = stops(line.id).filter { s -> network.linesOf(s).size == 1 }.randomOrNull(rnd)
            ?: return null
        return Draft(
            if (english) "Which line is station \"${name(station)}\" on?"
            else "ایستگاه «${name(station)}» روی کدام خط است؟",
            line.shown(),
            lines.filter { it.id != line.id }.map { it.shown() })
    }

    private fun interchange(rnd: Random): Draft? {
        val a = lines.random(rnd)
        val b = lines.filter { it.id != a.id }.random(rnd)
        val shared = stops(a.id).filter { s -> network.linesOf(s).any { it.id == b.id } }
        val right = shared.randomOrNull(rnd) ?: return null
        val wrong = (stops(a.id) + stops(b.id)).filter { it !in shared }.mapNotNull(::name)
        return Draft(
            if (english) "Which station is the interchange of ${a.shown()} and ${b.shown()}?"
            else "کدام ایستگاه محل تقاطع ${a.shown()} و ${b.shown()} است؟",
            name(right) ?: return null,
            wrong
        )
    }

    private fun terminus(rnd: Random): Draft? {
        val route = network.routes.filter { it.lineId in lines.map { l -> l.id } }.random(rnd)
        val end = route.stopIds.lastOrNull() ?: return null
        val line = network.lineById[route.lineId] ?: return null
        val wrong = network.routes.mapNotNull { it.stopIds.lastOrNull() }.filter { it != end }
            .mapNotNull(::name)
        return Draft(
            if (english) "Which is the terminus of ${line.shown()} towards \"${route.shown()}\"?"
            else "پایانه ${line.shown()} در جهت «${route.shown()}» کدام است؟",
            name(end) ?: return null,
            wrong
        )
    }

    private fun nextStop(rnd: Random): Draft? {
        val route = network.routes.random(rnd)
        val ids = route.stopIds
        if (ids.size < 4) return null
        val i = rnd.nextInt(ids.size - 1)
        val end = ids.last()
        val wrong = ids.filterIndexed { j, _ -> j != i + 1 && j != i }.mapNotNull(::name)
        return Draft(
            if (english) "Towards \"${name(end)}\", which station comes after \"${name(ids[i])}\"?"
            else "در مسیر به سمت «${name(end)}»، ایستگاه بعد از «${name(ids[i])}» کدام است؟",
            name(ids[i + 1]) ?: return null,
            wrong
        )
    }

    private fun stopsBetween(rnd: Random): Draft? {
        val ids = network.routes.random(rnd).stopIds
        if (ids.size < 6) return null
        val i = rnd.nextInt(ids.size - 4)
        val j = i + 2 + rnd.nextInt(minOf(6, ids.size - i - 2))
        val n = j - i - 1
        val wrong = listOf(n - 2, n - 1, n + 1, n + 2, n + 3).filter { it >= 0 }.map { "$it" }
        return Draft(
            if (english) "How many stations are between \"${name(ids[i])}\" and \"${name(ids[j])}\" (not counting those two)?"
            else "بین «${name(ids[i])}» و «${name(ids[j])}» (بدون خود این دو) چند ایستگاه است؟",
            "$n",
            wrong
        )
    }

    private fun sightNear(rnd: Random): Draft? {
        val g = guide ?: return null
        val station = g.byStation.keys.randomOrNull(rnd) ?: return null
        val right = g.byStation[station]!!.random(rnd).shownName()
        val wrong = g.places.filter { it.stationId != station }.map { it.shownName() }
        return Draft(
            if (english) "Which sight is near station \"${name(station)}\"?"
            else "کدام جای دیدنی نزدیک ایستگاه «${name(station)}» است؟",
            right, wrong
        )
    }

    private fun stationOfSight(rnd: Random): Draft? {
        val g = guide ?: return null
        val place = g.places.randomOrNull(rnd) ?: return null
        // Places sharing the name at two stations would make two answers right.
        val sight = place.shownName()
        if (g.places.count { it.shownName() == sight } > 1) return null
        val wrong = g.byStation.keys.filter { it != place.stationId }.mapNotNull(::name)
        return Draft(
            if (english) "Which metro station is \"$sight\" near?"
            else "«$sight» نزدیک کدام ایستگاه مترو است؟",
            name(place.stationId) ?: return null,
            wrong
        )
    }
}
