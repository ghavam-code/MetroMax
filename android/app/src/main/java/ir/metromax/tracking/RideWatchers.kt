package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.engine.TransferGuide
import ir.metromax.model.MetroNetwork
import ir.metromax.sensors.WalkReading

/*
 * The tracking service's judgements, one small class each, free of Android so they can be
 * unit-tested. The service feeds them every scan or arrival and acts on what they return
 * (log, notify, stop); none of them logs or notifies by itself.
 */

/**
 * A station where the radio never went steady and the hop on was short was run through
 * (trains skip stations to catch up a delay: Abdol Abad and Shahrak-e Shariati, Nov 2026,
 * 65-80 s to the next station and no steady signal, against a steady stretch at every real
 * stop). Judged when the next station is reached.
 */
class PassDetector(private val maxHopS: Int = PASS_MAX_S) {
    data class Passed(val stationId: Int, val tookS: Int)

    /** Last arrival (station, time). */
    private var last: Pair<Int, Long>? = null

    /** The last arrival came from a previous station (false: where the session started). */
    private var lastRode = false

    /**
     * An arrival at [stationId]; [previousStopped] says whether the radio went steady at the
     * station before, [previousStationId] is the engine's idea of it. The run-through station,
     * if the one before was one.
     */
    fun onArrival(
        stationId: Int,
        previousStopped: Boolean?,
        previousStationId: Int?,
        now: Long
    ): Passed? {
        val prior = last
        val rodeIntoPrevious = lastRode
        last = stationId to now
        lastRode = prior != null
        // Where tracking started the train may already have been leaving: no verdict there
        // (17 Shahrivar, Nov 2026, flagged "passed" 45 s after starting on the platform).
        if (!rodeIntoPrevious) return null
        val (prev, at) = prior ?: return null
        if (prev != previousStationId || prev == stationId) return null
        val tookS = ((now - at) / 1000).toInt()
        return if (previousStopped == false && tookS < maxHopS) Passed(prev, tookS) else null
    }

    fun reset() {
        last = null; lastRode = false
    }

    companion object {
        const val PASS_MAX_S = 120
    }
}

/**
 * The ride is over when no known metro cell has been heard for [limitMs] (the user left the
 * metro; Azadegan, Nov 2026: tracking ran on at home).
 */
class LeftMetroWatchdog(val limitMs: Long = LEFT_METRO_MS) {
    /** Since when no known metro cell has been heard (0 = one is heard now). */
    private var since = 0L

    /** True once the metro has been silent for the limit. */
    fun onScan(knownServing: Int, now: Long): Boolean {
        if (knownServing > 0) {
            since = 0L; return false
        }
        if (since == 0L) since = now
        return now - since >= limitMs
    }

    /** How long no known metro cell has been heard (0 while one is). */
    fun silentMs(now: Long): Long = if (since == 0L) 0L else now - since

    fun reset() {
        since = 0L
    }

    companion object {
        const val LEFT_METRO_MS = 20 * 60_000L
    }
}

/**
 * Scans less often once the metro has been silent for a few minutes (at home, in the
 * street): the modem is asked for fresh cells every [idleIntervalMs] instead of every few
 * seconds. The first known metro cell brings the normal interval back at once.
 */
class ScanPacer(
    private val idleAfterMs: Long = IDLE_AFTER_MS,
    private val idleIntervalMs: Long = IDLE_INTERVAL_MS,
) {
    fun intervalMs(baseMs: Long, silentMs: Long): Long =
        if (silentMs >= idleAfterMs) maxOf(baseMs, idleIntervalMs) else baseMs

    companion object {
        const val IDLE_AFTER_MS = 3 * 60_000L
        const val IDLE_INTERVAL_MS = 7_000L
    }
}

/**
 * Walking at a station: when it starts and stops (for the log), and on a trip whether the
 * user got off where they should not (Ahang, Nov 2026: got off one stop early after the
 * pre-alarm). Warns once per station.
 */
class WalkWatcher(private val walkMs: Long = GOT_OFF_WALK_MS) {
    data class Verdict(
        /** Walking started (true) or stopped (false) with this scan; null when unchanged. */
        val walkingChanged: Boolean?,
        /** Got off early at this station (warn now). */
        val gotOffEarlyAt: Int?,
    )

    private var walking = false
    private var warnedAt: Int? = null

    fun onScan(
        estimate: Estimate,
        steps: WalkReading,
        network: MetroNetwork?,
        nowElapsed: Long
    ): Verdict {
        val changed = if (steps.walking != walking) steps.walking.also { walking = it } else null
        return Verdict(changed, gotOffEarly(estimate, steps, network, nowElapsed))
    }

    private fun gotOffEarly(
        estimate: Estimate,
        steps: WalkReading,
        network: MetroNetwork?,
        nowElapsed: Long
    ): Int? {
        network ?: return null
        val trip = estimate.trip ?: return null
        val here = estimate.stationId ?: return null
        if (!steps.walking || nowElapsed - steps.sinceElapsed < walkMs) return null
        // Only off a train that stopped here, mid-trip: not at the origin, the transfer or the destination.
        if (!estimate.stoppedHere || estimate.previousStationId == null || warnedAt == here) return null
        if (here == trip.trip.destinationId || here == TransferGuide.next(
                network,
                trip.plan
            )?.stationId
        ) return null
        warnedAt = here
        return here
    }

    fun reset() {
        walking = false; warnedAt = null
    }

    companion object {
        const val GOT_OFF_WALK_MS = 12_000L
    }
}

/**
 * The loop runs every few seconds; a much longer gap means Android froze the app (typical
 * of OEM battery managers with the screen off).
 */
class StallWatch(private val minLimitMs: Long = STALL_MIN_MS) {
    data class Stall(val gapMs: Long, val firstInSession: Boolean)

    private var lastAt = 0L
    private var warned = false

    /** A scan starts at [nowElapsed]; a stall when the gap since the last one is over the limit. */
    fun onScan(nowElapsed: Long, scanIntervalMs: Long): Stall? {
        val gap = if (lastAt == 0L) 0L else nowElapsed - lastAt
        lastAt = nowElapsed
        if (gap <= maxOf(minLimitMs, scanIntervalMs * 5)) return null
        val first = !warned
        warned = true
        return Stall(gap, first)
    }

    companion object {
        const val STALL_MIN_MS = 20_000L
    }
}

/** Lets a notification through only when what it shows changed (each re-post wakes the system UI). */
class ChangeGate<K> {
    private var last: K? = null
    private var any = false

    fun changed(key: K): Boolean {
        if (any && key == last) return false
        last = key
        any = true
        return true
    }

    fun reset() {
        last = null; any = false
    }
}
