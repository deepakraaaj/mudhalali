package com.kadai.app.feature.shelf

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.room.withTransaction
import com.kadai.app.R
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.Shop
import com.kadai.app.data.notCounted
import com.kadai.app.domain.ONE
import com.kadai.app.domain.qty
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import com.kadai.app.ui.Pose
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** What to do about a jar, box or strip, the most urgent first. ASK means nobody has said how much there is. */
enum class Need { BUY, FILL, ASK, FINE }

/**
 * One jar on the counter or strip on a hook. The one in use holds [openMilli] of [fullMilli], and [spare] more full ones wait inside.
 * Only the total is stored, so every sale empties the one in use, and the next full one follows it.
 */
data class Counter(val product: Product, val fullMilli: Long?, val openMilli: Long, val spare: Long, val need: Need, val fillKey: String) {
    val level get() = if (fullMilli == null) 0f else openMilli.toFloat() / fullMilli
    val kind get() = PackKind.valueOf(product.shape.name)
}

/** A quarter or less is time to fill it from inside, or to buy when nothing is inside. [filled] holds the ones the owner has just filled. */
fun counterOf(row: CounterRow, filled: Set<String>): Counter {
    val full = row.fullMilli?.takeIf { it > 0 }
    val total = row.product.stockMilli.coerceAtLeast(0)
    if (full == null || row.product.notCounted) return Counter(row.product, full, 0, 0, Need.ASK, "")
    if (total == 0L) return Counter(row.product, full, 0, 0, Need.BUY, "")
    val open = (total - 1) % full + 1
    val spare = (total - open) / full
    // A new delivery or the next jar makes a new key, so it is asked again.
    val key = "FILL:${row.product.id}:$spare:${row.lastBatch}"
    return when {
        open * 4 > full -> Counter(row.product, full, open, spare, Need.FINE, key)
        spare == 0L -> Counter(row.product, full, open, 0, Need.BUY, key)
        key in filled -> Counter(row.product, full, full, spare - 1, Need.FINE, key)
        else -> Counter(row.product, full, open, spare, Need.FILL, key)
    }
}

fun Shop.counter() = combine(db.shelf().counter(), dismissed()) { rows, done -> done.toSet().let { d -> rows.map { counterOf(it, d) }.sortedBy { it.need } } }

/** [quarters] of a full one is on the counter and [spare] full ones are inside. Never less than one piece unless it is empty. */
fun counterTotal(fullMilli: Long, quarters: Int, spare: Int): Long =
    spare * fullMilli + if (quarters == 0) 0 else (fullMilli * quarters / 4 / ONE).coerceAtLeast(1) * ONE

/** Saves how much one full jar, box or strip holds, and how much there is now. Returns the change for undo. */
suspend fun Shop.setCounter(item: Counter, fullMilli: Long, totalMilli: Long): Long? = db.withTransaction {
    if (fullMilli != item.fullMilli) {
        val packs = packs(item.product.id).first()
        val old = packs.firstOrNull { it.kind == item.kind && it.holdsMilli == item.fullMilli }
        val others = packs.filter { it != old && !(it.kind == item.kind && it.holdsMilli == fullMilli) }
        saveProduct(product(item.product.id).first()!!, others + (old?.copy(holdsMilli = fullMilli) ?: Pack(0, item.product.id, item.kind, fullMilli)))
    }
    setCount(item.product.id, totalMilli)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CounterScreen(nav: NavController) {
    val app = kadai()
    val items by remember { app.shop.counter() }.collectAsStateWithLifecycle(null)
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.shelf_failed)
    val filled = stringResource(R.string.counter_filled)
    val words = LocalResources.current
    var open by remember { mutableStateOf<Counter?>(null) }
    CounterContent(items, app.prefs.language, { nav.popBackStack() }, { nav.navigate(it) }) { open = it }
    val item = open ?: return
    ModalBottomSheet({ open = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper) {
        CounterSheet(item, app.prefs.language, {
            open = null
            app.write(toasts, failed) {
                app.shop.dismiss(item.fillKey, 365)
                toasts.say(filled) { app.write(toasts, failed) { app.shop.dismiss(item.fillKey, -1) } }
            }
        }) { full, total ->
            open = null
            app.write(toasts, failed) {
                val move = app.shop.setCounter(item, full, total)
                val text = words.getString(R.string.shelf_counted, words.stock(total, item.product.unit, listOf(Pack(0, 0, item.kind, full))))
                toasts.say(text, move?.let { m -> { app.write(toasts, failed) { app.shop.undoMove(m) } } })
            }
        }
    }
}

@Composable
fun CounterContent(items: List<Counter>?, language: String, onBack: () -> Unit, open: (String) -> Unit, onItem: (Counter) -> Unit) = Page(
    stringResource(R.string.counter_title), onBack, Modifier.fillMaxSize(),
    { IconButton({ open(Go.pick(Aisle.SWEET.name)) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.shelf_add_goods), Modifier.size(30.dp)) } },
) {
    if (items == null) return@Page
    if (items.isEmpty()) return@Page Column(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp)) {
        Empty(stringResource(R.string.counter_none), pose = Pose.POINT)
        BigButton(stringResource(R.string.counter_add_candy), { open(Go.pick(Aisle.SWEET.name)) }, icon = Icons.Rounded.Add)
        LineButton(stringResource(R.string.counter_add_chips), { open(Go.pick(search = "chips")) }, Modifier.fillMaxWidth(), Icons.Rounded.Add)
    }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, { it.product.id }) { CounterCell(it, language, Modifier.animateItem()) { onItem(it) } }
    }
}

@Composable
private fun CounterCell(item: Counter, language: String, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(16.dp)).background(Ink.paper).clickable(role = Role.Button, onClick = onClick).fillMaxWidth().padding(8.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
) {
    CounterArt(item.product.shape, item.level, Color(item.product.color or 0xFF000000.toInt()), Modifier.size(88.dp))
    Text(
        listOf(item.product.names(language).first, item.product.sizeLabel).filter { it.isNotEmpty() }.joinToString("  "),
        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    val (text, color) = when (item.need) {
        Need.BUY -> stringResource(R.string.counter_buy) to Ink.redText
        Need.FILL -> stringResource(R.string.counter_fill) to Ink.amberText
        Need.ASK -> stringResource(R.string.counter_ask) to Ink.brand
        Need.FINE -> stringResource(R.string.counter_left, item.openMilli.qty()) to Ink.greenText
    }
    Text(text, style = MaterialTheme.typography.titleSmall, color = color, textAlign = TextAlign.Center)
    // An empty line keeps the cards the same height.
    Text(if (item.spare > 0) stringResource(R.string.counter_inside, item.spare.toInt()) else "", style = MaterialTheme.typography.labelSmall, color = Ink.soft, textAlign = TextAlign.Center)
}

/** The way in from the front of the shop, with how many need the owner. */
@Composable
fun CounterLine(items: List<Counter>, onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(16.dp)).background(Ink.paper).clickable(role = Role.Button, onClick = onClick).fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    CounterArt(PackShape.JAR, .6f, Color(0xFFC06A1E), Modifier.size(52.dp))
    Text(stringResource(R.string.counter_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Column(horizontalAlignment = Alignment.End) {
        if (items.isEmpty()) Text("+ " + stringResource(R.string.shelf_add_brand), style = MaterialTheme.typography.titleSmall, color = Ink.brand)
        val fill = items.count { it.need == Need.FILL }
        val buy = items.count { it.need == Need.BUY }
        if (fill > 0) Text(stringResource(R.string.counter_to_fill, fill), style = MaterialTheme.typography.titleSmall, color = Ink.amberText)
        if (buy > 0) Text(stringResource(R.string.counter_to_buy, buy), style = MaterialTheme.typography.titleSmall, color = Ink.redText)
    }
}

/** A look is enough: how full the one in use is, and how many full ones wait inside. */
@Composable
fun CounterSheet(item: Counter, language: String, onFilled: () -> Unit, onSave: (Long, Long) -> Unit) = SheetColumn {
    var full by remember { mutableStateOf(item.fullMilli) }
    var asking by remember { mutableStateOf(item.fullMilli == null) }
    var quarters by remember { mutableStateOf(if (item.need == Need.ASK) null else LEVELS.map { it.first }.minBy { kotlin.math.abs(it / 4f - item.level) }) }
    var spare by remember { mutableIntStateOf(item.spare.toInt()) }
    val kind = stringResource(item.kind.label())
    Text(item.product.names(language).first, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    val holds = full
    if (asking || holds == null) {
        var text by remember { mutableStateOf("") }
        Text(stringResource(R.string.counter_holds_ask, kind), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (n in if (item.product.shape == PackShape.JAR) listOf(50, 100, 150, 200) else listOf(10, 12, 20, 24)) {
                Choice("$n", false, { full = n * ONE; asking = false }, Modifier.weight(1f).heightIn(min = 48.dp))
            }
        }
        Text(text.ifEmpty { "–" }, style = priceStyle(40.sp))
        KeyPad(text, { text = it }, decimals = 0, maxDigits = 4)
        BigButton(stringResource(R.string.shelf_ok), { full = text.toLong() * ONE; asking = false }, enabled = (text.toIntOrNull() ?: 0) > 0)
        return@SheetColumn
    }
    if (item.need == Need.FILL) LineButton(stringResource(R.string.counter_i_filled), onFilled, Modifier.fillMaxWidth(), Icons.Rounded.Check)
    Text(stringResource(R.string.counter_how_full), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        for ((n, word) in LEVELS) Column(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (n == quarters) Ink.brandSoft else Ink.paper)
                .border(if (n == quarters) 2.dp else 1.dp, if (n == quarters) Ink.brand else Ink.line, RoundedCornerShape(14.dp))
                .selectable(n == quarters, role = Role.RadioButton) { quarters = n }.padding(vertical = 8.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
        ) {
            CounterArt(item.product.shape, n / 4f, Color(item.product.color or 0xFF000000.toInt()), Modifier.size(64.dp))
            Text(stringResource(word), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(R.string.counter_spare, kind), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        IconButton({ spare-- }, Modifier.size(48.dp), enabled = spare > 0) { Icon(Icons.Rounded.Remove, stringResource(R.string.shelf_less)) }
        Text("$spare", Modifier.widthIn(min = 32.dp), style = priceStyle(26.sp), textAlign = TextAlign.Center)
        IconButton({ spare++ }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.shelf_more)) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(R.string.counter_holds, kind, holds.qty()), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        LineButton(stringResource(R.string.counter_change), { asking = true })
    }
    val total = quarters?.let { counterTotal(holds, it, spare) }
    BigButton(if (total == null) stringResource(R.string.save) else stringResource(R.string.counter_save, total.qty()), { onSave(holds, total!!) }, enabled = total != null)
}

private val LEVELS = listOf(4 to R.string.counter_full, 2 to R.string.counter_half, 1 to R.string.counter_little, 0 to R.string.counter_empty)

/** A sweet jar, a counter box or a hanging strip, as full as [level] says. */
@Composable
fun CounterArt(shape: PackShape, level: Float, color: Color, modifier: Modifier = Modifier) {
    val now by animateFloatAsState(level, tween(500), label = "level")
    Canvas(modifier) {
        // Drawn on a 100 x 100 sheet.
        scale(size.minDimension / 100f, Offset.Zero) {
            when (shape) {
                PackShape.JAR -> jar(now, color)
                PackShape.SARAM -> strip(now, color)
                else -> box(now, color)
            }
        }
    }
}

private fun DrawScope.jar(level: Float, color: Color) {
    drawRoundRect(Color(0xFFEAF3F6), Offset(16f, 18f), Size(68f, 78f), CornerRadius(12f))
    val shades = listOf(color, lerp(color, Color.White, .35f), lerp(color, Color.Black, .15f))
    val all = 30
    for (i in 0 until kotlin.math.ceil(all * level).toInt()) {
        val row = i / 5
        // Every other row leans, the way sweets settle.
        drawCircle(shades[(i * 7 + row) % 3], 6.4f, Offset(24f + (i % 5) * 12f + if (row % 2 == 0) 0f else 4f, 88f - row * 11.2f))
    }
    drawRoundRect(Color(0xFFA9C2CA), Offset(16f, 18f), Size(68f, 78f), CornerRadius(12f), Stroke(2.5f))
    drawRoundRect(Color.White.copy(alpha = .6f), Offset(22f, 28f), Size(5f, 48f), CornerRadius(3f))
    drawRoundRect(Color(0xFFD8343B), Offset(20f, 5f), Size(60f, 15f), CornerRadius(5f))
}

private fun DrawScope.strip(level: Float, color: Color) {
    drawRoundRect(Color(0xFF8A969E), Offset(4f, 4f), Size(92f, 5f), CornerRadius(2.5f))
    val left = kotlin.math.ceil(12 * level).toInt()
    for (i in 0 until 12) {
        val at = Offset(9f + (i % 4) * 21f, 12f + (i / 4) * 29f)
        // Sold from the bottom up; the gap shows where a packet hung.
        if (i < left) {
            drawRoundRect(color, at, Size(18f, 26f), CornerRadius(2.5f))
            drawRect(lerp(color, Color.White, .55f), at, Size(18f, 4f))
            drawRect(lerp(color, Color.White, .55f), at + Offset(0f, 22f), Size(18f, 4f))
            drawCircle(Color.White.copy(alpha = .85f), 5f, at + Offset(9f, 13f))
        } else drawRoundRect(Ink.line, at, Size(18f, 26f), CornerRadius(2.5f), Stroke(1.5f))
    }
}

private fun DrawScope.box(level: Float, color: Color) {
    drawRoundRect(lerp(color, Color.Black, .35f), Offset(8f, 34f), Size(84f, 40f), CornerRadius(4f))
    val left = kotlin.math.ceil(8 * level).toInt()
    for (i in 0 until left) {
        val at = Offset(12f + i * 9.7f, 18f)
        drawRoundRect(if (i % 2 == 0) color else lerp(color, Color.White, .2f), at, Size(8.4f, 50f), CornerRadius(2f))
        drawRect(Color.White.copy(alpha = .75f), at + Offset(2f, 8f), Size(4.4f, 18f))
    }
    drawRoundRect(lerp(color, Color.White, .2f), Offset(6f, 54f), Size(88f, 38f), CornerRadius(5f))
    drawRoundRect(Color.White.copy(alpha = .85f), Offset(28f, 65f), Size(44f, 15f), CornerRadius(4f))
}
