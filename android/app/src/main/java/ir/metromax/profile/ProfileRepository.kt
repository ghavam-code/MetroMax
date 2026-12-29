package ir.metromax.profile

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val Context.profileStore: DataStore<Preferences> by preferencesDataStore(
    name = "profile",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    produceMigrations = { listOf(ProfileSecrets) })

class ProfileRepository(
    private val context: Context,
    /** The server's free period (base_setting pro_for_all), laid over the stored profile. */
    private val settings: Flow<ir.metromax.online.BaseSettings>,
) {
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
        val missionPoints = intPreferencesKey("mission_points")
        val inviteCredit = intPreferencesKey("invite_credit_days")
        val devLevel = stringPreferencesKey("dev_level")
        val referredBy = stringPreferencesKey("referred_by")
        val idCard = booleanPreferencesKey("id_card_submitted")
        val license = booleanPreferencesKey("license_submitted")
    }

    private fun read(p: Preferences) = Profile(
        firstName = ProfileSecrets.read(p, Keys.first),
        lastName = ProfileSecrets.read(p, Keys.last),
        nationalId = ProfileSecrets.read(p, Keys.nationalId),
        mobile = ProfileSecrets.read(p, Keys.mobile),
        avatar = p[Keys.avatar] ?: 1,
        mobileVerified = p[Keys.mobileVerified] ?: false,
        identityVerified = p[Keys.identityVerified] ?: false,
        proUntil = p[Keys.proUntil] ?: 0,
        quizPoints = p[Keys.quizPoints] ?: 0,
        quizCorrect = p[Keys.quizCorrect] ?: 0,
        missionPoints = p[Keys.missionPoints] ?: 0,
        inviteCreditDays = p[Keys.inviteCredit] ?: 0,
        devLevel = p[Keys.devLevel].orEmpty(),
        referredBy = p[Keys.referredBy].orEmpty(),
        idCardSubmitted = p[Keys.idCard] ?: false,
        licenseSubmitted = p[Keys.license] ?: false,
    )

    val profile: Flow<Profile> = combine(
        context.profileStore.data.map(::read).flowOn(Dispatchers.IO),
        settings
    ) { p, settings ->
        // Pro and verification stay independent (owner, Dec 2026): free period and paid Pro do not need KYC.
        p.copy(openAccess = settings.proForAll, rules = settings.rules)
    }

    /** Clear identity, verification, paid access and personal fields together on account change. */
    suspend fun signOut() {
        context.profileStore.edit { it.clear() }
    }

    suspend fun update(transform: (Profile) -> Profile) = write(null, transform)

    /** Only an authenticated restore for the current token may supply verified identity fields together. */
    internal suspend fun restore(level: Int, phone: String, code: String, transform: (Profile) -> Profile) =
        write({ it.reconcileIdentity(level, phone, code) }, transform)

    private suspend fun write(identity: ((Profile) -> Profile)?, transform: (Profile) -> Profile) {
        val policy = settings.first()
        context.profileStore.edit { p ->
            val old = read(p).copy(openAccess = policy.proForAll, rules = policy.rules)
            var new = transform(old)
            // Once verified, the code and the mobile stay as they were for good (owner, Dec 2026).
            if (old.mobileVerified && old.identityVerified) {
                if (old.nationalId.isNotEmpty()) new = new.copy(nationalId = old.nationalId)
                if (old.mobile.isNotEmpty()) new = new.copy(mobile = old.mobile)
            }
            new = if (identity == null) new.checkedIdentity(old) else identity(new)
            // Pro avatars only while Pro.
            // (the development "as a plain user" switch must not strip a Pro avatar for good)
            if (!Avatars.allowed(
                    new.avatar,
                    AccessPolicy.allows(new.realAccess(), Feature.PRO_AVATARS)
                )
            ) new = new.copy(avatar = 1)
            if (new.firstName != old.firstName) ProfileSecrets.write(p, Keys.first, new.firstName)
            if (new.lastName != old.lastName) ProfileSecrets.write(p, Keys.last, new.lastName)
            if (new.nationalId != old.nationalId) ProfileSecrets.write(
                p,
                Keys.nationalId,
                new.nationalId
            )
            if (new.mobile != old.mobile) ProfileSecrets.write(p, Keys.mobile, new.mobile)
            p[Keys.avatar] = new.avatar
            p[Keys.mobileVerified] = new.mobileVerified
            p[Keys.identityVerified] = new.identityVerified
            p[Keys.proUntil] = new.proUntil
            p[Keys.quizPoints] = new.quizPoints
            p[Keys.quizCorrect] = new.quizCorrect
            p[Keys.missionPoints] = new.missionPoints
            p[Keys.inviteCredit] = new.inviteCreditDays.coerceAtLeast(0)
            p[Keys.devLevel] = new.devLevel
            p[Keys.referredBy] = new.referredBy
            p[Keys.idCard] = new.idCardSubmitted
            p[Keys.license] = new.licenseSubmitted
        }
    }
}
