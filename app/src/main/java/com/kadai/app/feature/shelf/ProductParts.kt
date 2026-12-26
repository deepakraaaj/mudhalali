package com.kadai.app.feature.shelf

import android.content.res.Resources
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.MoveType
import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.finished
import com.kadai.app.domain.ONE
import com.kadai.app.domain.parseQty
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.qty
import com.kadai.app.domain.rupees
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.label
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import com.kadai.app.ui.stockText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.sign

/** "250 g", "1.5 kg", "3": the way a customer says it. */
fun Resources.measure(qtyMilli: Long, unit: SellUnit): String = when {
    unit == SellUnit.PIECE -> qtyMilli.qty()
    qtyMilli >= ONE -> "${qtyMilli.qty()} ${getString(unit.label())}"
    else -> getString(if (unit == SellUnit.KG) R.string.shelf_grams else R.string.shelf_ml, qtyMilli.toString())
}

/** The item, large. When one is sold it slips away and the next comes forward; an undone sale comes back the other way. */
@Composable
fun Rack(product: Product, height: Dp) {
    val stock = product.stockMilli
    val before = remember { longArrayOf(stock) }
    val slide = remember(stock) { Animatable((before[0] - stock).sign.toFloat()) }
    val arrive = remember { Animatable(0f) }
    SideEffect { before[0] = stock }
    LaunchedEffect(slide) { slide.animateTo(0f, tween(360, easing = FastOutSlowInEasing)) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxWidth().height(height).background(Ink.paper), Alignment.Center) {
        PackArt(product, Modifier.padding(vertical = 8.dp).size(height - 16.dp).graphicsLayer {
            val away = kotlin.math.abs(slide.value)
            translationX = slide.value * 60.dp.toPx()
            val size = (.9f + .1f * arrive.value) * (1 - .12f * away)
            scaleX = size; scaleY = size
            alpha = (if (product.finished) .35f else 1f) * (1 - .6f * away) * arrive.value
        })
    }
}

/** One way to sell, with its price. */
@Composable
fun WayTile(title: String, price: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) = Surface(
    selected, onClick, modifier.heightIn(min = 54.dp), shape = RoundedCornerShape(10.dp), color = if (selected) Ink.brand else Ink.paper,
    contentColor = if (selected) Color.White else Ink.dark, border = if (selected) null else BorderStroke(1.dp, Ink.line),
) {
    Column(Modifier.padding(horizontal = 3.dp, vertical = 5.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = LocalContentColor.current, textAlign = TextAlign.Center, maxLines = 2)
        Text(price, style = priceStyle(19.sp, LocalContentColor.current), maxLines = 1)
    }
}

/** What happened to this item lately, newest first. Each line can be taken back. */
@Composable
fun Lately(info: ProductInfo, showCost: Boolean, onTakeBack: (PastMove) -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.line), Arrangement.spacedBy(1.dp)) {
    val unit = info.product.unit
    for (past in info.past) key(past.move.id) {
        Row(
            Modifier.fillMaxWidth().background(Ink.paper).heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Icon(moveIcon(past.move.type), null, Modifier.size(22.dp), Ink.soft)
            Column(Modifier.weight(1f)) {
                val cost = past.move.costPaise?.takeIf { showCost && past.move.type == MoveType.IN }
                Text(listOfNotNull(moveWords(past, unit, info.packs), cost?.rupees()).joinToString("  "), style = MaterialTheme.typography.titleSmall)
                Text(moveDetail(past, info.today), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
            }
            IconButton({ onTakeBack(past) }, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo), tint = Ink.dark) }
        }
    }
}

private fun moveIcon(type: MoveType) = when (type) {
    MoveType.SOLD -> Icons.Rounded.ShoppingBag
    MoveType.WASTED -> Icons.Rounded.DeleteOutline
    MoveType.RETURNED -> Icons.Rounded.LocalShipping
    MoveType.IN -> Icons.Rounded.Inventory2
    MoveType.COUNT_UP, MoveType.COUNT_DOWN -> Icons.Rounded.Checklist
}

/** "Sold 2 · ₹4", "Counted −3". */
@Composable
private fun moveWords(past: PastMove, unit: SellUnit, packs: List<Pack>): String {
    val move = past.move
    val amount = LocalResources.current.goods(move.qtyMilli, unit, packs)
    return when (move.type) {
        MoveType.SOLD -> stringResource(R.string.shelf_sold_line, amount, (move.totalPaise ?: 0).rupees())
        MoveType.WASTED -> stringResource(R.string.shelf_thrown, amount)
        MoveType.RETURNED -> stringResource(R.string.shelf_returned, amount)
        MoveType.IN -> stringResource(R.string.shelf_came, amount)
        MoveType.COUNT_UP -> stringResource(R.string.shelf_count_line, "+$amount")
        MoveType.COUNT_DOWN -> stringResource(R.string.shelf_count_line, "−$amount")
    }
}

private fun Resources.goods(qtyMilli: Long, unit: SellUnit, packs: List<Pack>) = if (unit == SellUnit.PIECE) stock(qtyMilli, unit, packs) else measure(qtyMilli, unit)

/** The time today or the day before that, how it was paid, and by whom. */
@Composable
private fun moveDetail(past: PastMove, today: Long): String {
    val at = Instant.ofEpochMilli(past.move.at).atZone(ZoneId.systemDefault())
    val pattern = if (at.toLocalDate().toEpochDay() == today) "h:mm a" else "d MMM"
    val paid = when (past.move.payMode) { PayMode.CASH -> R.string.cash; PayMode.UPI -> R.string.upi; PayMode.CREDIT -> R.string.credit; null -> null }
    return listOfNotNull(DateTimeFormatter.ofPattern(pattern, LocalConfiguration.current.locales[0]).format(at), paid?.let { stringResource(it) }, past.who).joinToString("  ")
}

// ---- What slides up from the bottom ----

@Composable
internal fun SheetColumn(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().background(Ink.paper).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 14.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
) { content() }

@Composable
private fun SheetTitle(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)

@Composable
private fun Typed(text: String, under: String?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(text, style = priceStyle(44.sp), maxLines = 1)
    if (under != null) Text(under, style = MaterialTheme.typography.titleSmall, color = Ink.soft)
}

/** Asks for an amount of money: a price to save, or how many rupees' worth. [under] explains what was typed. */
@Composable
fun RupeeSheet(title: String, done: String, quick: List<Long> = emptyList(), under: (Long) -> String? = { null }, onDone: (Long) -> Unit) = SheetColumn {
    var text by remember { mutableStateOf("") }
    val paise = parseRupees(text) ?: 0
    SheetTitle(title)
    if (quick.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        for (q in quick) Choice(q.rupees(), false, { onDone(q) }, Modifier.weight(1f).heightIn(min = 48.dp))
    }
    Typed("₹$text", if (paise > 0) under(paise) else null)
    KeyPad(text, { text = it })
    BigButton(done, { onDone(paise) }, enabled = paise > 0)
}

/** Any weight or volume, typed in grams or kilos. */
@Composable
fun WeightSheet(unit: SellUnit, under: (Long) -> String?, onDone: (Long) -> Unit) = SheetColumn {
    var text by remember { mutableStateOf("") }
    var small by remember { mutableStateOf(true) }
    val milli = (if (small) text.toLongOrNull() else parseQty(text)) ?: 0
    val smallWord = stringResource(if (unit == SellUnit.KG) R.string.shelf_gram else R.string.shelf_mls)
    val bigWord = stringResource(unit.label())
    SheetTitle(stringResource(R.string.shelf_how_much))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Choice(smallWord, small, { small = true; text = "" }, Modifier.weight(1f).heightIn(min = 48.dp))
        Choice(bigWord, !small, { small = false; text = "" }, Modifier.weight(1f).heightIn(min = 48.dp))
    }
    Typed("${text.ifEmpty { "0" }} ${if (small) smallWord else bigWord}", if (milli > 0) under(milli) else null)
    KeyPad(text, { text = it }, decimals = if (small) 0 else 3, maxDigits = if (small) 5 else 3)
    BigButton(stringResource(R.string.shelf_ok), { onDone(milli) }, enabled = milli > 0)
}

@Composable
fun TimesSheet(under: (Int) -> String?, onDone: (Int) -> Unit) = SheetColumn {
    var text by remember { mutableStateOf("") }
    val n = text.toIntOrNull() ?: 0
    SheetTitle(stringResource(R.string.shelf_how_many))
    Typed(text.ifEmpty { "0" }, if (n > 0) under(n) else null)
    KeyPad(text, { text = it }, decimals = 0, maxDigits = 4)
    BigButton(stringResource(R.string.shelf_ok), { onDone(n) }, enabled = n > 0)
}

/** Counts the shelf the way it is stacked: boxes, saram and what is loose. */
@Composable
fun CountSheet(product: Product, packs: List<Pack>, onDone: (Long) -> Unit) = SheetColumn {
    val sizes = remember(packs) { packs.sortedByDescending { it.holdsMilli } }
    val typed = remember(packs) { mutableStateListOf(*Array(sizes.size + 1) { "" }) }
    var at by remember(packs) { mutableIntStateOf(0) }
    val total = countTotal(typed.mapIndexed { i, t -> (sizes.getOrNull(i)?.holdsMilli ?: ONE) to (parseQty(t) ?: 0) })
    val unitWord = if (product.unit == SellUnit.PIECE) null else stringResource(product.unit.label())
    SheetTitle(stringResource(R.string.shelf_count_title))
    Text(stringResource(R.string.shelf_count_app, stockText(product, packs)), style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        typed.forEachIndexed { i, text ->
            val pack = sizes.getOrNull(i)
            val title = pack?.let { "${stringResource(it.kind.label())} ${it.holdsMilli.qty()}" }
                ?: listOfNotNull(if (sizes.isEmpty()) null else stringResource(R.string.shelf_loose), unitWord).joinToString(" ")
            val picked = at == i
            Surface(selected = picked, onClick = { at = i }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = if (picked) Ink.brand else Ink.field, contentColor = if (picked) Color.White else Ink.dark) {
                Column(Modifier.padding(6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.labelMedium, color = LocalContentColor.current, textAlign = TextAlign.Center)
                    Text(text.ifEmpty { "–" }, style = priceStyle(36.sp, LocalContentColor.current), maxLines = 1)
                }
            }
        }
    }
    val loose = at == sizes.size
    KeyPad(typed[at], { typed[at] = it }, decimals = if (loose && product.unit != SellUnit.PIECE) 3 else 0, maxDigits = 5)
    val words = LocalResources.current.stock(total, product.unit, packs)
    BigButton(if (typed.any { it.isNotEmpty() }) "${stringResource(R.string.save)}  $words" else stringResource(R.string.save), { onDone(total) }, enabled = typed.any { it.isNotEmpty() })
}

/** Choosing a customer completes the credit sale, so credit is two taps. */
@Composable
fun CustomerSheet(totalPaise: Long, customers: List<Party>, onSpeak: () -> Unit, search: String, onSearch: (String) -> Unit, onNew: (String) -> Unit, onPick: (Party) -> Unit) =
    Column(Modifier.fillMaxWidth().background(Ink.paper).padding(bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        val name = search.trim()
        val found = remember(customers, name) {
            customers.filter { it.name.contains(name, true) || it.phone.contains(name) }.sortedByDescending { it.lastEntryAt ?: it.createdAt }
        }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.shelf_to_whom, totalPaise.rupees()), style = MaterialTheme.typography.titleLarge)
            SearchBox(search, onSearch, onSpeak, stringResource(R.string.shelf_find_name), Modifier.fillMaxWidth())
        }
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            if (name.isNotEmpty() && customers.none { it.name.equals(name, true) }) item {
                PaperRow(onClick = { onNew(name) }) {
                    Icon(Icons.Rounded.PersonAdd, null)
                    Text(stringResource(R.string.shelf_new_customer, name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
            }
            items(found, { it.id }) { p ->
                PaperRow(onClick = { onPick(p) }) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (p.limitPaise != null && p.balancePaise + totalPaise > p.limitPaise) {
                            Text(stringResource(R.string.shelf_over_limit), style = MaterialTheme.typography.labelMedium, color = Ink.redText)
                        }
                    }
                    if (p.balancePaise > 0) Text(stringResource(R.string.shelf_owes, p.balancePaise.rupees()), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
                }
            }
            if (customers.isEmpty() && name.isEmpty()) item {
                Text(stringResource(R.string.shelf_no_customers), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge, color = Ink.soft)
            }
        }
    }

/** Shown before expired stock can be sold. Throwing it away is the main button on purpose. */
@Composable
fun ExpiredSheet(amount: String, onThrow: () -> Unit, onSell: () -> Unit) = SheetColumn {
    Text(stringResource(R.string.shelf_expired_band, amount), style = MaterialTheme.typography.headlineSmall, color = Ink.redText, textAlign = TextAlign.Center)
    Text(stringResource(R.string.shelf_expired_law), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    BigButton(stringResource(R.string.shelf_throw_expired, amount), onThrow)
    LineButton(stringResource(R.string.shelf_sell_anyway), onSell, Modifier.fillMaxWidth())
}

@Composable
fun ThrowSheet(amount: String, onThrow: () -> Unit, onCancel: () -> Unit) = SheetColumn {
    SheetTitle(stringResource(R.string.shelf_throw_ask, amount))
    Text(stringResource(R.string.shelf_throw_note), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    BigButton(stringResource(R.string.shelf_throw), onThrow, color = Ink.redText)
    LineButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth())
}

/** Says what comes back before anything is undone, because an undo has no undo. */
@Composable
fun TakeBackSheet(past: PastMove, unit: SellUnit, packs: List<Pack>, onYes: () -> Unit, onCancel: () -> Unit) = SheetColumn {
    val move = past.move
    SheetTitle(moveWords(past, unit, packs))
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
        if (past.goodsMilli > 0) {
            val amount = LocalResources.current.goods(past.goodsMilli, unit, packs)
            Change(Icons.Rounded.Storefront, stringResource(if (past.cameIn) R.string.shelf_back_off else R.string.shelf_back_on, amount))
        }
        val total = (move.totalPaise ?: 0).rupees()
        if (move.type == MoveType.SOLD) {
            if (past.who != null) Change(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.shelf_back_credit, past.who, total))
            else Change(Icons.Rounded.CurrencyRupee, stringResource(R.string.shelf_back_sale, total))
        }
        if (move.type == MoveType.RETURNED && past.who != null) Change(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.shelf_back_supplier, past.who))
        if (past.billed) Change(Icons.Rounded.Info, stringResource(R.string.shelf_back_bill))
    }
    BigButton(stringResource(R.string.undo), onYes, icon = Icons.AutoMirrored.Rounded.Undo)
    LineButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth())
}

@Composable
private fun Change(icon: ImageVector, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(24.dp), Ink.soft)
    Text(text, style = MaterialTheme.typography.bodyLarge)
}
