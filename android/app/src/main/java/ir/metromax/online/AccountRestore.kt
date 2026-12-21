package ir.metromax.online

import ir.metromax.missions.MissionProgress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One mission row the server holds for the current period. */
data class RestoredMission(
    val missionId: String,
    val periodKey: String,
    val progress: Int,
    val claimed: Boolean,
)

/**
 * What [app_restore] gives a phone after a new install: the account, not the ride list, the travel analysis
 * or the favourite trips.
 */
data class AccountRestore(
    val firstName: String,
    val lastName: String,
    val avatar: Int?,
    val kycLevel: Int,
    val mobile: String,
    val nationalCode: String,
    val inviteCode: String?,
    val quizPoints: Int,
    val quizCorrect: Int,
    val missionPoints: Int,
    val missions: List<RestoredMission>,
    val stations: Set<Int>,
    val medals: Set<String>,
) {
    companion object {
        fun parse(text: String): AccountRestore? = runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            AccountRestore(
                firstName = o["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                lastName = o["last_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                avatar = o["avatar_id"]?.jsonPrimitive?.intOrNull,
                kycLevel = o["kyc_level"]?.jsonPrimitive?.intOrNull ?: 0,
                mobile = o["mobile"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                nationalCode = o["national_code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                inviteCode = o["invite_code"]?.jsonPrimitive?.contentOrNull,
                quizPoints = o["quiz_points"]?.jsonPrimitive?.intOrNull ?: 0,
                quizCorrect = o["quiz_correct"]?.jsonPrimitive?.intOrNull ?: 0,
                missionPoints = o["mission_points"]?.jsonPrimitive?.intOrNull ?: 0,
                missions = o["missions"]?.jsonArray?.mapNotNull { item ->
                    val m = item.jsonObject
                    val id = m["mission_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    RestoredMission(
                        id,
                        m["period_key"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        m["progress"]?.jsonPrimitive?.intOrNull ?: 0,
                        m["claimed"]?.jsonPrimitive?.booleanOrNull == true,
                    )
                }.orEmpty(),
                stations = o["stations"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }?.toSet().orEmpty(),
                medals = o["medals"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet().orEmpty(),
            )
        }.getOrNull()
    }
}

/** Station stamps and line medals: this phone's rides together with what the server already holds. */
object CollectionRestore {
    fun visited(local: Set<Int>, server: Set<Int>) = local + server
    fun badges(local: Set<String>, server: Set<String>) = local + server

    /** Server progress fills a fresh install; a higher local count of the same period stays. */
    fun missions(local: Map<String, MissionProgress>, server: List<RestoredMission>): Map<String, MissionProgress> {
        val next = local.toMutableMap()
        for (row in server) {
            val old = next[row.missionId]
            if (old != null && old.periodKey == row.periodKey) {
                next[row.missionId] = old.copy(
                    count = maxOf(old.count, row.progress),
                    claimed = old.claimed || row.claimed,
                )
            } else if (old == null || old.periodKey != row.periodKey) {
                next[row.missionId] = MissionProgress(row.periodKey, row.progress, row.claimed)
            }
        }
        return next
    }
}

/** The headline is the server's points. What has not reached the server is only the waiting line. */
object ShownPoints {
    fun main(server: Int?) = server ?: 0

    fun waiting(unsentRidePoints: Int, localQuiz: Int, serverQuiz: Int?, localMission: Int, serverMission: Int?): Int {
        val quiz = if (serverQuiz == null) localQuiz else (localQuiz - serverQuiz).coerceAtLeast(0)
        val mission = if (serverMission == null) localMission else (localMission - serverMission).coerceAtLeast(0)
        return unsentRidePoints + quiz + mission
    }
}
