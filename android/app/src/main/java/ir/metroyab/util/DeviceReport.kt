package ir.metroyab.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import ir.metroyab.BuildConfig
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.SimInfo

/**
 * What a suggestion or a bug report carries besides its words, so the situation can be rebuilt: the phone, Android, the
 * app and its data, how many SIMs there are and who their operators are (name, code, network generation, signal,
 * data/roaming/eSIM) - never a phone number - and which accesses are given. Plain "key: value" lines.
 *
 * The SIMs are read from the phone itself ([sims] from the scanner, then the system's own subscription list), so
 * the report does not depend on a scan having just run.
 */
object DeviceReport {
    @SuppressLint("MissingPermission")
    fun build(
        context: Context, snapshot: RadioSnapshot?, sims: List<SimInfo>, deviceId: String, dataVersion: String?, knownCells: Int?,
    ): String = buildString {
        fun line(key: String, value: Any?) { append(key).append(": ").append(value ?: "-").append('\n') }
        line("app", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
        line("data", "${dataVersion ?: "-"} cells=${knownCells ?: "-"}")
        line("device", "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        line("android", "${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}")
        val metrics = context.resources.displayMetrics
        line("screen", "${metrics.widthPixels}x${metrics.heightPixels} dpi=${metrics.densityDpi} font=${context.resources.configuration.fontScale}")
        line("locale", context.resources.configuration.locales[0].toLanguageTag())
        line("device_id", deviceId.take(8))

        val telephony = context.getSystemService(TelephonyManager::class.java)
        val subscriptions = runCatching { context.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        val known = sims.ifEmpty {
            subscriptions.map { SimInfo(it.simSlotIndex, it.subscriptionId, it.mccString, it.mncString, it.carrierName?.toString() ?: "SIM ${it.simSlotIndex + 1}") }
        }.sortedBy { it.slot }
        line("sim_slots", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { telephony?.activeModemCount }.getOrNull() else null)
        line("sims", known.size)
        line("same_operator", if (known.size > 1) known.map { it.mcc to it.mnc }.distinct().size == 1 else null)
        for (sim in known) {
            val sub = subscriptions.firstOrNull { it.subscriptionId == sim.subscriptionId }
            val serving = snapshot?.cells?.firstOrNull { it.slot == sim.slot && it.registered }
            val own = runCatching { telephony?.createForSubscriptionId(sim.subscriptionId) }.getOrNull()
            val generation = serving?.rat?.name ?: runCatching { networkName(own?.dataNetworkType) }.getOrNull()
            val parts = listOf(
                sim.name, "${sim.mcc ?: "?"}-${sim.mnc ?: "?"}", "net=${generation ?: "none"}", "signal=${serving?.rsrp ?: "-"}",
                "data=${if (sim.subscriptionId == SubscriptionManager.getDefaultDataSubscriptionId()) 1 else 0}",
                "roaming=${if (own?.isNetworkRoaming == true) 1 else 0}",
                "esim=${if (sub?.isEmbedded == true) 1 else 0}",
            )
            line("sim${sim.slot + 1}", parts.joinToString(" "))
        }
        line("access", listOf(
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
