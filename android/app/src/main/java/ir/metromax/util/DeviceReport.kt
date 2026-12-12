package ir.metromax.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import ir.metromax.BuildConfig
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.SimInfo

/**
 * What a suggestion or a bug report carries besides its words, so the situation can be rebuilt: the app and its data,
 * how many SIMs there are and who their operators are (name, code, network generation, signal, data/roaming/eSIM) -
 * never a phone number, no phone model or Android details - and which accesses are given. Plain "key: value" lines.
 *
 * The SIMs are read from the phone itself ([sims] from the scanner, then the system's own subscription list), so
 * the report does not depend on a scan having just run.
 */
object DeviceReport {
    @SuppressLint("MissingPermission")
    fun build(
        context: Context,
        snapshot: RadioSnapshot?,
        sims: List<SimInfo>,
        dataVersion: String?,
        knownCells: Int?,
    ): String = buildString {
        fun line(key: String, value: Any?) {
            append(key).append(": ").append(value ?: "-").append('\n')
        }
        line(
            "app",
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}"
        )
        line("data", "${dataVersion ?: "-"} cells=${knownCells ?: "-"}")
        val telephony = ContextCompat.getSystemService(context, TelephonyManager::class.java)
        // The SIM list exists from Android 5.1, per-SIM details from 7 (data network) and 10 (operator as text).
        val subscriptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                ContextCompat.getSystemService(
                    context,
                    SubscriptionManager::class.java
                )?.activeSubscriptionInfoList.orEmpty()
            }.getOrDefault(emptyList())
        } else emptyList()
        val known = sims.ifEmpty {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) emptyList()
            else subscriptions.map {
                SimInfo(
                    it.simSlotIndex,
                    it.subscriptionId,
                    it.mccString,
                    it.mncString,
                    it.carrierName?.toString() ?: "SIM ${it.simSlotIndex + 1}"
                )
            }
        }.sortedBy { it.slot }
        line(
            "sim_slots",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { telephony?.activeModemCount }.getOrNull() else null
        )
        line("sims", known.size)
        line(
            "same_operator",
            if (known.size > 1) known.map { it.mcc to it.mnc }.distinct().size == 1 else null
        )
        for (sim in known) {
            val serving = snapshot?.cells?.firstOrNull { it.slot == sim.slot && it.registered }
            val perSim = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val sub =
                if (perSim) subscriptions.firstOrNull { it.subscriptionId == sim.subscriptionId } else null
            val own =
                if (perSim) runCatching { telephony?.createForSubscriptionId(sim.subscriptionId) }.getOrNull() else null
            val generation = serving?.rat?.name
                ?: if (perSim) runCatching { networkName(own?.dataNetworkType) }.getOrNull() else null
            val parts = listOf(
                sim.name,
                "${sim.mcc ?: "?"}-${sim.mnc ?: "?"}",
                "net=${generation ?: "none"}",
                "signal=${serving?.rsrp ?: "-"}",
                "data=${if (perSim && sim.subscriptionId == SubscriptionManager.getDefaultDataSubscriptionId()) 1 else 0}",
                "roaming=${if (own?.isNetworkRoaming == true) 1 else 0}",
                "esim=${if (perSim && sub?.isEmbedded == true) 1 else 0}",
            )
            line("sim${sim.slot + 1}", parts.joinToString(" "))
        }
        line(
            "access", listOf(
                "location" to Permissions.hasLocation(context),
                "location_on" to Permissions.isLocationEnabled(context),
                "phone" to Permissions.hasPhoneState(context),
                "notify" to Permissions.canPostNotifications(context),
                "fullscreen" to Permissions.canUseFullScreenIntent(context),
                "overlay" to Permissions.canDrawOverlays(context),
                "battery" to Permissions.isIgnoringBatteryOptimizations(context),
            ).joinToString(" ") { (k, v) -> "$k=${if (v) 1 else 0}" })
    }

    private fun networkName(type: Int?): String? = when (type) {
        TelephonyManager.NETWORK_TYPE_NR -> "NR"
        TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
        TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_UMTS -> "WCDMA"

        TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_GSM -> "GSM"
        else -> null
    }
}
