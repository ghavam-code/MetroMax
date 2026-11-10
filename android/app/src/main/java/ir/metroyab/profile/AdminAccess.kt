package ir.metroyab.profile

/**
 * Admin phones (approve shops, test Pro) until roles live on the server: matched by the
 * install id's prefix, as on the PC tools (`devices --role admin`).
 */

object AdminAccess {
    private val ids = setOf("c36805bd710c4e17be9e3d7c5e6ac6fa", "417102abbd5504be52eb8304fd341839")

    /** The whole id must match (a short prefix could be brute-forced). Until roles come from the server. */
    fun isAdmin(deviceId: String?) = deviceId != null && deviceId in ids
}
