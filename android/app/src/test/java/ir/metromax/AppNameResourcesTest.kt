package ir.metromax

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The launcher and in-app title stay the Persian brand in both languages. English resources
 * must not override [app_name] or [oem_app_name].
 */
class AppNameResourcesTest {
    @Test
    fun passengerNameStaysPersianAndUntranslated() {
        assertFixedName("user", "مترومکس")
    }

    @Test
    fun adminNameStaysPersianAndUntranslated() {
        assertFixedName("admin", "مترومکس مدیریت")
    }

    @Test
    fun sharedOpeningNameStaysPersianAndUntranslated() {
        val fa = string(values("main"), "oem_app_name")
        assertEquals("مترومکس", fa.text)
        assertFalse(fa.translatable)
        assertFalse(hasKey(valuesEn("main"), "oem_app_name"))
        assertFalse(hasKey(valuesEn("main"), "app_name"))
    }

    private fun assertFixedName(flavor: String, expected: String) {
        val fa = string(values(flavor), "app_name")
        assertEquals(expected, fa.text)
        assertFalse(fa.translatable)
        assertFalse(hasKey(valuesEn(flavor), "app_name"))
        val english = valuesEn(flavor).readText()
        assertFalse(english.contains("MetroMax"))
        assertTrue(fa.text.none { it in 'A'..'Z' || it in 'a'..'z' })
    }

    private data class Found(val text: String, val translatable: Boolean)

    private fun string(file: File, name: String): Found {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.documentElement.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeName != "string") continue
            if (n.attributes?.getNamedItem("name")?.nodeValue != name) continue
            val translatable = n.attributes?.getNamedItem("translatable")?.nodeValue != "false"
            return Found(n.textContent.trim(), translatable)
        }
        error("$name missing in ${file.path}")
    }

    private fun hasKey(file: File, name: String): Boolean {
        if (!file.isFile) return false
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.documentElement.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.attributes?.getNamedItem("name")?.nodeValue == name) return true
        }
        return false
    }

    private fun values(flavor: String) = if (flavor == "main") {
        File(repoRoot(), "android/app/src/main/res/values/strings_settings.xml")
    } else {
        File(repoRoot(), "android/app/src/$flavor/res/values/strings.xml")
    }

    private fun valuesEn(flavor: String) = when (flavor) {
        "main" -> File(repoRoot(), "android/app/src/main/res/values-en/strings_settings.xml")
        else -> File(repoRoot(), "android/app/src/$flavor/res/values-en/strings.xml")
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (true) {
            if (File(dir, "android/app/src/main/java/ir/metromax").isDirectory) return dir
            dir = dir.parentFile ?: error("MetroMax repo root not found")
        }
    }
}
