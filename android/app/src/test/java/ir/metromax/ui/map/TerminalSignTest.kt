package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import ir.metromax.model.SignPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalSignTest {
    private val station = Offset(500f, 500f)
    private val plate = Size(80f, 30f)
    private val east = Offset(1f, 0f)
    private val north = Offset(0f, -1f)

    @Test
    fun at_a_line_end_the_sign_lies_beyond_the_end_along_the_way_out() {
        // Trains leave eastwards: the sign lies west of the station, level, pointing right.
        val s = TerminalSign.place(
            station,
            east,
            beyondEnd = true,
            override = null,
            size = plate,
            gap = 10f
        )
        assertEquals(490f, s.bounds.right, 0.01f)
        assertEquals(0f, s.angleDeg, 0.01f)
        assertTrue(s.right)
        assertFalse(s.bounds.contains(station))
    }

    @Test
    fun a_sign_is_turned_with_the_line_and_its_text_stays_upright() {
        // Leaving northwards (Shahr-e Rey towards Tajrish): turned upright along the line, pointing up.
        val up = TerminalSign.place(
            station,
            north,
            beyondEnd = false,
            override = null,
            size = plate,
            gap = 10f
        )
        assertEquals(-90f, up.angleDeg, 0.01f)
        // Leaving westwards: pointing left, not turned upside down.
        val west = TerminalSign.place(
            station,
            Offset(-1f, 0f),
            beyondEnd = true,
            override = null,
            size = plate,
            gap = 10f
        )
        assertFalse(west.right)
        assertEquals(0f, ((west.angleDeg % 360f) + 360f) % 360f, 0.01f)
    }

    @Test
    fun midway_the_sign_sits_beside_the_line_not_on_it() {
        val s = TerminalSign.place(
            station,
            north,
            beyondEnd = false,
            override = null,
            size = plate,
            gap = 10f
        )
        // Along a north-south line, beside it: entirely east or west of the station.
        assertTrue(s.bounds.left >= station.x + 10f - 0.01f || s.bounds.right <= station.x - 10f + 0.01f)
    }

    @Test
    fun the_owners_placements() {
        val below = TerminalSign.place(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f
        )
        assertTrue(below.bounds.top >= station.y + 10f - 0.01f)
        assertEquals(station.x, below.centre.x, 0.01f)
        // A second sign at the same station stacks under the first.
        val second = TerminalSign.place(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f,
            stack = 1
        )
        assertFalse(below.bounds.overlaps(second.bounds))
        // Left, pointing right towards the station even when the trains leave leftwards.
        val left = TerminalSign.place(
            station,
            Offset(-0.2f, 0.98f),
            beyondEnd = false,
            override = SignPlacement.Mode.LEFT,
            size = plate,
            gap = 10f
        )
        assertTrue(left.bounds.right <= station.x - 10f + 0.01f)
        assertTrue(left.right)
        val nudged = TerminalSign.place(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f,
            nudge = 12f
        )
        assertEquals(below.centre.y + 12f, nudged.centre.y, 0.01f)
    }

    @Test
    fun the_given_place_comes_first_then_level_places_all_around_nearest_first() {
        val all = TerminalSign.candidates(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f
        )
        val own = TerminalSign.place(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f
        )
        assertEquals(own.centre, all.first().centre)
        assertEquals(17, all.size)
        // Every other place is level, off the station, and they come nearest first.
        val around = all.drop(1)
        assertTrue(around.all { it.angleDeg == 0f && !it.bounds.contains(station) })
        val d = around.map { (it.centre - station).getDistance() }
        assertEquals(d.sorted(), d)
        // Some lie left of the station and some above it.
        assertTrue(around.any { it.bounds.right < station.x })
        assertTrue(around.any { it.bounds.bottom < station.y })
    }

    @Test
    fun a_second_sign_below_may_also_stand_beside_the_first() {
        val all = TerminalSign.candidates(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f,
            stack = 1
        )
        val first = TerminalSign.place(
            station,
            east,
            beyondEnd = false,
            override = SignPlacement.Mode.BELOW,
            size = plate,
            gap = 10f
        )
        assertEquals(19, all.size)
        assertTrue(all[0].centre.y > first.centre.y)                       // under the first sign
        assertEquals(first.centre + Offset(-90f, 0f), all[1].centre)       // left of it
        assertEquals(first.centre + Offset(90f, 0f), all[2].centre)        // right of it
        assertFalse(all[1].bounds.overlaps(first.bounds))
    }

    @Test
    fun a_track_under_a_sign_is_seen_and_one_beside_it_is_not() {
        val box = Rect(100f, 100f, 200f, 140f)
        assertTrue(
            TerminalSign.crosses(
                Offset(50f, 120f),
                Offset(250f, 120f),
                box
            )
        )   // straight through
        assertTrue(
            TerminalSign.crosses(
                Offset(150f, 50f),
                Offset(150f, 120f),
                box
            )
        )   // ends inside
        assertTrue(
            TerminalSign.crosses(
                Offset(90f, 90f),
                Offset(210f, 150f),
                box
            )
        )    // diagonal through
        assertFalse(TerminalSign.crosses(Offset(50f, 160f), Offset(250f, 160f), box))  // below it
        assertFalse(TerminalSign.crosses(Offset(50f, 50f), Offset(90f, 200f), box))    // beside it
        assertFalse(
            TerminalSign.crosses(
                Offset(180f, 60f),
                Offset(260f, 120f),
                box
            )
        )  // passes the corner
    }
}
