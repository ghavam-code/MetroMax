package ir.metromax.monitoring

import java.lang.Thread.UncaughtExceptionHandler

/** Installed before Crashlytics so its delegation preserves the original error for Android. */
internal class CrashRelay(private val previous: UncaughtExceptionHandler) : UncaughtExceptionHandler {
    private val current = ThreadLocal<Throwable>()

    override fun uncaughtException(thread: Thread, error: Throwable) {
        val original = current.get() ?: error
        current.remove()
        previous.uncaughtException(thread, original)
    }

    /** Forward only a sanitized copy. If the SDK fails before delegation, still let Android finish. */
    fun report(thread: Thread, error: Throwable, sdk: UncaughtExceptionHandler) {
        current.set(error)
        try {
            sdk.uncaughtException(thread, ReportPrivacy.redact(error))
        } finally {
            if (current.get() != null) uncaughtException(thread, error)
        }
    }
}
