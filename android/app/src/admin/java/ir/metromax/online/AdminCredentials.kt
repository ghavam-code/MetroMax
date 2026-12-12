package ir.metromax.online

/** Checks local account configuration without Android so a missing account never triggers a network request. */
object AdminCredentials {
    /** Requires both fields to contain text; the caller keeps the original password unchanged for authentication. */
    fun areConfigured(email: String, password: String): Boolean =
        email.isNotBlank() && password.isNotBlank()
}
