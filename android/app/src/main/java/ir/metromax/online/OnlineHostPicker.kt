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
    @Volatile
    private var sticky: String? = null

    @Volatile
    private var stickyUntil = 0L

    /** Distinct bases to try, sticky winner first when still fresh. */
    fun hostsInOrder(): List<String> {
        val ordered = LinkedHashSet<String>()
        val stick = sticky?.takeIf { nowMs() < stickyUntil }
        if (stick != null) ordered += stick
        normalize(primary)?.let(ordered::add)
        normalize(secondary)?.let(ordered::add)
        return ordered.toList()
    }

    /** A lost reply can hide a committed write. Only reads may try a second host. */
    fun hostsFor(method: String): List<String> =
        if (isRead(method)) hostsInOrder() else hostsInOrder().take(1)

    /** Probe only the gateway. A failed probe selects direct Supabase before any credentials leave. */
    fun accountHost(healthy: (String) -> Boolean): String {
        val direct = normalize(secondary)
        val gateway = normalize(primary) ?: return requireNotNull(direct)
        if (direct == null || gateway == direct) return gateway
        if (hostsInOrder().first() == direct) return direct
        return if (healthy(gateway)) gateway else direct
    }

    fun remember(base: String) {
        normalize(base)?.let {
            sticky = it
            stickyUntil = nowMs() + stickyMs
        }
    }

    fun forget(base: String) {
        val n = normalize(base) ?: return
        if (sticky == n) {
            sticky = null
            stickyUntil = 0L
        }
    }

    companion object {
        private const val STICKY_MS = 5L * 60_000

        fun isRead(method: String) = method == "GET" || method == "HEAD"

        fun normalize(url: String): String? =
            url.trim().trimEnd('/').takeIf { it.startsWith("https://") }

        /** Network loss (no code) and upstream gateway errors warrant trying the next host. */
        fun shouldFailover(code: Int): Boolean = code <= 0 || code in 500..599
    }
}
