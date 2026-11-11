package ir.metroyab.util

import android.content.Context
import android.os.Build
import ir.metroyab.BuildConfig
import ir.metroyab.model.RadioSnapshot

/**
 * What a suggestion or a bug report carries besides its words, so the situation can be rebuilt: the
 * phone, Android, the app and its data, the SIMs (operator and network type - never a phone number)
 * and which accesses are given. Plain "key: value" lines.
 */
object DeviceReport {
    fun build(context: Context, snapshot: RadioSnapshot?, deviceId: String, dataVersion: String?, knownCells: Int?): String = buildString {
        fun line(key: String, value: Any?) { append(key).append(": ").append(value ?: "-").append('\n') }
        line("app", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
        line("data", "${dataVersion ?: "-"} cells=${knownCells ?: "-"}")
        line("device", "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        line("android", "${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}")
        val metrics = context.resources.displayMetrics
        line("screen", "${metrics.widthPixels}x${metrics.heightPixels} dpi=${metrics.densityDpi} font=${context.resources.configuration.fontScale}")
        line("locale", context.resources.configuration.locales[0].toLanguageTag())
        line("device_id", deviceId.take(8))
        val sims = snapshot?.sims.orEmpty()
        line("sims", sims.size)
        for (sim in sims) {
            val serving = snapshot?.cells?.firstOrNull { it.slot == sim.slot && it.registered }
            line("sim${sim.slot + 1}", "${sim.name} ${sim.mcc ?: "?"}-${sim.mnc ?: "?"} net=${serving?.rat ?: "none"} signal=${serving?.rsrp ?: "-"}")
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
}
