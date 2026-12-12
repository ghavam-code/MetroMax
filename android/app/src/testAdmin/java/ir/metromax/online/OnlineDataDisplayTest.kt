package ir.metromax.online

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/** Checks complete cell formatting independently of Compose, the phone timezone, and any network. */
class OnlineDataDisplayTest {
    private val labels = OnlineCellLabels("بله", "خیر", "—", "…")
    @Test
    fun groupsCountsWithPersianDigits() {
        assertEquals("۱۶٬۷۴۰", OnlineDataDisplay.count(16_740))
        assertEquals("۰", OnlineDataDisplay.count(0))
        assertEquals("۱٬۲۳۴٬۵۶۷٬۸۹۰", OnlineDataDisplay.count(1_234_567_890))
    }

    @Test
    fun distinguishesNullFromLiteralTextAndPreservesJsonValues() {
        assertEquals("—", OnlineDataDisplay.cell(JsonNull, labels))
        assertEquals("null", OnlineDataDisplay.cell(JsonPrimitive("null"), labels))
        assertEquals("42", OnlineDataDisplay.cell(JsonPrimitive(42), labels))
        assertEquals("خیر", OnlineDataDisplay.cell(JsonPrimitive(false), labels))
        assertEquals("بله", OnlineDataDisplay.cell(JsonPrimitive(true), labels))
        assertEquals("true", OnlineDataDisplay.cell(JsonPrimitive("true"), labels))
        val nested = OnlineDataProtocol.json.parseToJsonElement("""{"name":[1,2]}""")
        assertEquals("""{"name":[1,2]}""", OnlineDataDisplay.cell(nested, labels))
    }

    @Test
    fun preservesLongTextAndLatinIdentifiersForTheFullValueDialog() {
        val text = "a".repeat(10_000)
        val id = "ce7e7982-34db-48fc-9b67-b9899148e19c"
        assertEquals(text, OnlineDataDisplay.cell(JsonPrimitive(text), labels))
        assertEquals(id, OnlineDataDisplay.cell(JsonPrimitive(id), labels))
    }

    @Test
    fun boundsOnlyTheGridPreviewAndKeepsTheWholeDialogValue() {
        val text = "a".repeat(201)
        assertEquals(
            OnlineCell(text, "a".repeat(200) + "…"),
            OnlineDataDisplay.preview(JsonPrimitive(text), labels)
        )
        val exact = "a".repeat(200)
        assertEquals(
            OnlineCell(exact, exact),
            OnlineDataDisplay.preview(JsonPrimitive(exact), labels)
        )
        assertEquals(OnlineCell("—", "—"), OnlineDataDisplay.preview(JsonNull, labels))
    }

    @Test
    fun convertsUtcTimestampsToJalaliTehranTimeAcrossMidnight() {
        assertEquals(
            "۱۴۰۵/۰۸/۱۳ ۰۱:۱۰:۲۲",
            OnlineDataDisplay.cell(JsonPrimitive("2026-11-03T21:40:22.163+00:00"), labels)
        )
        assertEquals(
            "۱۴۰۵/۰۸/۱۲ ۲۳:۳۰:۰۰",
            OnlineDataDisplay.cell(JsonPrimitive("2026-11-03T20:00:00Z"), labels)
        )
        assertEquals(
            "۱۴۰۵/۰۸/۱۳ ۰۱:۱۰:۲۲",
            OnlineDataDisplay.cell(JsonPrimitive("2026-11-04T01:10:22+03:30"), labels)
        )
        assertEquals(
            "۱۴۰۵/۰۸/۱۳ ۰۱:۱۰:۲۲",
            OnlineDataDisplay.cell(JsonPrimitive("2026-11-03t21:40:22z"), labels)
        )
    }

    @Test
    fun preservesUnparseableTimestampText() {
        for (text in listOf(
            "2026-11-03T25:40:22+00:00",
            "2026-02-30T21:00:00Z",
            "2026-11-03T21:40:22",
            "TEXT",
            "2026-11-03"
        )) {
            assertEquals(text, OnlineDataDisplay.cell(JsonPrimitive(text), labels))
        }
    }

    @Test
    fun showsLastLoadInTehranRegardlessOfDeviceTimezone() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertEquals(
                "۰۱:۱۰:۲۲",
                OnlineDataDisplay.loadedAt(Instant.parse("2026-11-03T21:40:22Z").toEpochMilli())
            )
        } finally {
            TimeZone.setDefault(previous)
        }
    }
}
