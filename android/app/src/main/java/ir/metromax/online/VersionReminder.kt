package ir.metromax.online

/** Compares the project's three numeric version components, including older two-digit patch numbers. */
object VersionReminder {
    private const val PARTS = 3

    /** A malformed server setting cannot prompt a user to update. */
    fun below(installed: String, minimum: String?): Boolean {
        fun parts(value: String?) = value?.split('.')?.takeIf { it.size == PARTS }
            ?.mapNotNull { it.toIntOrNull()?.takeIf { n -> n >= 0 } }?.takeIf { it.size == PARTS }
        val current = parts(installed) ?: return false
        val required = parts(minimum) ?: return false
        for (i in current.indices) if (current[i] != required[i]) return current[i] < required[i]
        return false
    }
}
