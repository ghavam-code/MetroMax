package ir.metromax.data.guide

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StoriesTest {
    @Test
    fun every_story_is_tied_to_the_station_it_names() {
        val book = Json.decodeFromString(
            StoryBook.serializer(),
            File("src/main/assets/guide/stories.json").readText()
        )
        val names = File("../../data/seed/stations.csv").readLines().drop(1)
            .map { it.split(',') }.associate { it[0].toInt() to it[1] }
        assertEquals(book.stories.size, book.byStation.size)
        for (story in book.stories) assertEquals(story.n, names[story.s])
    }
}
