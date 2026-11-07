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

    private val photoPrefs = application.getSharedPreferences("feedback_photos", android.content.Context.MODE_PRIVATE)
    private fun today() = ir.metroyab.schedule.TehranClock.at(System.currentTimeMillis()).toLocalDate().toString()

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

    /** Saves the message; [onSaved] gets its id, to mark it sent once shared. */
    fun saveFeedback(kind: String, text: String, contact: String, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            onSaved(store.insert(FeedbackEntity(kind = kind, text = text.trim(), contact = contact.trim())))
        }
    }

    fun feedbackSent(id: Long) { viewModelScope.launch { store.markSent(id) } }
}
