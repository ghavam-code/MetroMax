package ir.metromax.online

import ir.metromax.profile.Feature
import ir.metromax.profile.Need
import ir.metromax.profile.ProPlan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** One row of `all_section_isactive_subscription_account`, as `app_settings_snapshot` sends it. */
data class SectionPolicy(
    val active: Boolean,
    val subscription: String,
    val account: String,
)

/**
 * The server's settings (table base_setting: one row per setting, owner Dec 2026). A name the app does not know is
 * ignored and a row that is missing falls back to the app's own default, so the server can never break the app.
 * Section access comes from the snapshot's `sections`, which the server reads from the policy table.
 */
data class BaseSettings(
    private val ints: Map<String, Long> = emptyMap(),
    private val texts: Map<String, String> = emptyMap(),
    val subscriptionPlans: List<ProPlan> = ir.metromax.profile.ProPlans.all,
    private val sections: Map<String, SectionPolicy> = emptyMap(),
) {
    private val hasPolicy = sections.isNotEmpty()

    /** Missing fields in a partially downloaded policy and unknown values keep that capability closed. */
    val rules: Map<Feature, Need?> = Feature.entries.associateWith { feature ->
        val policy = sections[feature.setting]
        if (!hasPolicy) {
            if (feature == Feature.WALLET_PAY && !walletEnabled) null else feature.need
        } else if (policy == null) {
            null
        } else {
            val level = when (policy.account) {
                "NotVerify" -> 0; "Verify_1" -> 1; "Verify_2" -> 2; "Verify_3" -> 3; else -> -1
            }
            Need.entries.firstOrNull {
                policy.active && policy.subscription in setOf(
                    "free",
                    "pro"
                ) && it.pro == (policy.subscription == "pro") && it.kyc == level
            }
        }
    }

    /** A truncated server response must never replace a complete settings snapshot on the phone. */
    internal fun completeSnapshot(): Boolean =
        PRO_FOR_ALL in ints && VersionReminder.accepts(texts["min_version_Mandatory"]) &&
                VersionReminder.accepts(texts["min_version_Optional"]) &&
                Feature.entries.all { it.setting in sections }

    val companionCount: Int
        get() {
            val on = sections["Companions"]?.active
                ?: if (sections.isEmpty()) int("local_companions_enabled", 1) == 1L else false
            return if (on) int("local_companions_count", 2).coerceIn(2, 3).toInt() else 0
        }
    val publishedVersion get() = texts["last_Version_avaible_for_updateing"]
    val minVersion: Int get() = int(MIN_VERSION, 0).toInt()
    val mandatoryVersion: String?
        get() = texts["min_version_Mandatory"]?.takeIf { VersionReminder.below(ir.metromax.BuildConfig.VERSION_NAME, it) }
            ?.let(VersionReminder::display)

    val minimumRunnableVersion: String?
        get() = texts["min_version_Optional"] ?: texts["min_version_runable_app"]

    /** Runtime release gate. The optional numeric policy also applies at the main entry point. */
    fun requiresUpdate(includeVersionCode: Boolean = false): Boolean =
        !ir.metromax.BuildConfig.DEBUG && (updateRequired(ir.metromax.BuildConfig.VERSION_NAME) ||
                (includeVersionCode && minVersion > ir.metromax.BuildConfig.VERSION_CODE))

    fun updateRequired(version: String): Boolean =
        VersionReminder.below(version, texts["min_version_Mandatory"])

    val sendRecentBugs: Boolean get() = int("Send_100_Recently_BugApp_to_Server", 0) == 1L
    /** Owner switch for Crashlytics and Performance. Missing or malformed settings cannot authorize telemetry. */
    val firebaseReports: Boolean get() = int(FIREBASE_REPORTS, 0) == 1L
    val chatEnabled: Boolean
        get() = sections["ChatGame"]?.active
            ?: if (sections.isEmpty()) int(CHAT_ENABLED, 1) == 1L else false
    val gamesEnabled: Boolean
        get() = sections["Game"]?.active
            ?: if (sections.isEmpty()) int(GAMES_ENABLED, 1) == 1L else false
    val walletEnabled: Boolean
        get() = sections["WalletPay"]?.active
            ?: if (sections.isEmpty()) int(WALLET_ENABLED, 0) == 1L else false
    val maintenance: Boolean get() = int(MAINTENANCE, 0) != 0L
    val maintenanceText: String get() = texts[MAINTENANCE].orEmpty()

    /** The free period: the Pro features for everyone (verifying still needs a bought subscription). */
    val proForAll: Boolean get() = int(PRO_FOR_ALL, int("pro_for_all", 0)) == 1L

    fun int(name: String, default: Long): Long = ints[name] ?: default

    companion object {
        const val MIN_VERSION = "min_version"
        const val CHAT_ENABLED = "chat_enabled"
        const val GAMES_ENABLED = "games_enabled"
        const val WALLET_ENABLED = "wallet_enabled"
        const val MAINTENANCE = "maintenance"
        const val PRO_FOR_ALL = "Skipping_pro_and_enable_pro_for_all"

        /** 1: chat goes through the server (0: kept on the phone). */
        const val CHAT_ONLINE = "chat_online"
        const val FIREBASE_REPORTS = "firebase_reports"

        private val json = Json { ignoreUnknownKeys = true }

        /** The rows as PostgREST returns them; a damaged answer gives the defaults. */
        fun parse(text: String): BaseSettings = decoded(text) ?: BaseSettings()

        internal fun decoded(text: String): BaseSettings? = runCatching {
            val payload = json.parseToJsonElement(text)
            val snapshot = payload as? JsonObject
            val rows =
                if (snapshot == null) payload as JsonArray else snapshot.getValue("settings") as JsonArray
            val ints = HashMap<String, Long>()
            val texts = HashMap<String, String>()
            var reportsSeen = false
            for (row in rows) {
                val o = row.jsonObject
                val name = o["name"]?.jsonPrimitive?.contentOrNull ?: continue
                if (name == FIREBASE_REPORTS) {
                    // Only one unquoted JSON integer can authorize reporting.
                    ints[name] = if (!reportsSeen && o["int_value"]?.toString() == "1") 1L else 0L
                    reportsSeen = true
                    continue
                }
                o["int_value"]?.jsonPrimitive?.longOrNull?.let { ints[name] = it }
                o["text_value"]?.jsonPrimitive?.contentOrNull?.let { texts[name] = it }
            }
            if (snapshot == null) return@runCatching BaseSettings(ints, texts)
            val sections = LinkedHashMap<String, SectionPolicy>()
            for (row in snapshot.getValue("sections") as JsonArray) {
                val section = row.jsonObject
                val key = section.getValue("section_key").jsonPrimitive.content
                require(sections.put(key, SectionPolicy(
                    active = requireNotNull(section.getValue("is_active").jsonPrimitive.booleanOrNull),
                    subscription = section.getValue("subscription").jsonPrimitive.content.also {
                        require(it in setOf("free", "pro"))
                    },
                    account = section.getValue("account").jsonPrimitive.content.also {
                        require(it in setOf("NotVerify", "Verify_1", "Verify_2", "Verify_3"))
                    },
                )) == null)
            }
            val ids = mutableSetOf<String>()
            val plans = (snapshot.getValue("plans") as JsonArray).mapNotNull { row ->
                val plan = row.jsonObject
                val id = plan.getValue("plan_id").jsonPrimitive.content
                require(ids.add(id))
                if (!requireNotNull(plan.getValue("is_active").jsonPrimitive.booleanOrNull)) return@mapNotNull null
                fun number(key: String) =
                    requireNotNull(plan.getValue(key).jsonPrimitive.longOrNull)

                val months = number("duration_months").also { require(it in 1..120) }
                val price = number("price_toman").also { require(it in 30..1_000_000_000) }
                val purchase = number("purchase_discount_percent").also { require(it in 0..100) }
                val renew = number("renewal_discount_percent").also { require(it in 0..100) }
                ProPlan(id, months.toInt(), price, purchase.toInt(), renew.toInt())
            }
            require(ids.isNotEmpty())
            BaseSettings(ints, texts, plans, sections)
        }.getOrNull()
    }
}
