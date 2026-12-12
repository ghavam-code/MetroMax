package ir.metromax.profile

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import ir.metromax.security.SecretBox

/** Migrates the four identity fields together before the first profile read and seals future edits with Keystore. */
internal object ProfileSecrets : DataMigration<Preferences> {
    private val fields =
        listOf("first_name", "last_name", "national_id", "mobile").map(::stringPreferencesKey)

    private fun sealedKey(field: Preferences.Key<String>) =
        stringPreferencesKey("sealed_" + field.name)

    override suspend fun shouldMigrate(currentData: Preferences) =
        fields.any { currentData[it] != null }

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply {
            for (field in fields) {
                currentData[field]?.let { value ->
                    write(this, field, value)
                    remove(field)
                }
            }
        }

    override suspend fun cleanUp() = Unit

    fun read(p: Preferences, field: Preferences.Key<String>): String =
        p[sealedKey(field)]?.let { checkNotNull(SecretBox.open(it)) { "Profile decryption failed" } }
            .orEmpty()

    fun write(p: MutablePreferences, field: Preferences.Key<String>, value: String) {
        if (value.isEmpty()) p.remove(sealedKey(field)) else p[sealedKey(field)] =
            SecretBox.seal(value)
    }
}
