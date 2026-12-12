package ir.metromax.ui.admin

import android.util.Log
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Adds test entries only when the owner requests them from the management screen. */
@Composable
internal fun CommerceFixtureButton(reference: ReferenceData) {
    val app = LocalContext.current.applicationContext as MetroApp
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Int?>(null) }
    OutlinedButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            try {
                val (shops, vendors) = app.container.seedCommerceFixtures(reference)
                Log.i("CommerceFixtures", "shop IDs=$shops; vendor IDs=$vendors")
                result = R.string.admin_fixture_added
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("CommerceFixtures", "Could not add sample sellers", error)
                result = R.string.admin_fixture_failed
            } finally {
                busy = false
            }
        }
    }) { Text(stringResource(R.string.admin_fixture_add)) }
    result?.let { Text(stringResource(it)) }
}
