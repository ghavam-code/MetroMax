package ir.metromax.quiz

import ir.metromax.model.MetroNetwork
import kotlin.random.Random
import ir.metromax.data.settings.shown

/**
 * The questions of the three games, from a seed (same room and cycle: same questions on every
 * phone, no server needed). Right answers are always right: they come from the app's own
 * data, from letters of a station's own name, or from the arithmetic itself.
 */
class DefaultGameFactory(private val network: MetroNetwork, private val quiz: QuizMaker) :
    GameFactory {
    private val english
        get() = ir.metromax.data.settings.AppLocale.current == ir.metromax.model.AppLanguage.ENGLISH
    override fun question(game: Game, roomId: String, seed: Long, round: Int): GameQuestion? =
        when (game) {
            Game.QUESTIONS -> quiz.question(roomId, seed)
                ?.let { GameQuestion(it.text, it.options, it.correct) }

            Game.WORDS -> words(Random(seed))
            Game.MATH -> math(Random(seed), round)
            Game.PROVERBS -> proverb(Random(seed))
            Game.PATTERNS -> pattern(Random(seed), round)
            Game.COLORS -> colors(Random(seed))
            Game.TRUE_FALSE -> trueFalse(Random(seed))
        }

    // ---- complete the proverb

    private fun proverb(rnd: Random): GameQuestion {
        val proverbs = if (english) PROVERBS_EN else PROVERBS
        val (start, end) = proverbs.random(rnd)
        val options =
            (proverbs.map { it.second }.filter { it != end }.shuffled(rnd).take(3) + end).shuffled(
                rnd
            )
        return GameQuestion(
            if (english) "Complete the proverb" else "ضرب‌المثل را کامل کنید",
            options,
            options.indexOf(end),
            focus = "$start …"
        )
    }

    // ---- the next number of a pattern

    private fun pattern(rnd: Random, round: Int): GameQuestion {
        val seq: List<Int> = when (round) {
            1 -> rnd.nextInt(1, 20)
                .let { a -> rnd.nextInt(2, 10).let { d -> List(5) { a + d * it } } }

            2 -> if (rnd.nextBoolean()) rnd.nextInt(1, 5).let { a ->
                rnd.nextInt(2, 4)
                    .let { m -> List(5) { i -> a * Math.pow(m.toDouble(), i.toDouble()).toInt() } }
            }
            else rnd.nextInt(1, 7).let { a -> List(5) { (a + it) * (a + it) } }

            else -> rnd.nextInt(1, 5)
                .let { a -> rnd.nextInt(1, 5).let { b -> fibonacciLike(a, b) } }
        }
        val answer = seq.last()
        val wrong = linkedSetOf<Int>()
        while (wrong.size < 3) {
            val w = answer + listOf(-4, -3, -2, -1, 1, 2, 3, 4, 6, -6).random(rnd)
            if (w != answer && w > 0) wrong += w
        }
        val options = (wrong.map { it.toString() } + answer.toString()).shuffled(rnd)
        return GameQuestion(
            if (english) "What is the next number in the pattern?" else "عدد بعدی الگو کدام است؟",
            options, options.indexOf(answer.toString()),
            focus = seq.dropLast(1).joinToString(if (english) "  ,  " else "  ،  ") +
                if (english) "  ,  ?" else "  ،  ؟"
        )
    }

    private fun fibonacciLike(a: Int, b: Int): List<Int> =
        generateSequence(a to b) { (x, y) -> y to x + y }.map { it.first }.take(5).toList()

    // ---- the colour of the ink, not the word (reflexes)

    private fun colors(rnd: Random): GameQuestion {
        val colors = if (english) COLOR_NAMES_EN else COLOR_NAMES
        val ink = colors.random(rnd)
        val word = colors.filter { it.first != ink.first }.random(rnd)
        val options = (colors.map { it.first }.filter { it != ink.first }.shuffled(rnd)
            .take(3) + ink.first).shuffled(rnd)
        return GameQuestion(
            if (english) "Choose the ink colour, not the meaning of the word"
            else "رنگ نوشته را انتخاب کنید، نه معنی کلمه را",
            options, options.indexOf(ink.first),
            focus = word.first, focusColor = ink.second
        )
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
            if (english) "Station \"${network.stationById[station]?.shown() ?: return null}\" is on ${line.shown()}."
            else "ایستگاه «${network.stationById[station]?.shown() ?: return null}» روی ${line.shown()} است."
        } else {
            val ends =
                network.routesOfLine(line.id).mapNotNull { it.stationIds.lastOrNull() }.distinct()
            val station = (if (truth) ends else others).randomOrNull(rnd) ?: return null
            if (english) "\"${network.stationById[station]?.shown() ?: return null}\" is a terminus of ${line.shown()}."
            else "«${network.stationById[station]?.shown() ?: return null}» یکی از پایانه‌های ${line.shown()} است."
        }
        val options = if (english) listOf("True", "False") else listOf("درست", "غلط")
        return GameQuestion(text, options, if (truth) 0 else 1)
    }

    // ---- word guess: scrambled letters of a station, or a riddle

    private fun words(rnd: Random): GameQuestion? =
        if (rnd.nextBoolean()) scrambled(rnd) ?: riddle(rnd) else riddle(rnd)

    private fun scrambled(rnd: Random): GameQuestion? {
        // A station whose name is one word of 4-9 letters: long enough to be a puzzle, short enough to be solved.
        val named = network.lines.flatMap { line ->
            network.routesOfLine(line.id).flatMap { it.stationIds }.distinct().mapNotNull { id ->
                network.stationById[id]?.shown()?.takeIf { n -> n.none { it.isWhitespace() } && n.length in 4..9 }
                    ?.let { line to it }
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
            if (english) "Scrambled letters of a station on ${line.shown()}"
            else "حروف به‌هم‌ریخته‌ی نام یکی از ایستگاه‌های ${line.shown()}",
            options,
            options.indexOf(name),
            focus = shuffled.joinToString("  "),
        )
    }

    private fun riddle(rnd: Random): GameQuestion? {
        val (text, answer) = (if (english) RIDDLES_EN else RIDDLES).random(rnd)
        val pool = if (english) ANSWER_POOL_EN else ANSWER_POOL
        val options =
            (pool.filter { it != answer }.shuffled(rnd).take(3) + answer).shuffled(rnd)
        return GameQuestion(text, options, options.indexOf(answer))
    }

    // ---- arithmetic: grows harder with the round

    private fun math(rnd: Random, round: Int): GameQuestion {
        val (text, answer) = when (round) {
            1 -> rnd.nextInt(12, 60)
                .let { a -> rnd.nextInt(11, 40).let { b -> "$a + $b" to a + b } }

            2 -> if (rnd.nextBoolean()) rnd.nextInt(40, 99)
                .let { a -> rnd.nextInt(11, a - 5).let { b -> "$a − $b" to a - b } }
            else rnd.nextInt(3, 13).let { a -> rnd.nextInt(3, 13).let { b -> "$a × $b" to a * b } }

            else -> rnd.nextInt(3, 10).let { a ->
                rnd.nextInt(3, 10)
                    .let { b -> rnd.nextInt(5, 30).let { c -> "($a × $b) + $c" to a * b + c } }
            }
        }
        val wrong = linkedSetOf<Int>()
        while (wrong.size < 3) {
            val w = answer + listOf(-10, -2, -1, 1, 2, 10, 5, -5).random(rnd)
            if (w != answer && w >= 0) wrong += w
        }
        val options = (wrong.map { it.toString() } + answer.toString()).shuffled(rnd)
        return GameQuestion(
            if (english) "What is the result of this expression?" else "حاصل این عبارت چند می‌شود؟",
            options,
            options.indexOf(answer.toString()),
            focus = text
        )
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
        val COLOR_NAMES_EN = listOf(
            "Red" to 0xFFE53935L, "Blue" to 0xFF1E88E5L, "Green" to 0xFF43A047L,
            "Yellow" to 0xFFFDD835L, "Orange" to 0xFFFB8C00L, "Purple" to 0xFF8E24AAL,
        )
        val ANSWER_POOL = listOf(
            "چاله",
            "ساعت",
            "شانه",
            "حوله",
            "سوزن",
            "بطری",
            "فردا",
            "پنجره",
            "کلید",
            "آینه",
            "چراغ",
            "قفل",
            "کتاب"
        )
        val RIDDLES_EN = listOf(
            "What gets bigger the more you take from it?" to "Hole",
            "What has no feet but still walks?" to "Clock",
            "What has teeth but cannot bite?" to "Comb",
            "What gets wetter the more it dries?" to "Towel",
            "What has an eye but cannot see?" to "Needle",
            "What has a neck but no head?" to "Bottle",
            "What always comes but never arrives?" to "Tomorrow",
        )
        val PROVERBS_EN = listOf(
            "The early bird" to "catches the worm",
            "Better late" to "than never",
            "Actions speak" to "louder than words",
            "Practice makes" to "perfect",
            "A stitch in time" to "saves nine",
            "Every cloud" to "has a silver lining",
            "Two heads" to "are better than one",
            "Look before" to "you leap",
            "Honesty is" to "the best policy",
        )
        val ANSWER_POOL_EN = listOf(
            "Hole",
            "Clock",
            "Comb",
            "Towel",
            "Needle",
            "Bottle",
            "Tomorrow",
            "Window",
            "Key",
            "Mirror",
            "Lamp",
            "Lock",
            "Book"
        )
    }
}
