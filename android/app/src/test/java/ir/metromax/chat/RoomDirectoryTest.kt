package ir.metromax.chat

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.*
import ir.metromax.schedule.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RoomDirectoryTest {
    @Test fun expiredTrainCannotBeSelectedOrSentButStationRemains() {
        val train = ChatRoom("train:v2:test", ChatRoom.Kind.TRAIN, "line", null, 2, expiresAt = 5000)
        assertTrue(train.available(4999))
        assertFalse(train.available(5000))
        assertFalse(train.available(5001))
        assertFalse(train.copy(expiresAt = null).available(0))
        assertTrue(ChatRoom.station("2026-01-01", 3).available(Long.MAX_VALUE))
    }

    @Test fun onlyFreshInCityPositionsJoinTheClosestStation() {
        val line = Line("test", "1", "A", "A", 0)
        val stops = listOf(Station(1, "A", "A", 35.71, 51.4), Station(2, "B", "B", 35.72, 51.4))
        val catalog = MetroCatalog(MetroNetwork(listOf(line), stops,
            listOf(Route("r", "test", "", "", listOf(1, 2)))))
        val dir = RoomDirectory(catalog, Timetable(emptyList()))
        val fix = GpsFix(1000L, 35.7199, 51.4, 10f)
        assertEquals(2, dir.nearest(fix, 1000L)?.stationId)
        assertNull(dir.nearest(fix, 10000000L))
        assertNull(dir.nearest(fix.copy(lat = 0.0), 1000L))
        assertFalse(dir.contains(ChatRoom.station("2026-01-01", 3)))
    }

    @Test fun stationAndScheduledTrainRoomsUseLiveKeysAndDestination() {
        val line = Line("test", "1", "الف", "A", 0)
        val stations = listOf(1,2).map { Station(it, "نام", "Test", null, null) }
        val route = Route("r", "test", "", "", listOf(1,2))
        val catalog = MetroCatalog(MetroNetwork(listOf(line), stations, listOf(route)))
        val pattern = SchedulePattern(1, "r", "test", "any", listOf(PatternStop(1,0), PatternStop(2,600)),
            intArrayOf(123), intArrayOf(3600))
        val dir = RoomDirectory(catalog, Timetable(listOf(pattern)))
        val day = LocalDate.of(2026, 12, 12)
        val epoch = day.atStartOfDay(TehranClock.zone).toInstant().toEpochMilli()
        assertEquals(2, dir.entries(epoch, false).size)
        assertTrue(dir.entries(epoch, true).isEmpty())
        val train = dir.entries(epoch + 3700000L, true).single()
        assertEquals("train:v2:$day:test:r:1:123", train.room.id)
        assertEquals(ChatRoom.train(epoch + 3700000L, ScheduledTrain(pattern, 0)), train.room)
        assertEquals(2, train.station.id)
        assertTrue(dir.entries(epoch + 4300000L, true).isEmpty())
    }

    @Test fun oppositeDirectionsStaySeparateAcrossMidnightAndExpire() {
        val midnight = LocalDate.of(2027, 1, 2).atStartOfDay(TehranClock.zone).toInstant().toEpochMilli()
        val stations = listOf(1, 2).map { Station(it, "A", "A", null, null) }
        val routes = listOf(Route("f", "l", "", "", listOf(1, 2)), Route("r", "l", "", "", listOf(2, 1)))
        val catalog = MetroCatalog(MetroNetwork(listOf(Line("l", "1", "L", "L", 0)), stations, routes))
        fun pattern(id: Int, route: String, from: Int, to: Int) = SchedulePattern(id, route, "l", "any",
            listOf(PatternStop(from, 0), PatternStop(to, 600)), intArrayOf(102), intArrayOf(86100))
        val timetable = Timetable(listOf(pattern(1, "f", 1, 2), pattern(2, "r", 2, 1)))
        val dir = RoomDirectory(catalog, timetable)
        val before = dir.entries(midnight - 1000, true).map { it.room }
        val after = dir.entries(midnight + 1000, true).map { it.room }
        assertEquals(2, after.map { it.id }.distinct().size)
        assertEquals(setOf(1, 2), after.map { it.destination }.toSet())
        assertEquals(before, after)
        assertTrue(after.all { it.id.startsWith("train:v2:2027-01-01:") })
        val expiry = after.first().expiresAt!!
        assertTrue(after.first().available(expiry - 1))
        assertFalse(after.first().available(expiry))
        assertTrue(dir.entries(expiry, true).isEmpty())
    }

    @Test fun bothLanguagesHaveFiveBotsAndUniqueScripts() {
        for (folder in listOf("values", "values-en")) {
            val xml = java.io.File("src/main/res/$folder/strings_companions.xml").readText()
            fun items(name: String) = Regex("<item>(.+?)</item>").findAll(
                xml.substringAfter("name=\"$name\">").substringBefore("</string-array>")
            ).map { it.groupValues[1] }.toList()
            val names = items("room_bot_names")
            assertEquals(5, names.distinct().size)
            assertTrue(names.none { "ربات" in it || it.contains("bot", ignoreCase = true) })
            val lines = items("chat_companion_lines")
            assertEquals(250, lines.size)
            assertEquals(250, lines.distinct().size)
        }
    }

    @Test fun allFiveVoicesGetFiftyTurnsWithoutRepeatingATopic() {
        val script = ir.metromax.chat.bots.RoomScript
        val order = generateSequence(0, script::next).take(250).toList()
        assertEquals(250, order.toSet().size)
        assertEquals(listOf(50,50,50,50,50), order.groupingBy(script::actor).eachCount().values.toList())
        for (scene in order.chunked(5)) assertEquals((0..4).toList(), scene.map { it % 5 })
        assertEquals("خط 103", ir.metromax.ui.chat.roomQuery("خط ١۰3"))
    }
}
