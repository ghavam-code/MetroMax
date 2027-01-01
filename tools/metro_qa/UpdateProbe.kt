package ir.metromax.update

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import ir.metromax.BuildConfig
import ir.metromax.MetroApp

/** Only in the isolated test package. The real feed, worker, dialog and installer run here. */
class UpdateProbe : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(packageName == "ir.metromax.updateqa" && Integrity.genuine(this))
        val app = application as MetroApp
        val prefs = getSharedPreferences("probe", MODE_PRIVATE)
        val original = prefs.getInt("first", BuildConfig.VERSION_CODE)
        prefs.edit().putInt("first", original).apply()
        app.updates.resume()
        setContent {
            MaterialTheme {
                Surface {
                    androidx.compose.foundation.layout.Column {
                        Text("QA $original / ${BuildConfig.VERSION_CODE}")
                        UpdateRow()
                        UpdateDialog()
                    }
                }
            }
        }
    }
}
