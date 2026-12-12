package ir.metromax.ui.feedback

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.BuildConfig
import ir.metromax.data.shops.FeedbackEntity
import ir.metromax.data.shops.FeedbackPhotoQuota
import ir.metromax.ui.MetroViewModel
import ir.metromax.util.DeviceReport
import kotlinx.coroutines.launch

/** Suggestions and complaints. */
class FeedbackViewModel(application: Application) : MetroViewModel(application) {
    private val store = container.feedback

    val appVersion: String = BuildConfig.VERSION_NAME

    private val photoQuota = FeedbackPhotoQuota(application)

    /** Photos this person may still attach today. */
    fun photosLeftToday(): Int = photoQuota.leftToday()

    /** [n] photos went out with a message today. */
    fun photosSent(n: Int) = photoQuota.recordSent(n)
    val feedbackHistory = store.all()

    /** The SIMs, their operators and the app's state, sent along so the problem can be rebuilt (never a phone number or phone model). */
    suspend fun deviceReport(): String {
        val snapshot = runCatching { container.scanner.scan() }.getOrNull()
        val reference = runCatching { container.reference.get() }.getOrNull()
        return DeviceReport.build(
            getApplication(),
            snapshot,
            runCatching { container.scanner.activeSims() }.getOrDefault(emptyList()),
            reference?.dataVersion,
            reference?.knowledge?.servingCellCount
        )
    }

    /** Saves the message; [onSaved] gets its id, to mark it sent once shared. */
    fun saveFeedback(kind: String, text: String, contact: String, onSaved: (Long, String) -> Unit) {
        viewModelScope.launch {
            val id = store.insert(
                FeedbackEntity(
                    kind = kind,
                    text = text.trim(),
                    contact = contact.trim()
                )
            )
            onSaved(id, deviceReport())
        }
    }

    fun feedbackSent(id: Long) {
        viewModelScope.launch { store.markSent(id) }
    }
}
