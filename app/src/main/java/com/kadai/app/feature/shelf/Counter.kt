package com.kadai.app.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.withTransaction
import com.kadai.app.R
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.Shop
import com.kadai.app.data.notCounted
import com.kadai.app.domain.ONE
import com.kadai.app.domain.qty
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stockText
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** What to do about a jar, box or strip. ASK means nobody has said how much there is, or how much one holds. */
enum class Need { BUY, FILL, ASK, FINE }

/** What the item stands in on the counter or hangs in: a sweet jar, a chocolate box or a strip. Null for everything else. */
val Product.holder: PackKind? get() = when {
    unit != SellUnit.PIECE -> null
    shape == PackShape.SARAM -> PackKind.SARAM
    category == Aisle.SWEET.name && sizeLabel.isEmpty() && shape == PackShape.JAR -> PackKind.JAR
    category == Aisle.SWEET.name && sizeLabel.isEmpty() && shape == PackShape.BOX -> PackKind.BOX
    else -> null
}

/** What one full jar, box or strip holds. Null when nobody has said. */
fun List<Pack>.fullOf(holder: PackKind) = filter { it.kind == holder }.minOfOrNull { it.holdsMilli }

/**
 * One jar on the counter or strip on a hook. The one in use holds [openMilli] of [fullMilli], and [spare] more full ones wait inside.
 * Only the total is stored, so every sale empties the one in use, and the next full one follows it.
 */
data class Counter(val product: Product, val fullMilli: Long?, val openMilli: Long, val spare: Long, val need: Need, val fillKey: String) {
    val level get() = if (fullMilli == null) 0f else openMilli.toFloat() / fullMilli
}

/** Low means the same here as everywhere: [Product.lowMilli]. Above that, a quarter or less is time to fill it from inside. [filled] holds the ones the owner has just filled. */
fun counterOf(row: CounterRow, filled: Set<String>): Counter {
    val full = row.fullMilli?.takeIf { it > 0 }
    val total = row.product.stockMilli.coerceAtLeast(0)
    if (full == null || row.product.notCounted) return Counter(row.product, full, 0, 0, Need.ASK, "")
    val (open, spare) = inUse(total, full)
    // A new delivery or the next jar makes a new key, so it is asked again.
    val key = "FILL:${row.product.id}:$spare:${row.lastBatch}"
    return when {
        total <= row.product.lowMilli -> Counter(row.product, full, open, spare, Need.BUY, key)
        open * 4 > full || spare == 0L -> Counter(row.product, full, open, spare, Need.FINE, key)
        key in filled -> Counter(row.product, full, full, spare - 1, Need.FINE, key)
        else -> Counter(row.product, full, open, spare, Need.FILL, key)
    }
}

/** How much is in the one in use, and how many full ones are behind it. */
private fun inUse(total: Long, full: Long) = if (total <= 0) 0L to 0L else ((total - 1) % full + 1).let { it to (total - it) / full }

fun Shop.counter() = combine(db.shelf().counter(), dismissed()) { rows, done -> done.toSet().let { d -> rows.map { counterOf(it, d) } } }

/** [quarters] of a full one is on the counter and [spare] full ones are inside. Never less than one piece unless it is empty. */
fun counterTotal(fullMilli: Long, quarters: Int, spare: Int): Long =
    spare * fullMilli + if (quarters == 0) 0 else (fullMilli * quarters / 4 / ONE).coerceAtLeast(1) * ONE

/** Remembers how much one full jar, box or strip holds, and calls it low when a quarter of the last one is left. The stock stays as it is. Returns how to take it back. */
suspend fun Shop.setHolds(id: Long, holder: PackKind, fullMilli: Long): suspend () -> Unit = db.withTransaction {
    val product = requireNotNull(db.products().get(id))
    val packs = db.products().packs(id)
    val old = packs.filter { it.kind == holder }.minByOrNull { it.holdsMilli }
    val others = packs.filter { it != old && !(it.kind == holder && it.holdsMilli == fullMilli) }
    saveProduct(product.copy(lowMilli = counterTotal(fullMilli, 1, 0)), others + (old?.copy(holdsMilli = fullMilli) ?: Pack(0, id, holder, fullMilli)))
    suspend { db.withTransaction { db.products().get(id)?.let { saveProduct(it.copy(lowMilli = product.lowMilli), packs) }; Unit } }
}

/** How many pieces one full jar, box or strip holds: asked once. [onSkip] is for those who would rather count pieces. */
@Composable
fun HoldsAsk(holder: PackKind, onSkip: () -> Unit, onDone: (Long) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    var text by remember { mutableStateOf("") }
    Text(stringResource(R.string.counter_holds_ask, stringResource(holder.label())), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        for (n in if (holder == PackKind.JAR) listOf(50, 100, 150, 200) else listOf(10, 12, 20, 24)) {
            LineButton("$n", { onDone(n * ONE) }, Modifier.weight(1f))
        }
    }
    Text(text.ifEmpty { "–" }, style = priceStyle(40.sp))
    KeyPad(text, { text = it }, decimals = 0, maxDigits = 4)
    BigButton(stringResource(R.string.shelf_ok), { onDone(text.toLong() * ONE) }, enabled = (text.toIntOrNull() ?: 0) > 0)
    QuietButton(stringResource(R.string.counter_pieces), onSkip, Modifier.fillMaxWidth())
}

/** A look is enough: how full the one in use is, and how many full ones wait inside. Nothing is chosen at first, so what is not touched stays exact. */
@Composable
fun LevelSheet(product: Product, holder: PackKind, packs: List<Pack>, language: String, onHolds: (Long) -> Unit, onType: () -> Unit, onSave: (Long) -> Unit) = SheetColumn {
    val full = packs.fullOf(holder)
    var asking by remember(full) { mutableStateOf(full == null) }
    SheetTitle(product.names(language).first)
    if (asking || full == null) return@SheetColumn HoldsAsk(holder, onType) { if (it == full) asking = false else onHolds(it) }
    val (open, inside) = inUse(product.stockMilli, full)
    var quarters by remember(full) { mutableStateOf<Int?>(null) }
    var spare by remember(full) { mutableIntStateOf(inside.toInt()) }
    val kind = stringResource(holder.label())
    if (!product.notCounted) Text(stringResource(R.string.shelf_count_app, stockText(product, packs)), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
    Text(stringResource(R.string.counter_how_full), Modifier.fillMaxWidth().padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
    // Four of them on one ground, side by side, so they compare at a glance.
    Row(Modifier.fillMaxWidth().background(GROUND, RoundedCornerShape(16.dp)).padding(4.dp)) {
        for ((n, word) in LEVELS) Column(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (n == quarters) Ink.paper else GROUND)
                .border(2.dp, if (n == quarters) Ink.brand else GROUND, RoundedCornerShape(12.dp))
                .selectable(n == quarters, role = Role.RadioButton) { quarters = n }.padding(vertical = 10.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            CounterArt(Counter(product.copy(stockMilli = full * n / 4, countedAt = 1), full, full * n / 4, 0, Need.FINE, ""), Modifier.fillMaxWidth().height(if (holder == PackKind.BOX) 88.dp else 112.dp).padding(horizontal = 5.dp).then(if (holder == PackKind.SARAM) Modifier.rod() else Modifier))
            Text(stringResource(word), style = MaterialTheme.typography.labelMedium, color = if (n == quarters) Ink.brand else Ink.dark, textAlign = TextAlign.Center)
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(R.string.counter_spare, kind), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        IconButton({ spare-- }, Modifier.size(48.dp), enabled = spare > 0) { Icon(Icons.Rounded.Remove, stringResource(R.string.shelf_less)) }
        Text("$spare", Modifier.widthIn(min = 32.dp), style = priceStyle(26.sp), textAlign = TextAlign.Center)
        IconButton({ spare++ }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.shelf_more)) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(R.string.counter_holds, kind, full.qty()), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        QuietButton(stringResource(R.string.counter_change), { asking = true })
    }
    if (quarters == 0 && spare > 0) Text(stringResource(R.string.counter_open_next, kind), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, color = Ink.amberText)
    val total = quarters?.let { counterTotal(full, it, spare) } ?: (spare * full + open)
    val touched = quarters != null || spare != inside.toInt()
    BigButton(if (touched) stringResource(if (quarters == null) R.string.counter_save_exact else R.string.counter_save, total.qty()) else stringResource(R.string.save), { onSave(total) }, enabled = touched)
    QuietButton(stringResource(R.string.counter_pieces), onType, Modifier.fillMaxWidth())
}

private val LEVELS = listOf(4 to R.string.counter_full, 2 to R.string.counter_half, 1 to R.string.counter_little, 0 to R.string.counter_empty)
