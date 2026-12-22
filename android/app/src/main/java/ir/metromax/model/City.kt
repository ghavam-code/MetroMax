package ir.metromax.model

/**
 * The city whose metro the app shows (Settings). The reference DB holds every city; [ReferenceBuilder][ir.metromax.data.reference.ReferenceBuilder]
 * keeps only the lines of the chosen one's [networks], so detection, the map, the planner and the lists see that city alone.
 *
 * The PC tools' twin is tools/metro_tools/cities.py (same origins, boxes and files; tools/tests/test_cities.py checks it).
 */
enum class City(val id: String, val nameFa: String, val nameEn: String, val networks: Set<String>, val map: CityMap) {
    TEHRAN(
        "tehran", "تهران و کرج", "Tehran and Karaj", setOf("متروی تهران", "متروی کرج", Line.BRT_NETWORK),
        CityMap(
            35.7,
            51.4,
            35.38,
            50.68,
            35.99,
            51.65,
            "map/tehran.bin",
            "map/boundaries.bin",
            setOf("استان تهران", "استان البرز", "شهر تهران", "کرج", "پرند"),
            startStationId = 92,
            startScale = 0.0263f,
            signPlacements = mapOf(
                16 to SignPlacement(
                    SignPlacement.Mode.BELOW,
                    nudgeDownDp = 6f,
                    nudgeRightDp = -34f
                ),  // Bimeh: below-left, off lines 4 and 4M
                17 to SignPlacement(SignPlacement.Mode.FLAT_BESIDE),               // Azadi: as it was
                13 to SignPlacement(SignPlacement.Mode.BELOW),                     // Sadeghiyeh: both below, the name above
                14 to SignPlacement(SignPlacement.Mode.LEFT),                      // Allameh Ja'fari: left, pointing right
                3 to SignPlacement(SignPlacement.Mode.BELOW),                      // Golshahr: both below, off the lines
            )
        ),
    ),
    MASHHAD(
        "mashhad", "مشهد", "Mashhad", setOf("متروی مشهد"),
        CityMap(
            36.30,
            59.58,
            36.17,
            59.38,
            36.43,
            59.76,
            "map/mashhad.bin",
            "map/mashhad_borders.bin"
        )
    ),
    ISFAHAN(
        "isfahan", "اصفهان", "Isfahan", setOf("متروی اصفهان"),
        CityMap(
            32.66,
            51.66,
            32.55,
            51.54,
            32.78,
            51.78,
            "map/isfahan.bin",
            "map/isfahan_borders.bin"
        )
    ),
    SHIRAZ(
        "shiraz", "شیراز", "Shiraz", setOf("متروی شیراز"),
        CityMap(
            29.62,
            52.52,
            29.50,
            52.38,
            29.74,
            52.66,
            "map/shiraz.bin",
            "map/shiraz_borders.bin"
        )
    ),
    TABRIZ(
        "tabriz", "تبریز", "Tabriz", setOf("متروی تبریز"),
        CityMap(
            38.05,
            46.29,
            37.97,
            46.14,
            38.13,
            46.44,
            "map/tabriz.bin",
            "map/tabriz_borders.bin"
        )
    );

    /** Does [network] (a line's) belong here? Tehran also takes lines of no known city (old data). */
    fun owns(network: String): Boolean =
        network in networks || (this == TEHRAN && entries.none { network in it.networks })

    companion object {
        val Default = TEHRAN

        fun of(id: String?): City = entries.firstOrNull { it.id == id } ?: Default
    }
}

/**
 * A city's geographic map: the plane's origin [lat0]/[lon0] (its middle, see [MapPlane]), the box its streets were
 * fetched for and the map can be panned over ([south]..[north], [west]..[east]), its street map and border files in
 * the assets, the borders drawn ([bordersShown]: names; empty = all in the file) and, optionally, the station the map
 * opens on with its scale (pixels per metre); without one the map opens on the whole network.
 */
data class CityMap(
    val lat0: Double,
    val lon0: Double,
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double,
    val roadsAsset: String,
    val bordersAsset: String,
    val bordersShown: Set<String> = emptySet(),
    val startStationId: Int? = null,
    val startScale: Float? = null,
    /** Countdown signs placed by hand at some termini (station id -> placement); the others follow the general rule. */
    val signPlacements: Map<Int, SignPlacement> = emptyMap(),
)
