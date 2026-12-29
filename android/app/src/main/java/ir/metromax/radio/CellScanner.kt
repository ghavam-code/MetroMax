package ir.metromax.radio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import ir.metromax.BuildConfig
import ir.metromax.diagnostics.ResourceDiagnostics
import ir.metromax.model.CellObservation
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.SimInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Reads the cells around the phone, separately for every active SIM.
 * On Android 10+ requestCellInfoUpdate() asks the modem for fresh data instead of the cached list of
 * getAllCellInfo().
 */
class CellScanner(private val context: Context) {
    private val telephony = ContextCompat.getSystemService(context, TelephonyManager::class.java)
    private val subscriptions =
        ContextCompat.getSystemService(context, SubscriptionManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()
    private val scanLock = Mutex()

    fun hasLocationPermission(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    /** SIMs and their per-subscription managers, re-read once a minute (not every scan). */
    private var cachedTargets: List<Pair<SimInfo?, TelephonyManager>> = emptyList()
    private var cachedSims: List<SimInfo> = emptyList()
    private var cachedAt = 0L

    private fun targets(now: Long): Pair<List<SimInfo>, List<Pair<SimInfo?, TelephonyManager>>> {
        // Asking for the SIM list is a system call on every scan (Nov 2026 profile); SIMs
        // rarely change during a ride. An empty answer is retried at once.
        if (cachedTargets.isEmpty() || cachedSims.isEmpty() || now - cachedAt > SIMS_TTL_MS) {
            val sims = activeSims()
            val tm = telephony
            cachedSims = sims
            cachedTargets = when {
                tm == null -> emptyList()
                sims.isEmpty() -> listOf(null to tm)
                else -> sims.map { it to tm.createForSubscriptionId(it.subscriptionId) }
            }
            cachedAt = now
        }
        return cachedSims to cachedTargets
    }

    /** One scan of all SIMs; the binder calls run off the main thread. */
    suspend fun scan(now: Long = System.currentTimeMillis()): RadioSnapshot =
        scanLock.withLock {
        withContext(Dispatchers.IO) {
            if (!hasLocationPermission()) return@withContext RadioSnapshot(
                now,
                emptyList(),
                emptyList()
            )
            val (sims, targets) = targets(now)

            val cells = coroutineScope {
                targets.map { (sim, tm) ->
                    async {
                        val infos = requestFresh(tm, sim?.slot)
                        val registered = infos.firstOrNull { it.isRegistered }
                        val fallbackMcc =
                            sim?.mcc ?: registered?.let { CellInfoMapper.operatorOf(it).first }
                        val fallbackMnc =
                            sim?.mnc ?: registered?.let { CellInfoMapper.operatorOf(it).second }
                        infos.mapNotNull {
                            CellInfoMapper.map(
                                it,
                                sim?.slot ?: 0,
                                fallbackMcc,
                                fallbackMnc
                            )
                        }
                    }
                }.awaitAll().flatten()
            }
            if (BuildConfig.ADMIN_EDITION) {
                ResourceDiagnostics.onCellScan(targets.mapNotNull { it.first?.slot })
            }
            RadioSnapshot(now, sims, dedupe(cells))
        }
        }

    @SuppressLint("MissingPermission")
    private suspend fun requestFresh(tm: TelephonyManager, slot: Int?): List<CellInfo> {
        val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) requestUpdate(tm, slot) else null
        if (fresh != null) return fresh
        return try {
            tm.allCellInfo.orEmpty()
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission")
    private suspend fun requestUpdate(tm: TelephonyManager, slot: Int?): List<CellInfo>? {
        val done = AtomicBoolean(false)
        var submitted = false
        val result = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
            suspendCancellableCoroutine<List<CellInfo>?> { cont ->
                try {
                    tm.requestCellInfoUpdate(
                        executor,
                        object : TelephonyManager.CellInfoCallback() {
                            override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                                if (done.compareAndSet(false, true)) cont.resume(cellInfo.toList())
                            }

                            override fun onError(errorCode: Int, detail: Throwable?) {
                                Log.w(TAG, "requestCellInfoUpdate error $errorCode", detail)
                                if (done.compareAndSet(false, true)) cont.resume(null)
                            }
                        })
                    submitted = true
                } catch (e: SecurityException) {
                    if (done.compareAndSet(false, true)) cont.resume(null)
                }
            }
        }
        if (BuildConfig.ADMIN_EDITION && ResourceDiagnostics.enabled.value) {
            ResourceDiagnostics.onModem(slot, submitted, result != null, !done.getAndSet(true))
        }
        return result
    }

    @SuppressLint("MissingPermission")
    fun activeSims(): List<SimInfo> {
        if (!granted(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        val manager = subscriptions ?: return emptyList()
        return try {
            manager.activeSubscriptionInfoList.orEmpty().map {
                val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                @Suppress("DEPRECATION")
                SimInfo(
                    slot = it.simSlotIndex,
                    subscriptionId = it.subscriptionId,
                    mcc = if (modern) it.mccString else with(CellInfoMapper) { it.mcc.code(3) },
                    mnc = if (modern) it.mncString else with(CellInfoMapper) { it.mnc.code(2) },
                    name = it.carrierName?.toString() ?: it.displayName?.toString()
                    ?: "SIM ${it.simSlotIndex + 1}",
                )
            }.sortedBy { it.slot }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Some modems report the same neighbour list on both SIMs; keep one copy per slot. */
    private fun dedupe(cells: List<CellObservation>): List<CellObservation> =
        cells.distinctBy {
            listOf(
                it.slot,
                it.mcc,
                it.mnc,
                it.rat,
                it.registered,
                it.cid,
                it.pci,
                it.arfcn
            )
        }

    private companion object {
        const val TAG = "CellScanner"
        const val REQUEST_TIMEOUT_MS = 4_000L
        const val SIMS_TTL_MS = 60_000L
    }
}
