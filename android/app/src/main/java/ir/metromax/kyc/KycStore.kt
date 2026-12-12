package ir.metromax.kyc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The documents a seller hands in. */
enum class KycDoc(val fileName: String) {
    /** The national card (street vendors, and the first half of a shop's). */
    ID_CARD("id_card.jpg"),

    /** The business licence (shops). */
    LICENSE("license.jpg"),
}

/**
 * Keeps the identity documents on this phone, and nowhere else, until a server exists:
 *  - in the app's private folder `files/kyc/`, which is not shared by FileProvider (res/xml/file_paths.xml)
 *    and never goes into the journal export;
 *  - copied from the picker at once (the picker's address stops working soon), shrunk to [MAX_SIDE] px and saved
 *    again as JPEG, which also drops the photo's metadata (a photo carries its GPS position);
 *  - never named in a log.
 */
class KycStore(private val context: Context) {
    private val dir get() = File(context.filesDir, "kyc")

    fun file(doc: KycDoc) = File(dir, doc.fileName)
    fun exists(doc: KycDoc) = file(doc).let { it.isFile && it.length() > 0 }

    /** Reads the picked image, shrinks it and keeps it. False when it cannot be read as an image. */
    suspend fun save(doc: KycDoc, source: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            // First only the size, to decode a smaller copy than the camera's full picture.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(source)
                ?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false
            val options = BitmapFactory.Options()
                .apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE) }
            val decoded = context.contentResolver.openInputStream(source)
                ?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@runCatching false
            val (w, h) = scaledSize(decoded.width, decoded.height, MAX_SIDE)
            val bitmap =
                if (w == decoded.width && h == decoded.height) decoded else Bitmap.createScaledBitmap(
                    decoded,
                    w,
                    h,
                    true
                )
            dir.mkdirs()
            val partial = File(dir, doc.fileName + ".part")
            partial.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            // Complete or not there: a half-written file never counts as handed in.
            val done = partial.renameTo(file(doc))
            if (!done) partial.delete()
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
            done
        }.getOrDefault(false)
    }

    /** Removes the document (withdrawn, or rejected). */
    fun delete(doc: KycDoc) {
        runCatching { file(doc).delete() }
    }

    fun deleteAll() = KycDoc.entries.forEach(::delete)

    companion object {
        const val MAX_SIDE = 1600
        private const val QUALITY = 85

        /** [width] x [height] shrunk to fit [max] on the long side, never enlarged, never to zero. */
        fun scaledSize(width: Int, height: Int, max: Int): Pair<Int, Int> {
            val longest = maxOf(width, height)
            if (longest <= max) return width to height
            val k = max.toDouble() / longest
            return maxOf(1, (width * k).toInt()) to maxOf(1, (height * k).toInt())
        }

        /** The power of two that decodes close to [max] without going below it. */
        fun sampleSize(width: Int, height: Int, max: Int): Int {
            var s = 1
            while (maxOf(width, height) / (s * 2) >= max) s *= 2
            return s
        }
    }
}
