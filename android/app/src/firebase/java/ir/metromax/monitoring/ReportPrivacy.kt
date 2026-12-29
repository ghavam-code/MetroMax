package ir.metromax.monitoring

/** Keep only developer-controlled labels and stack locations, never an exception payload. */
internal object ReportPrivacy {
    private const val MAX_FRAMES = 64

    /** Recreate only known types, without the original message, cause or suppressed exceptions. */
    fun redact(error: Throwable, category: ErrorCategory? = null): Throwable {
        val label = listOfNotNull(category?.name, error.javaClass.name).joinToString(" ")
        val safe = when (error) {
            is IllegalArgumentException -> IllegalArgumentException(label)
            is IllegalStateException -> IllegalStateException(label)
            is NullPointerException -> NullPointerException(label)
            is java.io.IOException -> java.io.IOException(label)
            else -> RuntimeException(label)
        }
        return safe.apply {
            stackTrace = error.stackTrace.take(MAX_FRAMES).map {
                StackTraceElement(it.className, it.methodName, null, it.lineNumber)
            }.toTypedArray()
        }
    }

    /** New navigation keys are private unless explicitly allowed here. */
    fun section(key: String) = when (key) {
        "live", "trip", "settings", "guide" -> "metro_$key"
        else -> "metro_other"
    }
}
