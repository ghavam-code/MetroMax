package ir.metromax.online

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks missing and whitespace-only configuration without loading any real account credentials. */
class AdminCredentialsTest {
    @Test
    fun requiresBothAccountFields() {
        for (blank in listOf("", " ", "\t\n")) {
            assertFalse(AdminCredentials.areConfigured(blank, "example-password"))
            assertFalse(AdminCredentials.areConfigured("admin@example.com", blank))
        }
        assertFalse(AdminCredentials.areConfigured("", ""))
    }

    @Test
    fun acceptsConfiguredCredentialsIncludingSurroundingSpaces() {
        assertTrue(AdminCredentials.areConfigured("admin@example.com", "example-password"))
        assertTrue(AdminCredentials.areConfigured(" admin@example.com ", " example-password "))
    }
}
