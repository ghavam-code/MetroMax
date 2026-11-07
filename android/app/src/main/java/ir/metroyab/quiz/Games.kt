package ir.metroyab.quiz

import ir.metroyab.model.MetroNetwork
import kotlin.random.Random

/**
 * The games of the ride's room: each vote offers three of them, the players pick one, and it lasts
 * three rounds. All are quick taps on one of four (or two) options.
 */
enum class Game { QUESTIONS, WORDS, MATH, PROVERBS, PATTERNS, COLORS, TRUE_FALSE }

/**
 * One round: a prompt (and an optional line shown big, e.g. scrambled letters, in [focusColor]
 * when it has one), the options, the index of the right one.
 */
data class GameQuestion(
    val text: String, val options: List<String>, val correct: Int, val focus: String? = null, val focusColor: Long? = null,
)

/** What the room shows right now. */
sealed interface GameState {
    val endsAt: Long

    /**
     * Voting for the next game. [revote]: the first vote tied (or nobody voted), so it is held
     * again among [candidates] only - and again, until one game has the most votes.
     */
    data class Voting(
        val candidates: List<Game>, override val endsAt: Long, val votes: Map<Game, Int>,
        val myVote: Game?, val revote: Boolean,
    ) : GameState

    /** Round [round] of [GameRounds.COUNT]; answers count until [endsAt], the right one shows until [revealUntil]. */
    data class Playing(
        val game: Game, val round: Int, val question: GameQuestion, override val endsAt: Long,
        val revealUntil: Long, val myAnswer: Int?, val score: Int,
    ) : GameState
}

object GameRounds {
    const val COUNT = 3
    const val VOTE_MS = 6_000L
    const val ANSWER_MS = 10_000L
    /** The right answer stays on screen this long before the next round (or the next vote). */
    const val REVEAL_MS = 2_000L
    /** Back after being away longer than this: a fresh vote, not a replay of what was missed. */
    const val STALE_MS = 60_000L
}

fun interface GameFactory {
    fun question(game: Game, roomId: String, seed: Long, round: Int): GameQuestion?
}

/**
 * The state machine: vote (6 s) -> a game of three rounds (10 s to answer each) -> vote again.
 * Time is passed in, never read, so it is exact in tests. Votes of other players come from
 * [others] (a server's tally once chat has one); the phone alone is the one voter until then.
 * Not thread-safe: call from one thread.
 */
class GameEngine(
    private val factory: GameFactory,
    private val roomId: () -> String,
    private val others: () -> Map<Game, Int> = { emptyMap() },
    /** All the games, and how many of them each vote offers (a different few every time). */
    private val pool: List<Game> = Game.entries,
    private val choices: Int = 3,
) {
    var state: GameState? = null
        private set
    private var cycle = 0L
    private var myVote: Game? = null

    /** Moves the room to [now] (several phases at once after a pause) and returns what it shows. */
    fun advance(now: Long): GameState {
        var s: GameState = state?.takeIf { now - it.endsAt <= GameRounds.STALE_MS }
            ?: voting(offered(), now, revote = false)
        while (now >= phaseEnd(s)) {
            s = next(s, phaseEnd(s)) ?: voting(offered(), phaseEnd(s), revote = false)
        }
        state = s
        return s
    }

    /** The user's vote (the last one counts); false when not voting. */
    fun vote(game: Game): Boolean {
        val s = state as? GameState.Voting ?: return false
        if (game !in s.candidates) return false
        myVote = game
        state = s.copy(myVote = game, votes = tally(s.candidates))
        return true
    }

    /** Answers the round; true / false = right / wrong, null = ignored (not answering, or already answered). */
    fun answer(option: Int, now: Long): Boolean? {
        val s = state as? GameState.Playing ?: return null
        if (s.myAnswer != null || now >= s.endsAt || option !in s.question.options.indices) return null
        val right = option == s.question.correct
        state = s.copy(myAnswer = option, score = s.score + if (right) 1 else 0)
        return right
    }

    private fun phaseEnd(s: GameState) = (s as? GameState.Playing)?.revealUntil ?: s.endsAt

    private fun next(s: GameState, at: Long): GameState? = when (s) {
        is GameState.Voting -> {
            val counts = tally(s.candidates)
            val top = counts.values.maxOrNull() ?: 0
            val winners = s.candidates.filter { counts[it] == top }
            when {
                top > 0 && winners.size == 1 -> { myVote = null; cycle++; round(winners.single(), 1, at, score = 0) }
                // A tie (or nobody voted): vote again among the tied games only.
                else -> voting(if (top > 0) winners else s.candidates, at, revote = true)
            }
        }
        is GameState.Playing ->
            if (s.round < GameRounds.COUNT) round(s.game, s.round + 1, at, s.score)
            else voting(offered(), at, revote = false)
    }

    /** The games this vote offers: all of them when there are few, else a seeded few (the same on every phone). */
    private fun offered(): List<Game> =
        if (pool.size <= choices) pool else pool.shuffled(Random(roomId().hashCode().toLong() * 31 + cycle)).take(choices)

    private fun voting(candidates: List<Game>, at: Long, revote: Boolean): GameState {
        myVote = null
        return GameState.Voting(candidates, at + GameRounds.VOTE_MS, tally(candidates), null, revote)
    }

    private fun tally(candidates: List<Game>): Map<Game, Int> {
        val extra = others()
        return candidates.associateWith { (extra[it] ?: 0) + if (myVote == it) 1 else 0 }
    }

    /** Null when the factory has no question (no data): the room just votes again. */
    private fun round(game: Game, round: Int, at: Long, score: Int): GameState? {
        val seed = roomId().hashCode().toLong() * 1_000_003 + cycle * 10 + round
        val q = factory.question(game, roomId(), seed, round) ?: return null
        val end = at + GameRounds.ANSWER_MS
        return GameState.Playing(game, round, q, end, end + GameRounds.REVEAL_MS, null, score)
    }
}

/**
 * The questions of the three games, from a seed (same room and cycle: same questions on every
 * phone, no server needed). Right answers are always right: they come from the app's own
 * data, from letters of a station's own name, or from the arithmetic itself.
 */
class DefaultGameFactory(private val network: MetroNetwork, private val quiz: QuizMaker) : GameFactory {
    override fun question(game: Game, roomId: String, seed: Long, round: Int): GameQuestion? = when (game) {
        Game.QUESTIONS -> quiz.question(roomId, seed)?.let { GameQuestion(it.text, it.options, it.correct) }
        Game.WORDS -> words(Random(seed))
        Game.MATH -> math(Random(seed), round)
        Game.PROVERBS -> proverb(Random(seed))
        Game.PATTERNS -> pattern(Random(seed), round)
        Game.COLORS -> colors(Random(seed))
        Game.TRUE_FALSE -> trueFalse(Random(seed))
    }

    // ---- complete the proverb

    private fun proverb(rnd: Random): GameQuestion {
        val (start, end) = PROVERBS.random(rnd)
        val options = (PROVERBS.map { it.second }.filter { it != end }.shuffled(rnd).take(3) + end).shuffled(rnd)
        return GameQuestion("ضرب‌المثل را کامل کنید", options, options.indexOf(end), focus = "$start …")
    }

    // ---- the next number of a pattern

    private fun pattern(rnd: Random, round: Int): GameQuestion {
        val seq: List<Int> = when (round) {
            1 -> rnd.nextInt(1, 20).let { a -> rnd.nextInt(2, 10).let { d -> List(5) { a + d * it } } }
            2 -> if (rnd.nextBoolean()) rnd.nextInt(1, 5).let { a -> rnd.nextInt(2, 4).let { m -> List(5) { i -> a * Math.pow(m.toDouble(), i.toDouble()).toInt() } } }
                 else rnd.nextInt(1, 7).let { a -> List(5) { (a + it) * (a + it) } }
            else -> rnd.nextInt(1, 5).let { a -> rnd.nextInt(1, 5).let { b -> fibonacciLike(a, b) } }
        }
        val answer = seq.last()
        val wrong = linkedSetOf<Int>()
        while (wrong.size < 3) {
            val w = answer + listOf(-4, -3, -2, -1, 1, 2, 3, 4, 6, -6).random(rnd)
            if (w != answer && w > 0) wrong += w
        }
        val options = (wrong.map { it.toString() } + answer.toString()).shuffled(rnd)
        return GameQuestion("عدد بعدی الگو کدام است؟", options, options.indexOf(answer.toString()),
            focus = seq.dropLast(1).joinToString("  ،  ") + "  ،  ؟")
    }

    private fun fibonacciLike(a: Int, b: Int): List<Int> =
        generateSequence(a to b) { (x, y) -> y to x + y }.map { it.first }.take(5).toList()

    // ---- the colour of the ink, not the word (reflexes)

    private fun colors(rnd: Random): GameQuestion {
        val ink = COLOR_NAMES.random(rnd)
        val word = COLOR_NAMES.filter { it.first != ink.first }.random(rnd)
        val options = (COLOR_NAMES.map { it.first }.filter { it != ink.first }.shuffled(rnd).take(3) + ink.first).shuffled(rnd)
        return GameQuestion("رنگ نوشته را انتخاب کنید، نه معنی کلمه را", options, options.indexOf(ink.first),
            focus = word.first, focusColor = ink.second)
    }

    // ---- true or false, from the metro's own data

    private fun trueFalse(rnd: Random): GameQuestion? {
        val lines = network.lines.filter { l -> network.routesOfLine(l.id).isNotEmpty() }
        val line = lines.randomOrNull(rnd) ?: return null
        val own = network.routesOfLine(line.id).flatMap { it.stationIds }.distinct()
        val others = network.stations.map { it.id }.filter { it !in own }
        val truth = rnd.nextBoolean()
        val text = if (rnd.nextBoolean()) {
            val station = (if (truth) own else others).randomOrNull(rnd) ?: return null
            "ایستگاه «${network.stationById[station]?.nameFa ?: return null}» روی ${line.nameFa} است."
        } else {
            val ends = network.routesOfLine(line.id).mapNotNull { it.stationIds.lastOrNull() }.distinct()
            val station = (if (truth) ends else others).randomOrNull(rnd) ?: return null
            "«${network.stationById[station]?.nameFa ?: return null}» یکی از پایانه‌های ${line.nameFa} است."
        }
        val options = listOf("درست", "غلط")
        return GameQuestion(text, options, if (truth) 0 else 1)
    }

    // ---- word guess: scrambled letters of a station, or a riddle

    private fun words(rnd: Random): GameQuestion? =
        if (rnd.nextBoolean()) scrambled(rnd) ?: riddle(rnd) else riddle(rnd)

    private fun scrambled(rnd: Random): GameQuestion? {
        // A station whose name is one word of 4-9 letters: long enough to be a puzzle, short enough to be solved.
        val named = network.lines.flatMap { line ->
            network.routesOfLine(line.id).flatMap { it.stationIds }.distinct().mapNotNull { id ->
                network.stationById[id]?.nameFa?.takeIf { n -> n.none { it.isWhitespace() } && n.length in 4..9 }?.let { line to it }
            }
        }
        val (line, name) = named.randomOrNull(rnd) ?: return null
        val letters = name.toList()
        var shuffled = letters.shuffled(rnd)
        repeat(5) { if (shuffled == letters) shuffled = letters.shuffled(rnd) }
        if (shuffled == letters) return null
        val wrong = named.map { it.second }.distinct().filter { it != name }.shuffled(rnd).take(3)
        if (wrong.size < 3) return null
        val options = (wrong + name).shuffled(rnd)
        return GameQuestion(
            "حروف به‌هم‌ریخته‌ی نام یکی از ایستگاه‌های ${line.nameFa}", options, options.indexOf(name),
            focus = shuffled.joinToString("  "),
        )
    }

    private fun riddle(rnd: Random): GameQuestion? {
        val (text, answer) = RIDDLES.random(rnd)
        val options = (ANSWER_POOL.filter { it != answer }.shuffled(rnd).take(3) + answer).shuffled(rnd)
        return GameQuestion(text, options, options.indexOf(answer))
    }

    // ---- arithmetic: grows harder with the round

    private fun math(rnd: Random, round: Int): GameQuestion {
        val (text, answer) = when (round) {
            1 -> rnd.nextInt(12, 60).let { a -> rnd.nextInt(11, 40).let { b -> "$a + $b" to a + b } }
            2 -> if (rnd.nextBoolean()) rnd.nextInt(40, 99).let { a -> rnd.nextInt(11, a - 5).let { b -> "$a − $b" to a - b } }
                 else rnd.nextInt(3, 13).let { a -> rnd.nextInt(3, 13).let { b -> "$a × $b" to a * b } }
            else -> rnd.nextInt(3, 10).let { a -> rnd.nextInt(3, 10).let { b -> rnd.nextInt(5, 30).let { c -> "($a × $b) + $c" to a * b + c } } }
        }
        val wrong = linkedSetOf<Int>()
        while (wrong.size < 3) {
            val w = answer + listOf(-10, -2, -1, 1, 2, 10, 5, -5).random(rnd)
            if (w != answer && w >= 0) wrong += w
        }
        val options = (wrong.map { it.toString() } + answer.toString()).shuffled(rnd)
        return GameQuestion("حاصل این عبارت چند می‌شود؟", options, options.indexOf(answer.toString()), focus = text)
    }

    private companion object {
        val RIDDLES = listOf(
            "آن چیست که هرچه از آن بیشتر برداری، بزرگ‌تر می‌شود؟" to "چاله",
            "آن چیست که پا ندارد ولی راه می‌رود؟" to "ساعت",
            "آن چیست که دندان دارد ولی گاز نمی‌گیرد؟" to "شانه",
            "آن چیست که هرچه بیشتر خشک می‌کند، خودش خیس‌تر می‌شود؟" to "حوله",
            "آن چیست که چشم دارد ولی نمی‌بیند؟" to "سوزن",
            "آن چیست که گردن دارد ولی سر ندارد؟" to "بطری",
            "آن چیست که همیشه می‌آید ولی هرگز نمی‌رسد؟" to "فردا",
        )
        val PROVERBS = listOf(
            "هر که بامش بیش" to "برفش بیشتر",
            "کوه به کوه نمی‌رسد" to "آدم به آدم می‌رسد",
            "دست بالای دست" to "بسیار است",
            "عجله کار" to "شیطان است",
            "با یک گل" to "بهار نمی‌شود",
            "تا تنور داغ است" to "نان را بچسبان",
            "کار از محکم‌کاری" to "عیب نمی‌کند",
            "شنیدن کی بود مانند" to "دیدن",
            "آب در هاون" to "کوبیدن",
        )
        val COLOR_NAMES = listOf(
            "قرمز" to 0xFFE53935L, "آبی" to 0xFF1E88E5L, "سبز" to 0xFF43A047L,
            "زرد" to 0xFFFDD835L, "نارنجی" to 0xFFFB8C00L, "بنفش" to 0xFF8E24AAL,
        )
        val ANSWER_POOL = listOf("چاله", "ساعت", "شانه", "حوله", "سوزن", "بطری", "فردا", "پنجره", "کلید", "آینه", "چراغ", "قفل", "کتاب")
    }
}
