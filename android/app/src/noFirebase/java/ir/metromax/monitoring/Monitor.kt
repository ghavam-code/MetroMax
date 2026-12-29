package ir.metromax.monitoring

import android.app.Application
import androidx.compose.runtime.Composable
import ir.metromax.online.BaseSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** Offline builds omit the SDK, its startup providers, resources and settings. */
@Suppress("UNUSED_PARAMETER")
internal object Monitor {
    fun report(category: ErrorCategory, error: Exception) = Unit
    fun attach(app: Application, scope: CoroutineScope, settings: StateFlow<BaseSettings>) = Unit
    @Composable fun Screen(key: String) = Unit
    inline fun <T> rpc(block: () -> T): T = block()
}
