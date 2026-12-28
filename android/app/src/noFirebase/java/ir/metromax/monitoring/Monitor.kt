package ir.metromax.monitoring

import android.app.Application
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CoroutineScope

/** Offline builds omit the SDK, its startup providers, resources and settings. */
@Suppress("UNUSED_PARAMETER")
internal object Monitor {
    fun attach(app: Application, scope: CoroutineScope) = Unit
    @Composable fun Preferences() = Unit
    @Composable fun Screen(key: String) = Unit
    inline fun <T> rpc(block: () -> T): T = block()
}
