package ir.metromax.online

import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import ir.metromax.BuildConfig
import ir.metromax.MetroApp
import ir.metromax.data.reference.OfflineSet
import ir.metromax.data.reference.ReferenceDatabase
import kotlinx.coroutines.runBlocking

/** Disposable guest only. No account data, app settings or signing overrides in the production package. */
class OfflineProbe : Instrumentation() {
    private lateinit var phase: String
    private var expected = 0L

    override fun onCreate(arguments: Bundle) {
        phase = requireNotNull(arguments.getString("phase"))
        expected = requireNotNull(arguments.getString("generation")).toLong()
        start()
    }

    /** Exercise real TLS activation, then verify Room, guide and BRT using only the installed files. */
    override fun onStart() {
        val result = Bundle()
        val app = targetContext
        try {
            check(!BuildConfig.DEBUG && app.packageName == "ir.metromax.offlineqa")
            check(android.os.Build.MODEL.contains("sdk") && expected > 0)
            // Instrumentation starts before Application.onCreate completes.
            waitForIdleSync()
            val start = SystemClock.elapsedRealtime()
            val updates = (app.applicationContext as MetroApp).container.referenceUpdates
            if (phase == "online") {
                val issue = runBlocking { updates.check(initial = true) }
                if (issue != null) result.putString("issue", issue.toString())
                check(issue == null)
            } else check(phase == "cold")
            result.putLong("activationMs", SystemClock.elapsedRealtime() - start)
            check(ReferenceDatabase.available(app))
            check(ReferenceDatabase.installedVersion(app) == expected)
            val open = SystemClock.elapsedRealtime()
            val room = ReferenceDatabase.open(app)
            try {
                runBlocking { check(room.dao().stations().isNotEmpty()) }
                room.openHelper.readableDatabase.query("SELECT value FROM meta WHERE key='data_version'").use {
                    check(it.moveToFirst() && it.getLong(0) == expected)
                }
            } finally { room.close() }
            result.putLong("openMs", SystemClock.elapsedRealtime() - open)
            check(OfflineSet.names.size == 16)
            for (name in OfflineSet.names) OfflineSet.open(app, name).use { input ->
                when (name) {
                    "database/brt_platforms.csv" -> {
                        val rows = input.bufferedReader().readLines().drop(1).filter { it.isNotBlank() }
                        check(rows.size == 435 && "101152,101130" in rows)
                        check(rows.map { it.substringAfter(',') }.distinct().size == 300)
                    }
                    "database/brt_transfers.csv" -> {
                        val rows = input.bufferedReader().readLines().drop(1).filter { it.isNotBlank() }
                        check(rows.size == 137 && rows.all { it.split(',').subList(6,9) == listOf("1","1","1") })
                    }
                    "guide/attractions.json" -> check(org.json.JSONObject(input.bufferedReader().readText())
                        .getJSONObject("brtLogical").getInt("101152") == 101130)
                    else -> check(input.read() >= 0)
                }
            }
            result.putString("probe", "PASS-$phase")
        } catch (e: Exception) {
            result.putString("probe", e.javaClass.simpleName + "-" + e.stackTrace.firstOrNull())
        }
        finish(0, result)
    }
}
