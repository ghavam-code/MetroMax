package ir.metromax.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.model.TransitMode
import ir.metromax.notify.AlarmScreenArgs
import ir.metromax.ui.theme.MetroTheme
import kotlinx.coroutines.delay
import androidx.compose.runtime.SideEffect

/**
 * The full-screen alarm: shown over the lock screen and over anything the phone is doing, it rings
 * until the user answers (they may be asleep). With "check alertness" on, a one-digit sum with two
 * answers must be got right first. After a long ring it tells how many stations went by and asks
 * whether to plan the way again.
 */
class AlarmActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var title by mutableStateOf("")
    private var text by mutableStateOf("")
    private var quiz by mutableStateOf(false)

    /** Opened from the settings to try the screen: nothing rings and nothing is asked afterwards. */
    private var test by mutableStateOf(false)
    private var testStationId: Int? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        setContent {
            val languageReady by vm.languageReady.collectAsStateWithLifecycle()
            val settingsForTheme by vm.settings.collectAsStateWithLifecycle()
            val language = if (languageReady && settingsForTheme.languageConfirmed)
                AppLanguage.of(settingsForTheme.language) else AppLocale.current
            MetroTheme(language = language) {
                val server by vm.serverSettings.collectAsStateWithLifecycle()
                if (server.requiresUpdate()) {
                    ExpiredScreen(outdated = true)
                    return@MetroTheme
                }
                val tracking by vm.tracking.collectAsStateWithLifecycle()
                val reference by vm.reference.collectAsStateWithLifecycle()
                val settings by vm.settings.collectAsStateWithLifecycle()
                val network = reference?.network
                val latest by rememberUpdatedState(tracking)
                var lastRing by androidx.compose.runtime.remember { mutableStateOf(tracking) }
                if (tracking.alarmRinging && tracking.alarmKind != null) {
                    SideEffect { lastRing = tracking }
                }
                val shown = if (tracking.alarmKind != null) tracking else lastRing
                val missed = tracking.missed
                // Nothing is left to show once the alarm is off and there is no question; a few seconds of
                // grace at the start, as the service publishes "ringing" a moment after it opens this screen.
                LaunchedEffect(tracking.alarmRinging, missed != null) {
                    if (!test && !tracking.alarmRinging && missed == null) {
                        delay(3_000)
                        if (!latest.alarmRinging && latest.missed == null) finish()
                    }
                }
                // Back never ends the alarm.
                BackHandler(true) {}
                // A new alarm rings over the old question: the alarm is seen first.
                if (!test && missed != null && !tracking.alarmRinging) {
                    MissedScreen(
                        missed, network, settings.alarmStopsBefore,
                        onApplyAdvice = { n -> vm.updateSettings { it.copy(alarmStopsBefore = n) } },
                        onAnswer = { reroute ->
                            vm.answerMissed(reroute)
                            if (reroute) packageManager.getLaunchIntentForPackage(packageName)
                                ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            finish()
                        },
                    )
                } else if (test || shown.alarmKind != null) {
                    // A second alarm starts from a clean screen (a solved sum is not kept).
                    androidx.compose.runtime.key(title, text) {
                        RingScreen(
                            title,
                            text,
                            quiz,
                            shown.overshoot,
                            network,
                            onDismiss = if (test) ::finish else vm::stopAlarm,
                            destinationId = tracking.estimate.trip?.trip?.destinationId,
                            kind = shown.alarmKind.takeUnless { test },
                            stationId = if (test) testStationId else shown.alarmStationId,
                            transfer = shown.alarmChange.takeUnless { test },
                            approaching = !test && shown.transit == TransitMode.BRT
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        title = intent.getStringExtra(AlarmScreenArgs.TITLE).orEmpty()
        text = intent.getStringExtra(AlarmScreenArgs.TEXT).orEmpty()
        quiz = intent.getBooleanExtra(AlarmScreenArgs.QUIZ, false)
        test = intent.getBooleanExtra(AlarmScreenArgs.TEST, false)
        testStationId = intent.getIntExtra(AlarmScreenArgs.STATION, 0).takeIf { it > 0 }
    }

}
