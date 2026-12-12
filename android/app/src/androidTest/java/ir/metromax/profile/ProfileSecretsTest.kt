package ir.metromax.profile

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Migrating an old profile must preserve the identity and remove its readable fields together. */
class ProfileSecretsTest {
    @Test
    fun migratedIdentityCanBeReadAgainOnlyThroughKeystore() = runBlocking {
        val mobile = stringPreferencesKey("mobile")
        val input = mutablePreferencesOf(mobile to "09000000000")
        assertTrue(ProfileSecrets.shouldMigrate(input))
        val migrated = ProfileSecrets.migrate(input)
        assertNull(migrated[mobile])
        assertFalse(migrated.asMap().containsValue("09000000000"))
        assertEquals("09000000000", ProfileSecrets.read(migrated, mobile))
        assertFalse(ProfileSecrets.shouldMigrate(migrated))
    }
}
