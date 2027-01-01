package ir.metromax.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.StringRes
import ir.metromax.R

/** Runtime and special access descriptions shared by Settings and contextual permission prompts. */
enum class Access(val key: String, @StringRes val label: Int, val essential: Boolean) {
    LOCATION("location", R.string.perm_location, true),
    LOCATION_SWITCH("switch", R.string.perm_location_switch, true),
    PHONE("phone", R.string.perm_phone, false),
    NOTIFICATIONS("notifications", R.string.perm_notifications, false),
    FULL_SCREEN("full_screen", R.string.perm_full_screen, false),
    OVERLAY("overlay", R.string.perm_overlay, false),
    BATTERY("battery", R.string.perm_battery, false);

    fun granted(context: Context): Boolean = when (this) {
        LOCATION -> Permissions.hasLocation(context)
        LOCATION_SWITCH -> Permissions.isLocationEnabled(context)
        PHONE -> Permissions.hasPhoneState(context)
        NOTIFICATIONS -> Permissions.canPostNotifications(context)
        FULL_SCREEN -> Permissions.canUseFullScreenIntent(context)
        OVERLAY -> Permissions.canDrawOverlays(context)
        BATTERY -> Permissions.isIgnoringBatteryOptimizations(context)
    }

    /** The runtime permissions behind it that are not given yet (empty for the ones only a system screen grants). */
    fun missingRuntime(context: Context): Array<String> = when (this) {
        LOCATION -> arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        PHONE -> arrayOf(Manifest.permission.READ_PHONE_STATE)
        NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()
        else -> emptyArray()
    }.filter { !Permissions.granted(context, it) }.toTypedArray()

    /** The system screen that grants it; null when it is a plain runtime permission. */
    fun screen(context: Context): Intent? = when (this) {
        LOCATION_SWITCH -> Permissions.locationSettingsIntent()
        // Posting may be off in the app's notification settings even with the runtime permission given.
        NOTIFICATIONS -> Permissions.notificationSettingsIntent(context)
            .takeIf { missingRuntime(context).isEmpty() }

        FULL_SCREEN -> Permissions.fullScreenIntentSettings(context)
        OVERLAY -> Permissions.overlayIntent(context)
        BATTERY -> Permissions.batteryOptimizationIntent(context)
        LOCATION, PHONE -> null
    }

    companion object {
        /** Only tracking prerequisites count. Optional settings never gate browsing. */
        fun allGranted(context: Context): Boolean = entries.all { !it.essential || it.granted(context) }
    }
}
