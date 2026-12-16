package ir.metromax.quiz

import kotlin.random.Random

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
    private val companions: () -> Boolean = { false },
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
        if (s is GameState.Voting) s = s.copy(votes = tally(s, now))
        state = s
        return s
    }

    /** The user's vote (the last one counts); false when not voting. */
    fun vote(game: Game): Boolean {
        val s = state as? GameState.Voting ?: return false
        if (game !in s.candidates) return false
        myVote = game
        state = s.copy(myVote = game, votes = s.votes.mapValues { (candidate, count) ->
            count + (if (candidate == game) 1 else 0) - (if (candidate == s.myVote) 1 else 0)
        })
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
            val counts = tally(s, at)
            val top = counts.values.maxOrNull() ?: 0
            val winners = s.candidates.filter { counts[it] == top }
            when {
                top > 0 && winners.size == 1 -> {
                    myVote = null; cycle++; round(winners.single(), 1, at, score = 0)
                }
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
        if (pool.size <= choices) pool else pool.shuffled(
            Random(
                roomId().hashCode().toLong() * 31 + cycle
            )
        ).take(choices)

    private fun voting(candidates: List<Game>, at: Long, revote: Boolean): GameState {
        myVote = null
        return GameState.Voting(
            candidates,
            at + GameRounds.VOTE_MS,
            emptyMap(),
            null,
            revote
        )
    }

    /** Keep local participants out of passenger answers, rankings and the sync queue. */
    internal fun picks(state: GameState, now: Long): List<Int> =
        if (companions()) CompanionChoices.at(state, now, roomId()) else emptyList()

    private fun tally(state: GameState.Voting, now: Long): Map<Game, Int> {
        val extra = others()
        val participants = picks(state, now)
        return state.candidates.associateWith { game ->
            (extra[game] ?: 0) + participants.count { state.candidates[it] == game } +
                (if (myVote == game) 1 else 0)
        }
    }

    /** Null when the factory has no question (no data): the room just votes again. */
    private fun round(game: Game, round: Int, at: Long, score: Int): GameState? {
        val seed = roomId().hashCode().toLong() * 1_000_003 + cycle * 10 + round
        val q = factory.question(game, roomId(), seed, round) ?: return null
        val end = at + GameRounds.ANSWER_MS
        return GameState.Playing(game, round, q, end, end + GameRounds.REVEAL_MS, null, score)
    }
}
