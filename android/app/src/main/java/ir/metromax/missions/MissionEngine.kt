package ir.metromax.missions

import ir.metromax.profile.Access
import ir.metromax.profile.AccessPolicy
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.IsoFields

/**
 * The rules of the missions, with no Android in them: an event comes in, the progress of the missions
 * it belongs to goes up (once per event, within the person's role, within the current period), and a
 * finished mission can be claimed for its points once per period.
 */
object MissionEngine {
    private val tehran = ZoneId.of("Asia/Tehran")
    private const val KEEP_EVENTS = 300

    /** The name of the period [now] falls in (a mission starts over when it changes). */
    fun periodKey(period: Period, now: Long): String {
        val date = Instant.ofEpochMilli(now).atZone(tehran).toLocalDate()
        return when (period) {
            Period.DAILY -> date.toString()
            Period.WEEKLY -> "${date.get(IsoFields.WEEK_BASED_YEAR)}-W${date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
            Period.ONCE -> "once"
        }
    }

    private fun current(state: MissionState, def: MissionDef, now: Long): MissionProgress {
        val key = periodKey(def.period, now)
        val p = state.progress[def.id]
        return if (p == null || p.periodKey != key) MissionProgress(periodKey = key) else p
    }

    /** [eventId] identifies the event (a message, a payment): the same one is never counted twice. */
    fun record(
        state: MissionState, kind: MissionKind, eventId: String, level: Access, now: Long,
        defs: List<MissionDef> = Missions.all,
    ): MissionState {
        val tag = "${kind.name}:$eventId"
        if (tag in state.seen) return state
        var progress = state.progress
        for (def in defs) {
            if (def.kind != kind || def.needsServer || !AccessPolicy.allows(
                    level,
                    def.feature
                )
            ) continue
            val p = current(state, def, now)
            if (p.claimed) {
                progress = progress + (def.id to p); continue
            }
            progress = progress + (def.id to p.copy(count = minOf(def.target, p.count + 1)))
        }
        return state.copy(progress = progress, seen = (state.seen + tag).takeLast(KEEP_EVENTS))
    }

    fun view(state: MissionState, def: MissionDef, level: Access, now: Long): MissionView {
        val p = current(state, def, now)
        return MissionView(def, p.count, p.claimed, AccessPolicy.allows(level, def.feature))
    }

    /** The points of a finished mission and the state with it marked claimed; null when it cannot be claimed now. */
    fun claim(
        state: MissionState,
        def: MissionDef,
        level: Access,
        now: Long
    ): Pair<MissionState, Int>? {
        val v = view(state, def, level, now)
        if (!v.claimable) return null
        val p = current(state, def, now)
        return state.copy(progress = state.progress + (def.id to p.copy(claimed = true))) to def.points
    }
}
