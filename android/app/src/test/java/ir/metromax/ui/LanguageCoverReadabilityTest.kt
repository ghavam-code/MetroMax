package ir.metromax.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The language-switch cover must use a readable theme colour and the app logo. */
class LanguageCoverReadabilityTest {
    @Test
    fun coverUsesOnSurfaceAndLogo() {
        val src = File(repoRoot(), "android/app/src/main/java/ir/metromax/ui/LanguageSwitchCover.kt").readText()
        assertTrue(src.contains("MaterialTheme.colorScheme.onSurface"))
        assertTrue(src.contains("MaterialTheme.colorScheme.surface"))
        assertTrue(src.contains("Logo("))
        assertTrue(!src.contains("Color.Black") && !src.contains("0xFF000000"))
    }

    @Test
    fun darkOnSurfaceIsLightEnoughToRead() {
        val theme = File(repoRoot(), "android/app/src/main/java/ir/metromax/ui/theme/Theme.kt").readText()
        assertTrue(theme.contains("onSurface = Color(0xFFF4F8FF)"))
        assertTrue(theme.contains("surface = Color(0xFF08172A)"))
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (true) {
            if (File(dir, "android/app/src/main/java/ir/metromax").isDirectory) return dir
            dir = dir.parentFile ?: error("MetroMax repo root not found")
        }
    }
}
