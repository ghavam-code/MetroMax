package ir.metromax.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrityRulesTest {
    private fun policy(
        root: Boolean = false,
        debugger: Boolean = false,
        emulator: Boolean = false,
        dev: Boolean = false,
        admin: Boolean = false
    ) =
        IntegrityPolicy(root, debugger, emulator, dev, admin)

    @Test
    fun every_switch_off_watches_nothing_and_refuses_nothing() {
        val p = policy()
        assertFalse(p.active)
        assertEquals(emptySet<Risk>(), p.watched)
        assertEquals(emptySet<Risk>(), p.refusing(Risk.entries.toSet()))
    }

    @Test
    fun only_the_switched_on_risks_refuse() {
        val p = policy(root = true, dev = true)
        assertTrue(p.active)
        assertEquals(setOf(Risk.ROOT, Risk.DEVELOPER_MODE), p.watched)
        assertEquals(setOf(Risk.ROOT), p.refusing(setOf(Risk.ROOT, Risk.EMULATOR, Risk.DEBUGGER)))
        assertEquals(emptySet<Risk>(), p.refusing(setOf(Risk.EMULATOR)))
    }

    @Test
    fun the_admin_edition_never_refuses_whatever_the_switches_say() {
        val p = policy(root = true, debugger = true, emulator = true, dev = true, admin = true)
        assertFalse(p.active)
        assertEquals(emptySet<Risk>(), p.watched)
        assertEquals(emptySet<Risk>(), p.refusing(Risk.entries.toSet()))
    }

    @Test
    fun a_passenger_release_policy_watches_every_block_switch() {
        val p = policy(root = true, debugger = true, emulator = true, dev = true, admin = false)
        assertTrue(p.active)
        assertEquals(Risk.entries.toSet(), p.watched)
    }

    @Test
    fun tracer_pid_is_read_from_the_status_file() {
        assertEquals(0, IntegrityRules.tracerPid("Name:\tmetromax\nTracerPid:\t0\nUid:\t10200\n"))
        assertEquals(
            4321,
            IntegrityRules.tracerPid("Name:\tmetromax\nTracerPid:\t4321\nUid:\t10200\n")
        )
        assertEquals(0, IntegrityRules.tracerPid("no such line"))
        assertEquals(0, IntegrityRules.tracerPid("TracerPid:\tx"))
    }

    @Test
    fun hooking_tools_are_found_in_the_memory_map() {
        val clean = sequenceOf(
            "7f00-7f10 r-xp 0 00:00 0 /system/lib64/libc.so",
            "7f20-7f30 r--p 0 00:00 0 /data/app/ir.metromax-1/base.apk",
        )
        assertEquals(emptyList<String>(), IntegrityRules.hookTraces(clean))
        val hooked = sequenceOf(
            "7f00-7f10 r-xp 0 00:00 0 /data/local/tmp/re.frida.server/frida-agent-64.so",
            "7f20-7f30 r-xp 0 00:00 0 /system/lib64/libxposed_art.so",
            "7f40-7f50 r-xp 0 00:00 0 /data/local/tmp/frida-gadget.so",
        )
        assertEquals(listOf("frida", "xposed"), IntegrityRules.hookTraces(hooked))
    }

    @Test
    fun root_is_a_su_binary_a_manager_folder_or_a_test_signed_system() {
        assertEquals(emptyList<String>(), IntegrityRules.rootTraces("release-keys") { false })
        assertEquals(listOf("test-keys"), IntegrityRules.rootTraces("test-keys,dev-keys") { false })
        assertEquals(
            listOf("/system/xbin/su", "/data/adb/magisk"),
            IntegrityRules.rootTraces(null) { it == "/system/xbin/su" || it == "/data/adb/magisk" })
        assertEquals(
            listOf("test-keys", "/sbin/su"),
            IntegrityRules.rootTraces("test-keys") { it == "/sbin/su" })
    }

    @Test
    fun emulators_are_told_from_phones() {
        val honor = BuildFields(
            "HONOR/ALI-NX1/HWALI:14/release-keys",
            "ALI-NX1",
            "HONOR",
            "HONOR",
            "HWALI",
            "ALI-NX1",
            "mt6789"
        )
        assertEquals(emptyList<String>(), IntegrityRules.emulatorTraces(honor))
        val studio = BuildFields(
            "google/sdk_gphone64_x86_64/emu64xa:16/userdebug",
            "sdk_gphone64_x86_64",
            "Google",
            "google",
            "emu64xa",
            "sdk_gphone64_x86_64",
            "ranchu"
        )
        assertEquals(
            listOf("hardware=ranchu", "fingerprint", "model", "product"),
            IntegrityRules.emulatorTraces(studio)
        )
        val genymotion = BuildFields(
            "generic/vbox86p/vbox86p:8.0/release",
            "Pixel",
            "Genymotion",
            "generic",
            "generic_x86",
            "vbox86p",
            "vbox86"
        )
        assertEquals(
            listOf("fingerprint", "manufacturer", "brand+device"),
            IntegrityRules.emulatorTraces(genymotion)
        )
    }

    @Test
    fun developer_mode_is_the_three_system_switches() {
        assertEquals(emptyList<String>(), IntegrityRules.developerModeTraces(0, 0, 0))
        assertEquals(listOf("developer_options"), IntegrityRules.developerModeTraces(1, 0, 0))
        assertEquals(
            listOf("developer_options", "usb_debugging", "wireless_debugging"),
            IntegrityRules.developerModeTraces(1, 1, 1)
        )
    }
}
