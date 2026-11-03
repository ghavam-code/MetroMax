package ir.metroyab.radio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import ir.metroyab.model.CellObservation
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.SimInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Reads the cells around the phone, separately for every active SIM.
 * Uses requestCellInfoUpdate() so the modem is asked for fresh data instead of
 * returning the cached list from getAllCellInfo().
 */
class CellScanner(private val context: Context) {
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val subscriptions = context.getSystemService(SubscriptionManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()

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
            cachedSims = sims
            cachedTargets = if (sims.isEmpty()) listOf(null to telephony)
            else sims.map { it to telephony.createForSubscriptionId(it.subscriptionId) }
            cachedAt = now
        }
        return cachedSims to cachedTargets
    }

    /** One scan of all SIMs; the binder calls run off the main thread. */
    suspend fun scan(now: Long = System.currentTimeMillis()): RadioSnapshot = withContext(Dispatchers.IO) {
        if (!hasLocationPermission()) return@withContext RadioSnapshot(now, emptyList(), emptyList())
        val (sims, targets) = targets(now)

        val cells = coroutineScope {
            targets.map { (sim, tm) ->
                async {
                    val infos = requestFresh(tm)
                    val registered = infos.firstOrNull { it.isRegistered }
                    val fallbackMcc = sim?.mcc ?: registered?.let { operatorOf(it).first }
                    val fallbackMnc = sim?.mnc ?: registered?.let { operatorOf(it).second }
                    infos.mapNotNull { CellInfoMapper.map(it, sim?.slot ?: 0, fallbackMcc, fallbackMnc) }
                }
            }.awaitAll().flatten()
        }
        RadioSnapshot(now, sims, dedupe(cells))
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFresh(tm: TelephonyManager): List<CellInfo> {
        val fresh = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val done = AtomicBoolean(false)
                try {
                    tm.requestCellInfoUpdate(executor, object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                            if (done.compareAndSet(false, true)) cont.resume(cellInfo.toList())
                        }

                        override fun onError(errorCode: Int, detail: Throwable?) {
                            Log.w(TAG, "requestCellInfoUpdate error $errorCode", detail)
                            if (done.compareAndSet(false, true)) cont.resume(null)
                        }
                    })
                } catch (e: SecurityException) {
                    if (done.compareAndSet(false, true)) cont.resume(null)
                }
            }
        }
        if (fresh != null) return fresh
        return try {
            tm.allCellInfo.orEmpty()
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun activeSims(): List<SimInfo> {
        if (!granted(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        return try {
            subscriptions.activeSubscriptionInfoList.orEmpty().map {
                SimInfo(
                    slot = it.simSlotIndex,
                    subscriptionId = it.subscriptionId,
                    mcc = it.mccString,
                    mnc = it.mncString,
                    name = it.carrierName?.toString() ?: it.displayName?.toString() ?: "SIM ${it.simSlotIndex + 1}",
                )
            }.sortedBy { it.slot }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun operatorOf(info: CellInfo): Pair<String?, String?> = when (info) {
        is CellInfoLte -> info.cellIdentity.mccString to info.cellIdentity.mncString
        is CellInfoNr -> (info.cellIdentity as CellIdentityNr).let { it.mccString to it.mncString }
        is CellInfoWcdma -> info.cellIdentity.mccString to info.cellIdentity.mncString
        is CellInfoGsm -> info.cellIdentity.mccString to info.cellIdentity.mncString
        else -> null to null
    }

    /** Some modems report the same neighbour list on both SIMs; keep one copy per slot. */
    private fun dedupe(cells: List<CellObservation>): List<CellObservation> =
        cells.distinctBy { listOf(it.slot, it.mcc, it.mnc, it.rat, it.registered, it.cid, it.pci, it.arfcn) }

    private companion object {
        const val TAG = "CellScanner"
        const val REQUEST_TIMEOUT_MS = 4_000L
        const val SIMS_TTL_MS = 60_000L
    }
}
