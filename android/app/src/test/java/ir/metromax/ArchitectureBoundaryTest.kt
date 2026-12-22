package ir.metromax

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps the product core free of Android types so a later platform can reuse it.
 *
 * The scan is textual: comments are stripped, then imports, aliases and fully-qualified names
 * are checked. It does not compile the files, so a name built by reflection would be missed.
 * [java] APIs stay allowed. See docs/ARCHITECTURE_MODULARITY.md.
 */
class ArchitectureBoundaryTest {
    @Test
    fun independentSourcesStayFreeOfAndroidAndUi() {
        val repo = repoRoot()
        val files = independentFiles(repo)
        assertTrue("No independent Kotlin sources found under $repo", files.isNotEmpty())
        val hits = files.flatMap { file -> violations(file, repo) }
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun commentStripperIgnoresForbiddenWordsInComments() {
        val source = """
            package demo
            // import android.content.Context
            /* TrackingService and R.string.live */
            /** Uses ir.metromax.ui later. */
            class Sample
        """.trimIndent()
        val stripped = stripComments(source)
        assertTrue(stripped.contains("class Sample"))
        assertTrue(!stripped.contains("android."))
        assertTrue(!stripped.contains("TrackingService"))
        assertTrue(!stripped.contains("R.string"))
        assertTrue(!stripped.contains("ir.metromax.ui"))
    }

    private fun independentFiles(repo: File): List<File> {
        val main = File(repo, MAIN)
        val folders = FOLDERS.map { File(main, it) }
        val extras = EXTRA_FILES.map { File(main, it) }
        val missing = (folders + extras).filter { !it.exists() }
        assertTrue("Missing independent sources:\n" + missing.joinToString("\n") { relative(repo, it) }, missing.isEmpty())
        return folders.flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        } + extras
    }

    private fun violations(file: File, repo: File): List<String> {
        val stripped = stripComments(file.readText())
        val relative = relative(repo, file)
        return RULES.mapNotNull { rule ->
            val match = rule.pattern.find(stripped) ?: return@mapNotNull null
            "$relative: ${rule.reason}: ${match.value.trim()}"
        }
    }

    private fun repoRoot(): File {
        val marked = System.getProperty("metromax.repo")?.let(::File)
        if (marked != null && File(marked, MAIN).isDirectory) return marked
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (true) {
            if (File(dir, MAIN).isDirectory) return dir
            dir = dir.parentFile ?: error("MetroMax repo root not found from ${System.getProperty("user.dir")}")
        }
    }

    private fun relative(repo: File, file: File): String =
        file.relativeTo(repo).invariantSeparatorsPath

    companion object {
        private const val MAIN = "android/app/src/main/java/ir/metromax"

        private val FOLDERS = listOf(
            "engine", "model", "schedule", "games", "history",
            "tracking/alarm", "tracking/contract",
        )

        /** Pure files that sit next to Android adapters. [PlaceLinks] may use java.net.URI. */
        private val EXTRA_FILES = listOf(
            "sensors/WalkSensor.kt",
            "planner/TripPlanner.kt",
            "planner/FavouriteTrips.kt",
            "planner/RouteAlternatives.kt",
            "planner/OfflineRoute.kt",
            "planner/GuidedWay.kt",
            "planner/RoutePreference.kt",
            "planner/TripCityDecision.kt",
            "planner/MetroAvailability.kt",
            "planner/RecentOrigins.kt",
            "planner/PlaceLinks.kt",
            "tracking/SurfaceWatch.kt",
            "tracking/RideWatchers.kt",
            "tracking/RideLegTransitions.kt",
            "tracking/ModeArbiter.kt",
            "tracking/ScanIntervalKeeper.kt",
            "tracking/RunTiming.kt",
            "tracking/PositionWarning.kt",
            "tracking/TrackingScanState.kt",
            "notify/RideNotices.kt",
        )

        private val RULES = listOf(
            Rule(Regex("""\bandroid\."""), "Android package"),
            Rule(Regex("""\bandroidx\."""), "AndroidX package"),
            Rule(Regex("""\bir\.metromax\.ui\b"""), "UI package"),
            Rule(Regex("""\bTrackingService\b"""), "TrackingService"),
            Rule(Regex("""\bR\.string\b"""), "Android string resource"),
            Rule(Regex("""\bir\.metromax\.R\b"""), "Android resources"),
            Rule(Regex("""\bandroidx\.room\b"""), "Room"),
            Rule(Regex("""\bimport\s+\S*Dao\b"""), "Room DAO"),
        )
    }
}

private data class Rule(val pattern: Regex, val reason: String)

/** Drops comments so a mention in KDoc is not treated as a dependency. Strings stay. */
internal fun stripComments(source: String): String {
    val out = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
        val c = source[i]
        val next = source.getOrNull(i + 1)
        when {
            c == '/' && next == '/' -> {
                i += 2
                while (i < source.length && source[i] != '\n') i++
            }
            c == '/' && next == '*' -> {
                i += 2
                while (i < source.length && !(source[i] == '*' && source.getOrNull(i + 1) == '/')) {
                    if (source[i] == '\n') out.append('\n')
                    i++
                }
                i = (i + 2).coerceAtMost(source.length)
            }
            c == '"' && source.getOrNull(i + 1) == '"' && source.getOrNull(i + 2) == '"' -> {
                out.append("\"\"\"")
                i += 3
                while (i < source.length) {
                    if (source[i] == '"' && source.getOrNull(i + 1) == '"' && source.getOrNull(i + 2) == '"') {
                        out.append("\"\"\"")
                        i += 3
                        break
                    }
                    out.append(source[i])
                    i++
                }
            }
            c == '"' || c == '\'' -> {
                val quote = c
                out.append(c)
                i++
                while (i < source.length) {
                    val ch = source[i]
                    out.append(ch)
                    i++
                    if (ch == '\\' && i < source.length) {
                        out.append(source[i])
                        i++
                    } else if (ch == quote) {
                        break
                    }
                }
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}
