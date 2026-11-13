package ir.metroyab.ui.feedback

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.BuildConfig
import ir.metroyab.data.shops.FeedbackEntity
import ir.metroyab.ui.MetroViewModel
import kotlinx.coroutines.launch
import android.content.Context
import ir.metroyab.schedule.TehranClock
import ir.metroyab.util.DeviceReport

/** Suggestions and complaints. */
class FeedbackViewModel(application: Application) : MetroViewModel(application) {
    private val store = container.feedback

    val appVersion: String = BuildConfig.VERSION_NAME

    private val photoPrefs = application.getSharedPreferences("feedback_photos", Context.MODE_PRIVATE)
    private fun today() = TehranClock.at(System.currentTimeMillis()).toLocalDate().toString()

    /** Photos this person may still attach today (at most [MAX_PHOTOS_PER_DAY] a day). */
    fun photosLeftToday(): Int = (MAX_PHOTOS_PER_DAY - photoPrefs.getInt("sent_" + today(), 0)).coerceAtLeast(0)

    /** [n] photos went out with a message today. */
    fun photosSent(n: Int) {
        val key = "sent_" + today()
        photoPrefs.edit().clear().putInt(key, photoPrefs.getInt(key, 0) + n).apply()   // older days are forgotten
    }

    companion object {
        const val MAX_PHOTOS_PER_DAY = 3
        /** One photo's size limit, bytes. */
        const val MAX_PHOTO_BYTES = 5L * 1024 * 1024
    }
    val feedbackHistory = store.all()

    /** The phone, the SIMs and the app's state, sent along so the problem can be rebuilt (never a phone number). */
    suspend fun deviceReport(): String {
        val snapshot = runCatching { container.scanner.scan() }.getOrNull()
        val reference = runCatching { container.reference.get() }.getOrNull()
        return DeviceReport.build(getApplication(), snapshot, runCatching { container.scanner.activeSims() }.getOrDefault(emptyList()), deviceIdOrEmpty(), reference?.dataVersion, reference?.knowledge?.servingCellCount)
    }

    /** Saves the message; [onSaved] gets its id, to mark it sent once shared. */
    fun saveFeedback(kind: String, text: String, contact: String, onSaved: (Long, String) -> Unit) {
        viewModelScope.launch {
            val id = store.insert(FeedbackEntity(kind = kind, text = text.trim(), contact = contact.trim()))
            onSaved(id, deviceReport())
        }
    }

    fun feedbackSent(id: Long) { viewModelScope.launch { store.markSent(id) } }
}
