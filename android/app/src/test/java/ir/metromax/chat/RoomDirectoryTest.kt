package ir.metromax.chat

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.*
import ir.metromax.schedule.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RoomDirectoryTest {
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
        assertEquals(ChatRoom.train(day.toString(), "test", 123), train.room)
        assertEquals(2, train.station.id)
        assertTrue(dir.entries(epoch + 4300000L, true).isEmpty())
    }

    @Test fun bothLanguagesHaveFiveBotsAndUniqueScripts() {
        for (folder in listOf("values", "values-en")) {
            val xml = java.io.File("src/main/res/$folder/strings_companions.xml").readText()
            fun items(name: String) = Regex("<item>(.+?)</item>").findAll(
                xml.substringAfter("name=\"$name\">").substringBefore("</string-array>")
            ).map { it.groupValues[1] }.toList()
            assertEquals(5, items("room_bot_names").distinct().size)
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
