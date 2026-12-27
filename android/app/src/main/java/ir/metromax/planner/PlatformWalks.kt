package ir.metromax.planner

import java.io.File

/**
 * Reviewed metro–BRT walks. The pairs live in data, not as station ids in this file, so a new
 * owner approval is a CSV row rather than a planner change. Unreviewed nearby stops stay unused.
 */
internal object PlatformWalks {
    data class Transfer(
        val metroId: Int,
        val platformId: Int,
        val lineId: String,
        val direction: String,
        val walkM: Double,
        val walkS: Int,
        val enter: Boolean,
        val exit: Boolean,
        val valid: Boolean,
    )

    @Volatile
    private var rows: List<Transfer> = emptyList()

    @Volatile
    private var loaded = false

    fun install(text: String) {
        rows = parse(text)
        loaded = true
    }

    fun parse(text: String): List<Transfer> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return emptyList()
        val header = lines.first().split(',').map { it.trim() }
        fun idx(name: String) = header.indexOf(name).also { require(it >= 0) { "missing $name" } }
        val metro = idx("metro_id")
        val platform = idx("platform_id")
        val line = idx("line_id")
        val direction = idx("direction")
        val walkM = idx("walk_m")
        val walkS = idx("walk_s")
        val enter = idx("enter")
        val exit = idx("exit")
        val valid = idx("valid")
        return lines.drop(1).mapNotNull { lineText ->
            val cells = splitCsv(lineText)
            if (cells.size <= valid) return@mapNotNull null
            val parsed = runCatching {
                Transfer(
                    metroId = cells[metro].toInt(),
                    platformId = cells[platform].toInt(),
                    lineId = cells[line],
                    direction = cells[direction],
                    walkM = cells[walkM].toDouble(),
                    walkS = cells[walkS].toInt(),
                    enter = cells[enter] == "1",
                    exit = cells[exit] == "1",
                    valid = cells[valid] == "1",
                )
            }.getOrNull() ?: return@mapNotNull null
            parsed.takeIf {
                it.valid && it.walkM >= 0.0 && it.walkS >= 0 && it.metroId > 0 && it.platformId > 0
            }
        }
    }

    fun endpoint(id: Int): Boolean {
        ensure()
        return rows.any { it.metroId == id || it.platformId == id }
    }

    /**
     * Walking is allowed only for a reviewed pair, in a direction the row permits.
     * [exit] = leaving the metro toward the platform (metro → platform).
     * [enter] = leaving the platform toward the metro (platform → metro).
     */
    fun approved(a: Int, b: Int): Boolean {
        ensure()
        return rows.any { row ->
            (row.metroId == a && row.platformId == b && row.exit) ||
                (row.metroId == b && row.platformId == a && row.enter)
        }
    }

    fun walkM(a: Int, b: Int): Double? {
        ensure()
        return rowOf(a, b)?.walkM
    }

    /** Recorded walk seconds when the reviewed row has them; otherwise metres at [walkMps]. */
    fun walkSeconds(a: Int, b: Int, walkMps: Double): Int? {
        ensure()
        val row = rowOf(a, b) ?: return null
        if (row.walkS > 0) return row.walkS
        return (row.walkM / walkMps).toInt()
    }

    private fun rowOf(a: Int, b: Int): Transfer? =
        rows.firstOrNull {
            (it.metroId == a && it.platformId == b) || (it.metroId == b && it.platformId == a)
        }

    fun transfers(): List<Transfer> {
        ensure()
        return rows
    }

    private fun ensure() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val file = diskCandidates().firstOrNull { it.isFile }
            if (file != null) install(file.readText())
            else loaded = true
        }
    }

    private fun diskCandidates(): List<File> {
        val repo = File(System.getProperty("metromax.repo") ?: "../..")
        return listOf(
            File("src/main/assets/database/brt_transfers.csv"),
            File(repo, "android/app/src/main/assets/database/brt_transfers.csv"),
            File(repo, "data/seed/brt/transfers.csv"),
        )
    }

    private fun splitCsv(line: String): List<String> {
        val out = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        for (ch in line) {
            when {
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> {
                    out += cell.toString()
                    cell.clear()
                }
                else -> cell.append(ch)
            }
        }
        out += cell.toString()
        return out
    }
}
