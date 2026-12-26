package com.kadai.app.feature.brain

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.kadai.app.R
import com.kadai.app.data.Product
import com.kadai.app.domain.rupees
import com.kadai.app.ui.Anek
import com.kadai.app.ui.Ink
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val POSTER_WIDTH = 1080
const val POSTER_HEIGHT = 1350

/**
 * The offer as a picture for WhatsApp. Always laid out at 1080 x 1350 whatever the phone's screen, then
 * scaled down to the space given, and recorded full size in [layer].
 */
@Composable
fun Poster(product: Product, count: Int, totalPaise: Long, normalPaise: Long, untilDay: Long, shopName: String, layer: GraphicsLayer, modifier: Modifier = Modifier) = Box(
    modifier.layout { measurable, constraints ->
        val full = measurable.measure(Constraints.fixed(POSTER_WIDTH, POSTER_HEIGHT))
        val scale = minOf(constraints.maxWidth / POSTER_WIDTH.toFloat(), constraints.maxHeight / POSTER_HEIGHT.toFloat())
        layout((POSTER_WIDTH * scale).toInt(), (POSTER_HEIGHT * scale).toInt()) {
            full.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
        }
    }.drawWithContent {
        layer.record(size = IntSize(POSTER_WIDTH, POSTER_HEIGHT)) { this@drawWithContent.drawContent() }
        drawLayer(layer)
    },
) {
    // 1080 / 3: the poster is designed on a 360 x 450 board.
    CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) { Design(product, count, totalPaise, normalPaise, untilDay, shopName) }
}

private val turmeric = Color(0xFFFFC845)
private val deep = Color(0xFF073F3C)

private fun words(size: Int, weight: FontWeight, color: Color = Color.White) =
    TextStyle(fontFamily = Anek, fontSize = size.sp, lineHeight = 1.2.em, fontWeight = weight, color = color)

/** As large as its place allows, so a long name or price is never cut. */
@Composable
private fun Fit(text: String, style: TextStyle, max: Int, lines: Int, modifier: Modifier) =
    BasicText(text, modifier, style, maxLines = lines, autoSize = TextAutoSize.StepBased(14.sp, max.sp, 1.sp))

/** With a photo the goods lead. Without one the name does, across the whole poster. */
@Composable
private fun Design(product: Product, count: Int, totalPaise: Long, normalPaise: Long, untilDay: Long, shopName: String) = Column(Modifier.size(360.dp, 450.dp).background(Ink.brand)) {
    val photo = product.hasPhoto
    val names = product.names(appLocale.language)
    if (photo) Box(Modifier.fillMaxWidth().height(222.dp).background(Color.White), Alignment.Center) {
        PackArt(product, Modifier.size(206.dp))
        OfferWord(Modifier.align(Alignment.TopStart).padding(16.dp))
    }
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = if (photo) 10.dp else 24.dp, bottom = 6.dp)) {
        if (!photo) OfferWord(Modifier.padding(bottom = 14.dp))
        Fit(names.first, words(30, FontWeight.Bold), if (photo) 31 else 54, if (photo) 2 else 4, if (photo) Modifier.heightIn(max = 64.dp) else Modifier.weight(1.1f, fill = false))
        val small = listOfNotNull(product.sizeLabel.ifBlank { null }, names.second).joinToString("   ")
        if (small.isNotEmpty()) Text(small, style = words(15, FontWeight.Medium, Color(0xFFC4DDD8)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!photo) Spacer(Modifier.weight(.12f))
        Price(count, totalPaise, normalPaise * count, if (photo) 88 else 116, Modifier.weight(1f))
    }
    Row(Modifier.fillMaxWidth().height(46.dp).background(deep).padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(shopName, Modifier.weight(1f), style = words(19, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.brain_until, dateWords(untilDay, appLocale, "d MMM")), style = words(17, FontWeight.SemiBold, turmeric), maxLines = 1)
    }
}

@Composable
private fun OfferWord(modifier: Modifier) = Text(
    stringResource(R.string.brain_offer_word), modifier.background(turmeric, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 3.dp),
    style = words(19, FontWeight.Bold, Ink.dark),
)

@Composable
private fun Price(count: Int, totalPaise: Long, oldPaise: Long, max: Int, modifier: Modifier) = Column(modifier.fillMaxWidth(), Arrangement.Bottom) {
    if (count > 1) Text(stringResource(R.string.brain_bundle, count), style = words(20, FontWeight.Bold, turmeric))
    Row(Modifier.weight(1f, fill = false), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Fit(totalPaise.rupees(), priceStyle(60.sp, turmeric).copy(fontWeight = FontWeight.Bold, lineHeight = 1.em), max, 1, Modifier.weight(1f, fill = false))
        if (oldPaise > totalPaise) Column {
            Text(oldPaise.rupees(), style = priceStyle(32.sp, Color.White).copy(textDecoration = TextDecoration.LineThrough), maxLines = 1)
            Text(stringResource(R.string.brain_less_by, (oldPaise - totalPaise).rupees()), style = words(16, FontWeight.SemiBold), maxLines = 1)
        }
    }
}

/** Saves the recorded poster and opens the phone's share list. */
suspend fun sharePoster(context: Context, layer: GraphicsLayer, productId: Long) {
    val bitmap = layer.toImageBitmap().asAndroidBitmap()
    val file = withContext(Dispatchers.IO) {
        File(context.cacheDir, "shared").apply { mkdirs() }.resolve("offer_$productId.jpg").also { f ->
            f.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, null))
}
