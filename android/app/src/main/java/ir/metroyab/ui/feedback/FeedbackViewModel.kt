package ir.metroyab.ui.feedback

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.BuildConfig
import ir.metroyab.data.shops.FeedbackEntity
import ir.metroyab.ui.MetroViewModel
import kotlinx.coroutines.launch

/** Suggestions and complaints. */
class FeedbackViewModel(application: Application) : MetroViewModel(application) {
    private val store = container.feedback

    val appVersion: String = BuildConfig.VERSION_NAME
    val feedbackHistory = store.all()

    /** Saves the message; [onSaved] gets its id, to mark it sent once shared. */
    fun saveFeedback(kind: String, text: String, contact: String, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            onSaved(store.insert(FeedbackEntity(kind = kind, text = text.trim(), contact = contact.trim())))
        }
    }

    fun feedbackSent(id: Long) { viewModelScope.launch { store.markSent(id) } }
}
