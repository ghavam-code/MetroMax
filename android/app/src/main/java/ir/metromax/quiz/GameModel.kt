package ir.metromax.quiz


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
    val text: String,
    val options: List<String>,
    val correct: Int,
    val focus: String? = null,
    val focusColor: Long? = null,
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
