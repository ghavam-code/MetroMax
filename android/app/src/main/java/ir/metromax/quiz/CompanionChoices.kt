package ir.metromax.quiz

import kotlin.random.Random

/** Derive one stable choice per participant and phase. A repaint never changes a vote or scores for a passenger. */
internal object CompanionChoices {
    private val arrivalsMs = longArrayOf(1_000, 2_100, 2_900, 3_700, 4_500)
    private const val JITTER_MS = 450L

    fun at(state: GameState, now: Long, room: String): List<Int> {
        val duration = if (state is GameState.Voting) GameRounds.VOTE_MS else GameRounds.ANSWER_MS
        val options = when (state) {
            is GameState.Voting -> state.candidates.size
            is GameState.Playing -> state.question.options.size
        }
        if (options == 0) return emptyList()
        val random = Random(state.endsAt xor room.hashCode().toLong())
        val elapsed = now - (state.endsAt - duration)
        return buildList {
            for (delay in arrivalsMs) {
                if (elapsed < delay + random.nextLong(JITTER_MS)) break
                add(random.nextInt(options))
            }
        }
    }
}
