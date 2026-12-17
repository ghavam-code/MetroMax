package ir.metromax.online

import android.content.Context
import ir.metromax.data.history.HistoryRepository
import ir.metromax.data.outbox.OutboxDao
import ir.metromax.data.outbox.OutboxEntity
import ir.metromax.data.outbox.OutboxType
import ir.metromax.history.RideRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * Puts finished rides in the outbox for the server (which works out their points and medals: the phone's count is a
 * preview). Rides kept before this existed are put in once.
 */
class RideOutbox(
    context: Context,
    private val outbox: () -> OutboxDao,
    private val history: HistoryRepository
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun enqueue(rideId: String, owner: Long?) {
        history.record(rideId)?.let {
            outbox().add(
                OutboxEntity(
                    it.id,
                    OutboxType.RIDE,
                    payload(it).toString(),
                    System.currentTimeMillis(), owner = owner
                )
            )
        }
    }

    /** Preserve old history without attributing it to whichever passenger happens to log in. */
    suspend fun backfill() {
        if (prefs.getBoolean(KEY_BACKFILLED, false)) return
        history.records().forEach {
            outbox().add(
                OutboxEntity(
                    it.id,
                    OutboxType.RIDE,
                    payload(it).toString(),
                    System.currentTimeMillis()
                )
            )
        }
        prefs.edit().putBoolean(KEY_BACKFILLED, true).apply()
    }

    companion object {
        private const val PREFS = "ride_outbox"
        private const val KEY_BACKFILLED = "backfilled"

        /** One ride as submit_rides takes it. Cells are never sent: only stations and times. */
        fun payload(r: RideRecord): JsonObject = buildJsonObject {
            put("id", r.id)
            put("started_at", Instant.ofEpochMilli(r.startedAt).toString())
            r.originId?.let { put("origin", it) }
            r.destinationId?.let { put("destination", it) }
            put("reached", r.reached)
            put("by_bus", r.byBus)
            put("visits", buildJsonArray {
                r.visits.forEach { v ->
                    add(buildJsonObject {
                        put("station_id", v.stationId)
                        v.lineId?.let { put("line_id", it) }
                        put("t", Instant.ofEpochMilli(v.t).toString())
                    })
                }
            })
        }
    }
}
