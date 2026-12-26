package ir.metromax.notify

/** Runs every cleanup step even when an earlier one throws, so vibration is never left to a later step. */
object AlarmRelease {
    fun run(onError: (Exception) -> Unit = {}, vararg steps: () -> Unit) {
        for (step in steps) {
            try {
                step()
            } catch (error: Exception) {
                onError(error)
            }
        }
    }
}
