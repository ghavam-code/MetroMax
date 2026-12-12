package ir.metromax.profile

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon: the plain train, or the train with a black "PRO" for subscribers.
 * Two activity aliases share MainActivity; exactly one is enabled. Some launchers take a
 * moment to refresh (and may drop a pinned shortcut) when it switches.
 */
object ProIcon {
    private const val PLAIN = "ir.metromax.LauncherPlain"
    private const val PRO = "ir.metromax.LauncherPro"

    fun apply(context: Context, pro: Boolean) {
        val pm = context.packageManager
        val (on, off) = if (pro) PRO to PLAIN else PLAIN to PRO
        if (state(pm, context, on) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
            state(pm, context, off) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        ) return
        // Enable the new one first: never leave the app without a launcher entry.
        pm.setComponentEnabledSetting(
            ComponentName(context, on),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            ComponentName(context, off),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    private fun state(pm: PackageManager, context: Context, name: String): Int {
        val s = pm.getComponentEnabledSetting(ComponentName(context, name))
        // DEFAULT = as declared in the manifest: the plain icon is enabled there.
        return if (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            if (name == PLAIN) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else s
    }
}
