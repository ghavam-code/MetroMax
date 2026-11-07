package ir.metroyab.profile

import ir.metroyab.BuildExpiry
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/*
 * The passenger's profile. Personal data (national code, mobile) stays on the phone until
 * a server exists; identity checks (Shahkar: national code <-> mobile owner), the SMS code
 * and payments all need that server, so they sit behind [AccountService] whose local
 * implementation says so instead of pretending.
 */

data class Profile(
    val firstName: String = "",
    val lastName: String = "",
    val nationalId: String = "",
    val mobile: String = "",
    /** 1..[Avatars.COUNT]; 1 and 2 are free. */
    val avatar: Int = 1,
    val mobileVerified: Boolean = false,
    /** National code matched to the mobile's owner (Shahkar). */
    val identityVerified: Boolean = false,
    /** Pro subscription valid until (epoch ms; 0 = none). */
    val proUntil: Long = 0,
    /** Points won in the train quizzes, and right answers given. */
    val quizPoints: Int = 0,
    val quizCorrect: Int = 0,
    /** Invite code of the friend who introduced this user (both get 30 days Pro once confirmed). */
    val referredBy: String = "",
) {
    val displayName: String get() = "$firstName $lastName".trim()
    /** Pro by subscription, or for everybody while the trial build runs ([BuildExpiry]). */
    fun isPro(now: Long = System.currentTimeMillis()) = proUntil > now || BuildExpiry.trialPro()

    /** When Pro ends: the later of the subscription and the trial. */
    fun proEnd(): Long = maxOf(proUntil, if (BuildExpiry.trialPro()) BuildExpiry.EXPIRES_AT_MS else 0L)

    /** Mobile confirmed by SMS and national code matched to it: needed for invites, Pro and the wallet. */
    val verified: Boolean get() = mobileVerified && identityVerified
}

private val Context.profileStore: DataStore<Preferences> by preferencesDataStore(name = "profile")

class ProfileRepository(private val context: Context) {
    private object Keys {
        val first = stringPreferencesKey("first_name")
        val last = stringPreferencesKey("last_name")
        val nationalId = stringPreferencesKey("national_id")
        val mobile = stringPreferencesKey("mobile")
        val avatar = intPreferencesKey("avatar")
        val mobileVerified = booleanPreferencesKey("mobile_verified")
        val identityVerified = booleanPreferencesKey("identity_verified")
        val proUntil = longPreferencesKey("pro_until")
        val quizPoints = intPreferencesKey("quiz_points")
        val quizCorrect = intPreferencesKey("quiz_correct")
        val referredBy = stringPreferencesKey("referred_by")
    }

    private fun read(p: Preferences) = Profile(
        firstName = p[Keys.first].orEmpty(),
        lastName = p[Keys.last].orEmpty(),
        nationalId = p[Keys.nationalId].orEmpty(),
        mobile = p[Keys.mobile].orEmpty(),
        avatar = p[Keys.avatar] ?: 1,
        mobileVerified = p[Keys.mobileVerified] ?: false,
        identityVerified = p[Keys.identityVerified] ?: false,
        proUntil = p[Keys.proUntil] ?: 0,
        quizPoints = p[Keys.quizPoints] ?: 0,
        quizCorrect = p[Keys.quizCorrect] ?: 0,
        referredBy = p[Keys.referredBy].orEmpty(),
    )

    val profile: Flow<Profile> = context.profileStore.data.map(::read)

    suspend fun update(transform: (Profile) -> Profile) {
        context.profileStore.edit { p ->
            val old = read(p)
            var new = transform(old)
            // A changed number or code is no longer verified.
            if (new.mobile != old.mobile) new = new.copy(mobileVerified = false, identityVerified = false)
            if (new.nationalId != old.nationalId) new = new.copy(identityVerified = false)
            // Pro avatars only while Pro.
            if (!Avatars.allowed(new.avatar, new.isPro())) new = new.copy(avatar = 1)
            p[Keys.first] = new.firstName
            p[Keys.last] = new.lastName
            p[Keys.nationalId] = new.nationalId
            p[Keys.mobile] = new.mobile
            p[Keys.avatar] = new.avatar
            p[Keys.mobileVerified] = new.mobileVerified
            p[Keys.identityVerified] = new.identityVerified
            p[Keys.proUntil] = new.proUntil
            p[Keys.quizPoints] = new.quizPoints
            p[Keys.quizCorrect] = new.quizCorrect
            p[Keys.referredBy] = new.referredBy
        }
    }
}

object Validators {
    /** Iranian national code: 10 digits with the official check digit. */
    fun nationalId(code: String): Boolean {
        val d = latin(code).trim()
        if (d.length != 10 || d.any { !it.isDigit() } || d.all { it == d[0] }) return false
        val sum = (0 until 9).sumOf { (d[it] - '0') * (10 - it) }
        val r = sum % 11
        val check = d[9] - '0'
        return if (r < 2) check == r else check == 11 - r
    }

    /** Iranian mobile: 09xxxxxxxxx (also accepts +98 / 0098 / 98 prefixes). */
    fun mobile(number: String): Boolean = normalizeMobile(number) != null

    fun normalizeMobile(number: String): String? {
        var n = latin(number).filter { it.isDigit() || it == '+' }
        n = when {
            n.startsWith("+98") -> "0" + n.drop(3)
            n.startsWith("0098") -> "0" + n.drop(4)
            n.startsWith("98") && n.length == 12 -> "0" + n.drop(2)
            n.startsWith("9") && n.length == 10 -> "0$n"
            else -> n
        }
        return n.takeIf { Regex("^09\\d{9}$").matches(it) }
    }

    fun latin(s: String) = s.map { ch ->
        when (ch) {
            in '۰'..'۹' -> '0' + (ch - '۰')
            in '٠'..'٩' -> '0' + (ch - '٠')
            else -> ch
        }
    }.joinToString("")
}

/** Avatar families; each has its own frame colours (rarity). */
enum class AvatarGroup(val rarity: Rarity) {
    FREE(Rarity.COMMON), IRAN(Rarity.LEGENDARY), WORLD(Rarity.EPIC), SPORT(Rarity.RARE), WORK(Rarity.RARE), CREATURE(Rarity.EPIC)
}

enum class Rarity { COMMON, RARE, EPIC, LEGENDARY }

/**
 * One avatar: a 3D character with an optional emblem in the corner (Arash's bow, Kaveh's
 * hammer...) that makes heroes out of generic figures. [emblem] = 0 for none.
 */
data class Avatar(val id: Int, val title: String, val group: AvatarGroup, @param:DrawableRes val image: Int, @param:DrawableRes val emblem: Int)

/** 100 avatars (Microsoft Fluent Emoji 3D, MIT): the first two free, the rest for Pro. */
object Avatars {
    val all: List<Avatar> get() = AvatarCatalog.all
    val COUNT: Int get() = all.size
    const val FREE = 2

    fun get(n: Int): Avatar = all[(n - 1).coerceIn(0, all.lastIndex)]

    @DrawableRes
    fun drawable(n: Int): Int = get(n).image

    fun isFree(n: Int) = n in 1..FREE
    fun allowed(n: Int, pro: Boolean) = n in 1..COUNT && (pro || isFree(n))
}

/**
 * Subscription plans. Prices are placeholders to be set by the business (one place);
 * buying needs a payment gateway / store billing, which needs the server.
 */
data class ProPlan(val id: String, val months: Int, val priceToman: Long) {
    /** Renewing while still Pro: [ProPlans.RENEW_DISCOUNT_PERCENT] off. */
    fun price(renewal: Boolean): Long = if (renewal) priceToman * (100 - ProPlans.RENEW_DISCOUNT_PERCENT) / 100 else priceToman
}

object ProPlans {
    const val RENEW_DISCOUNT_PERCENT = 10

    /** A renewal is added after the current end, never instead of it. */
    fun extend(proUntil: Long, months: Int, now: Long = System.currentTimeMillis()): Long =
        maxOf(proUntil, now) + months * 30L * 24 * 3600 * 1000

    val all = listOf(
        ProPlan("pro_1m", 1, 49_000),
        ProPlan("pro_3m", 3, 129_000),
        ProPlan("pro_12m", 12, 399_000),
    )
}

/** What the server will do; the local stand-in says it is not there yet. */
sealed interface AccountResult {
    data object Ok : AccountResult
    /** No server: the step cannot be done yet. */
    data object NeedsServer : AccountResult
    data class Failed(val reason: String) : AccountResult
}

interface AccountService {
    val online: Boolean
    /** Sends a one-time code by SMS. */
    suspend fun requestCode(mobile: String): AccountResult
    suspend fun verifyCode(mobile: String, code: String): AccountResult
    /** Shahkar: does [nationalId] own [mobile]? */
    suspend fun verifyIdentity(nationalId: String, mobile: String): AccountResult
    /** Starts the payment for [plan] ([renewal]: discounted); on success the server extends Pro. */
    suspend fun buy(plan: ProPlan, renewal: Boolean): AccountResult
    /** Registers [code] as this user's inviter; the server gives both 30 days of Pro. */
    suspend fun redeemInvite(code: String): AccountResult
}

class LocalAccountService : AccountService {
    override val online = false
    override suspend fun requestCode(mobile: String) = AccountResult.NeedsServer
    override suspend fun verifyCode(mobile: String, code: String) = AccountResult.NeedsServer
    override suspend fun verifyIdentity(nationalId: String, mobile: String) = AccountResult.NeedsServer
    override suspend fun buy(plan: ProPlan, renewal: Boolean) = AccountResult.NeedsServer
    override suspend fun redeemInvite(code: String) = AccountResult.NeedsServer
}

/**
 * Admin phones (approve shops, test Pro) until roles live on the server: matched by the
 * install id's prefix, as on the PC tools (`devices --role admin`).
 */
/**
 * Invites: everyone has a short code from their install id; a friend who signs up with it
 * and the inviter both get [REWARD_DAYS] of Pro (granted by the server, which can check the
 * new account is real). The link opens the app on `metroyab://invite/CODE`.
 */
object Invites {
    const val REWARD_DAYS = 30
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun codeFor(deviceId: String): String {
        var h = 1125899906842597L
        deviceId.forEach { h = 31 * h + it.code }
        return buildString { repeat(6) { append(ALPHABET[((h ushr (it * 5)) and 31).toInt() % ALPHABET.length]) } }
    }

    fun link(code: String) = "metroyab://invite/$code"

    fun isCode(text: String) = Regex("^[A-Z2-9]{6}$").matches(text.trim().uppercase())
}

object AdminAccess {
    private val prefixes = listOf("c36805bd")
    fun isAdmin(deviceId: String?) = deviceId != null && prefixes.any(deviceId::startsWith)
}
