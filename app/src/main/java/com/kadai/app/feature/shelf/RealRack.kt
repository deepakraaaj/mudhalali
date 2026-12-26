package com.kadai.app.feature.shelf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.Product
import com.kadai.app.data.finished
import com.kadai.app.data.notCounted
import com.kadai.app.kadai
import com.kadai.app.ui.Ink
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.names
import com.kadai.app.domain.rupees
import com.kadai.app.ui.stockText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

private val kept = LruCache<String, ImageBitmap>(40)

/** A photo kept in memory, because a rack draws the same few many times. [name] is one that ships with the app, or the path of one the owner took. */
@Composable
private fun picture(name: String): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    return produceState(kept[name], name) {
        value = kept[name] ?: withContext(Dispatchers.IO) { runCatching { read(context, name) }.getOrNull() }?.also { kept.put(name, it) }
    }.value
}

private fun read(context: Context, name: String): ImageBitmap {
    val photo = if (!name.startsWith("/")) context.assets.open("photos/$name.webp").use(BitmapFactory::decodeStream) else {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(name, it) }
        BitmapFactory.decodeFile(name, BitmapFactory.Options().apply { inSampleSize = (maxOf(size.outWidth, size.outHeight) / 400).coerceAtLeast(1) })
    }
    if (photo.hasAlpha() || name.startsWith("wood")) return photo.asImageBitmap()
    // Not cut out from its background: the middle of it, in the shape of a packet.
    val width = minOf(photo.width, photo.height * 7 / 10)
    return Bitmap.createBitmap(photo, (photo.width - width) / 2, 0, width, photo.height).asImageBitmap()
}

/** The packet itself: the owner's photo, the one that ships with the app, or a plain packet in the item's colour. */
@Composable
private fun packet(product: Product, plain: String): Pair<ImageBitmap?, ColorFilter?> {
    val own = product.photoPath ?: product.picture.ifEmpty { null }
    return picture(own ?: plain) to if (own == null) tint(bright(product)) else null
}

private fun tint(color: Color) = ColorFilter.tint(color, BlendMode.Modulate)

/** The item's colour as it looks in a glass jar in the light: the list keeps darker ones, made for text. */
private fun bright(product: Product): Color {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(product.color, it) }
    return Color.hsv(hsv[0], hsv[1] * .85f, .65f + .35f * hsv[2])
}

private val LIDS = listOf(Color(0xFFDE3A3E), Color(0xFF2F6FC4), Color(0xFF2E9A55), Color(0xFFF0B429), Color(0xFF454545))

private fun DrawScope.image(image: ImageBitmap, at: Offset, size: Size, alpha: Float = 1f, filter: ColorFilter? = null) = drawImage(
    image, dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.Medium,
)

/** Hanging strips side by side on the rod; more than this are told in words only. */
private const val STRIPS = 6

/** How many strips, jars or boxes there are, the open one too. One that is not counted yet is drawn once, pale. */
private val Counter.standing get() = (spare + if (openMilli > 0 || spare == 0L) 1 else 0).coerceAtMost(STRIPS.toLong()).toInt()

/** Nobody has said how much there is, or how much one holds: the pieces are still shown, against a usual size. */
private fun Counter.known(): Counter {
    if (fullMilli != null && !product.notCounted) return this
    val full = fullMilli ?: if (product.holder == PackKind.JAR) 100_000L else 12_000L
    if (product.notCounted) return copy(fullMilli = full, openMilli = full, spare = 0)
    val stock = product.stockMilli.coerceAtLeast(0)
    val open = if (stock == 0L) 0 else (stock - 1) % full + 1
    return copy(fullMilli = full, openMilli = open, spare = (stock - open) / full)
}

/** The jar, box or strip in photos, as full as it is. [small] shows the one in use; without it, full ones stand or hang beside it. */
@Composable
fun CounterArt(counter: Counter, modifier: Modifier = Modifier, small: Boolean = true) {
    val it = counter.known()
    val pale = if (it.product.notCounted) .45f else 1f
    val level by animateFloatAsState(it.level.coerceIn(0f, 1f), tween(500), label = "level")
    when (it.product.holder) {
        PackKind.JAR -> Jars(it.product, level, if (small) 0 else it.spare.coerceAtMost(2).toInt(), pale, modifier)
        PackKind.SARAM -> Strips(it.product, level, (it.fullMilli!! / 1000).toInt(), if (small) 1 else it.standing, if (small) 4 else 12, pale, modifier)
        else -> Tray(it.product, level, pale, modifier)
    }
}

@Composable
private fun Jars(product: Product, level: Float, behind: Int, pale: Float, modifier: Modifier) {
    val glass = picture("jar"); val lid = picture("jar_lid"); val shine = picture("jar_shine")
    val step = ceil(level * 8).toInt()
    val pile = if (step > 0) picture("jar_candy_$step") else null
    val whole = if (behind > 0) picture("jar_candy_8") else null
    val own = product.photoPath ?: product.picture.ifEmpty { null }
    val label = own?.let { picture(it) }
    val candy = tint(bright(product)); val cap = tint(LIDS[(product.id % LIDS.size).toInt()])
    Canvas(modifier) {
        if (glass == null || lid == null || shine == null) return@Canvas
        val tall = minOf(size.height, size.width * glass.height / glass.width)
        fun jar(center: Float, height: Float, bottom: Float, inside: ImageBitmap?, label: ImageBitmap?) {
            val box = Size(height * glass.width / glass.height, height)
            val at = Offset(center - box.width / 2, bottom - height)
            drawOval(Color.Black.copy(alpha = .28f), Offset(at.x + box.width * .1f, bottom - height * .045f), Size(box.width * .84f, height * .06f))
            image(glass, at, box)
            if (inside != null) image(inside, at, box, pale, candy)
            image(lid, at, box, filter = cap)
            image(shine, at, box)
            if (label != null) {
                val fit = minOf(box.width * .5f / label.width, box.height * .32f / label.height)
                val s = Size(label.width * fit, label.height * fit)
                image(label, Offset(at.x + box.width * .53f - s.width / 2, at.y + box.height * .66f - s.height / 2), s)
            }
        }
        // Full ones wait behind the open one.
        if (behind > 1) jar(size.width * .7f, tall * .84f, size.height * .955f, whole, null)
        if (behind > 0) jar(size.width * .3f, tall * .84f, size.height * .955f, whole, null)
        jar(size.width / 2, tall, size.height, pile, label)
    }
}

/** Each strip hangs from its own hook. The open one hangs first, as long as what is left on it; packets are sold from the bottom. */
@Composable
private fun Strips(product: Product, level: Float, full: Int, strips: Int, most: Int, pale: Float, modifier: Modifier) {
    val (image, filter) = packet(product, "packet")
    val rod = most > 4
    val pen = rememberTextMeasurer()
    val name = if (filter != null && rod) product.names(kadai().prefs.language).first else null
    Canvas(modifier) {
        val top = if (rod) 12.dp.toPx() else 0f
        val places = if (rod) (strips + 1) / 2 * 2 else 1
        val wide = size.width / places
        val shown = minOf(full, most).coerceAtLeast(1)
        if (image == null) return@Canvas
        var w = wide * if (rod) .88f else .62f
        var h = w * image.height / image.width
        val highest = size.height * if (rod) .36f else .5f
        if (h > highest) { w *= highest / h; h = highest }
        val step = minOf(h * .8f, (size.height - top - h) / (shown - 1).coerceAtLeast(1))
        for (s in 0 until strips) {
            val x = size.width / 2 + (s - (strips - 1) / 2f) * wide
            if (rod) {
                // The hook over the rod, then the tape the packets are stuck to.
                drawArc(Color(0xFFDADFE2), 150f, 240f, false, Offset(x - 5.dp.toPx(), -10.dp.toPx()), Size(10.dp.toPx(), 14.dp.toPx()), style = Stroke(2.dp.toPx()))
                drawLine(Color(0xFFDADFE2), Offset(x, 3.dp.toPx()), Offset(x, top + 3.dp.toPx()), 2.dp.toPx())
            }
            val left = if (s == 0) ceil(shown * level).toInt() else shown
            for (i in 0 until left) {
                val at = Offset(x - w / 2, top + i * step)
                rotate(((i * 7 + s * 5) % 5 - 2) * .9f, Offset(x, at.y)) {
                    image(image, at + Offset(w * .03f, h * .03f), Size(w, h), .32f * pale, ColorFilter.tint(Color.Black))
                    image(image, at, Size(w, h), pale, filter)
                    // A plain packet says what it is.
                    if (name != null && i == left - 1) {
                        val words = pen.measure(name, TextStyle(Color.White, 8.sp, FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 10.sp), TextOverflow.Ellipsis, maxLines = 3, constraints = Constraints.fixedWidth((w * .9f).toInt()))
                        drawText(words, topLeft = at + Offset(w * .05f, (h - words.size.height) / 2), alpha = pale)
                    }
                }
            }
        }
    }
}

/** Bars stand in their open box, the way chocolate boxes sit on the counter. */
@Composable
private fun Tray(product: Product, level: Float, pale: Float, modifier: Modifier) {
    val (image, filter) = packet(product, "bar")
    val color = bright(product)
    val pen = rememberTextMeasurer()
    val name = if (filter != null) product.names(kadai().prefs.language).first else null
    Canvas(modifier) {
        if (image == null) return@Canvas
        val wide = minOf(size.width * .92f, size.height * 1.05f)
        val left = (size.width - wide) / 2
        val floor = size.height
        drawOval(Color.Black.copy(alpha = .28f), Offset(left, floor - wide * .05f), Size(wide, wide * .07f))
        drawRoundRect(lerp(color, Color.Black, .55f), Offset(left + wide * .03f, floor - wide * .56f), Size(wide * .94f, wide * .54f), CornerRadius(wide * .02f))
        val lying = image.width > image.height
        val long = minOf(wide * .82f, size.height * .92f)
        val thin = long * minOf(image.width, image.height) / maxOf(image.width, image.height)
        val room = wide * .88f - thin
        val count = 7
        for (i in 0 until ceil(count * level).toInt()) {
            val center = Offset(left + wide * .06f + thin / 2 + room * i / (count - 1), floor - wide * .06f - long / 2)
            rotate(if (lying) -90f else 0f, center) {
                val s = if (lying) Size(long, thin) else Size(thin, long)
                val at = center - Offset(s.width / 2, s.height / 2)
                image(image, at - if (lying) Offset(0f, thin * .05f) else Offset(thin * .05f, 0f), s, .35f * pale, ColorFilter.tint(Color.Black))
                image(image, at, s, pale, filter)
            }
        }
        // The front of the box, with the bar on it.
        val front = Size(wide, wide * .3f)
        val at = Offset(left, floor - front.height)
        drawRoundRect(Brush.verticalGradient(listOf(lerp(color, Color.White, .18f), lerp(color, Color.Black, .18f)), at.y, floor), at, front, CornerRadius(wide * .025f))
        if (name != null) {
            val words = pen.measure(name, TextStyle(Color.White, 11.sp, FontWeight.Bold, textAlign = TextAlign.Center), TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints.fixedWidth(wide.toInt()))
            if (words.size.height < front.height) drawText(words, topLeft = at + Offset(0f, (front.height - words.size.height) / 2))
            return@Canvas
        }
        val fit = minOf(front.width * .74f / maxOf(image.width, image.height), front.height * .72f / minOf(image.width, image.height))
        val s = Size(image.width * fit, image.height * fit)
        val middle = at + Offset(front.width / 2, front.height / 2)
        rotate(if (lying) 0f else -90f, middle) { image(image, middle - Offset(s.width / 2, s.height / 2), s) }
    }
}

/** One rod or shelf of the rack: at most three places wide. Every two strips take one place. */
class RackRow(val hanging: Boolean, val items: List<Counter>)

private val Counter.places get() = if (product.holder == PackKind.SARAM) (known().standing + 1) / 2 else 1

/** Strips hang on top, jars stand under them, and boxes come last. */
fun rackRows(all: Collection<Counter>): List<RackRow> {
    val rows = mutableListOf<RackRow>()
    for (kind in listOf(PackKind.SARAM, PackKind.JAR, PackKind.BOX)) {
        var row = mutableListOf<Counter>()
        for (c in all.filter { it.product.holder == kind }) {
            // Boxes fill up the last shelf of jars.
            if (kind == PackKind.BOX && row.isEmpty()) rows.lastOrNull()?.takeIf { !it.hanging && it.items.size < 3 }?.let { last -> rows.removeAt(rows.lastIndex); row = last.items.toMutableList() }
            if (row.sumOf { it.places } + c.places > 3) { rows += RackRow(kind == PackKind.SARAM, row); row = mutableListOf() }
            row += c
        }
        if (row.isNotEmpty()) rows += RackRow(kind == PackKind.SARAM, row)
    }
    return rows
}

/** One rod with its strips, or one shelf with its jars, and under each what it is, its price and how much there is. */
@Composable
fun RackShelf(row: RackRow, first: Boolean, last: Boolean, info: ShelfInfo, language: String, open: (Long) -> Unit) {
    val back = picture("wood_back"); val plank = picture("wood_plank")
    val corner = 12.dp
    Column(
        Modifier.fillMaxWidth().drawBehind {
            // Down over the gap to the next row, so the rack is one piece.
            val more = if (last) 0f else 9.dp.toPx()
            val r = corner.toPx()
            val at = Offset(0f, if (first) 0f else -r); val s = Size(size.width, size.height + more + (if (first) 0f else r) + if (last) 0f else r)
            clipRect(0f, 0f, size.width, size.height + more) {
                if (back == null) drawRoundRect(WOOD, at, s, CornerRadius(r)) else drawRoundRect(ShaderBrush(ImageShader(back, TileMode.Mirror, TileMode.Mirror)), at, s, CornerRadius(r))
                drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .45f), Color.Transparent), 0f, 60.dp.toPx()), at, s, CornerRadius(r))
            }
        }.padding(bottom = if (last) 8.dp else 0.dp),
    ) {
        if (row.hanging) Box(Modifier.fillMaxWidth().height(16.dp).drawBehind {
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF4F6F7), Color(0xFF8C979D), Color(0xFF59636A)), 9.dp.toPx(), 15.dp.toPx()), Offset(4.dp.toPx(), 9.dp.toPx()), Size(size.width - 8.dp.toPx(), 6.dp.toPx()), CornerRadius(3.dp.toPx()))
        })
        Row(Modifier.fillMaxWidth().drawBehind {
            if (row.hanging) return@drawBehind
            val at = Offset(0f, JARS.toPx()); val s = Size(size.width, PLANK.toPx())
            if (plank == null) drawRect(Color(0xFFB07B45), at, s) else image(plank, at, s)
            drawRect(Color.White.copy(alpha = .35f), at, Size(s.width, 1.5.dp.toPx()))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .35f)), at.y, at.y + s.height), at, s)
        }.padding(horizontal = 4.dp)) {
            for (c in row.items) Place(c, info, language, Modifier.weight(c.places.toFloat()), row.hanging) { open(c.product.id) }
            (3 - row.items.sumOf { it.places }).let { if (it > 0) Spacer(Modifier.weight(it.toFloat())) }
        }
    }
}

private val WOOD = Color(0xFF4A2413)
private val JARS = 134.dp
private val PLANK = 13.dp

@Composable
private fun Place(c: Counter, info: ShelfInfo, language: String, modifier: Modifier, hanging: Boolean, onClick: () -> Unit) {
    val product = c.product
    val name = product.names(language).first
    val price = unitPrice(product.pricePaise, info.offers[product.id])
    val packs = c.fullMilli?.let { listOf(Pack(0, 0, PackKind.valueOf(product.shape.name), it)) }.orEmpty()
    val count = when { product.notCounted -> stringResource(R.string.voice_unknown_stock); product.finished -> stringResource(R.string.shelf_finished); else -> stockText(product, packs) }
    val fill = if (c.need == Need.FILL) stringResource(R.string.counter_fill) else null
    val said = listOfNotNull(stringResource(R.string.shelf_cell, name, price.rupees(), count), fill).joinToString(", ")
    Box(modifier.clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = said; role = Role.Button; onClick { onClick(); true } }) {
        Column {
            CounterArt(c, Modifier.fillMaxWidth().height(if (hanging) 214.dp else JARS).padding(horizontal = if (hanging) 2.dp else 0.dp).padding(top = if (hanging) 0.dp else 12.dp), small = false)
            if (!hanging) Spacer(Modifier.height(PLANK))
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).background(Ink.paper, RoundedCornerShape(6.dp)).heightIn(min = 82.dp).padding(horizontal = 4.dp, vertical = 5.dp),
                Arrangement.spacedBy(1.dp), Alignment.CenterHorizontally,
            ) {
                Text(name, style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp), textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                PriceTag(price, size = 19.sp)
                Text(
                    count, style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp, fontWeight = if (product.notCounted) FontWeight.Normal else FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    color = if (product.finished) Ink.redText else if (c.need == Need.BUY) Ink.amberText else if (product.notCounted) Ink.soft else Ink.greenText,
                )
            }
        }
        if (!product.finished) Mark(product, info.today, fill, Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = if (hanging) 16.dp else 6.dp))
    }
}
