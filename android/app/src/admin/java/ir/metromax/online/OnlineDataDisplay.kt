package ir.metromax.online

import ir.metromax.schedule.JalaliDate
import ir.metromax.schedule.TehranClock
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.util.format.persianDigits
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.text.NumberFormat
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** Resource-supplied labels keep the formatter pure and user-facing wording in Android resources. */
data class OnlineCellLabels(
    val yes: String,
    val no: String,
    val nullValue: String,
    val ellipsis: String
)

/** Keeps a bounded grid label alongside the complete value so long text is laid out only in the dialog. */
data class OnlineCell(val text: String, val preview: String)

/** Formats complete cell values on IO so Compose only lays out already prepared strings. */
object OnlineDataDisplay {
    private const val MAX_PREVIEW_LENGTH = 200
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    /** Uses a fixed grouping convention so device locale cannot remove Persian thousands separators. */
    fun count(value: Long): String {
        val grouped = NumberFormat.getIntegerInstance(Locale.US).format(value)
        return if (AppLocale.current == AppLanguage.PERSIAN) persianDigits(grouped).replace(',', '٬')
        else grouped
    }

    /** Uses the timetable's Tehran zone, independent of the phone's timezone. */
    fun loadedAt(epochMillis: Long): String =
        persianDigits(timeFormat.format(TehranClock.at(epochMillis)))

    /** Bounds grid layout work on IO while retaining the full formatted value for selection. */
    fun preview(value: JsonElement, labels: OnlineCellLabels): OnlineCell {
        val text = cell(value, labels)
        val preview =
            if (text.length > MAX_PREVIEW_LENGTH) text.take(MAX_PREVIEW_LENGTH) + labels.ellipsis else text
        return OnlineCell(text, preview)
    }

    /** Preserves full values; only valid offset timestamps and JSON booleans are localized. */
    fun cell(value: JsonElement, labels: OnlineCellLabels): String {
        if (value == JsonNull) return labels.nullValue
        if (value !is JsonPrimitive) return value.toString()
        if (!value.isString) {
            value.booleanOrNull?.let { return if (it) labels.yes else labels.no }
            return value.content
        }
        val text = value.content
        if (!text.contains('T', ignoreCase = true)) return text
        val timestamp = try {
            OffsetDateTime.parse(text)
        } catch (_: DateTimeParseException) {
            return text
        }
        val tehran = timestamp.atZoneSameInstant(TehranClock.zone)
        val date = JalaliDate.of(tehran.toLocalDate())
        val formatted = String.format(
            Locale.US,
            "%04d/%02d/%02d %s",
            date.year,
            date.month,
            date.day,
            timeFormat.format(tehran)
        )
        return persianDigits(formatted)
    }
}
