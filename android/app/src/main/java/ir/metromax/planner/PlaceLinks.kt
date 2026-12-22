package ir.metromax.planner

import java.net.URI
import java.net.URLDecoder

/** What a shared link or text holds. */
sealed interface LinkResult {
    /** A point (and a name, when the link carries one). */
    data class Found(val lat: Double, val lon: Double, val name: String? = null) : LinkResult

    /** A short link: the point is behind its redirect (see [PlaceLinkResolve.resolve]). */
    data class Short(val url: String) : LinkResult

    /** Nothing that is a place. */
    data object None : LinkResult
}

/**
 * Reads places out of what map apps share: Google Maps (full links, `geo:` URIs), Neshan, Balad,
 * Waze, OpenStreetMap and plain "lat, lon" text. Pure parsing; short-link redirects are
 * [PlaceLinkResolve], and only for the hosts in [SHORT_HOSTS].
 */
object PlaceLinks {
    /** Hosts whose short links are followed to find the place. */
    internal val SHORT_HOSTS = setOf(
        "maps.app.goo.gl",
        "goo.gl",
        "g.co",
        "nshn.ir",
        "balad.ir",
        "waze.com",
        "www.waze.com"
    )

    internal val NUM = "-?\\d{1,3}(?:\\.\\d+)?"
    private val PAIR = Regex("($NUM)\\s*[,،]\\s*($NUM)")

    fun parse(text: String): LinkResult {
        val raw = text.trim()
        if (raw.isEmpty()) return LinkResult.None
        // A shared text is often "Place name https://link": take the first link.
        val url =
            Regex("(?:https?|geo):[^\\s]+").find(raw)?.value?.trimEnd('.', ',', '،')?.let { u ->
                // A closing bracket the link does not open ("(see https://...)") is not part of it; "(Home)" is.
                if (u.endsWith(")") && u.count { it == ')' } > u.count { it == '(' }) u.dropLast(1) else u
            }
        if (url != null) {
            val name = raw.substringBefore(url).trim()
                .takeIf { it.length in 2..80 && !it.startsWith("http") }
            fromUrl(url, name)?.let { return it }
            val host = runCatching { URI(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
            if (url.startsWith("http") && (host in SHORT_HOSTS || "www.$host" in SHORT_HOSTS)) return LinkResult.Short(
                url
            )
            return LinkResult.None
        }
        // Plain coordinates, as copied from a map.
        PAIR.find(raw)?.let { m ->
            point(
                m.groupValues[1],
                m.groupValues[2]
            )?.let { return LinkResult.Found(it.first, it.second) }
        }
        return LinkResult.None
    }

    internal fun fromUrl(url: String, name: String?): LinkResult.Found? {
        val decoded = runCatching { URLDecoder.decode(url, "UTF-8") }.getOrDefault(url)
        fun found(lat: String, lon: String, label: String? = name) =
            point(lat, lon)?.let { LinkResult.Found(it.first, it.second, label) }

        // geo:lat,lon  and  geo:0,0?q=lat,lon(label)
        if (decoded.startsWith("geo:")) {
            Regex("[?&]q=($NUM),($NUM)(?:\\(([^)]*)\\))?").find(decoded)?.let {
                return found(
                    it.groupValues[1],
                    it.groupValues[2],
                    it.groupValues[3].ifBlank { name })
            }
            Regex("^geo:($NUM),($NUM)").find(decoded)
                ?.takeIf { it.groupValues[1] != "0" || it.groupValues[2] != "0" }
                ?.let { return found(it.groupValues[1], it.groupValues[2]) }
            return null
        }
        // Google's pin (!3d..!4d..) is the place itself; @lat,lon is only where the view is centred.
        Regex("!3d($NUM)!4d($NUM)").find(decoded)
            ?.let { return found(it.groupValues[1], it.groupValues[2]) }
        for (key in listOf("q", "ll", "query", "destination", "daddr", "center", "sll")) {
            Regex("[?&]$key=($NUM)\\s*,\\s*($NUM)").find(decoded)
                ?.let { return found(it.groupValues[1], it.groupValues[2]) }
        }
        // Waze, Balad, Neshan and others: separate latitude and longitude parameters.
        val lat = Regex("[?&](?:lat|latitude|mlat)=($NUM)").find(decoded)?.groupValues?.get(1)
        val lon =
            Regex("[?&](?:lng|lon|long|longitude|mlon)=($NUM)").find(decoded)?.groupValues?.get(1)
        if (lat != null && lon != null) return found(lat, lon)
        // Neshan: .../maps/...#c35.680-51.413-9z-0p
        Regex("#c($NUM)-($NUM)-").find(decoded)
            ?.let { return found(it.groupValues[1], it.groupValues[2]) }
        // OpenStreetMap: #map=17/35.70/51.40
        Regex("#map=\\d+/($NUM)/($NUM)").find(decoded)
            ?.let { return found(it.groupValues[1], it.groupValues[2]) }
        // Waze's geohash short link: waze.com/ul/h<geohash>
        Regex("waze\\.com/ul/h([0-9b-hjkmnp-z]{4,12})", RegexOption.IGNORE_CASE).find(decoded)
            ?.let { m ->
                geohash(m.groupValues[1].lowercase())?.let { (a, b) ->
                    return LinkResult.Found(
                        a,
                        b,
                        name
                    )
                }
            }
        // Last resort: the view centre of a Google-style link.
        Regex("@($NUM),($NUM)").find(decoded)
            ?.let { return found(it.groupValues[1], it.groupValues[2]) }
        return null
    }

    internal fun point(lat: String, lon: String): Pair<Double, Double>? {
        val a = lat.toDoubleOrNull() ?: return null
        val b = lon.toDoubleOrNull() ?: return null
        return if (a in -90.0..90.0 && b in -180.0..180.0 && (a != 0.0 || b != 0.0)) a to b else null
    }

    /** Centre of a geohash cell (base 32, interleaved longitude and latitude bits). */
    fun geohash(hash: String): Pair<Double, Double>? {
        val alphabet = "0123456789bcdefghjkmnpqrstuvwxyz"
        var lat = -90.0 to 90.0
        var lon = -180.0 to 180.0
        var even = true
        for (c in hash) {
            val v = alphabet.indexOf(c).takeIf { it >= 0 } ?: return null
            for (bit in 4 downTo 0) {
                val on = (v shr bit) and 1 == 1
                if (even) {
                    val mid = (lon.first + lon.second) / 2; lon =
                        if (on) mid to lon.second else lon.first to mid
                } else {
                    val mid = (lat.first + lat.second) / 2; lat =
                        if (on) mid to lat.second else lat.first to mid
                }
                even = !even
            }
        }
        return (lat.first + lat.second) / 2 to (lon.first + lon.second) / 2
    }

    /** Same entry as before: short-link redirects stay behind [PlaceLinkResolve]. */
    fun resolve(url: String): LinkResult.Found? = PlaceLinkResolve.resolve(url)
}
