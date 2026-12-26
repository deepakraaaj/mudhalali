package com.kadai.app.feature.edit

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.kadai.app.R
import com.kadai.app.ui.LocalToasts
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val PHOTO_SIDE = 400
/** White left around a fitted picture, so it does not touch the edge of its card. */
private const val PHOTO_EDGE = 12
/** Smaller than this is a button or a logo, not a photo. */
private const val TOO_TINY = 60
private const val MOST_GALLERY = 40 * 1024 * 1024
/** Enough to read any barcode. A full camera picture can fill a cheap phone's memory. */
private const val CODE_SIDE = 1200

/** Opens the phone's own camera app. The full picture is kept only until [onPicture] has used it. */
@Composable
fun rememberCamera(onPicture: (File) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onPicture)
    val toasts = LocalToasts.current
    val noCamera = stringResource(R.string.edit_no_camera)
    // A fixed name, so the picture is still found when the phone closed the app behind the camera.
    val file = File(context.cacheDir, "shared/camera.jpg")
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it) latest(file) }
    fun open() = try {
        file.parentFile!!.mkdirs()
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    } catch (_: ActivityNotFoundException) { toasts.warn(noCamera) }
    // Android asks for this because the app also scans with its own camera screen.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) open() else toasts.warn(noCamera) }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open()
        else permission.launch(Manifest.permission.CAMERA)
    }
}

/** The phone's own photo chooser, which needs no permission. */
@Composable
fun rememberGallery(onPicture: (File) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onPicture)
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.edit_no_photo)
    val scope = rememberCoroutineScope()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val file = withContext(Dispatchers.IO) {
                try {
                    val copy = File.createTempFile("gallery", null, context.cacheDir)
                    val whole = context.contentResolver.openInputStream(uri)?.use { i -> copy.outputStream().use { o -> copyAtMost(i, o, MOST_GALLERY) } }
                    if (whole == true) copy else { copy.delete(); null }
                } catch (_: IOException) { null } catch (_: SecurityException) { null }
            }
            if (file != null) latest(file) else toasts.failed(failed)
        }
    }
    return {
        try { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        catch (_: ActivityNotFoundException) { toasts.failed(failed) }
    }
}

/** Decodes the picture at half size again and again for as long as it is [stillBig]. */
private fun decodeSmall(picture: File, stillBig: (Int, Int) -> Boolean): Bitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(picture.path, it) }
    var skip = 1
    while (stillBig(size.outWidth / skip, size.outHeight / skip)) skip *= 2
    return BitmapFactory.decodeFile(picture.path, BitmapFactory.Options().apply { inSampleSize = skip })
}

/** How many degrees the picture must turn to be upright. */
private fun turnOf(picture: File): Int = when (try { ExifInterface(picture.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) } catch (_: IOException) { 0 }) {
    ExifInterface.ORIENTATION_ROTATE_90 -> 90
    ExifInterface.ORIENTATION_ROTATE_180 -> 180
    ExifInterface.ORIENTATION_ROTATE_270 -> 270
    else -> 0
}

internal fun forCode(picture: File): Bitmap? = decodeSmall(picture) { w, h -> maxOf(w, h) / 2 >= CODE_SIDE }

/**
 * Shrinks a picture, turns it upright and keeps it in the app's own files. Null when it cannot be read. A camera
 * picture keeps its middle square, where the pack was held. With [fit] all of it is kept, on white.
 */
suspend fun keepPhoto(context: Context, picture: File, fit: Boolean = false): String? = withContext(Dispatchers.IO) {
    try {
        val big = decodeSmall(picture) { w, h -> (if (fit) maxOf(w, h) else minOf(w, h)) / 2 >= PHOTO_SIDE } ?: return@withContext null
        val small = if (fit) fitted(big, turnOf(picture)) ?: return@withContext null else {
            // The middle square, because packs are always shown in one.
            val side = minOf(big.width, big.height)
            val scale = minOf(1f, PHOTO_SIDE / side.toFloat())
            Bitmap.createBitmap(big, (big.width - side) / 2, (big.height - side) / 2, side, side, Matrix().apply { postScale(scale, scale); postRotate(turnOf(picture).toFloat()) }, true)
        }
        val out = File(context.filesDir, "photos/${UUID.randomUUID()}.webp").apply { parentFile!!.mkdirs() }
        @Suppress("DEPRECATION")
        val webp = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        out.outputStream().use { small.compress(webp, 80, it) }
        out.path
    } catch (_: IOException) { null } finally { picture.delete() }
}

/** All of [big] in the middle of a white square. Null when it is too tiny to be a photo. */
private fun fitted(big: Bitmap, turn: Int): Bitmap? {
    val longest = maxOf(big.width, big.height)
    if (longest < TOO_TINY) return null
    val scale = (PHOTO_SIDE - 2 * PHOTO_EDGE) / longest.toFloat()
    val place = Matrix().apply {
        postTranslate(-big.width / 2f, -big.height / 2f); postRotate(turn.toFloat()); postScale(scale, scale); postTranslate(PHOTO_SIDE / 2f, PHOTO_SIDE / 2f)
    }
    return Bitmap.createBitmap(PHOTO_SIDE, PHOTO_SIDE, Bitmap.Config.ARGB_8888).also {
        Canvas(it).run { drawColor(Color.WHITE); drawBitmap(big, place, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }
}

/** The barcode in a camera picture, or null. */
suspend fun readCode(picture: File): String? {
    val image = withContext(Dispatchers.IO) {
        try { forCode(picture)?.let { InputImage.fromBitmap(it, turnOf(picture)) } } catch (_: IOException) { null } finally { picture.delete() }
    } ?: return null
    val scanner = BarcodeScanning.getClient()
    return suspendCancellableCoroutine { wait ->
        scanner.process(image).addOnCompleteListener { task ->
            scanner.close()
            wait.resume(if (task.isSuccessful) task.result.firstNotNullOfOrNull { it.rawValue }?.take(64) else null)
        }
    }
}
