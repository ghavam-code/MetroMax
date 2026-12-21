package ir.metromax.online

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The server's count for this person (function app_me): the final points, medals and rank. The phone's own count is
 * shown beside it as "pending" until the rides are sent and checked (docs/DATABASE_DESIGN.md §1).
 */
data class Standing(
    val points: Int,
    val medals: Set<String>,
    val rank: Int,
    val rides: Int,
    val inCompetition: Boolean,
    /** Points already exchanged for Pro on the server (function points_to_pro); the rank still counts them. */
    val pointsSpent: Int = 0,
    /** Verification level the server holds (0 guest .. 3). */
    val kycLevel: Int = 0,
    /** Rides the server found odd: they earn their points only when an administrator approves them. */
    val ridesInReview: Int = 0,
    /** A subscription that is not a gift is running (welcome, invite and admin gifts do not count): needed to verify. */
    val paidPro: Boolean = false,
    /** Stations of accepted rides, for the stamps after a new install. Not the ride list. */
    val stations: Set<Int> = emptySet(),
    val quizPoints: Int = 0,
    val missionPoints: Int = 0,
    /** The server's invite code, kept only for a verified account. */
    val inviteCode: String? = null,
) {
    /** Points the server would still exchange. */
    val pointsLeft: Int get() = (points - pointsSpent).coerceAtLeast(0)

    companion object {
        /** Null for an answer that is not app_me's. */
        fun parse(text: String): Standing? = runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            Standing(
                points = o["points"]!!.jsonPrimitive.intOrNull!!,
                medals = o["medals"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.toSet().orEmpty(),
                rank = o["rank"]?.jsonPrimitive?.intOrNull ?: 1,
                rides = o["rides"]?.jsonPrimitive?.intOrNull ?: 0,
                inCompetition = o["in_competition"]?.jsonPrimitive?.booleanOrNull ?: false,
                pointsSpent = o["points_spent"]?.jsonPrimitive?.intOrNull ?: 0,
                kycLevel = o["kyc_level"]?.jsonPrimitive?.intOrNull ?: 0,
                ridesInReview = o["rides_in_review"]?.jsonPrimitive?.intOrNull ?: 0,
                paidPro = o["paid_pro"]?.jsonPrimitive?.booleanOrNull ?: false,
                stations = o["stations"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }?.toSet().orEmpty(),
                quizPoints = o["quiz_points"]?.jsonPrimitive?.intOrNull ?: 0,
                missionPoints = o["mission_points"]?.jsonPrimitive?.intOrNull ?: 0,
                inviteCode = o["invite_code"]?.jsonPrimitive?.contentOrNull,
            )
        }.getOrNull()
    }
}

/** The last [Standing] the server gave, kept on the phone so it shows offline too. */
class ServerStanding(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _standing = MutableStateFlow(prefs.getString(KEY, null)?.let(Standing::parse))
    val standing: StateFlow<Standing?> = _standing.asStateFlow()

    /** Cached balances and rank must not follow the next account on this installation. */
    fun clear() {
        prefs.edit().remove(KEY).apply()
        _standing.value = null
    }

    /** The confirmed count. Restore fields already saved stay, because app_me does not repeat them. */
    fun save(text: String) {
        val fresh = Standing.parse(text) ?: return
        val old = _standing.value
        write(
            fresh.copy(
                stations = old?.stations.orEmpty(),
                quizPoints = old?.quizPoints ?: 0,
                missionPoints = old?.missionPoints ?: 0,
                inviteCode = fresh.inviteCode ?: old?.inviteCode,
                medals = fresh.medals,
            )
        )
    }

    /** Stamps, quiz, missions and the invite code from app_restore. Names stay out of this plain cache. */
    fun saveRestore(restored: AccountRestore) {
        val old = _standing.value ?: return
        write(
            old.copy(
                stations = restored.stations,
                quizPoints = restored.quizPoints,
                missionPoints = restored.missionPoints,
                inviteCode = restored.inviteCode,
                medals = restored.medals.ifEmpty { old.medals },
            )
        )
    }

    private fun write(s: Standing) {
        val kept = buildJsonObject {
            put("points", s.points); put("points_spent", s.pointsSpent); put("kyc_level", s.kycLevel)
            put("rank", s.rank); put("rides", s.rides); put("in_competition", s.inCompetition)
            put("rides_in_review", s.ridesInReview); put("paid_pro", s.paidPro)
            put("medals", JsonArray(s.medals.sorted().map(::JsonPrimitive)))
            put("stations", JsonArray(s.stations.sorted().map { JsonPrimitive(it) }))
            put("quiz_points", s.quizPoints); put("mission_points", s.missionPoints)
            s.inviteCode?.let { put("invite_code", it) }
        }
        prefs.edit().putString(KEY, kept.toString()).apply()
        _standing.value = s
    }

    private companion object {
        const val PREFS = "server_standing"
        const val KEY = "me"
    }
}
