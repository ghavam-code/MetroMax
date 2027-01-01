package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompetitionBoardTest {
    @Test fun allHundredPlacesReachTheBoardInOrder() {
        val entries = (1..CompetitionBoard.LIMIT).joinToString(",") { """{"place":$it,"points":0}""" }
        assertEquals((1..100).toList(), CompetitionBoard.parse("[$entries]").map { it.place })
    }

    @Test
    fun entries_parse_from_wrapper() {
        val rows = CompetitionBoard.parse(
            """{"entries":[{"place":1,"name":"علی","avatar_id":3,"points":1200,"rank":12,"me":false},
                {"place":2,"name":"","avatar_id":1,"points":100,"rank":2,"me":true}]}"""
        )
        assertEquals(2, rows.size)
        assertEquals(1, rows[0].place)
        assertEquals("علی", rows[0].name)
        assertTrue(rows[1].me)
        assertEquals(100, rows[1].points)
    }

    @Test
    fun bare_array_is_accepted() {
        val rows = CompetitionBoard.parse("""[{"place":1,"name":"ب","avatar_id":1,"points":10,"rank":1,"me":false}]""")
        assertEquals(1, rows.size)
    }
}
