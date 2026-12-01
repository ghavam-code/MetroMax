package ir.metromax.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Debug
import android.provider.Settings
import android.util.Log
import ir.metromax.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reads what the phone shows about each [Risk] (always off the main thread: it opens /proc files) and applies the
 * build's [policy]. While no switch is on nothing is read at all.
 */
object DeviceIntegrity {
    private const val TAG = "MetroSecurity"

    /** The build's switches (all false until the owner turns them on for a release). */
    val policy = IntegrityPolicy(
        blockRoot = BuildConfig.BLOCK_ROOT,
        blockDebugger = BuildConfig.BLOCK_DEBUGGER,
        blockEmulator = BuildConfig.BLOCK_EMULATOR,
        blockDeveloperMode = BuildConfig.BLOCK_DEVELOPER_MODE,
        adminEdition = BuildConfig.ADMIN_EDITION,
    )

    /** The risks this device has that the policy refuses; empty when it may run. */
    suspend fun refusing(context: Context): Set<Risk> {
        if (!policy.active) return emptySet()
        return withContext(Dispatchers.IO) { policy.refusing(found(context, policy.watched)) }
    }

    /**
     * Writes what every probe sees to the log (`adb logcat -s MetroSecurity`), in builds that are not the published
     * release only: this is how a real phone is checked for false alarms before a switch is turned on.
     */
    suspend fun logVerdict(context: Context) {
        if (BuildConfig.BUILD_TYPE == "release") return
        withContext(Dispatchers.IO) {
            val traces = probe(context, Risk.entries.toSet())
            Log.i(TAG, Risk.entries.joinToString(" ") { "${it.name.lowercase()}=${traces[it].orEmpty()}" } +
                " | policy=${policy.watched.map { it.name.lowercase() }} edition=${if (BuildConfig.ADMIN_EDITION) "admin" else "user"}")
        }
    }

    private fun found(context: Context, which: Set<Risk>): Set<Risk> = probe(context, which).filterValues { it.isNotEmpty() }.keys

    /** The traces of each wanted risk. */
    private fun probe(context: Context, which: Set<Risk>): Map<Risk, List<String>> = which.associateWith { risk ->
        runCatching {
            when (risk) {
                Risk.ROOT -> IntegrityRules.rootTraces(Build.TAGS) { File(it).exists() }
                Risk.DEBUGGER -> debuggerTraces(context)
                Risk.EMULATOR -> IntegrityRules.emulatorTraces(
                    BuildFields(Build.FINGERPRINT, Build.MODEL, Build.MANUFACTURER, Build.BRAND, Build.DEVICE, Build.PRODUCT, Build.HARDWARE),
                )
                Risk.DEVELOPER_MODE -> developerModeTraces(context)
            }
        }.getOrDefault(emptyList())
    }

    private fun debuggerTraces(context: Context): List<String> = buildList {
        if (Debug.isDebuggerConnected()) add("debugger_connected")
        if (Debug.waitingForDebugger()) add("waiting_for_debugger")
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) add("debuggable_build")
        runCatching { File("/proc/self/status").readText() }.getOrNull()
            ?.let(IntegrityRules::tracerPid)?.takeIf { it != 0 }?.let { add("traced_by_$it") }
        runCatching { File("/proc/self/maps").useLines { IntegrityRules.hookTraces(it) } }.getOrDefault(emptyList()).forEach { add("hook_$it") }
        // Looked up by name only: the class is there only when the Xposed framework put it there.
        if (runCatching { Class.forName("de.robv.android.xposed.XposedBridge") }.isSuccess) add("hook_xposed_bridge")
    }

    private fun developerModeTraces(context: Context): List<String> {
        val global = context.contentResolver
        fun on(name: String) = Settings.Global.getInt(global, name, 0)
        return IntegrityRules.developerModeTraces(
            on(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED), on(Settings.Global.ADB_ENABLED), on("adb_wifi_enabled"),
        )
    }
}
