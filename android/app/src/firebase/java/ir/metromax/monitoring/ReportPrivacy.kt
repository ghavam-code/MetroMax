package ir.metromax.monitoring

/** Keep only developer-controlled labels and stack locations, never an exception payload. */
internal object ReportPrivacy {
    private const val MAX_FRAMES = 64

    fun redact(error: Throwable): Throwable = RuntimeException(error.javaClass.name).apply {
        stackTrace = error.stackTrace.take(MAX_FRAMES).map {
            StackTraceElement(it.className, it.methodName, null, it.lineNumber)
        }.toTypedArray()
    }

    /** New navigation keys are private unless explicitly allowed here. */
    fun section(key: String) = when (key) {
        "live", "trip", "settings", "guide" -> "metro_$key"
        else -> "metro_other"
    }
}
