package ir.metromax.data.journal

import android.content.Context
import java.io.File

/**
 * The recorded rides and surveys kept as JSON on the phone, in the app's own storage (no other app can browse it).
 * They stay there after they are sent to the online database: the person can share any of them. Which ones were sent is
 * remembered here, so a file is uploaded once and never again.
 */
class RecordingFiles(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The folder the JSON files are written to (shared with FileProvider as "recordings"). */
    val dir: File = File(context.filesDir, FOLDER)

    /** Every recording on the phone, newest first. */
    fun list(): List<Recording> =
        dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .map { Recording(it, isSent(it.name)) }

    fun isSent(name: String): Boolean = sent().contains(name)

    /** Remembers that [name] reached the online database. */
    fun markSent(name: String) = synchronized(sentLock) {
        check(prefs.edit().putStringSet(KEY_SENT, sent() + name).commit())
    }

    /** Deletes [recording] from the phone (the copy in the online database is not touched) and forgets it was sent. */
    fun delete(recording: Recording): Boolean = synchronized(sentLock) {
        if (!isSent(recording.file.name)) return false
        val deleted = recording.file.delete()
        if (deleted) prefs.edit().putStringSet(KEY_SENT, sent() - recording.file.name).apply()
        deleted
    }

    private fun sent(): Set<String> = prefs.getStringSet(KEY_SENT, emptySet()).orEmpty()

    companion object {
        private val sentLock = Any()
        const val FOLDER = "recordings"
        private const val PREFS = "recordings"
        private const val KEY_SENT = "sent"
    }
}

/** One recording on the phone and whether the online database already has it. */
data class Recording(val file: File, val sent: Boolean)
