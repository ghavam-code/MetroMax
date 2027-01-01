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
    private var generation = 0L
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

    /** Capture the route and its generation under the same lock as the probe. */
    @Synchronized
    fun plan(method: String, path: String, healthy: (String) -> Boolean): Plan {
        prepare(healthy)
        return Plan(hostsFor(method, path), generation)
    }

    /** Responses from an earlier lease cannot replace or invalidate a newer decision. */
    inner class Plan(val hosts: List<String>, private var stamp: Long) {
        fun result(base: String, reachable: Boolean) = synchronized(this@OnlineHostPicker) {
            if (stamp == generation) {
                if (reachable) remember(base) else {
                    // A working HEAD cannot override a failed RPC. Switch only the next
                    // operation. A write with an unknown outcome is never replayed here.
                    forget(base)
                    if (bases.size == 2 && base == bases.first()) remember(bases.last())
                    // Only this request may report its fallback after invalidating the failed host.
                    stamp = generation
                }
            }
        }
    }

    /** Successful traffic must not extend the five-minute lease indefinitely. */
    @Synchronized
    fun remember(base: String) {
        val host = normalize(base) ?: return
        if (host !in bases || winner == host) return
        generation++
        winner = host
        until = nowMs() + stickyMs
    }

    @Synchronized
    fun forget(base: String) {
        if (winner == normalize(base)) {
            winner = null
            generation++
        }
    }

    companion object {
        private const val STICKY_MS = 5L * 60_000

        /** Auth and method restrictions on HEAD do not imply that RPCs are unavailable. */
        fun probeReachable(code: Int) = code in 200..299 || code == 401 || code == 403 || code == 405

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
