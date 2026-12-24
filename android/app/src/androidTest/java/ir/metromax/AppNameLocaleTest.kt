package ir.metromax

import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** The installed package keeps its Persian name when the configuration language is English or Persian. */
@RunWith(AndroidJUnit4::class)
class AppNameLocaleTest {
    @Test
    fun appNameStaysPersianInEnglishAndPersian() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val expected = base.packageManager.getApplicationLabel(base.applicationInfo).toString()
        assertFalse(expected.any { it in 'A'..'Z' || it in 'a'..'z' })
        assertEquals(expected, label(base, Locale.ENGLISH))
        assertEquals(expected, label(base, Locale("fa")))
        assertEquals(expected, base.getString(R.string.app_name))
        assertEquals("مترومکس", base.getString(R.string.oem_app_name))
    }

    private fun label(base: android.content.Context, locale: Locale): String {
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        val localized = base.createConfigurationContext(config)
        return localized.getString(R.string.app_name)
    }
}
