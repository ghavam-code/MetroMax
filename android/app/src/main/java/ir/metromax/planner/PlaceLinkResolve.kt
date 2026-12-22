package ir.metromax.planner

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Follows a short map link to a place. Kept apart from [PlaceLinks.parse] so reading text never
 * opens the network; the hop rules, hosts and timeouts are the ones the app already used.
 */
internal object PlaceLinkResolve {
    /**
     * Follows a short link's redirects (https, listed hosts only, a few hops, a few seconds) and
     * reads the place from where it ends. Null when it does not lead to one or there is no network.
     * Runs on the calling thread: call it off the main thread.
     */
    fun resolve(url: String): LinkResult.Found? {
        var current = url
        repeat(MAX_HOPS) {
            val uri = runCatching { URI(current) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (uri.scheme != "https" || (host !in PlaceLinks.SHORT_HOSTS && host.removePrefix("www.") !in PlaceLinks.SHORT_HOSTS && !host.contains(
                    "google."
                ) && !host.endsWith("neshan.org") && !host.endsWith("balad.ir"))
            ) return null
            (PlaceLinks.fromUrl(current, null))?.let { return it }
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) MetroMax")
            }
            try {
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                if (code in 300..399 && location != null) {
                    current = URI(current).resolve(location).toString()
                } else {
                    // No redirect: the page itself may carry the place in its address-bearing link tags.
                    val head = conn.inputStream.bufferedReader().use { it.readText().take(60_000) }
                    Regex("!3d(${PlaceLinks.NUM})!4d(${PlaceLinks.NUM})").find(head)?.let { m ->
                        PlaceLinks.point(
                            m.groupValues[1],
                            m.groupValues[2]
                        )?.let { return LinkResult.Found(it.first, it.second) }
                    }
                    return null
                }
            } catch (e: IOException) {
                return null
            } finally {
                conn.disconnect()
            }
        }
        return PlaceLinks.fromUrl(current, null)
    }

    private const val MAX_HOPS = 5
    private const val TIMEOUT_MS = 6_000
}
