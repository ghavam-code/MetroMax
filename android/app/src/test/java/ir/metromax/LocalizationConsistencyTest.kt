package ir.metromax

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** JVM check that English resources cover every default key. Complements tools/check_localization.py. */
class LocalizationConsistencyTest {
    @Test
    fun englishResourcesCoverDefaultKeys() {
        val repo = repoRoot()
        val missing = mutableListOf<String>()
        check(File(repo, "android/app/src/main/res/values"), File(repo, "android/app/src/main/res/values-en"), missing)
        check(File(repo, "android/app/src/admin/res/values"), File(repo, "android/app/src/admin/res/values-en"), missing)
        check(File(repo, "android/app/src/user/res/values"), File(repo, "android/app/src/user/res/values-en"), missing)
        val enSettings = File(repo, "android/app/src/main/res/values-en/strings_settings.xml").readText()
        if (!enSettings.contains("زبان برنامه را انتخاب کنید")) missing += "values-en language_hint must stay Persian"
        if (!enSettings.contains(">زبان<")) missing += "values-en language_title must stay Persian"
        if (!enSettings.contains("ادامه / Continue")) missing += "language_continue_both missing"
        assertTrue(missing.joinToString("\n"), missing.isEmpty())
    }

    private fun check(faDir: File, enDir: File, missing: MutableList<String>) {
        val fa = keys(faDir)
        val en = keys(enDir)
        fa.filter { it !in en }.forEach { missing += "${enDir.name} missing $it" }
    }

    private fun keys(dir: File): Set<String> {
        if (!dir.isDirectory) return emptySet()
        val names = mutableSetOf<String>()
        val factory = DocumentBuilderFactory.newInstance()
        dir.listFiles { f -> f.extension == "xml" && f.name != "colors.xml" && f.name != "themes.xml" }
            ?.forEach { file ->
                val doc = factory.newDocumentBuilder().parse(file)
                val nodes = doc.documentElement.childNodes
                for (i in 0 until nodes.length) {
                    val n = nodes.item(i)
                    val name = n.attributes?.getNamedItem("name")?.nodeValue ?: continue
                    if (n.attributes?.getNamedItem("translatable")?.nodeValue == "false") continue
                    if (n.nodeName == "string" || n.nodeName == "string-array" || n.nodeName == "plurals") {
                        names += name
                    }
                }
            }
        return names
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (true) {
            if (File(dir, "android/app/src/main/java/ir/metromax").isDirectory) return dir
            dir = dir.parentFile ?: error("MetroMax repo root not found")
        }
    }
}
