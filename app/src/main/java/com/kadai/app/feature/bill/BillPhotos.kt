package com.kadai.app.feature.bill

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max

/** Long side of a stored page: small print stays readable, and it fits in memory on a 2 GB phone. */
private const val PAGE_SIDE = 2200
const val MAX_PAGES = 6

/** Turns a camera or gallery picture upright, makes it a modest size and stores it as [target]. */
fun storePhoto(source: File, target: File) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source.path, bounds)
    val side = max(bounds.outWidth, bounds.outHeight)
    if (side <= 0) throw IOException("Not a picture")
    var sample = 1
    while (side / (sample * 2) >= PAGE_SIDE) sample *= 2
    val raw = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }) ?: throw IOException("Not a picture")
    val turn = Matrix()
    when (ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> turn.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> turn.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> turn.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> turn.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> turn.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { turn.postRotate(90f); turn.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { turn.postRotate(270f); turn.postScale(-1f, 1f) }
    }
    val scale = PAGE_SIDE.toFloat() / max(raw.width, raw.height)
    if (scale < 1) turn.postScale(scale, scale)
    val upright = if (turn.isIdentity) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, turn, true)
    if (upright !== raw) raw.recycle()
    upright.writeTo(target)
}

private fun Bitmap.writeTo(target: File) {
    target.outputStream().use { if (!compress(Bitmap.CompressFormat.JPEG, 78, it)) throw IOException("Could not store the picture") }
    recycle()
}

/** Copies a picture or PDF chosen on the phone into [folder] as upright pages. The second is true when a PDF had more pages than were taken. */
suspend fun importPages(context: Context, uri: Uri, folder: File, name: () -> String, room: Int): Pair<List<File>, Boolean> = withContext(Dispatchers.IO) {
    folder.mkdirs()
    val copy = File.createTempFile("bill", null, context.cacheDir)
    try {
        (context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open")).use { from -> copy.outputStream().use { from.copyTo(it) } }
        val isPdf = copy.inputStream().use { s -> ByteArray(5).also { s.read(it) }.decodeToString() == "%PDF-" }
        if (!isPdf) return@withContext listOf(File(folder, name()).also { storePhoto(copy, it) }) to false
        ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
            PdfRenderer(file).use { pdf ->
                List(minOf(pdf.pageCount, room)) { i ->
                    pdf.openPage(i).use { page ->
                        val scale = PAGE_SIDE.toFloat() / max(page.width, page.height)
                        // PdfRenderer only draws on ARGB_8888.
                        val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        File(folder, name()).also { bitmap.writeTo(it) }
                    }
                } to (pdf.pageCount > room)
            }
        }
    } finally {
        copy.delete()
    }
}

/** Reads the printed words on a stored page. A page photographed sideways is turned and stored upright first. */
suspend fun readWords(page: File): List<TextBox> = withContext(Dispatchers.Default) {
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        fun look(bitmap: Bitmap) = Tasks.await(reader.process(InputImage.fromBitmap(bitmap, 0)))
        var bitmap = BitmapFactory.decodeFile(page.path) ?: throw IOException("Page is missing")
        var text = look(bitmap)
        val angles = text.textBlocks.flatMap { it.lines }.filter { it.text.length > 3 }.map { it.angle }.sorted()
        val turned = if (angles.isEmpty()) 0 else Math.round(angles[angles.size / 2] / 90f) * 90
        if (abs(turned) % 360 != 0) {
            val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(-turned.toFloat()) }, true)
            bitmap.recycle()
            page.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 78, it) }
            bitmap = upright
            text = look(bitmap)
        }
        val words = text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e -> e.boundingBox?.let { TextBox(e.text, it.left, it.top, it.right, it.bottom) } }
        bitmap.recycle()
        words
    } finally {
        reader.close()
    }
}

/** The strip of the page where a line is printed. */
fun cutOut(page: String, area: Area): Bitmap? = try {
    @Suppress("DEPRECATION") // The replacement needs Android 12.
    val decoder = BitmapRegionDecoder.newInstance(page, false)
    try {
        val high = area.bottom - area.top
        val cut = Rect(area.left - high / 2, area.top - high / 2, area.right + high / 2, area.bottom + high / 2)
        if (cut.intersect(0, 0, decoder!!.width, decoder.height)) decoder.decodeRegion(cut, null) else null
    } finally {
        decoder?.recycle()
    }
} catch (_: IOException) {
    null
}
