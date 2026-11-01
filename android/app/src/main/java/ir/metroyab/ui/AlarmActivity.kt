package ir.metroyab.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metroyab.MetroApp
import ir.metroyab.R
import ir.metroyab.ui.theme.MetroTheme

/** Full-screen destination alarm, shown over the lock screen. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        setContent {
            MetroTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.errorContainer) {
                    Column(
                        Modifier.padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Default.Alarm, null, Modifier.size(96.dp))
                        Spacer(Modifier.height(24.dp))
                        Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.alarm_text), style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.height(48.dp))
                        Button(onClick = ::dismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                            Text(stringResource(R.string.alarm_dismiss), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }

    private fun dismiss() {
        (application as MetroApp).container.tracking.stopAlarm()
        finish()
    }

    companion object {
        const val EXTRA_TITLE = "title"
    }
}
