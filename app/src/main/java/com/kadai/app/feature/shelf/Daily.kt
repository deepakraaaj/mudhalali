package com.kadai.app.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.withTransaction
import com.kadai.app.R
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.Shop
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.feature.setup.ShelfName
import com.kadai.app.feature.setup.StarterItem
import com.kadai.app.feature.setup.addStarters
import com.kadai.app.feature.setup.byKey
import com.kadai.app.feature.setup.shelfKeys
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle

/** Every shop is asked for these each morning, so they are offered even before they are on the shelf. Names from starter.tsv. */
val ALWAYS_DAILY = listOf("Eggs", "Big onion", "Tomato", "Small onion")

/** Something whose price changes every day. [starter] is set while it is not on the shelf yet. */
data class Daily(val product: Product, val starter: StarterItem? = null) {
    val key get() = starter?.nameEn ?: "${product.id}"
    fun isSet(today: Long) = product.pricePaise > 0 && product.priceDay == today
}

/** The usual four first, then the rest of [shelf], always in the same order so the hand learns it. */
fun dailyList(shelf: List<Product>, always: List<StarterItem>): List<Daily> {
    val first = always.map { s ->
        shelf.firstOrNull { p -> s.isIn(listOf(ShelfName(p.nameEn, p.nameTa, p.sizeLabel)).shelfKeys()) }?.let { Daily(it) } ?: Daily(s.product(), s)
    }
    return first + (shelf - first.map { it.product }.toSet()).map { Daily(it) }
}

/** The next one on the shelf still showing an old price, going round from [done]. Null when all are set. */
fun List<Daily>.after(done: Daily, today: Long): Daily? {
    val at = indexOfFirst { it.key == done.key }
    return (drop(at + 1) + take(at.coerceAtLeast(0))).firstOrNull { it.starter == null && !it.isSet(today) }
}

/** Saves today's price, putting the item on the shelf first when it is not there yet. Returns its id. */
suspend fun Shop.setDaily(item: Daily, paise: Long): Long = db.withTransaction {
    val id = if (item.starter == null) item.product.id else addStarters(listOf(item.starter)).firstOrNull() ?: item.starter.priceIn(db.setup().names().byKey())!!.id
    setPrice(id, paise)
    id
}

@Composable
fun DailyRow(items: List<Daily>, today: Long, language: String, onPrice: (Daily) -> Unit, onMore: () -> Unit) = Column(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp),
) {
    Text(stringResource(R.string.shelf_daily), style = MaterialTheme.typography.titleMedium)
    // Runs on to the edges of the screen, past the padding of the page around it.
    LazyRow(
        Modifier.layout { row, room ->
            val side = SIDE.roundToPx()
            val placed = row.measure(room.copy(minWidth = 0, maxWidth = room.maxWidth + 2 * side))
            layout(room.maxWidth, placed.height) { placed.place(-side, 0) }
        },
        contentPadding = PaddingValues(horizontal = SIDE), horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, { it.key }) { DailyCard(it, today, language) { onPrice(it) } }
        item {
            Column(
                Modifier.size(WIDE, HIGH).clip(block).background(Ink.brandSoft).clickable(role = Role.Button, onClick = onMore).padding(8.dp),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(28.dp), Ink.brand)
                Text(stringResource(R.string.shelf_add_more), style = MaterialTheme.typography.labelMedium, color = Ink.brand, textAlign = TextAlign.Center)
            }
        }
    }
}

private val WIDE = 96.dp
private val HIGH = 84.dp

@Composable
private fun DailyCard(item: Daily, today: Long, language: String, onClick: () -> Unit) {
    val name = item.product.names(language).first
    val price = item.product.pricePaise
    val set = item.isSet(today)
    val state = stringResource(if (set) R.string.today else if (price > 0) R.string.shelf_old_price else R.string.shelf_no_price_yet)
    Column(
        Modifier.width(WIDE).clip(block).clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = "$name, ${if (price > 0) price.rupees() else ""} $state"; role = Role.Button; onClick { onClick(); true } },
    ) {
        Standing(item.product, Modifier.fillMaxWidth().height(HIGH))
        Column(Modifier.padding(start = 2.dp, top = 7.dp)) {
            Text(if (price > 0) price.rupees() else "₹ –", style = priceStyle(25.sp, if (price > 0) Ink.dark else Ink.soft), maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (set) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(14.dp), Ink.greenText)
                Text(state, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = if (set) Ink.greenText else if (price > 0) Ink.amberText else Ink.brand, maxLines = 1)
            }
            // More than one line: big and small onion differ only in the first word, and the second is long in Tamil.
            Text(name, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One price, typed large. The last price is one tap away, for the days it did not change. */
@Composable
fun DailySheet(item: Daily, language: String, onDone: (Long) -> Unit) = SheetColumn {
    var text by remember(item.key) { mutableStateOf("") }
    val paise = parseRupees(text) ?: 0
    val last = item.product.pricePaise
    val unit = item.product.unit
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        PackArt(item.product, Modifier.size(72.dp))
        Column(Modifier.weight(1f)) {
            Text(item.product.names(language).first, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.product.sizeLabel.ifEmpty { null } ?: if (unit == SellUnit.PIECE) stringResource(R.string.shelf_price_one) else "1 " + stringResource(unit.label()), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
        }
        Text("₹" + text.ifEmpty { " –" }, style = priceStyle(44.sp, if (text.isEmpty()) Ink.soft else Ink.brand), maxLines = 1)
    }
    KeyPad(text, { text = it }, maxDigits = 5)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (last > 0) LineButton(stringResource(R.string.shelf_same_price, last.rupees()), { onDone(last) }, Modifier.weight(1f))
        BigButton(stringResource(R.string.save), { onDone(paise) }, Modifier.weight(1f), enabled = paise > 0)
    }
}
