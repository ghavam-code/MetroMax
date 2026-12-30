package ir.metromax.online

import android.content.Context

/** Passenger builds have no collection worker or upload queue. */
internal object UploadWorker {
    fun schedule(context: Context) = Unit
    fun uploadSoon(context: Context) = Unit
}
