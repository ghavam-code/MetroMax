package ir.metroyab.profile

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.profileStore: DataStore<Preferences> by preferencesDataStore(name = "profile", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })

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
