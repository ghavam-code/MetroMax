package ir.metromax.online

/** Cache even an unknown owner. Never rebind an old event to a subsequently activated session. */
internal class PassengerSnapshot {
    private var initialized = false
    private var passenger: Long? = null

    @Synchronized
    fun resolve(read: () -> Long?): Long? {
        if (!initialized) {
            passenger = read()
            initialized = true
        }
        return passenger
    }
}
