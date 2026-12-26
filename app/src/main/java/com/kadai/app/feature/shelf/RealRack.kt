package com.kadai.app.feature.shelf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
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
import com.kadai.app.ui.AnekNarrow
import com.kadai.app.ui.Ink
import com.kadai.app.ui.PackArt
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
    if (photo.hasAlpha()) return photo.asImageBitmap()
    // Not cut out from its background: the middle of it, in the shape of a packet.
    val width = minOf(photo.width, photo.height * 7 / 10)
    return Bitmap.createBitmap(photo, (photo.width - width) / 2, 0, width, photo.height).asImageBitmap()
}

/** The packet itself: the owner's photo, the one that ships with the app, or a plain foil packet in the item's colour. */
@Composable
private fun packet(product: Product, plain: String): Pair<ImageBitmap?, ColorFilter?> {
    val own = product.photoPath ?: product.picture.ifEmpty { null }
    return picture(own ?: plain) to if (own == null) tones(product) else null
}

/** Colours a grey photo the way light does: the shadows are deeper in colour and the lights paler, never black and never flat. */
private fun tones(product: Product): ColorFilter {
    val (h, s, v) = FloatArray(3).also { android.graphics.Color.colorToHSV(product.color, it) }
    // The shade of yellow is orange; darker yellow would be mud.
    val dark = Color.hsv(if (h in 22f..72f) h - 10 else h, s, v * .52f + .06f); val light = Color.hsv(h, s * .84f, (.88f + .3f * v).coerceAtMost(1f))
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        light.red - dark.red, 0f, 0f, 0f, dark.red * 255, 0f, light.green - dark.green, 0f, 0f, dark.green * 255,
        0f, 0f, light.blue - dark.blue, 0f, dark.blue * 255, 0f, 0f, 0f, 1f, 0f,
    )))
}

/** Only the glints of a grey photo, in white. Laid over the coloured one, foil shines again. */
private val GLINT = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    3.2f, 0f, 0f, 0f, -590f, 0f, 3.2f, 0f, 0f, -590f, 0f, 0f, 3.2f, 0f, -590f, 0f, 0f, 0f, 1f, 0f,
)))

/** A soft shadow behind what is at [at]: the picture of it has a wide faded edge, so it is drawn larger. */
private fun DrawScope.shade(shade: ImageBitmap?, at: Offset, size: Size, alpha: Float) {
    if (shade != null) image(shade, at - Offset(size.width * .125f, size.height * .09f), Size(size.width * 1.25f, size.height * 1.18f), alpha)
}

/** Where something [wide] stands on the shelf. */
private fun DrawScope.contact(shade: ImageBitmap?, center: Float, floor: Float, wide: Float) {
    if (shade != null) image(shade, Offset(center - wide * .64f, floor - wide * .2f), Size(wide * 1.28f, wide * .3f), .45f)
}

private fun DrawScope.image(image: ImageBitmap, at: Offset, size: Size, alpha: Float = 1f, filter: ColorFilter? = null, blend: BlendMode = BlendMode.SrcOver) = drawImage(
    image, dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    alpha = alpha, colorFilter = filter, blendMode = blend, filterQuality = FilterQuality.Medium,
)

/** Hanging strips side by side on the rod; more than this are told in words only. */
private const val STRIPS = 6

/** How many strips, jars or boxes there are, the open one too. One that is not counted yet is there once. */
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
    val counted = !it.product.notCounted
    val level by animateFloatAsState(it.level.coerceIn(0f, 1f), tween(500), label = "level")
    when (it.product.holder) {
        PackKind.JAR -> Jars(it.product, level, if (small) 0 else it.spare.coerceAtMost(2).toInt(), counted, modifier)
        PackKind.SARAM -> Strips(it.product, level, (it.fullMilli!! / 1000).toInt(), if (small) 1 else it.standing, small, counted, modifier)
        else -> Tray(it.product, level, counted, modifier)
    }
}

/** Sweets that are not wrapped look like themselves in the jar. Everything else is a wrapped toffee. */
private fun Product.sweet(): String? {
    val name = "$nameEn $nameTa".lowercase()
    fun has(vararg words: String) = words.any { it in name }
    return when {
        has("groundnut candy", "peanut candy", "chikki", "கடலை மிட்டாய்") -> "nut"
        has("sesame ball", "எள்ளுருண்டை", "எள் உருண்டை") -> "sesame"
        has("puffed rice ball", "பொரி உருண்டை") -> "pori"
        else -> null
    }
}

/** The glass is two pictures, its inside and its front with the lid, and the sweets lie between them. Until it is [counted] a few lie at the bottom. */
@Composable
private fun Jars(product: Product, level: Float, behind: Int, counted: Boolean, modifier: Modifier) {
    val glass = picture("jar"); val front = picture("jar_front"); val floor = picture("shade_floor"); val edge = picture("shade_packet")
    val step = ceil(level * 8).toInt()
    val sweet = product.sweet()
    val inside = "jar_${sweet ?: "candy"}"
    val pile = if (!counted) picture("${inside}_2") else if (step > 0) picture("${inside}_$step") else null
    val whole = if (behind > 0) picture("${inside}_8") else null
    val own = product.photoPath ?: product.picture.ifEmpty { null }
    val label = own?.let { picture(it) }
    val candy = if (sweet == null) tones(product) else null
    Canvas(modifier) {
        if (glass == null || front == null) return@Canvas
        val tall = minOf(size.height, size.width * glass.height / glass.width)
        fun jar(center: Float, height: Float, bottom: Float, inside: ImageBitmap?, label: ImageBitmap?) {
            val box = Size(height * glass.width / glass.height, height)
            val at = Offset(center - box.width / 2, bottom - height)
            contact(floor, center + box.width * .03f, bottom, box.width * .86f)
            image(glass, at, box)
            if (inside != null) {
                image(inside, at, box, filter = candy)
                if (candy != null) image(inside, at, box, filter = GLINT, blend = BlendMode.Plus)
            }
            image(front, at, box)
            if (label != null && !label.hasAlpha) {
                // A photo with its background still on it is a round sticker; as a square it looks like a broken picture.
                val on = Offset(at.x + box.width * .53f, at.y + box.height * .69f); val round = box.width * .27f
                drawCircle(Color.Black.copy(alpha = .22f), round * 1.03f, on + Offset(0f, box.height * .008f))
                drawCircle(Color.White, round, on)
                val r = round * .91f; val side = minOf(label.width, label.height)
                clipPath(Path().apply { addOval(Rect(on, r)) }) {
                    drawImage(
                        label, IntOffset((label.width - side) / 2, (label.height - side) / 2), IntSize(side, side),
                        IntOffset((on.x - r).toInt(), (on.y - r).toInt()), IntSize(ceil(r * 2).toInt() + 1, ceil(r * 2).toInt() + 1), filterQuality = FilterQuality.High,
                    )
                }
            } else if (label != null) {
                val fit = minOf(box.width * (if (label.width > label.height) .56f else .46f) / label.width, box.height * .29f / label.height)
                val s = Size(label.width * fit, label.height * fit)
                val on = Offset(at.x + box.width * .53f - s.width / 2, at.y + box.height * .69f - s.height / 2)
                shade(edge, on + Offset(0f, box.height * .008f), s, .5f)
                image(label, on, s)
            }
        }
        // Full ones wait behind the open one.
        if (behind > 1) jar(size.width * .68f, tall * .86f, size.height * .965f, whole, null)
        if (behind > 0) jar(size.width * .32f, tall * .86f, size.height * .965f, whole, null)
        jar(size.width / 2, tall, size.height, pile, label)
    }
}

private val SHINE = Color(0xFFF1DDA6)
private val BRASS = Color(0xFFC9A35B)
private val BRASS_SHADE = Color(0xFF8A6A2F)

/** A thing's own name printed on it, as large as fits in [wide]. */
private fun TextMeasurer.print(name: String, wide: Float, largest: Int, smallest: Int, lines: Int): TextLayoutResult {
    fun at(size: Int) = measure(
        name, TextStyle(Color.White, size.sp, FontWeight.SemiBold, fontFamily = AnekNarrow, textAlign = TextAlign.Center, lineHeight = (size * 1.15f).sp),
        TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints.fixedWidth(wide.toInt().coerceAtLeast(1)),
    )
    return (largest downTo smallest + 1).firstNotNullOfOrNull { size -> at(size).takeIf { !it.hasVisualOverflow } } ?: at(smallest)
}

private const val PACKETS = 5

/**
 * Each strip hangs from its own hook. The open one hangs first; packets are sold from the bottom, and the bare tape below them is what was sold.
 * A full strip shows [PACKETS] at most, so the name on each can be read. Until it is [counted] a single packet hangs there.
 */
@Composable
private fun Strips(product: Product, level: Float, full: Int, strips: Int, small: Boolean, counted: Boolean, modifier: Modifier) {
    val (image, filter) = packet(product, "packet")
    val edge = picture("shade_packet")
    val pen = rememberTextMeasurer()
    val name = if (filter != null && !small) product.names(kadai().prefs.language).first else null
    Canvas(modifier) {
        if (image == null) return@Canvas
        val top = if (small) 0f else 18.dp.toPx()
        val apart = minOf(size.width / strips, 72.dp.toPx())
        val shown = minOf(full, if (small) 3 else PACKETS).coerceAtLeast(1)
        var w = if (small) size.width * .62f else minOf(apart - 5.dp.toPx(), 62.dp.toPx())
        var h = w * image.height / image.width
        val highest = (size.height - top) * if (small) .62f else .42f
        if (h > highest) { w *= highest / h; h = highest }
        val step = if (shown == 1) 0f else minOf(h * .86f, (size.height - top - h - 4.dp.toPx()) / (shown - 1))
        val words = name?.let { pen.print(it, w * .84f, 13, 8, 2) }
        // On a small card an empty strip would be an empty card.
        if (small && level == 0f) return@Canvas image(image, Offset((size.width - w) / 2, 0f), Size(w, h), .35f, filter)
        for (s in 0 until strips) {
            val x = size.width / 2 + (s - (strips - 1) / 2f) * apart
            val left = if (!counted) 1 else if (s == 0) ceil(shown * level).toInt() else shown
            if (!small) {
                val tape = Size(6.dp.toPx(), if (counted) step * (shown - 1) + h * .8f else h * .5f)
                val at = Offset(x - tape.width / 2, top - 4.dp.toPx())
                drawRect(Color(0xFFCBDAD6), at, tape)
                drawRect(Color(0xFFF7FBFA), at + Offset(1.dp.toPx(), 0f), Size(tape.width - 2.dp.toPx(), tape.height - 1.dp.toPx()))
                hook(x, top)
            }
            for (i in 0 until left) {
                val at = Offset(x - w / 2, top + i * step)
                shade(edge, at + Offset(0f, h * .02f), Size(w, h), .42f)
                image(image, at, Size(w, h), filter = filter)
                // A plain packet has a white sticker that says what it is.
                if (words != null && i == left - 1) {
                    val tall = words.size.height + 6.dp.toPx(); val on = at + Offset(w * .06f, (h - tall) / 2)
                    drawRoundRect(Color(0xFFFCFEFD), on, Size(w * .88f, tall), CornerRadius(3.dp.toPx()))
                    drawText(words, Ink.dark, on + Offset(w * .02f, 3.dp.toPx()))
                }
            }
        }
    }
}

/** A thin brass hook: over the rod, down, and through the head of the strip. */
private fun DrawScope.hook(x: Float, top: Float) {
    val r = 4.5.dp.toPx(); val over = -ROD.toPx() - 2.dp.toPx()
    val line = Path().apply {
        arcTo(Rect(x - 2 * r, over, x, over + 2 * r), 180f, 180f, true)
        lineTo(x, top - 1.dp.toPx())
    }
    drawPath(line, BRASS_SHADE, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    drawPath(line, SHINE, style = Stroke(.7.dp.toPx(), cap = StrokeCap.Round))
    drawCircle(BRASS_SHADE, 1.6.dp.toPx(), Offset(x, top - 1.dp.toPx()))
}

private const val BARS = 5

/** Bars stand in their open box, the way chocolate boxes sit on the counter, with the name on the front. Until it is [counted] a single bar stands there. */
@Composable
private fun Tray(product: Product, level: Float, counted: Boolean, modifier: Modifier) {
    val (image, filter) = packet(product, "bar")
    val edge = picture("shade_packet"); val floor = picture("shade_floor")
    val color = Color(product.color).copy(alpha = 1f)
    val pen = rememberTextMeasurer()
    val name = product.names(kadai().prefs.language).first
    Canvas(modifier) {
        if (image == null) return@Canvas
        val wide = minOf(size.width * .9f, size.height * .98f)
        val left = (size.width - wide) / 2; val right = left + wide; val bottom = size.height
        val top = bottom - wide * .3f; val back = bottom - wide * .5f; val lean = wide * .045f
        contact(floor, size.width / 2, bottom, wide)
        // The inside of the box, narrower at the back.
        val inside = Path().apply { moveTo(left, top); lineTo(left + lean, back); lineTo(right - lean, back); lineTo(right, top); lineTo(right, bottom - wide * .02f); lineTo(left, bottom - wide * .02f); close() }
        drawPath(inside, Brush.verticalGradient(listOf(lerp(color, Color.Black, .3f), lerp(color, Color.Black, .62f)), back, top))
        val lying = image.width > image.height
        val slim = minOf(image.width, image.height).toFloat() / maxOf(image.width, image.height)
        val long = minOf(wide * .84f, size.height * .92f, wide * .34f / slim); val thin = long * slim
        val step = minOf((wide - 2 * lean - wide * .05f - thin) / (BARS - 1), thin * 1.03f)
        for (i in 0 until if (counted) ceil(BARS * level).toInt() else 1) {
            val center = Offset(size.width / 2 + if (counted) step * (i - (BARS - 1) / 2f) else 0f, bottom - wide * .07f - long / 2)
            shade(edge, center - Offset(thin / 2, long / 2), Size(thin, long), .34f)
            rotate(if (lying) -90f else 0f, center) {
                val s = if (lying) Size(long, thin) else Size(thin, long)
                image(image, center - Offset(s.width / 2, s.height / 2), s, filter = filter)
            }
        }
        // The front dips in the middle, so the bars can be taken.
        val dip = top + wide * .05f; val r = wide * .02f
        val front = Path().apply {
            moveTo(left, top); lineTo(left + wide * .16f, top); cubicTo(left + wide * .24f, top, left + wide * .24f, dip, left + wide * .32f, dip)
            lineTo(right - wide * .32f, dip); cubicTo(right - wide * .24f, dip, right - wide * .24f, top, right - wide * .16f, top); lineTo(right, top)
            lineTo(right, bottom - r); lineTo(right - r, bottom); lineTo(left + r, bottom); lineTo(left, bottom - r); close()
        }
        drawPath(front, Brush.verticalGradient(listOf(lerp(color, Color.White, .1f), lerp(color, Color.Black, .16f)), top, bottom))
        drawPath(front, Brush.horizontalGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent, Color.Black.copy(alpha = .14f)), left, right))
        drawPath(front, lerp(color, Color.White, .5f), style = Stroke(1.dp.toPx()))
        val words = pen.print(name, wide * .9f, (wide * .15f).toSp().value.toInt().coerceIn(9, 16), 7, 1)
        drawText(words, topLeft = Offset(left + wide * .05f, dip + (bottom - dip - words.size.height) / 2))
    }
}

/** An item as it is sold: its photo, or a full jar, box or strip when it has none. */
@Composable
fun GoodsArt(product: Product, modifier: Modifier = Modifier) {
    val holder = product.holder
    if (holder == null || product.photoPath != null || product.picture.isNotEmpty()) return PackArt(product, modifier)
    val full = if (holder == PackKind.JAR) 100_000L else 12_000L
    CounterArt(Counter(product.copy(stockMilli = full, countedAt = 1), full, full, 0, Need.FINE, ""), modifier)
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

/** Behind the goods: white, and a little deeper just above the shelf so that glass shows. */
private val PANEL = Color(0xFFFCFEFD)
private val PANEL_DEEP = Color(0xFFE0EBE8)

private val JARS = 142.dp
private val STRIP = 236.dp
private val GLASS = 8.dp
private val RAIL = 26.dp
private val ROD = 6.dp

/** One rod with its strips, or one glass shelf with its jars, and under each what it costs, what it is and how much there is. */
@Composable
fun RackShelf(row: RackRow, first: Boolean, last: Boolean, info: ShelfInfo, language: String, open: (Long) -> Unit) {
    Column(
        Modifier.fillMaxWidth().drawBehind {
            // Down over the gap to the next row, so the panel is one piece.
            val more = if (last) 0f else 9.dp.toPx(); val r = 16.dp.toPx()
            val at = Offset(0f, if (first) 0f else -r); val s = Size(size.width, size.height + more + (if (first) 0f else r) + if (last) 0f else r)
            clipRect(0f, 0f, size.width, size.height + more) {
                drawRoundRect(PANEL, at, s, CornerRadius(r))
                // Light from above, deepest behind the foot of the goods, and light again under them.
                val deep = (if (row.hanging) RAIL + STRIP else JARS).toPx(); val from = deep * .3f
                drawRect(Brush.verticalGradient(listOf(PANEL, PANEL_DEEP), from, deep), Offset(0f, from), Size(size.width, deep - from))
                val under = if (row.hanging) deep else deep + GLASS.toPx(); val fade = (if (row.hanging) 40.dp else 16.dp).toPx()
                drawRect(Brush.verticalGradient(listOf(PANEL_DEEP, PANEL), under, under + fade), Offset(0f, under), Size(size.width, fade))
            }
        }.padding(bottom = if (last) 12.dp else 8.dp),
    ) {
        if (row.hanging) Box(Modifier.fillMaxWidth().height(RAIL).drawBehind { rod() })
        Row(Modifier.fillMaxWidth().drawBehind { if (!row.hanging) shelf() }.padding(horizontal = 6.dp)) {
            for (c in row.items) Place(c, info, language, Modifier.weight(c.places.toFloat()), row.hanging) { open(c.product.id) }
            (3 - row.items.sumOf { it.places }).let { if (it > 0) Spacer(Modifier.weight(it.toFloat())) }
        }
    }
}

/** A slim polished brass rod at the foot of the rail, with a round cap at each end and its shadow on the panel. */
private fun DrawScope.rod() {
    val h = ROD.toPx(); val y = size.height - h; val x = 14.dp.toPx(); val cap = 11.dp.toPx()
    drawRoundRect(Color(0x12102E2B), Offset(x, y + 5.dp.toPx()), Size(size.width - 2 * x, h), CornerRadius(h / 2))
    drawRect(Brush.verticalGradient(0f to BRASS, .28f to SHINE, .5f to BRASS, 1f to BRASS_SHADE, startY = y, endY = y + h), Offset(x, y), Size(size.width - 2 * x, h))
    for (end in listOf(x, size.width - x)) {
        val middle = Offset(end, y + h / 2)
        drawCircle(Brush.radialGradient(0f to SHINE, .45f to BRASS, 1f to BRASS_SHADE, center = middle - Offset(cap * .15f, cap * .18f), radius = cap * .62f), cap / 2, middle)
    }
}

/** A thin sheet of glass seen from a little above: the clear top, then the bright green edge. */
private fun DrawScope.shelf() {
    val top = JARS.toPx() - 7.dp.toPx(); val thick = 4.dp.toPx(); val edge = (JARS + GLASS).toPx() - thick
    drawRect(Brush.verticalGradient(listOf(Color(0x00F6FBFA), Color(0xFFF6FBFA)), top, edge), Offset(0f, top), Size(size.width, edge - top))
    drawRect(Brush.verticalGradient(listOf(Color(0xFFB9DDD2), Color(0xFF7FB8A8)), edge, edge + thick), Offset(0f, edge), Size(size.width, thick))
    drawRect(Color.White, Offset(0f, edge), Size(size.width, 1.dp.toPx()))
}

@Composable
private fun Place(c: Counter, info: ShelfInfo, language: String, modifier: Modifier, hanging: Boolean, onClick: () -> Unit) {
    val product = c.product
    val name = product.names(language).first
    val price = unitPrice(product.pricePaise, info.offers[product.id])
    val packs = c.fullMilli?.let { listOf(Pack(0, 0, PackKind.valueOf(product.shape.name), it)) }.orEmpty()
    val count = when { product.notCounted -> stringResource(R.string.voice_unknown_stock); product.finished -> stringResource(R.string.shelf_finished); else -> stockText(product, packs) }
    val fill = if (c.need == Need.FILL) stringResource(R.string.counter_fill) else null
    val said = listOfNotNull(stringResource(R.string.shelf_cell, name, price.rupees(), count), fill).joinToString(", ")
    val buy = product.finished || c.need == Need.BUY
    Column(modifier.clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = said; role = Role.Button; onClick { onClick(); true } }) {
        CounterArt(c, Modifier.fillMaxWidth().height(if (hanging) STRIP else JARS).padding(horizontal = 2.dp).padding(top = if (hanging) 0.dp else 12.dp), small = false)
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = if (hanging) 10.dp else GLASS + 10.dp, bottom = 12.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
            // The price comes first, so prices stand in one line however long the names are.
            PriceTag(price, size = 22.sp)
            Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Text(
                count, style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (buy) FontWeight.Bold else FontWeight.Normal), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                color = if (product.finished) Ink.redText else if (buy) Ink.amberText else Ink.soft,
            )
            if (!product.finished) Mark(product, info.today, fill, Modifier.padding(top = 3.dp))
        }
    }
}
