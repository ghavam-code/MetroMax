package ir.metromax.tracking

import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.tracking.alarm.AlarmSession
import ir.metromax.tracking.alarm.AlarmSession.Arrival
import ir.metromax.tracking.alarm.AlarmSession.Outcome
import ir.metromax.tracking.alarm.AlarmSpecs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/proposals/alarm-scenarios.md, parts A (the alarm), B and C: what the one alarm module does. */
class AlarmScenarioTest {
    // Station ids of the 11 Nov 2026 ride: line 3 to Mahdiyeh (94), change to line 7 towards Ketab (Helal Ahmar 136 ...).
    private val mahdiyeh = 94
    private val helalAhmar = 136
    private val beryanak = 135
    private val mohammadiyeh = 68
    private val molavi = 67

    private fun destination(quiz: Boolean = false) =
        AlarmSpecs.destination(helalAhmar, quiz, "t", "x")

    private fun transfer() = AlarmSpecs.transfer(
        mahdiyeh,
        beryanak,
        setOf(mahdiyeh, helalAhmar, beryanak),
        quiz = false,
        "t",
        "x"
    )

    private fun wrongWay(at: Int, wayBack: Set<Int>) =
        AlarmSpecs.wrongWay(at, helalAhmar, wayBack, "t", "x")

    // ---- A: the wrong-way alarm

    @Test
    fun a2_the_wrong_way_alarm_always_asks_to_plan_again_and_never_has_the_question() {
        val s = AlarmSession()
        val spec = wrongWay(mohammadiyeh, setOf(mohammadiyeh, mahdiyeh, helalAhmar))
        assertFalse(spec.quiz)
        s.start(spec)
        val ask = s.onStop(tracking = true, hereId = mohammadiyeh) as Outcome.Ask
        assertEquals(AlarmKind.WRONG_WAY, ask.missed.kind)
        assertTrue(ask.missed.passed.isEmpty())
        assertEquals(helalAhmar, ask.missed.destinationId)
        assertEquals(mohammadiyeh, s.rerouteFrom(ask.missed))
    }

    @Test
    fun a2_going_on_the_wrong_way_counts_and_turning_back_stops_it_by_itself() {
        val s = AlarmSession()
        s.start(wrongWay(mohammadiyeh, setOf(mohammadiyeh, mahdiyeh, helalAhmar)))
        assertEquals(Arrival.COUNTED, s.onArrived(molavi, stops = true, ringing = true))
        assertEquals(listOf(molavi), s.passed)
        assertEquals(Arrival.BACK_ON_ROUTE, s.onArrived(mahdiyeh, stops = true, ringing = true))
    }

    @Test
    fun a6_no_means_no_more_wrong_way_alarms_until_the_trip_changes() {
        val s = AlarmSession()
        s.muteWrongWay()
        s.clear()
        assertTrue(s.wrongWayMuted)          // answering an alarm keeps it
        s.reset()
        assertFalse(s.wrongWayMuted)         // a new trip lifts it
    }

    // ---- B: the line change

    @Test
    fun b2_answered_at_the_change_station_nothing_more_happens() {
        val s = AlarmSession()
        s.start(transfer())
        assertEquals(Outcome.Plain(endsTrip = false), s.onStop(tracking = true, hereId = mahdiyeh))
    }

    @Test
    fun b3_unanswered_and_the_right_train_the_alarm_stops_by_itself() {
        val s = AlarmSession()
        s.start(transfer())
        assertEquals(
            Arrival.COUNTED,
            s.onArrived(mahdiyeh, stops = true, ringing = true)
        )   // its own station
        assertEquals(Arrival.BACK_ON_ROUTE, s.onArrived(helalAhmar, stops = true, ringing = true))
    }

    @Test
    fun b4_unanswered_and_the_wrong_train_it_counts_and_then_asks() {
        val s = AlarmSession()
        s.start(transfer())
        assertEquals(Arrival.COUNTED, s.onArrived(mohammadiyeh, stops = true, ringing = true))
        assertEquals(Arrival.COUNTED, s.onArrived(molavi, stops = true, ringing = true))
        val ask = s.onStop(tracking = true, hereId = molavi) as Outcome.Ask
        assertEquals(AlarmKind.TRANSFER, ask.missed.kind)
        assertEquals(listOf(mohammadiyeh, molavi), ask.missed.passed)
        assertEquals(molavi, s.rerouteFrom(ask.missed))
    }

    @Test
    fun b5_the_11_nov_ride_wrong_station_back_to_the_change_then_the_right_one() {
        val s = AlarmSession()
        s.start(transfer())
        assertEquals(Arrival.COUNTED, s.onArrived(mohammadiyeh, stops = true, ringing = true))
        assertEquals(Arrival.COUNTED, s.onArrived(mahdiyeh, stops = true, ringing = true))
        assertEquals(Arrival.BACK_ON_ROUTE, s.onArrived(helalAhmar, stops = true, ringing = true))
    }

    @Test
    fun b6_a_station_run_through_on_the_right_way_counts_as_back_on_route() {
        val s = AlarmSession()
        s.start(transfer())
        assertEquals(Arrival.BACK_ON_ROUTE, s.onArrived(helalAhmar, stops = false, ringing = true))
    }

    // ---- C: the destination

    @Test
    fun c1_answered_at_the_destination_ends_the_trip() {
        val s = AlarmSession()
        s.start(destination())
        assertEquals(Outcome.Plain(endsTrip = true), s.onStop(tracking = true, hereId = helalAhmar))
    }

    @Test
    fun c2_c3_unanswered_it_counts_and_then_asks() {
        val s = AlarmSession()
        s.start(destination(quiz = true))
        assertEquals(
            Arrival.COUNTED,
            s.onArrived(beryanak, stops = true, ringing = true)
        )   // never "back on route"
        assertEquals(
            Arrival.COUNTED,
            s.onArrived(beryanak, stops = true, ringing = true)
        )   // each once
        assertEquals(
            Arrival.COUNTED,
            s.onArrived(134, stops = false, ringing = true)
        )       // ran through: not counted
        val ask = s.onStop(tracking = true, hereId = beryanak) as Outcome.Ask
        assertTrue(ask.missed.atDestination)
        assertEquals(listOf(beryanak), ask.missed.passed)
        assertEquals(beryanak, s.rerouteFrom(ask.missed))
        assertNull(s.rerouteFrom(ask.missed.copy(hereId = helalAhmar)))                      // at the destination itself
    }

    // ---- the rest

    @Test
    fun x1_nothing_counted_without_a_ringing_alarm_and_without_tracking_it_is_plain() {
        val s = AlarmSession()
        assertEquals(Arrival.NOT_RINGING, s.onArrived(beryanak, stops = true, ringing = true))
        s.start(destination())
        assertEquals(Arrival.NOT_RINGING, s.onArrived(beryanak, stops = true, ringing = false))
        s.onArrived(beryanak, stops = true, ringing = true)
        assertEquals(Outcome.Plain(endsTrip = false), s.onStop(tracking = false, hereId = beryanak))
    }

    @Test
    fun x2_a_new_alarm_replaces_the_old_one_and_its_count() {
        val s = AlarmSession()
        s.start(transfer())
        s.onArrived(mohammadiyeh, stops = true, ringing = true)
        s.start(destination())
        assertTrue(s.passed.isEmpty())
        assertEquals(AlarmKind.DESTINATION, s.spec?.kind)
    }

    @Test
    fun x6_after_the_destination_alarm_nothing_is_a_wrong_way_until_a_new_trip() {
        val s = AlarmSession()
        assertFalse(s.destinationRung)
        s.start(destination())
        s.clear()
        assertTrue(s.destinationRung)
        s.reset()
        assertFalse(s.destinationRung)
    }
}
