package ir.metromax.online

/**
 * Orders online API bases: the custom domain first, then Supabase, and briefly remembers a host that
 * answered without a gateway failure so the next call does not pay the primary timeout again.
 */
internal class OnlineHostPicker(
    private val primary: String,
    private val secondary: String,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val stickyMs: Long = STICKY_MS,
) {
    private var winner: String? = null
    private var until = 0L
    private val bases = listOfNotNull(normalize(primary), normalize(secondary)).distinct()

    /** One probe per network and window. The lock only guards IO callers, never a UI callback. */
    @Synchronized
    fun prepare(healthy: (String) -> Boolean) {
        if (winner != null && nowMs() < until) return
        winner = null
        if (bases.size < 2) return
        // A direct deployment can allow RPCs but deny HEAD. Its own response confirms availability.
        if (healthy(bases.first())) remember(bases.first()) else remember(bases.last())
    }

    @Synchronized
    fun hostsInOrder(): List<String> {
        val first = winner?.takeIf { nowMs() < until } ?: return bases
        return listOf(first) + bases.filterNot { it == first }
    }

    /** Never replay a write after losing its response. */
    fun hostsFor(method: String, path: String = ""): List<String> =
        if (isRead(method) || isReferenceRead(method, path)) hostsInOrder() else hostsInOrder().take(1)

    /** Successful traffic must not extend the five-minute lease indefinitely. */
    @Synchronized
    fun remember(base: String) {
        val host = normalize(base) ?: return
        if (host !in bases || winner == host) return
        winner = host
        until = nowMs() + stickyMs
    }

    @Synchronized
    fun forget(base: String) {
        if (winner == normalize(base)) winner = null
    }

    companion object {
        private const val STICKY_MS = 5L * 60_000

        fun isRead(method: String) = method == "GET" || method == "HEAD"

        /** Match exact RPC paths so new operations default to a single attempt. */
        fun isReferenceRead(method: String, path: String) = method == "POST" &&
            (path == "rest/v1/rpc/verified_reference" || path == "rest/v1/rpc/verified_offline_chunk" ||
                path == "rest/v1/rpc/recording_allowed")

        fun normalize(url: String): String? =
            url.trim().trimEnd('/').takeIf { it.startsWith("https://") }

        /** Network loss (no code) and upstream gateway errors warrant trying the next host. */
        fun shouldFailover(code: Int): Boolean = code <= 0 || code in 500..599
    }
}
