package com.kadai.app.feature.brain

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.Batch
import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.Pose
import com.kadai.app.ui.label
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class GiveBack(val product: Product, val packs: List<Pack>, val batch: Batch, val qtyMilli: Long, val worthPaise: Long?)
data class Buy(val product: Product, val packs: List<Pack>, val haveMilli: Long, val suggested: Order?)
data class Rise(val product: Product, val fromPaise: Long, val toPaise: Long)

/** [party] null is the list of things no supplier brings, for the owner's own trip to the wholesale shop. */
data class SalesList(
    val today: Long, val party: Party?, val giveBack: List<GiveBack> = emptyList(), val buy: List<Buy> = emptyList(),
    val others: List<Buy> = emptyList(), val skip: List<Pair<Product, Slow>> = emptyList(), val rises: List<Rise> = emptyList(),
) {
    val visitDay get() = party?.visitDays?.takeIf { it != 0 }?.let { if (comesOn(today, it)) today else visitAfter(today, it) }
}

fun salesList(s: Snapshot, partyId: Long, bought: List<Bought>): SalesList {
    val suppliers = s.suppliers.associateBy { it.id }
    val party = suppliers[partyId]
    val mine = s.items.filter { suppliers[it.product.supplierId]?.id == party?.id }
    val speeds = s.items.associate { it.product.id to sellingSpeed(it, s.today) }
    val slow = mine.mapNotNull { i -> slow(i, s.today)?.let { i.product to it } }.sortedByDescending { it.second.stuckPaise ?: 0 }
    val slowIds = slow.map { it.first.id }.toSet()
    val buys = mine.filter { it.product.id !in slowIds }.map { i ->
        val r = reorder(i, party, s.today, speeds[i.product.id])
        Buy(i.product, i.packs, r?.usableMilli ?: i.product.stockMilli, r?.order) to (r != null)
    }
    val byId = s.items.associateBy { it.product.id }
    return SalesList(
        s.today, party,
        if (party == null) emptyList() else s.items.flatMap { i ->
            expiryAdvice(i, suppliers::get, s.today, speeds[i.product.id]).filter { it.kind == Kind.RETURN && (it.batch.supplierId ?: i.product.supplierId) == partyId }
                .map { GiveBack(i.product, i.packs, it.batch, it.riskMilli, it.riskPaise) }
        }.sortedBy { it.batch.expiryDay },
        buys.filter { it.second }.map { it.first }.sortedBy { it.haveMilli }, buys.filter { !it.second }.map { it.first }.sortedBy { it.product.nameEn.lowercase() },
        slow,
        // The latest delivery against the one before it on another day.
        bought.groupBy { it.productId }.mapNotNull { (id, all) ->
            val last = all.last()
            val before = all.lastOrNull { it.receivedDay < last.receivedDay } ?: return@mapNotNull null
            byId[id]?.takeIf { last.costPaise > before.costPaise }?.let { Rise(it.product, before.costPaise, last.costPaise) }
        },
    )
}

class SalesmanModel(private val app: KadaiApp, private val partyId: Long) : ViewModel() {
    private val shop = app.shop
    val state: StateFlow<SalesList?> = shop.db.brain().changes().conflate().map { salesList(shop.look(), partyId, shop.db.brain().bought(partyId)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), null)

    /** Quantities the owner changed, by product. Kept only until the screen closes. */
    val edits = MutableStateFlow<Map<Long, Order>>(emptyMap())
    fun setOrder(productId: Long, order: Order) = edits.update { it + (productId to order) }

    fun setTakesReturns(party: Party, takes: Boolean?, onError: () -> Unit, onDone: () -> Unit) =
        app.write(onError) { shop.saveParty(party.copy(takesReturns = takes)); onDone() }

    fun giveBack(g: GiveBack, qtyMilli: Long, creditPaise: Long, onError: () -> Unit, onDone: (Long) -> Unit) =
        app.write(onError) { onDone(shop.returnToSupplier(g.batch.id, qtyMilli, partyId, creditPaise)) }

    fun undoGiveBack(moveId: Long, onError: () -> Unit) = app.write(onError) { shop.undoMove(moveId) }
}

@Composable
fun SalesmanScreen(nav: NavController, partyId: Long) {
    val app = kadai()
    val model = viewModel { SalesmanModel(app, partyId) }
    val state = model.state.collectAsStateWithLifecycle().value ?: return
    val edits by model.edits.collectAsStateWithLifecycle()
    var giving by remember { mutableStateOf<GiveBack?>(null) }
    val toasts = LocalToasts.current
    val words = LocalResources.current
    val context = LocalContext.current
    val locale = appLocale
    val showMoney = moneyVisible()
    val fail = { toasts.failed(words.getString(R.string.brain_error)) }

    val now = giving
    if (now != null) {
        BackHandler { giving = null }
        GiveBackPage(now, showMoney, { giving = null }) { qty, credit ->
            giving = null
            model.giveBack(now, qty, credit, fail) { move ->
                val text = if (credit > 0) words.getString(R.string.brain_returned, credit.rupees()) else words.getString(R.string.brain_returned_plain)
                toasts.say(text) { model.undoGiveBack(move, fail) }
            }
        }
    } else SalesmanList(
        state, edits, showMoney, nav::popBackStack, model::setOrder, { giving = it },
        onAnswer = { takes ->
            state.party?.let { p -> model.setTakesReturns(p, takes, fail) { toasts.say(words.getString(R.string.brain_noted)) { model.setTakesReturns(p, null, fail) {} } } }
        },
        onSend = {
            try { sendText(context, state.party?.phone.orEmpty(), words.listText(state, edits, showMoney, app.prefs.shopName, locale)) } catch (_: IOException) { fail() }
        },
        go = { nav.navigate(it) },
    )
}

@Composable
fun SalesmanList(
    s: SalesList, edits: Map<Long, Order>, showMoney: Boolean, onBack: () -> Unit = {}, onOrder: (Long, Order) -> Unit = { _, _ -> },
    onGive: (GiveBack) -> Unit = {}, onAnswer: (Boolean) -> Unit = {}, onSend: () -> Unit = {}, go: (String) -> Unit = {},
) {
    val locale = appLocale
    var showOthers by rememberSaveable { mutableStateOf(false) }
    // Only one row shows its keys at a time, so the list stays short enough to read out.
    var changing by rememberSaveable { mutableStateOf<Long?>(null) }
    val nothing = s.giveBack.isEmpty() && s.buy.isEmpty()
    @Composable fun buyRow(b: Buy, order: Order?, modifier: Modifier) {
        val id = b.product.id
        BuyRow(b, order, changing == id, modifier, {
            if (order == null || order.count == 0L) { onOrder(id, Order(b.sizes.first(), 1)); changing = id } else changing = if (changing == id) null else id
        }) { onOrder(id, it) }
    }
    Page(s.party?.name ?: stringResource(R.string.brain_no_supplier), onBack, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp)) {
            s.visitDay?.let { day ->
                item {
                    val text = if (day == s.today) stringResource(R.string.brain_comes_today) else stringResource(R.string.brain_sale_comes, dateWords(day, locale, "EEEE, d MMMM"))
                    Text(text, Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
                }
            }
            if (s.party != null && s.party.balancePaise > 0 && showMoney) item {
                PaperRow(Modifier.slab(), { go(Go.party(s.party.id)) }) {
                    Text(stringResource(R.string.brain_s_owe), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(s.party.balancePaise.rupees(), style = priceStyle(30.sp, Ink.amberText))
                }
            }
            if (s.party != null && s.party.takesReturns == null) item {
                Column(Modifier.padding(top = 10.dp).slab().fillMaxWidth().background(Ink.paper).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.brain_takes_back), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LineButton(stringResource(R.string.brain_yes), { onAnswer(true) }, Modifier.weight(1f))
                        LineButton(stringResource(R.string.brain_no), { onAnswer(false) }, Modifier.weight(1f))
                    }
                }
            }
            if (nothing) item { Empty(stringResource(R.string.brain_no_list), pose = Pose.THUMB) }
            rows(R.string.brain_s_return, s.giveBack, { "g${it.batch.id}" }) { g, m -> GiveBackRow(g, showMoney, locale, m) { onGive(g) } }
            rows(R.string.brain_s_buy, s.buy, { "b${it.product.id}" }) { b, m -> buyRow(b, edits[b.product.id] ?: b.suggested, m) }
            rows(R.string.brain_s_skip, s.skip, { "s${it.first.id}" }) { (p, slow), m ->
                PaperRow(m, { go(Go.product(p.id)) }) {
                    PackArt(p, Modifier.size(52.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val days = slow.days.toInt()
                        Text(LocalResources.current.getQuantityString(if (slow.sure) R.plurals.brain_n_slow else R.plurals.brain_n_slow_unsure, days, days), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
                    }
                }
            }
            if (showMoney) rows(R.string.brain_s_rise, s.rises, { "r${it.product.id}" }) { r, m ->
                PaperRow(m, { go(Go.product(r.product.id)) }) {
                    PackArt(r.product, Modifier.size(52.dp))
                    Text(r.product.title(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Column(horizontalAlignment = Alignment.End) {
                        Text(r.toPaise.rupees(), style = priceStyle(24.sp, Ink.redText))
                        Text(r.fromPaise.rupees(), style = priceStyle(17.sp, Ink.soft).copy(textDecoration = TextDecoration.LineThrough))
                    }
                }
            }
            if (s.others.isNotEmpty()) {
                item {
                    PaperRow(Modifier.padding(top = 20.dp).slab(last = !showOthers), { showOthers = !showOthers }) {
                        Text(stringResource(R.string.brain_s_other), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(s.others.size.toString(), style = priceStyle(22.sp, Ink.soft))
                        Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = if (showOthers) 180f else 0f }, Ink.soft)
                    }
                }
                if (showOthers) itemsIndexed(s.others, { _, b -> "o${b.product.id}" }) { i, b -> RowLine(); buyRow(b, edits[b.product.id], Modifier.slab(false, i == s.others.lastIndex)) }
            }
        }
        val something = !nothing || edits.values.any { it.count > 0 }
        Box(Modifier.fillMaxWidth().padding(12.dp)) { BigButton(stringResource(R.string.brain_send_list), onSend, icon = Icons.AutoMirrored.Rounded.Send, enabled = something) }
    }
}

/** A heading and its white block of rows, or nothing. */
private fun <T> LazyListScope.rows(title: Int, list: List<T>, key: (T) -> Any, row: @Composable (T, Modifier) -> Unit) {
    if (list.isEmpty()) return
    item { Heading(stringResource(title)) }
    itemsIndexed(list, { _, t -> key(t) }) { i, t ->
        if (i > 0) RowLine()
        row(t, Modifier.slab(i == 0, i == list.lastIndex))
    }
}

@Composable
private fun GiveBackRow(g: GiveBack, showMoney: Boolean, locale: Locale, modifier: Modifier, onGive: () -> Unit) = PaperRow(modifier) {
    PackArt(g.product, Modifier.size(60.dp))
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Text(g.product.title(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.brain_expires_on, dateWords(g.batch.expiryDay!!, locale, "d MMM")), style = MaterialTheme.typography.bodySmall, color = Ink.amberText)
        if (showMoney && g.worthPaise != null) Text(stringResource(R.string.brain_worth, g.worthPaise.wholeRupees()), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(LocalResources.current.stock(g.qtyMilli, g.product.unit, g.packs), Modifier.weight(1f), style = priceStyle(30.sp))
            Surface(onGive, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp), color = Ink.brandSoft) {
                Box(Modifier.padding(horizontal = 12.dp), Alignment.Center) { Text(stringResource(R.string.brain_gave_back), style = MaterialTheme.typography.titleSmall, color = Ink.brand) }
            }
        }
    }
}

/** Smallest pack first, null for singles last. */
private val Buy.sizes get() = packs.sortedBy { it.holdsMilli } + null

/** Read as "photo, name, 2 boxes". A tap opens the keys to change it. */
@Composable
private fun BuyRow(b: Buy, order: Order?, open: Boolean, modifier: Modifier, onTap: () -> Unit, onOrder: (Order) -> Unit) = Column(modifier.fillMaxWidth().background(Ink.paper).animateContentSize(tween(200))) {
    @Composable fun word(pack: Pack?) = stringResource(pack?.kind?.label() ?: if (b.product.unit == SellUnit.PIECE) R.string.brain_single else b.product.unit.label())
    PaperRow(onClick = onTap) {
        PackArt(b.product, Modifier.size(60.dp))
        Column(Modifier.weight(1f)) {
            Text(b.product.title(), style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                if (b.haveMilli <= 0) stringResource(R.string.brain_finished) else stringResource(R.string.brain_have, LocalResources.current.stock(b.haveMilli, b.product.unit, b.packs)),
                style = MaterialTheme.typography.bodySmall, color = if (b.haveMilli <= 0) Ink.redText else Ink.soft,
            )
        }
        Column(Modifier.widthIn(min = 64.dp).heightIn(min = 56.dp).background(Ink.brandSoft, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 5.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            if (order == null) Icon(Icons.Rounded.Add, stringResource(R.string.brain_add), Modifier.size(28.dp), Ink.brand)
            else {
                Text(order.count.toString(), style = priceStyle(28.sp, Ink.brand))
                if (order.pack != null || b.packs.isNotEmpty() || b.product.unit != SellUnit.PIECE) Text(word(order.pack), style = MaterialTheme.typography.labelSmall, color = Ink.brand, maxLines = 1)
            }
        }
    }
    if (open && order != null) Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Stepper(order.count.toString(), order.count > 0, { onOrder(order.copy(count = order.count - 1)) }) { onOrder(order.copy(count = order.count + 1)) }
        if (b.packs.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            // Same amount in the other size, never less.
            for (size in b.sizes) Choice(word(size), size?.id == order.pack?.id, {
                onOrder(Order(size, ceil(order.milli.toDouble() / (size?.holdsMilli ?: ONE)).toLong()))
            }, Modifier.weight(1f).heightIn(min = 48.dp))
        }
    }
}

@Composable
internal fun Stepper(text: String, canLess: Boolean, onLess: () -> Unit, onMore: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    StepKey(Icons.Rounded.Remove, stringResource(R.string.brain_less), canLess, onLess)
    Text(text, Modifier.widthIn(min = 72.dp).padding(horizontal = 8.dp), style = priceStyle(34.sp), textAlign = TextAlign.Center, maxLines = 1)
    StepKey(Icons.Rounded.Add, stringResource(R.string.brain_add), true, onMore)
}

@Composable
internal fun StepKey(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) = Surface(
    onClick, Modifier.size(56.dp).graphicsLayer { alpha = if (enabled) 1f else .35f }, enabled, RoundedCornerShape(14.dp), Ink.brandSoft,
) { Box(contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(28.dp), Ink.brand) } }

/** How many went back and what the supplier gave for them. */
@Composable
fun GiveBackPage(g: GiveBack, showMoney: Boolean, onBack: () -> Unit = {}, onSave: (Long, Long) -> Unit = { _, _ -> }) {
    var qty by rememberSaveable { mutableStateOf(g.qtyMilli) }
    var typed by rememberSaveable { mutableStateOf("") }
    val worth = g.batch.costPaise ?: g.product.costPaise
    Page(stringResource(R.string.brain_s_return), onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().background(Ink.paper, RoundedCornerShape(16.dp)).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                PackArt(g.product, Modifier.size(76.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Text(g.product.title(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val step = if (g.product.unit == SellUnit.PIECE) ONE else ONE / 2
                    Stepper(LocalResources.current.stock(qty, g.product.unit), qty > step, { qty -= step }) { qty = minOf(qty + step, g.batch.qtyMilli) }
                }
            }
            Text(stringResource(R.string.brain_how_much), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
            Text("₹" + typed.ifEmpty { "–" }, style = priceStyle(46.sp, if (typed.isEmpty()) Ink.soft else Ink.greenText))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showMoney && worth != null) amountFor(worth, qty).let { full ->
                    Choice(full.wholeRupees(), typed == (full.wholeRupees().filter { it.isDigit() }), { typed = full.wholeRupees().filter { it.isDigit() } })
                }
                Choice(stringResource(R.string.brain_replaced), typed == "0", { typed = "0" })
            }
            KeyPad(typed, { typed = it })
            BigButton(stringResource(R.string.save), { parseRupees(typed)?.let { onSave(qty, it) } }, Modifier.padding(bottom = 16.dp), enabled = parseRupees(typed) != null)
        }
    }
}

/** The list as a message the salesman can read. Buying costs and dues stay out while the owner's PIN is on. */
fun Resources.listText(s: SalesList, edits: Map<Long, Order>, showMoney: Boolean, shopName: String, locale: Locale): String {
    fun name(p: Product) = p.title(locale.language)
    val parts = mutableListOf((if (shopName.isBlank()) "" else "*$shopName*\n") + dateWords(s.today, locale, "d MMMM yyyy"))
    fun part(title: Int, lines: List<String>) { if (lines.isNotEmpty()) parts += "*${getString(title)}*\n" + lines.mapIndexed { i, l -> "${i + 1}. $l" }.joinToString("\n") }
    part(
        R.string.brain_s_buy,
        s.buy.mapNotNull { b ->
            val o = edits[b.product.id] ?: b.suggested
            // Unknown quantity stays on the list without a number; one set to zero by hand comes off it.
            if (o == null) name(b.product) else if (o.count == 0L) null else name(b.product) + " – " + orderText(o, b.product)
        } + s.others.mapNotNull { b -> edits[b.product.id]?.takeIf { it.count > 0 }?.let { name(b.product) + " – " + orderText(it, b.product) } },
    )
    part(R.string.brain_s_return, s.giveBack.map { "${name(it.product)} – ${stock(it.qtyMilli, it.product.unit, it.packs)} (${getString(R.string.brain_expires_on, dateWords(it.batch.expiryDay!!, locale, "d MMM yyyy"))})" })
    part(R.string.brain_s_skip, s.skip.map { name(it.first) })
    if (showMoney) {
        part(R.string.brain_s_rise, s.rises.map { "${name(it.product)}: ${it.fromPaise.rupees()} → ${it.toPaise.rupees()}" })
        if (s.party != null && s.party.balancePaise > 0) parts += getString(R.string.brain_to_give) + ": " + s.party.balancePaise.rupees()
    }
    return parts.joinToString("\n\n")
}

private fun Resources.orderText(o: Order, p: Product) = when {
    o.pack != null -> "${o.count} ${getString(o.pack.kind.label())}"
    p.unit == SellUnit.PIECE -> o.count.toString()
    else -> "${o.count} ${getString(p.unit.label())}"
}

/** Android passes about 1 MB between apps, and a Tamil letter in a link takes nine. Hundreds of items still fit. */
private const val LONGEST_MESSAGE = 10_000

/**
 * Straight to the supplier's chat when WhatsApp and the number are there, otherwise any app that sends text.
 * A list too long for a message goes as a text file, and the owner picks the chat.
 */
internal fun sendText(context: Context, phone: String, text: String) {
    val asFile = text.length > LONGEST_MESSAGE
    val number = if (asFile) "" else phone.filter { it.isDigit() }.let { if (it.length == 10) "91$it" else it }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
    if (asFile) {
        val file = File(context.cacheDir, "shared").apply { mkdirs() }.resolve("list.txt").apply { writeText(text) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).clipData = ClipData.newRawUri(null, uri)
    } else send.putExtra(Intent.EXTRA_TEXT, text)
    for (app in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        val chat = if (number.length < 11) send else Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=${Uri.encode(text)}"))
        try { return context.startActivity(Intent(chat).setPackage(app)) } catch (_: ActivityNotFoundException) { }
    }
    context.startActivity(Intent.createChooser(send, null))
}
