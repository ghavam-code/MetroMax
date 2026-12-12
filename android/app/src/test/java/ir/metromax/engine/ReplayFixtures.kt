package ir.metromax.engine

import ir.metromax.data.journal.ExportDoc
import ir.metromax.data.journal.ExportScan
import ir.metromax.data.journal.ExportSession
import ir.metromax.model.CellObservation
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import kotlinx.serialization.json.Json
import java.io.File

/** What the replay-style tests share: finding exported rides on disk and turning their scans back into radio snapshots. */
internal object ReplayFixtures {
    private val json = Json { ignoreUnknownKeys = true }

    /** The simulated rides (`python -m metro_tools simulate`), sorted by name; empty when none were made. */
    fun simulatedRides(repo: File): List<File> =
        File(repo, "data/simulated").listFiles { f -> f.name.endsWith(".json") }
            ?.sortedBy { it.name }.orEmpty()

    fun sessionsOf(file: File): List<ExportSession> =
        json.decodeFromString(ExportDoc.serializer(), file.readText()).sessions

    /** One scan as the engine receives it; [timeMillis] lets a short ride be played again later in time. */
    fun snapshot(scan: ExportScan, timeMillis: Long = scan.t) =
        RadioSnapshot(timeMillis, emptyList(), scan.cells.mapNotNull { c ->
            val rat = Rat.entries.firstOrNull { it.name == c.rat } ?: return@mapNotNull null
            CellObservation(
                c.slot,
                c.mcc,
                c.mnc,
                rat,
                c.reg,
                c.area,
                c.cid,
                c.pci,
                c.arfcn,
                c.rsrp,
                c.rsrq
            )
        })
}
