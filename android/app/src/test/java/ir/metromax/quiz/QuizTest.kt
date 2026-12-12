package ir.metromax.quiz

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizTest {
    /** Line 1: 1..8, line 2: 20..26 crossing at 4; line 3: 30..35 crossing at 6. */
    private val network = MetroNetwork(
        lines = listOf(
            Line("l1", "1", "خط ۱", "", 0xFFFF0000), Line("l2", "2", "خط ۲", "", 0xFF0000FF),
            Line("l3", "3", "خط ۳", "", 0xFF00AAFF), Line("l4", "4", "خط ۴", "", 0xFFFFCC00),
        ),
        stations = ((1..8) + (20..26) + (30..35) + (40..45)).map {
            Station(
                it,
                "ایستگاه $it",
                "S$it",
                null,
                null
            )
        },
        routes = listOf(
            Route("l1a", "l1", "به سمت ۸", "", (1..8).toList()),
            Route("l1b", "l1", "به سمت ۱", "", (8 downTo 1).toList()),
            Route("l2a", "l2", "به سمت ۲۶", "", listOf(20, 21, 22, 4, 23, 24, 25, 26)),
            Route("l3a", "l3", "به سمت ۳۵", "", listOf(30, 31, 6, 32, 33, 34, 35)),
            Route("l4a", "l4", "به سمت ۴۵", "", (40..45).toList()),
        ),
    )

    @Test
    fun questionsAreWellFormedAndRight() {
        val maker = QuizMaker(network, guide = null)
        var made = 0
        for (minute in 0L until 400) {
            val q = maker.question("train:2026-11-03:l1:9", minute) ?: continue
            made++
            assertEquals(q.text, 4, q.options.size)
            assertEquals(q.text, 4, q.options.toSet().size)
            assertTrue(q.correct in 0..3)
            if (q.text.contains("روی کدام خط")) {
                val id = Regex("ایستگاه (\\d+)").find(q.text)!!.groupValues[1].toInt()
                assertEquals(network.linesOf(id).single().nameFa, q.options[q.correct])
            }
        }
        assertTrue("most minutes have a question", made > 350)
    }

    @Test
    fun sameTrainSameMinuteSameQuestion() {
        val a = QuizMaker(network, null).question("train:x", 12345)
        val b = QuizMaker(network, null).question("train:x", 12345)
        assertEquals(a, b)
    }

    @Test
    fun pointsAreSharedWithAFloorOfOne() {
        assertEquals(QuizQuestion.POOL, QuizQuestion.share(1))
        assertEquals(2, QuizQuestion.share(2))
        assertEquals(1, QuizQuestion.share(50))
        assertEquals(0, QuizQuestion.share(0))
    }
}
