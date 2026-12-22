package ir.metromax

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps the product core free of Android types and of this project's platform adapters.
 *
 * The scan is textual: comments and literal string text are dropped, then imports, aliases and
 * names in code are checked. Template expressions stay, because they are real code. It does not
 * compile the files, so a name built by reflection would be missed. Only direct names are seen.
 * [java] APIs stay allowed. See docs/ARCHITECTURE_MODULARITY.md.
 */
class ArchitectureBoundaryTest {
    @Test
    fun independentSourcesStayFreeOfAndroidAndUi() {
        val repo = repoRoot()
        val files = independentFiles(repo)
        assertTrue("No independent Kotlin sources found under $repo", files.isNotEmpty())
        val hits = files.flatMap { file -> violationsOf(relative(repo, file), file.readText()) }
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
        assertTrue(violationsOf("fixture.kt", source).isEmpty())
    }

    @Test
    fun allowedIndependentFixturesPass() {
        ALLOWED.forEach { (name, source) ->
            val hits = violationsOf(name, source)
            assertTrue("$name should pass:\n${hits.joinToString("\n")}", hits.isEmpty())
        }
    }

    @Test
    fun forbiddenFixturesAreReported() {
        FORBIDDEN.forEach { (name, source) ->
            val hits = violationsOf(name, source)
            assertTrue("$name should fail", hits.isNotEmpty())
        }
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

        /**
         * Direct names only. Mixed folders such as sensors/ and planner/ are not banned as a whole:
         * WalkReading and PlaceLinks stay usable; their adapters do not.
         * androidx.* is banned on purpose for this scanned set; none of these files use AndroidX today.
         */
        internal val RULES = listOf(
            Rule(Regex("""\bandroid\."""), "Android package"),
            Rule(Regex("""\bandroidx\."""), "AndroidX package"),
            Rule(Regex("""\bir\.metromax\.ui\b"""), "UI package"),
            Rule(Regex("""\bTrackingService\b"""), "TrackingService"),
            Rule(Regex("""\bR\.string\b"""), "Android string resource"),
            Rule(Regex("""\bir\.metromax\.R\b"""), "Android resources"),
            Rule(Regex("""\bandroidx\.room\b"""), "Room"),
            Rule(Regex("""\bimport\s+\S*Dao\b"""), "Room DAO"),
            Rule(Regex("""\bPlaceLinkResolve\b"""), "network adapter"),
            Rule(Regex("""\bFavouriteTripStore\b"""), "trip store adapter"),
            Rule(Regex("""\bCellScanner\b"""), "cell adapter"),
            Rule(Regex("""\bGpsTracker\b"""), "GPS adapter"),
            Rule(Regex("""\bDestinationAlarm\b"""), "alarm adapter"),
            Rule(Regex("""\bLiveNotification\b"""), "notification adapter"),
            Rule(Regex("""\bOverlayBanner\b"""), "overlay adapter"),
            Rule(Regex("""\bJournalDatabase\b"""), "journal storage"),
            Rule(Regex("""\bHistoryDatabase\b"""), "history storage"),
            Rule(Regex("""\bReferenceDatabase\b"""), "reference storage"),
            Rule(Regex("""\bEncryptedDatabases\b"""), "encrypted storage"),
        )

        private val ALLOWED = listOf(
            "plain.kt" to "package demo\nclass Sample\n",
            "math.kt" to "package demo\nimport kotlin.math.abs\nfun n(x: Int) = abs(x)\n",
            "queue.kt" to "package demo\nimport java.util.PriorityQueue\nval q = PriorityQueue<Int>()\n",
            "time.kt" to "package demo\nimport java.time.Instant\nval t = Instant.EPOCH\n",
            "line-comment.kt" to "package demo\n// android.content.Context\nclass Sample\n",
            "kdoc.kt" to "package demo\n/** Uses android.content.Context later. */\nclass Sample\n",
            "nested-comment.kt" to "package demo\n/* outer /* android.location.Location */ still */\nclass Sample\n",
            "string.kt" to "package demo\nval help = \"android.content.Context\"\n",
            "escaped.kt" to "package demo\nval help = \"say \\\"android.content.Context\\\"\"\n",
            "raw.kt" to "package demo\nval help = \"\"\"android.content.Context\"\"\"\n",
            "char.kt" to "package demo\nval c = 'a'\n",
            "walk.kt" to "package ir.metromax.sensors\ndata class WalkReading(val walking: Boolean)\n",
            "gps.kt" to "package ir.metromax.model\ndata class GpsFix(val lat: Double, val lon: Double)\n",
        )

        private val FORBIDDEN = listOf(
            "import-context.kt" to "package demo\nimport android.content.Context\n",
            "import-location.kt" to "package demo\nimport android.location.Location\n",
            "import-telephony.kt" to "package demo\nimport android.telephony.TelephonyManager\n",
            "alias.kt" to "package demo\nimport android.content.Context as MyContext\n",
            "fqn.kt" to "package demo\nfun f(c: android.content.Context) = c\n",
            "compose.kt" to "package demo\nimport androidx.compose.runtime.Composable\n",
            "ui.kt" to "package demo\nimport ir.metromax.ui.AppMenu\n",
            "service.kt" to "package demo\nimport ir.metromax.tracking.TrackingService\n",
            "dao.kt" to "package demo\nimport ir.metromax.data.journal.JournalDao\n",
            "engine-resolve.kt" to "package ir.metromax.engine\nimport ir.metromax.planner.PlaceLinkResolve\n",
            "placelinks-resolve.kt" to "package ir.metromax.planner\nfun f() = PlaceLinkResolve.resolve(\"x\")\n",
            "direct-adapter.kt" to "package ir.metromax.engine\nfun f() = CellScanner\n",
            "template.kt" to "package demo\nval t = \"\${android.content.Context::class}\"\n",
        )
    }
}

internal data class Rule(val pattern: Regex, val reason: String)

/** Reports every rule broken by [source] after comments and literal text are removed. */
internal fun violationsOf(relative: String, source: String): List<String> {
    val code = codeForScan(source)
    return ArchitectureBoundaryTest.RULES.mapNotNull { rule ->
        val match = rule.pattern.find(code) ?: return@mapNotNull null
        "$relative: ${rule.reason}: ${match.value.trim()}"
    }
}

/** Drops comments and literal text; keeps Kotlin code, including expressions inside string templates. */
internal fun codeForScan(source: String): String {
    val out = StringBuilder(source.length)
    scanRegion(source, 0, out, untilBrace = false)
    return out.toString()
}

/**
 * Walks [source] from [start]. When [untilBrace] is true, stops after the `}` that closes a `${`.
 * Returns the index after the scanned region.
 */
private fun scanRegion(source: String, start: Int, out: StringBuilder, untilBrace: Boolean): Int {
    var i = start
    var brace = 0
    while (i < source.length) {
        val c = source[i]
        val next = source.getOrNull(i + 1)
        when {
            untilBrace && c == '}' && brace == 0 -> return i + 1
            c == '/' && next == '/' -> {
                i += 2
                while (i < source.length && source[i] != '\n') i++
            }
            c == '/' && next == '*' -> i = skipBlockComment(source, i + 2, out)
            c == '"' && next == '"' && source.getOrNull(i + 2) == '"' ->
                i = scanString(source, i + 3, out, raw = true)
            c == '"' -> i = scanString(source, i + 1, out, raw = false)
            c == '\'' -> i = skipChar(source, i + 1)
            else -> {
                if (c == '{') brace++
                if (c == '}') brace--
                out.append(c)
                i++
            }
        }
    }
    return i
}

/** Nested `/* */` is Kotlin, so the skip counts depth instead of stopping at the first close. */
private fun skipBlockComment(source: String, start: Int, out: StringBuilder): Int {
    var i = start
    var depth = 1
    while (i < source.length && depth > 0) {
        when {
            source[i] == '/' && source.getOrNull(i + 1) == '*' -> {
                depth++
                i += 2
            }
            source[i] == '*' && source.getOrNull(i + 1) == '/' -> {
                depth--
                i += 2
            }
            else -> {
                if (source[i] == '\n') out.append('\n')
                i++
            }
        }
    }
    return i
}

/** Literal text is dropped; `$name` and `${...}` stay because they are code. */
private fun scanString(source: String, start: Int, out: StringBuilder, raw: Boolean): Int {
    var i = start
    while (i < source.length) {
        if (raw && source[i] == '"' && source.getOrNull(i + 1) == '"' && source.getOrNull(i + 2) == '"') {
            return i + 3
        }
        if (!raw && source[i] == '\\' && i + 1 < source.length) {
            i += 2
            continue
        }
        if (!raw && source[i] == '"') return i + 1
        if (source[i] == '$') {
            i = scanTemplate(source, i, out)
            continue
        }
        i++
    }
    return i
}

private fun scanTemplate(source: String, start: Int, out: StringBuilder): Int {
    val next = source.getOrNull(start + 1) ?: return start + 1
    if (next == '{') {
        out.append(' ')
        return scanRegion(source, start + 2, out, untilBrace = true)
    }
    if (next.isLetter() || next == '_') {
        var i = start + 1
        while (i < source.length && (source[i].isLetterOrDigit() || source[i] == '_')) i++
        out.append(source.substring(start + 1, i))
        out.append(' ')
        return i
    }
    return start + 1
}

private fun skipChar(source: String, start: Int): Int {
    var i = start
    if (i < source.length && source[i] == '\\') i += 2 else i++
    if (i < source.length && source[i] == '\'') i++
    return i
}
