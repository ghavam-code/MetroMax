package ir.metromax.quiz

import ir.metromax.quiz.GameState.Playing
import ir.metromax.quiz.GameState.Voting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamesTest {
    private val factory = GameFactory { game, _, seed, round ->
        GameQuestion("$game r$round s$seed", listOf("a", "b", "c", "d"), correct = 2)
    }

    /** The first three games: with a pool of three every vote offers all of them. */
    private val trio = listOf(Game.QUESTIONS, Game.WORDS, Game.MATH)

    private fun engine(others: () -> Map<Game, Int> = { emptyMap() }) =
        GameEngine(factory, { "room" }, others, pool = trio)

    @Test
    fun startsWithASixSecondVoteBetweenAllThreeGames() {
        val e = engine()
        val s = e.advance(1_000) as Voting
        assertEquals(trio, s.candidates)
        assertEquals(7_000, s.endsAt)
        assertFalse(s.revote)
    }

    @Test
    fun theMostVotedGameStartsAndRunsThreeRoundsOfTenSeconds() {
        val e = engine()
        e.advance(0)
        assertTrue(e.vote(Game.MATH))
        val r1 = e.advance(6_000) as Playing
        assertEquals(Game.MATH, r1.game)
        assertEquals(1, r1.round)
        assertEquals(16_000, r1.endsAt)                       // 10 s to answer
        // Right answer in round 1, none in round 2, wrong in round 3.
        assertEquals(true, e.answer(2, 7_000))
        val r2 =
            e.advance(18_000) as Playing                 // 2 s of showing the answer, then round 2
        assertEquals(2, r2.round)
        assertEquals(1, r2.score)
        val r3 = e.advance(30_000) as Playing
        assertEquals(3, r3.round)
        assertEquals(false, e.answer(0, 31_000))
        assertEquals(1, (e.state as Playing).score)
        // After round 3 the vote comes back, among all three games.
        val vote = e.advance(30_000 + 12_000) as Voting
        assertEquals(trio, vote.candidates)
        assertNull(vote.myVote)
    }

    @Test
    fun aTieVotesAgainAmongTheTiedGamesOnly() {
        var others = mapOf(Game.WORDS to 1)                    // one other player picked WORDS
        val e = engine(others = { others })
        e.advance(0)
        e.vote(Game.QUESTIONS)                                 // ...and this phone QUESTIONS: 1 - 1 - 0
        val again = e.advance(6_000) as Voting
        assertTrue(again.revote)
        assertEquals(setOf(Game.QUESTIONS, Game.WORDS), again.candidates.toSet())
        assertEquals(12_000, again.endsAt)
        assertNull(again.myVote)                               // a fresh vote
        // The others vote again, tied once more with this phone's vote: another round.
        others = mapOf(Game.WORDS to 1)
        e.vote(Game.QUESTIONS)
        assertTrue((e.advance(12_000) as Voting).revote)
        // Now the phone switches and breaks the tie.
        e.vote(Game.WORDS)
        val play = e.advance(18_000) as Playing
        assertEquals(Game.WORDS, play.game)
    }

    @Test
    fun nobodyVotingVotesAgainUntilSomeoneDoes() {
        val e = engine()
        e.advance(0)
        repeat(3) { i -> assertTrue((e.advance(6_000L * (i + 1)) as Voting).revote) }
        e.vote(Game.QUESTIONS)
        assertEquals(Game.QUESTIONS, (e.advance(24_000) as Playing).game)
    }

    @Test
    fun otherPlayersVotesCountToo() {
        val e = engine(others = { mapOf(Game.MATH to 3, Game.WORDS to 1) })
        e.advance(0)
        e.vote(Game.WORDS)                                     // 3 - 2: MATH wins
        assertEquals(Game.MATH, (e.advance(6_000) as Playing).game)
    }

    @Test
    fun answersOnlyCountOnceAndInTime() {
        val e = engine()
        e.advance(0); e.vote(Game.QUESTIONS); e.advance(6_000)
        assertNull(e.answer(9, 7_000))                         // no such option
        assertEquals(false, e.answer(1, 7_000))
        assertNull(e.answer(2, 7_500))                         // already answered
        e.advance(18_000)                                      // round 2
        assertNull(
            e.answer(
                2,
                28_000
            )
        )                        // too late: round 2 (from 18 s) closed at 28 s
        assertFalse(e.vote(Game.MATH))                         // not voting now
    }

    @Test
    fun comingBackAfterALongPauseStartsAFreshVote() {
        val e = engine()
        e.advance(0); e.vote(Game.MATH); e.advance(6_000)
        val s = e.advance(10 * 60_000L) as Voting
        assertEquals(trio, s.candidates)
        assertFalse(s.revote)
        assertNotNull(e.state)
    }

    @Test
    fun noQuestionsMeansAnotherVote() {
        val e = GameEngine({ _, _, _, _ -> null }, { "room" })
        e.advance(0); e.vote(Game.MATH)
        assertTrue(e.advance(6_000) is Voting)
    }
}

class DefaultGameFactoryTest {
    private val network = ir.metromax.model.MetroNetwork(
        listOf(ir.metromax.model.Line("l1", "1", "خط ۱", "L1", 0xFF000000)),
        listOf("تجریش", "قیطریه", "شریعتی", "میدان ونک", "ملاصدرا", "پارک وی", "جمهوری", "هفت تیر")
            .mapIndexed { i, n -> ir.metromax.model.Station(i + 1, n, "S$i", null, null) },
        listOf(ir.metromax.model.Route("r", "l1", "", "", (1..8).toList())),
    )
    private val factory = DefaultGameFactory(network, QuizMaker(network, null))

    @Test
    fun mathAnswersAreRightAndGrowHarder() {
        repeat(40) { seed ->
            for (round in 1..3) {
                val q = factory.question(Game.MATH, "room", seed.toLong(), round)!!
                val expr = q.focus!!
                val got = q.options[q.correct].toInt()
                val parts = expr.replace("(", "").replace(")", "").split(" ")
                val want = when {
                    round == 1 -> parts[0].toInt() + parts[2].toInt()
                    round == 2 && parts[1] == "−" -> parts[0].toInt() - parts[2].toInt()
                    round == 2 -> parts[0].toInt() * parts[2].toInt()
                    else -> parts[0].toInt() * parts[2].toInt() + parts[4].toInt()
                }
                assertEquals(want, got)
                assertEquals(4, q.options.distinct().size)
            }
        }
    }

    @Test
    fun scrambledLettersSpellTheRightStation() {
        var seen = 0
        repeat(60) { seed ->
            val q = factory.question(Game.WORDS, "room", seed.toLong(), 1)!!
            assertEquals(4, q.options.distinct().size)
            q.focus?.let { letters ->
                seen++
                val answer = q.options[q.correct]
                assertEquals(
                    answer.toList().sorted(),
                    letters.filter { !it.isWhitespace() }.toList().sorted()
                )
                assertTrue(letters.filter { !it.isWhitespace() } != answer)
            }
        }
        assertTrue("some questions are scrambles", seen > 0)
    }

    @Test
    fun sameSeedSameQuestionOnEveryPhone() {
        for (game in Game.entries) {
            assertEquals(factory.question(game, "room", 7, 2), factory.question(game, "room", 7, 2))
        }
    }
}

class MoreGamesTest {
    private val network = ir.metromax.model.MetroNetwork(
        listOf(
            ir.metromax.model.Line("l1", "1", "خط ۱", "L1", 0xFF000000),
            ir.metromax.model.Line("l2", "2", "خط ۲", "L2", 0xFF000000)
        ),
        listOf("تجریش", "قیطریه", "شریعتی", "میدان ونک", "ملاصدرا", "پارک وی", "جمهوری", "هفت تیر")
            .mapIndexed { i, n -> ir.metromax.model.Station(i + 1, n, "S$i", null, null) },
        listOf(
            ir.metromax.model.Route("r1", "l1", "", "", listOf(1, 2, 3, 4)),
            ir.metromax.model.Route("r2", "l2", "", "", listOf(5, 6, 7, 8))
        ),
    )
    private val factory = DefaultGameFactory(network, QuizMaker(network, null))

    @Test
    fun everyGameMakesFourDistinctOptionsWithOneRightAnswer() {
        for (game in Game.entries) {
            repeat(30) { seed ->
                val q = factory.question(game, "room", seed.toLong(), 1 + seed % 3) ?: return@repeat
                assertTrue(game.toString(), q.correct in q.options.indices)
                assertEquals(q.options.size, q.options.distinct().size)
            }
        }
    }

    @Test
    fun proverbsAreCompletedWithTheirOwnEnding() {
        repeat(20) { seed ->
            val q = factory.question(Game.PROVERBS, "room", seed.toLong(), 1)!!
            val start = q.focus!!.removeSuffix(" …")
            val pair = listOf(
                "هر که بامش بیش" to "برفش بیشتر",
                "کوه به کوه نمی‌رسد" to "آدم به آدم می‌رسد",
                "دست بالای دست" to "بسیار است",
                "عجله کار" to "شیطان است",
                "با یک گل" to "بهار نمی‌شود",
                "تا تنور داغ است" to "نان را بچسبان",
                "کار از محکم‌کاری" to "عیب نمی‌کند",
                "شنیدن کی بود مانند" to "دیدن",
                "آب در هاون" to "کوبیدن"
            ).first { it.first == start }
            assertEquals(pair.second, q.options[q.correct])
        }
    }

    @Test
    fun patternAnswersFollowTheirRule() {
        repeat(40) { seed ->
            for (round in 1..3) {
                val q = factory.question(Game.PATTERNS, "room", seed.toLong(), round)!!
                val shown =
                    q.focus!!.split("،").map { it.trim() }.filter { it != "؟" && it.isNotEmpty() }
                        .map { it.toInt() }
                val answer = q.options[q.correct].toInt()
                val rule = when (round) {
                    1 -> shown.last() + (shown[1] - shown[0])
                    2 -> if (shown[1] * shown[1] == shown[2] * shown[0]) shown.last() * shown[1] / shown[0]
                    else Math.round(Math.pow(Math.sqrt(shown.last().toDouble()) + 1, 2.0)).toInt()

                    else -> shown[shown.size - 1] + shown[shown.size - 2]
                }
                assertEquals("round $round $shown", rule, answer)
            }
        }
    }

    @Test
    fun colourGameAsksForTheInkNotTheWord() {
        repeat(30) { seed ->
            val q = factory.question(Game.COLORS, "room", seed.toLong(), 1)!!
            assertNotNull(q.focusColor)
            val inkName = mapOf(
                0xFFE53935L to "قرمز",
                0xFF1E88E5L to "آبی",
                0xFF43A047L to "سبز",
                0xFFFDD835L to "زرد",
                0xFFFB8C00L to "نارنجی",
                0xFF8E24AAL to "بنفش"
            )[q.focusColor]
            assertEquals(inkName, q.options[q.correct])
            assertTrue(q.focus != inkName)
        }
    }

    @Test
    fun trueFalseStatementsAreTrueOrFalseAsMarked() {
        var seen = 0
        repeat(60) { seed ->
            val q = factory.question(Game.TRUE_FALSE, "room", seed.toLong(), 1) ?: return@repeat
            seen++
            val right = q.options[q.correct] == "درست"
            val line = if ("خط ۱" in q.text) setOf(
                "تجریش",
                "قیطریه",
                "شریعتی",
                "میدان ونک"
            ) else setOf("ملاصدرا", "پارک وی", "جمهوری", "هفت تیر")
            val name = Regex("«(.+?)»").find(q.text)!!.groupValues[1]
            val belongs = name in line
            if ("یکی از پایانه" in q.text) {
                val ends = if ("خط ۱" in q.text) "میدان ونک" else "هفت تیر"
                assertEquals(right, name == ends)
            } else assertEquals(right, belongs)
        }
        assertTrue(seen > 0)
    }

    @Test
    fun aVoteOffersThreeOfTheSevenAndTheSameOnEveryPhone() {
        fun first(): List<Game> = (GameEngine(
            { _, _, _, _ -> GameQuestion("q", listOf("a", "b", "c", "d"), 0) },
            { "room" }).advance(0) as GameState.Voting).candidates
        assertEquals(3, first().size)
        assertEquals(first(), first())
    }
}
