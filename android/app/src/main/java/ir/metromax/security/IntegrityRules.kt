package ir.metromax.security

/** What can make the app refuse to run on a device (owner, Dec 2026: like banking apps). */
enum class Risk { ROOT, DEBUGGER, EMULATOR, DEVELOPER_MODE }

/**
 * Which risks refuse to run. Every switch comes from the build (`BLOCK_*` in `build.gradle.kts`; the user flavor
 * turns them on, and DeviceIntegrity still skips Debug); the admin edition never refuses, whatever the switches say.
 */
data class IntegrityPolicy(
    val blockRoot: Boolean,
    val blockDebugger: Boolean,
    val blockEmulator: Boolean,
    val blockDeveloperMode: Boolean,
    val adminEdition: Boolean,
) {
    /** The risks that are looked for at all (nothing is read from the phone for the others). */
    val watched: Set<Risk> = if (adminEdition) emptySet() else buildSet {
        if (blockRoot) add(Risk.ROOT)
        if (blockDebugger) add(Risk.DEBUGGER)
        if (blockEmulator) add(Risk.EMULATOR)
        if (blockDeveloperMode) add(Risk.DEVELOPER_MODE)
    }

    val active: Boolean get() = watched.isNotEmpty()

    /** The risks [found] that make the app refuse. */
    fun refusing(found: Set<Risk>): Set<Risk> = found intersect watched
}

/** The few `Build` fields the emulator test reads, so the rules can be tried without a phone. */
data class BuildFields(
    val fingerprint: String, val model: String, val manufacturer: String, val brand: String,
    val device: String, val product: String, val hardware: String,
)

/**
 * The rules that turn what the phone shows into traces of a risk. Pure functions of text and lists: tried with
 * fixtures in `IntegrityRulesTest`, read from the phone by [DeviceProbe]. Nothing here runs a command (`su` on a rooted
 * phone would ask its owner for a grant).
 */
object IntegrityRules {
    /** The process id tracing this one (`TracerPid` of /proc/self/status): 0 = nobody. */
    fun tracerPid(status: String): Int =
        status.lineSequence().firstOrNull { it.startsWith("TracerPid:") }?.substringAfter(':')
            ?.trim()?.toIntOrNull() ?: 0

    /** Libraries of the well-known hooking tools in the memory map of this process. */
    fun hookTraces(mapsLines: Sequence<String>): List<String> {
        val found = LinkedHashSet<String>()
        for (line in mapsLines) {
            val lower = line.lowercase()
            for (name in HOOK_LIBRARIES) if (name in lower) found += name
        }
        return found.toList()
    }

    /** Su binaries, a root manager's folders, a test-signed system. [exists] tells whether a path is there. */
    fun rootTraces(buildTags: String?, exists: (String) -> Boolean): List<String> = buildList {
        if (buildTags?.contains("test-keys") == true) add("test-keys")
        ROOT_PATHS.filterTo(this, exists)
    }

    fun emulatorTraces(b: BuildFields): List<String> = buildList {
        val fingerprint = b.fingerprint.lowercase()
        val model = b.model.lowercase()
        val product = b.product.lowercase()
        val hardware = b.hardware.lowercase()
        if (hardware == "goldfish" || hardware == "ranchu") add("hardware=$hardware")
        if (fingerprint.startsWith("generic") || "emulator" in fingerprint || "sdk_gphone" in fingerprint) add(
            "fingerprint"
        )
        if ("emulator" in model || "android sdk built for" in model || "sdk_gphone" in model) add("model")
        if (b.manufacturer.equals("Genymotion", ignoreCase = true)) add("manufacturer")
        if (product.startsWith("sdk") || "emulator" in product || "simulator" in product) add("product")
        if (b.brand.startsWith("generic", ignoreCase = true) && b.device.startsWith(
                "generic",
                ignoreCase = true
            )
        ) add("brand+device")
    }

    /** Developer options switched on, USB or wireless debugging allowed (the three system switches, 0 = off). */
    fun developerModeTraces(developerOptions: Int, adb: Int, wirelessAdb: Int): List<String> =
        buildList {
            if (developerOptions != 0) add("developer_options")
            if (adb != 0) add("usb_debugging")
            if (wirelessAdb != 0) add("wireless_debugging")
        }

    private val HOOK_LIBRARIES =
        listOf("frida", "gum-js-loop", "xposed", "lspd", "substrate", "zygisk")

    private val ROOT_PATHS = listOf(
        "/system/app/Superuser.apk",
        "/sbin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/data/local/xbin/su",
        "/data/local/bin/su",
        "/data/local/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/su/bin/su",
        "/system/xbin/daemonsu",
        "/sbin/.magisk",
        "/data/adb/magisk",
        "/data/adb/modules",
    )
}
