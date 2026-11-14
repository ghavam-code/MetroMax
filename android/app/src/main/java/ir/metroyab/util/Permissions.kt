package ir.metroyab.util

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import android.location.LocationManager

/** Every permission/special access the app uses, with a way to check and to fix it. */
object Permissions {

    /** Runtime permissions requested together from the UI. */
    fun runtime(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    /** Just the position (for "use my location" as a trip's origin). */
    fun locationRuntime(): Array<String> = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    /** What station tracking needs (asked when the user starts it): the rest is asked where it matters. */
    fun trackingRuntime(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Cell info needs FINE location (no GPS is ever used). */
    fun hasLocation(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /** Needed to tell the two SIMs apart. */
    fun hasPhoneState(context: Context) = granted(context, Manifest.permission.READ_PHONE_STATE)

    fun canPostNotifications(context: Context): Boolean {
        val runtimeOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            granted(context, Manifest.permission.POST_NOTIFICATIONS)
        return runtimeOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Android 14+ restricts full-screen alarms to apps the user allowed. */
    fun canUseFullScreenIntent(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    /**
     * Every access the app asks for is in place (the manufacturer's own background screen aside: Android
     * cannot tell). While false the app opens on the settings, where the missing ones are listed.
     */
    fun allGranted(context: Context): Boolean = Access.allGranted(context)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Android only reports cells while the system location switch is on. */
    fun isLocationEnabled(context: Context): Boolean =
        context.getSystemService(LocationManager::class.java).isLocationEnabled

    // ---- intents that open the matching system screen

    private fun packageUri(context: Context) = "package:${context.packageName}".toUri()

    fun appSettingsIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

    fun overlayIntent(context: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(context))

    fun fullScreenIntentSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context))
        } else {
            appSettingsIntent(context)
        }

    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    @Suppress("BatteryLife")
    fun batteryOptimizationIntent(context: Context) =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context))

    fun locationSettingsIntent() = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    /**
     * Honor/Huawei/Xiaomi/Oppo/Vivo freeze apps with the screen off unless the user allows
     * background running in their own manager - Android's battery exemption is not enough.
     * Returns the first such screen present on this phone, or null on stock Android.
     */
    fun oemBackgroundIntent(context: Context): Intent? = (OEM_BACKGROUND_ACTIONS.map { Intent(it) } +
        OEM_BACKGROUND_SCREENS.map { (pkg, cls) -> Intent().setClassName(pkg, cls) })
        .firstOrNull { context.packageManager.resolveActivity(it, 0) != null }

    // Honor's "App launch" list (its switch off for the app = "Manage manually", all three allowed); opened by its
    // action because the screen itself is closed to other apps. Tried first.
    private val OEM_BACKGROUND_ACTIONS = listOf("hihonor.intent.action.HSM_STARTUPAPP_MANAGER", "huawei.intent.action.HSM_STARTUPAPP_MANAGER")

    private val OEM_BACKGROUND_SCREENS = listOf(
        "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
    )
}
