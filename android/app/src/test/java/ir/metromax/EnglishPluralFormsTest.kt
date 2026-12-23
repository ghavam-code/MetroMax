package ir.metromax

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** English counted nouns must inflect; the quantity itself stays a separate integer argument. */
class EnglishPluralFormsTest {
    @Test
    fun countedEnglishNounsHaveOneAndOther() {
        val repo = repoRoot()
        val required = listOf(
            "trip_alarm_n_before",
            "jv_transfers",
            "missed_advice",
            "missed_advice_apply",
            "route_stops",
            "live_stops_left",
            "transfer_stops_until",
            "jv_leg_info",
            "alarm_away_text",
            "missed_notify_text",
            "travel_minutes",
            "travel_last_month",
            "travel_last_year",
            "travel_share",
            "profile_pro_days",
            "rank_points",
            "mission_points",
            "alarm_passed_text",
            "prealarm_text",
            "travel_recent_detail",
            "rank_to_next",
            "duel_points",
            "pro_plan",
            "review_ride",
            "exchange_rate",
            "exchange_action",
            "stat_daily_cap",
            "quiz_rules",
            "pro_invite_credit",
            "standing_confirmed",
            "vendors_stations",
            "review_title",
        )
        val en = plurals(File(repo, "android/app/src/main/res/values-en")) +
            plurals(File(repo, "android/app/src/admin/res/values-en"))
        val missing = required.filter { name ->
            val qty = en[name] ?: return@filter true
            "one" !in qty || "other" !in qty
        }
        assertTrue(missing.joinToString(), missing.isEmpty())
        val one = en.getValue("trip_alarm_n_before").getValue("one")
        val other = en.getValue("trip_alarm_n_before").getValue("other")
        assertTrue(one.contains("station before"))
        assertTrue(other.contains("stations before"))
        assertTrue(en.getValue("jv_transfers").getValue("one").contains("transfer"))
        assertTrue(en.getValue("jv_transfers").getValue("other").contains("transfers"))
    }

    @Test
    fun englishQuantityPicksOneOnlyForASingleItem() {
        val en = plurals(File(repoRoot(), "android/app/src/main/res/values-en"))
        val forms = en.getValue("trip_alarm_n_before")
        for (n in listOf(0, 1, 2, 5, 10, 11, 21, 101)) {
            val text = forms.getValue(if (n == 1) "one" else "other")
            if (n == 1) assertTrue(text.contains("station before") && !text.contains("stations before"))
            else assertTrue(text.contains("stations before"))
        }
        val transfers = en.getValue("jv_transfers")
        for (n in listOf(0, 1, 2, 5, 10, 11, 21, 101)) {
            val text = transfers.getValue(if (n == 1) "one" else "other")
            if (n == 1) assertTrue(text.endsWith("transfer"))
            else assertTrue(text.endsWith("transfers"))
        }
    }

    private fun plurals(dir: File): Map<String, Map<String, String>> {
        val found = mutableMapOf<String, Map<String, String>>()
        val factory = DocumentBuilderFactory.newInstance()
        dir.listFiles { f -> f.extension == "xml" }?.forEach { file ->
            val doc = factory.newDocumentBuilder().parse(file)
            val nodes = doc.documentElement.childNodes
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                if (n.nodeName != "plurals") continue
                val name = n.attributes?.getNamedItem("name")?.nodeValue ?: continue
                val qty = mutableMapOf<String, String>()
                val items = n.childNodes
                for (j in 0 until items.length) {
                    val item = items.item(j)
                    if (item.nodeName != "item") continue
                    val q = item.attributes?.getNamedItem("quantity")?.nodeValue ?: continue
                    qty[q] = item.textContent
                }
                found[name] = qty
            }
        }
        return found
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (true) {
            if (File(dir, "android/app/src/main/java/ir/metromax").isDirectory) return dir
            dir = dir.parentFile ?: error("MetroMax repo root not found")
        }
    }
}
