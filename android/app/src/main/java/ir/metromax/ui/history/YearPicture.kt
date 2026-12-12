package ir.metromax.ui.history

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import ir.metromax.R
import java.io.File
import kotlin.Float
import kotlin.Int
import kotlin.String
import kotlin.also
import kotlin.apply
import kotlin.collections.minus
import kotlin.div
import kotlin.sequences.minus
import kotlin.text.toFloat

/** Draws the year's summary as a picture of fixed size: it looks the same whatever the phone's font setting. */
internal object YearPicture {
    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val BACKGROUND = 0xFF151A26.toInt()
    private const val TILE = 0xFF242C3D.toInt()
    private const val YELLOW = 0xFFFFD21E.toInt()
    private const val WHITE = 0xFFF2F3F7.toInt()
    private const val MUTED = 0xFFA9B0C0.toInt()
    const val FOLDER = "share"

    data class Text(
        val title: String,
        val trips: String, val tripsLabel: String,
        val stations: String, val stationsLabel: String,
        val distinct: String, val distinctLabel: String,
        val time: String, val timeLabel: String,
        val favouriteLabel: String, val favourite: String?,
        val app: String,
    )

    fun draw(context: Context, t: Text): Bitmap {
        val bitmap = createBitmap(WIDTH, HEIGHT)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        val bold = ResourcesCompat.getFont(context, R.font.vazirmatn_black) ?: Typeface.DEFAULT_BOLD
        val plain = ResourcesCompat.getFont(context, R.font.vazirmatn_medium) ?: Typeface.DEFAULT
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        fun write(
            text: String,
            centreX: Float,
            y: Float,
            size: Float,
            color: Int,
            face: Typeface,
            width: Float
        ) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            paint.typeface = face
            paint.color = color
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = size
            // A long name or time is first made smaller, then shortened.
            while (paint.measureText(text) > width && paint.textSize > size * 0.4f) paint.textSize -= 2f
            val shown = TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END).toString()
            canvas.drawText(shown, centreX, y, paint)
        }

        fun tile(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            value: String,
            label: String
        ) {
            fill.color = TILE
            canvas.drawRoundRect(RectF(left, top, right, bottom), 36f, 36f, fill)
            val centre = (left + right) / 2
            write(value, centre, top + 130f, 92f, YELLOW, bold, right - left - 40f)
            write(label, centre, top + 205f, 40f, MUTED, plain, right - left - 40f)
        }

        fill.color = YELLOW
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 18f, fill)
        write(t.title, WIDTH / 2f, 160f, 62f, WHITE, bold, WIDTH - 100f)
        // In reading order: from the right.
        tile(555f, 240f, 1020f, 500f, t.trips, t.tripsLabel)
        tile(60f, 240f, 525f, 500f, t.stations, t.stationsLabel)
        tile(555f, 530f, 1020f, 790f, t.distinct, t.distinctLabel)
        tile(60f, 530f, 525f, 790f, t.time, t.timeLabel)
        if (t.favourite != null) {
            fill.color = TILE
            canvas.drawRoundRect(RectF(60f, 820f, 1020f, 1120f), 36f, 36f, fill)
            write(t.favouriteLabel, WIDTH / 2f, 910f, 42f, MUTED, plain, 880f)
            write(t.favourite, WIDTH / 2f, 1040f, 96f, YELLOW, bold, 880f)
        }
        write(t.app, WIDTH / 2f, 1260f, 54f, WHITE, bold, WIDTH - 100f)
        return bitmap
    }

    /** The picture as a file in the cache, for the share sheet. */
    fun save(context: Context, picture: Bitmap): File {
        val dir = File(context.cacheDir, FOLDER).apply { mkdirs() }
        return File(dir, "metromax-year.png").also { file ->
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
