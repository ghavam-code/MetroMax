package ir.metromax.data.guide

import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GuideEnglishTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun everyPlaceAndFacilityHasEnglishWithoutPersianLetters() {
        val data = json.decodeFromString(
            GuideData.serializer(),
            File("src/main/assets/guide/attractions.json").readText()
        )
        val persian = Regex("[\\u0600-\\u06FF]")
        assertTrue(data.places.all { it.nEn.isNotBlank() && !persian.containsMatchIn(it.nEn) })
        assertTrue(data.places.filter { it.d.isNotBlank() }.all { it.dEn.isNotBlank() && !persian.containsMatchIn(it.dEn) })
        assertTrue(data.facilities.filter { it.t.isNotBlank() }.all { it.tEn.isNotBlank() && !persian.containsMatchIn(it.tEn) })
    }

    @Test
    fun everyStoryHasEnglishSurroundings() {
        val book = json.decodeFromString(
            StoryBook.serializer(),
            File("src/main/assets/guide/stories.json").readText()
        )
        val persian = Regex("[\\u0600-\\u06FF]")
        assertTrue(book.stories.all { it.nEn.isNotBlank() && it.whereEn.isNotBlank() && !persian.containsMatchIn(it.whereEn) })
        assertTrue(book.stories.filter { it.story.isNotBlank() }.all { it.storyEn.isNotBlank() && !persian.containsMatchIn(it.storyEn) })
    }
}
