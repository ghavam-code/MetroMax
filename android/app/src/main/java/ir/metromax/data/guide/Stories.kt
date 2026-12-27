package ir.metromax.data.guide

import ir.metromax.data.reference.ReferenceAssets

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * What is told about a station, taken from the metro's "تهران‌گردی با مترو" posters (the owner's workbook,
 * sheet «تصاویر گردشگری»), in assets/guide/stories.json. Written by hand: a station without a poster has none.
 */

/** [s] station id, [n] its name (checked by a test), [where] the surroundings, [story] their history. */
@Serializable
data class StationStory(
    val s: Int,
    val n: String,
    val where: String,
    val story: String = "",
    val nEn: String = "",
    val whereEn: String = "",
    val storyEn: String = "",
)

@Serializable
data class StoryBook(val source: GuideSource, val stories: List<StationStory>) {
    val byStation: Map<Int, StationStory> by lazy { stories.associateBy { it.s } }
}

class StoryRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var cached: StoryBook? = null

    suspend fun get(): StoryBook = lock.withLock {
        cached ?: withContext(Dispatchers.IO) {
            ReferenceAssets.open(context, "guide/stories.json").bufferedReader()
                .use { json.decodeFromString(StoryBook.serializer(), it.readText()) }
        }.also { cached = it }
    }
}
