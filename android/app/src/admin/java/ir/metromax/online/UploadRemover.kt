package ir.metromax.online


/**
 * Removes one recording from the online database for the "delete" button: signs in with the admin edition's own account
 * for the moment it takes, deletes the upload with that file name, and drops the session again. Nothing is kept.
 */
object UploadRemover {
    suspend fun remove(fileName: String, email: String, password: String): OnlineResult<Unit> {
        if (!AdminCredentials.areConfigured(email, password)) return OnlineResult.WrongCredentials
        val client = AdminOnlineClient(OnlineCellLabels("", "", "", ""))
        return when (val signedIn = client.signIn(email.trim(), password)) {
            is OnlineResult.Failure -> signedIn
            is OnlineResult.Success -> client.deleteUpload(fileName).also { client.signOut() }
        }
    }
}
