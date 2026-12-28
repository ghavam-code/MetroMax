package ir.metromax.online

/**
 * What to do with a sealed account token. A temporary Keystore failure must not look like a finished session,
 * and an unreadable token must not be replaced until the person starts a login.
 */
internal object TokenRetain {
    enum class Read { READY, TEMPORARY, LOST, ABSENT }
    enum class Next { USE, WAIT, HOLD, REGISTER }

    fun next(read: Read, recover: Boolean): Next = when (read) {
        Read.READY -> Next.USE
        Read.ABSENT -> Next.REGISTER
        Read.TEMPORARY -> Next.WAIT
        Read.LOST -> if (recover) Next.REGISTER else Next.HOLD
    }
}
