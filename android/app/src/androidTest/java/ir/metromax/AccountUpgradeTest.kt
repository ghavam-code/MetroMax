package ir.metromax

import android.system.Os
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.online.LoginAction
import ir.metromax.online.LoginReply
import ir.metromax.online.LoginRequest
import ir.metromax.security.SecretBox
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Explicit account upgrade probe. A private FIFO avoids credentials in arguments and regular files. */
class AccountUpgradeTest {
    @Test fun upgrade() {
        val stage = InstrumentationRegistry.getArguments().getString("accountStage")
        assumeTrue(stage in setOf("login", "save", "offline", "online") &&
            BuildConfig.DEBUG && android.os.Build.MODEL.contains("sdk"))
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MetroApp
        val c = app.container
        val marker = File(app.noBackupFilesDir, "qa-account-check")
        runBlocking {
            if (stage == "login") {
                check(!c.profile.profile.first().verified && !marker.exists())
                val pipe = File(app.filesDir, "qa-input")
                Os.mkfifo(pipe.path, 384)
                val request = try {
                    pipe.bufferedReader().use {
                        LoginRequest(LoginAction.PASSWORD, who = it.readLine(), secret = it.readLine())
                    }
                } finally {
                    pipe.delete()
                }
                val reply = c.login.submit(request)
                check(reply == LoginReply.OK) { reply.name }
                return@runBlocking
            }
            if (stage != "offline") {
                val result = c.login.submit(LoginRequest(LoginAction.CHECK))
                check(result == LoginReply.OK) { result.name }
            }
            val profile = c.profile.profile.first()
            val prefs = c.settings.current()
            check(profile.verified && c.serverAccount.userId != null)
            val summary = listOf(c.serverAccount.userId, profile.firstName, profile.lastName,
                profile.mobile, profile.nationalId, profile.proUntil, prefs.language, prefs.themeMode,
                prefs.city, prefs.pinnedOrigins, prefs.pinnedDestinations, c.history.totals()).toString()
            if (stage == "save") {
                check(!marker.exists())
                marker.writeText(SecretBox.seal(summary))
            } else {
                val previous = checkNotNull(SecretBox.open(marker.readText()))
                check(previous == summary) {
                    val fields = listOf("account", "first", "last", "mobile", "national", "subscription",
                        "language", "theme", "city", "origins", "destinations", "history")
                    val changed = previous.split(", ").zip(summary.split(", ")).mapIndexedNotNull { i, pair ->
                        if (pair.first != pair.second) fields.getOrNull(i) ?: "history" else null
                    }
                    val old = previous.split(", ")
                    val fresh = summary.split(", ")
                    val filled = fields.indices.filter { i ->
                        old.getOrNull(i) == "" && fresh.getOrNull(i)?.isNotBlank() == true
                    }.map { fields[it] }
                    "Changed fields " + changed.joinToString("|") + " Filled " + filled.joinToString("|")
                }
            }
        }
    }
}
