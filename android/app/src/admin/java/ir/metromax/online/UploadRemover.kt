package ir.metromax.online

import ir.metromax.BuildConfig

/**
 * Removes one recording from the online database for the "delete" button: signs in with the admin edition's own account
 * for the moment it takes, deletes the upload with that file name, and drops the session again. Nothing is kept.
 */
object UploadRemover {
    suspend fun remove(fileName: String): OnlineResult<Unit> {
        if (!AdminCredentials.areConfigured(BuildConfig.ADMIN_EMAIL, BuildConfig.ADMIN_PASSWORD)) return OnlineResult.WrongCredentials
        val client = AdminOnlineClient(OnlineCellLabels("", "", "", ""))
        return when (val signedIn = client.signIn(BuildConfig.ADMIN_EMAIL.trim(), BuildConfig.ADMIN_PASSWORD)) {
            is OnlineResult.Failure -> signedIn
            is OnlineResult.Success -> client.deleteUpload(fileName).also { client.signOut() }
        }
    }
}
