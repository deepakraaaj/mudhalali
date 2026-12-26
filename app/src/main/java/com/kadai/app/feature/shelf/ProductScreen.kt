package com.kadai.app.feature.shelf

import com.kadai.app.feature.edit.keepPhoto
import com.kadai.app.feature.edit.rememberCamera
import com.kadai.app.feature.edit.rememberGallery
import com.kadai.app.feature.edit.setPhoto
import java.io.File
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.Batch
import com.kadai.app.data.MoveType
import com.kadai.app.data.Offer
import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.finished
import com.kadai.app.data.notCounted
import com.kadai.app.data.Shop
import com.kadai.app.data.StockMove
import com.kadai.app.domain.ONE
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.decodeTaken
import com.kadai.app.domain.qty
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Dot
import com.kadai.app.ui.Go
import com.kadai.app.feature.setup.BrandCard
import com.kadai.app.feature.setup.Option
import com.kadai.app.feature.setup.ReadyList
import com.kadai.app.feature.setup.StarterItem
import com.kadai.app.feature.setup.inOrder
import com.kadai.app.feature.setup.itemOf
import com.kadai.app.feature.setup.options
import com.kadai.app.feature.setup.readBrands
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.sizeKey
import com.kadai.app.feature.setup.withBrands
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.Pose
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.ToastBar
import com.kadai.app.ui.Toasts
import com.kadai.app.ui.Tone
import com.kadai.app.ui.daysLeftText
import com.kadai.app.ui.expiryColor
import com.kadai.app.ui.label
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.rememberListen
import com.kadai.app.ui.rememberSpeak
import com.kadai.app.ui.stock
import com.kadai.app.ui.stockText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Runs a write to its end even if the screen closes, and says so when it fails. */
internal fun KadaiApp.write(toasts: Toasts, failed: String, block: suspend () -> Unit) {
    scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { toasts.failed(failed) }
    }
}

data class ProductInfo(val product: Product, val packs: List<Pack>, val batches: List<Batch>, val offer: Offer?, val today: Long, val past: List<PastMove> = emptyList(), val jar: Counter? = null) {
    val unitPaise get() = unitPrice(product.pricePaise, offer?.offerPaise)
    val expired get() = expiredMilli(batches, today)
    val bundle get() = bundle(product.pricePaise, offer?.offerPaise)
    fun sale(pick: Pick, times: Int) = saleFor(pick, unitPaise, packs, bundle, times)
    fun one(pick: Pick) = sale(pick, 1)
    /** The pack chosen earlier may have been removed since. */
    fun valid(pick: Pick) = if (one(pick) == null) Pick.Amount(ONE) else pick
}

/** What is about to be sold. Goes back to one, in cash, after every sale. */
data class Cart(val pick: Pick, val times: Int = 1, val upi: Boolean = false)

/** What is being asked at the bottom of the screen. */
sealed interface Ask {
    data object Price : Ask
    data object Money : Ask
    data object Weight : Ask
    data object Times : Ask
    data object Count : Ask
    data object CountKeys : Ask
    data object Customer : Ask
    data class Expired(val mode: PayMode) : Ask
    data class Throw(val batch: Batch) : Ask
    data class TakeBack(val past: PastMove) : Ask
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProductViewModel(private val shop: Shop, ready: () -> ReadyList, id: Long, packId: Long) : ViewModel() {
    private val today = MutableStateFlow(shop.today())
    val info = today.flatMapLatest { day ->
        val past = shop.db.products().watchMoves(id, 30).map { moves -> lately(moves, shop.startOf(day)).map { past(it) } }
        combine(shop.product(id), shop.packs(id), shop.batches(id), shop.offer(id), past) { product, packs, batches, offer, moves ->
            product?.let { ProductInfo(it, packs, batches, offer, day, moves) }
        }.combine(shop.counter()) { info, jars -> info?.copy(jar = jars.firstOrNull { it.product.id == id }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val list = flow { emit(ready()) }.flowOn(Dispatchers.IO)
    /** The same item in every brand and size, also those the shop does not have yet. */
    val packets = combine(shop.product(id).distinctUntilChangedBy { listOf(it?.nameEn, it?.brand, it?.sizeLabel, it?.unit) }, list, ::Pair).flatMapLatest { (product, list) ->
        if (product == null || !product.mayHaveBrands) flowOf(emptyList())
        else list.itemOf(product).let { (item, names) -> shop.db.shelf().packets(item, names).map { list.options(it, names) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val customers = shop.people(PartyKind.CUSTOMER).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val cart = MutableStateFlow(Cart(if (packId > 0) Pick.Whole(packId) else Pick.Amount(ONE)))
    fun refreshDay() { today.value = shop.today() }

    private suspend fun past(move: StockMove): PastMove {
        val who = move.partyEntryId?.let { shop.db.parties().entry(it) }?.let { shop.db.parties().get(it.partyId)?.name }
        val batches = decodeTaken(move.taken).mapNotNull { t -> shop.db.products().batch(t.batchId)?.let { it to t.qtyMilli } }
        val line = PastMove(move, who, billed = move.type == MoveType.IN && batches.any { it.first.billId != null })
        // What came in and is already sold cannot leave the shelf again.
        return line.copy(goodsMilli = batches.sumOf { (batch, qty) -> if (line.cameIn) minOf(batch.qtyMilli, qty) else qty })
    }
}

/** The last sale, kept on screen long enough to undo it. */
class SaleNote(val text: String, val undo: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductScreen(nav: NavController, id: Long, packId: Long) {
    val app = kadai()
    val shop = app.shop
    val language = app.prefs.language
    val model = viewModel { ProductViewModel(shop, { withBrands(app.readStarter(), app.readBrands()) }, id, packId) }
    LifecycleResumeEffect(model) { model.refreshDay(); onPauseOrDispose { } }
    val loaded by model.info.collectAsStateWithLifecycle()
    val rawCart by model.cart.collectAsStateWithLifecycle()
    val packets by model.packets.collectAsStateWithLifecycle()
    val customers by model.customers.collectAsStateWithLifecycle()
    val info = loaded ?: return
    val product = info.product
    LaunchedEffect(product.archived) { if (product.archived) nav.popBackStack() }

    val cart = rawCart.copy(pick = info.valid(rawCart.pick))
    val sale = info.sale(cart.pick, cart.times)!!
    var ask by remember { mutableStateOf<Ask?>(null) }
    var note by remember { mutableStateOf<SaleNote?>(null) }
    var adding by remember { mutableStateOf<StarterItem?>(null) }
    var added by remember { mutableStateOf<Long?>(null) }
    var otherBrand by rememberSaveable { mutableStateOf(false) }
    fun open(id: Long) = nav.navigate(Go.product(id)) { popUpTo(Go.PRODUCT) { inclusive = true } }
    val words = LocalResources.current
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.shelf_failed)
    val speak = rememberSpeak()

    LaunchedEffect(note) { if (note != null) { delay(8_000); note = null } }
    // Leaving straight after a sale must not take Undo away, so the app-wide message carries it on.
    val here = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { here[0] = false; note?.let { toasts.say(it.text, it.undo) } } }

    fun sell(mode: PayMode, customer: Party? = null, newName: String? = null) {
        val what = words.pickWords(cart, info)
        val who = customer?.name ?: newName
        val text = if (who == null) words.getString(R.string.shelf_sold_line, what, sale.totalPaise.rupees())
        else words.getString(R.string.shelf_credit_line, who, what, sale.totalPaise.rupees())
        ask = null
        model.cart.value = Cart(cart.pick)
        app.write(toasts, failed) {
            val party = customer?.id ?: newName?.let { shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = it)) }
            val move = shop.sell(id, sale.qtyMilli, mode, party, sale.totalPaise, "${product.names(language).first} · $what")
            val undo = { app.write(toasts, failed) { shop.undoSale(move) } }
            if (here[0]) note = SaleNote(text, undo) else toasts.say(text, undo)
        }
    }
    fun go(mode: PayMode) { if (mode == PayMode.CREDIT) ask = Ask.Customer else sell(mode) }
    fun start(mode: PayMode) {
        if (!sale.ready) ask = Ask.Price
        else if (info.expired > 0) ask = Ask.Expired(mode)
        else go(mode)
    }
    fun throwAway(batches: List<Batch>) {
        ask = null
        val text = words.getString(R.string.shelf_thrown, words.stock(batches.sumOf { it.qtyMilli }, product.unit, info.packs))
        app.write(toasts, failed) { 
            val moves = batches.map { shop.waste(it.id, it.qtyMilli) }
            toasts.say(text) { app.write(toasts, failed) { moves.forEach { shop.undoMove(it) } } }
        }
    }
    fun pick(p: Pick) { model.cart.value = cart.copy(pick = p, times = 1); ask = null }
    fun expiredBatches() = info.batches.filter { it.expiryDay != null && it.expiryDay < info.today }

    fun keep(file: File, fit: Boolean) = app.write(toasts, failed) {
        val path = keepPhoto(app, file, fit)
        if (path == null) toasts.failed(words.getString(R.string.edit_no_photo))
        else { val undo = shop.setPhoto(id, path); toasts.say(words.getString(R.string.edit_saved)) { app.write(toasts, failed) { undo() } } }
    }
    val camera = rememberCamera { keep(it, fit = false) }
    val gallery = rememberGallery { keep(it, fit = true) }

    ProductContent(
        info, cart, moneyVisible(), language, note,
        ProductActions(
            back = { nav.popBackStack() }, say = { speak(words.spoken(info, language)) }, edit = { nav.navigate(Go.edit(product.id)) }, stock = { nav.navigate(Go.addStock(product.id)) },
            pick = ::pick, times = { model.cart.value = cart.copy(times = it) }, upi = { model.cart.value = cart.copy(upi = it) },
            sell = { start(if (cart.upi) PayMode.UPI else PayMode.CASH) }, credit = { start(PayMode.CREDIT) },
            find = { nav.navigate(Go.findPhoto(product.id)) }, camera = camera, gallery = gallery,
            ask = { ask = if (it == Ask.Money && info.unitPaise <= 0) Ask.Price else it },
            filled = {
                info.jar?.let { j -> app.write(toasts, failed) {
                    shop.dismiss(j.fillKey, 365)
                    toasts.say(words.getString(R.string.counter_filled)) { app.write(toasts, failed) { shop.dismiss(j.fillKey, -1) } }
                } }
            },
            expiry = { nav.navigate(Go.expiry(it)) }, undo = { note?.undo?.invoke(); note = null },
            size = ::open, add = { adding = it }, other = { otherBrand = true },
        ),
        packets,
    )

    adding?.let { new ->
        ModalBottomSheet({ adding = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper) {
            DailySheet(Daily(new.product(), new), language) { paise -> adding = null; app.write(toasts, failed) { added = shop.setDaily(Daily(new.product(), new), paise) } }
        }
    }
    if (otherBrand) OtherBrand(product, { otherBrand = false }) { added = it }
    LaunchedEffect(added) { added?.let(::open) }

    val asking = ask ?: return
    ModalBottomSheet({ ask = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        when (asking) {
            Ask.Price -> RupeeSheet(
                if (product.sizeLabel.startsWith('₹')) unitName(product.unit) else stringResource(R.string.shelf_price_of, product.sizeLabel.ifEmpty { unitName(product.unit) }), stringResource(R.string.save),
            ) { ask = null; app.write(toasts, failed) { shop.setPrice(id, it) } }
            Ask.Money -> RupeeSheet(
                stringResource(R.string.shelf_money_for), stringResource(R.string.shelf_ok), listOf(5_00, 10_00, 20_00, 50_00),
                { info.one(Pick.Money(it))?.let { s -> words.measure(s.qtyMilli, product.unit) } },
            ) { pick(Pick.Money(it)) }
            Ask.Weight -> WeightSheet(product.unit, { info.one(Pick.Amount(it))?.totalPaise?.takeIf { t -> t > 0 }?.rupees() }) { pick(Pick.Amount(it)) }
            Ask.Times -> TimesSheet({ info.sale(cart.pick, it)!!.totalPaise.takeIf { t -> t > 0 }?.rupees() }) { model.cart.value = cart.copy(times = it); ask = null }
            Ask.Count, Ask.CountKeys -> { val save = { it: Long ->
                ask = null
                val text = words.getString(R.string.shelf_counted, words.stock(it, product.unit, info.packs))
                app.write(toasts, failed) {
                    val move = shop.setCount(id, it)
                    // What was seen counts for more than "I filled it".
                    info.jar?.let { j -> shop.dismiss(j.fillKey, -1) }
                    toasts.say(text, move?.let { m -> { app.write(toasts, failed) { shop.undoMove(m) } } })
                }
            }
                val holder = product.holder
                if (holder == null || asking == Ask.CountKeys) CountSheet(product, info.packs, save)
                else LevelSheet(product, holder, info.packs, language, { app.write(toasts, failed) { shop.setHolds(id, holder, it) } }, { ask = Ask.CountKeys }, save)
            }
            Ask.Customer -> {
                var search by remember { mutableStateOf("") }
                CustomerSheet(sale.totalPaise, customers, rememberListen { search = it.first() }, search, { search = it }, { sell(PayMode.CREDIT, newName = it) }) { sell(PayMode.CREDIT, it) }
            }
            is Ask.Expired -> ExpiredSheet(words.stock(info.expired, product.unit, info.packs), { throwAway(expiredBatches()) }) { go(asking.mode) }
            is Ask.Throw -> ThrowSheet(words.stock(asking.batch.qtyMilli, product.unit, info.packs), { throwAway(listOf(asking.batch)) }) { ask = null }
            is Ask.TakeBack -> TakeBackSheet(asking.past, product.unit, info.packs, {
                ask = null
                val text = words.getString(R.string.shelf_taken_back)
                app.write(toasts, failed) { shop.undoMove(asking.past.move.id); toasts.say(text) }
            }) { ask = null }
        }
    }
}

@Composable
private fun unitName(unit: SellUnit) = if (unit == SellUnit.PIECE) stringResource(R.string.shelf_price_one) else "1 " + stringResource(unit.label())

/** "3 saram", "750 g", "2". */
private fun Resources.pickWords(cart: Cart, info: ProductInfo): String = when (val p = cart.pick) {
    is Pick.Whole -> "${cart.times} ${getString(info.packs.first { it.id == p.packId }.kind.label())}"
    else -> measure(info.sale(p, cart.times)!!.qtyMilli, info.product.unit)
}

/** Name, price and stock as a person would say them. */
private fun Resources.spoken(info: ProductInfo, language: String): String {
    val p = info.product
    val name = p.names(language).first
    val unit = if (p.unit == SellUnit.PIECE) getString(R.string.shelf_price_one) else "1 " + getString(p.unit.label())
    val price = if (info.unitPaise > 0) getString(R.string.shelf_say_price, name, unit, info.unitPaise.rupees().removePrefix("₹")) else getString(R.string.shelf_say_no_price, name)
    val stock = if (p.notCounted) getString(R.string.voice_unknown_stock) else if (p.finished) getString(R.string.shelf_say_finished) else getString(R.string.shelf_say_stock, stock(p.stockMilli, p.unit, info.packs).replace(" + ", ", "))
    return "$price $stock"
}

class ProductActions(
    val back: () -> Unit = {}, val say: () -> Unit = {}, val edit: () -> Unit = {}, val pick: (Pick) -> Unit = {}, val times: (Int) -> Unit = {},
    val upi: (Boolean) -> Unit = {}, val sell: () -> Unit = {}, val credit: () -> Unit = {}, val ask: (Ask) -> Unit = {},
    val expiry: (Long) -> Unit = {}, val undo: () -> Unit = {}, val find: () -> Unit = {}, val camera: () -> Unit = {}, val gallery: () -> Unit = {},
    val size: (Long) -> Unit = {}, val stock: () -> Unit = {}, val add: (StarterItem) -> Unit = {}, val other: () -> Unit = {}, val filled: () -> Unit = {},
)

@Composable
fun ProductContent(info: ProductInfo, cart: Cart, showCost: Boolean, language: String, note: SaleNote?, act: ProductActions, packets: List<Option> = emptyList()) {
    // The brand cards already show the photo, so the item itself is smaller under them.
    val brandCards = packets.count { it.key == sizeKey(info.product.sizeLabel) } > 1
    val mine = sizeKey(info.product.sizeLabel)
    var size by remember(info.product.id) { mutableStateOf(mine) }
    Column(Modifier.fillMaxSize()) {
        TopBar(info.product, language, act)
        if (packets.size > 1 || packets.any { it.product?.id != info.product.id }) Packets(info.product, packets, size, { size = it }, act)
        // Another size is open and nothing in it is chosen yet: this item's price and sell button would be the wrong ones.
        if (size != mine) return@Column Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Mudhalali(Pose.THINK)
            Text(stringResource(R.string.shelf_choose_brand), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
        Box(Modifier.weight(1f).background(Ink.paper)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                if (info.expired > 0) ExpiredBand(LocalResources.current.stock(info.expired, info.product.unit, info.packs))
                Display(info, cart, if (brandCards) 104.dp else 140.dp) { act.ask(Ask.Price) }
                if (info.jar?.need == Need.FILL) Row(Modifier.fillMaxWidth().padding(start = PAGE_SIDE, end = PAGE_SIDE, top = 10.dp, bottom = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Text(stringResource(R.string.counter_fill), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Ink.amberText)
                    LineButton(stringResource(R.string.counter_i_filled), act.filled, Modifier, Icons.Rounded.Check)
                }
                if (showCost) CostLine(info, cart)
                info.batches.forEachIndexed { i, b ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = PAGE_SIDE + 25.dp, end = PAGE_SIDE), color = Ink.line)
                    BatchRow(b, info, act)
                }
                Row(Modifier.padding(horizontal = PAGE_SIDE, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
                    QuietButton(stringResource(R.string.shelf_add_stock), act.stock, Modifier.weight(1f).background(Ink.wall, RoundedCornerShape(12.dp)), Icons.Rounded.Add)
                    QuietButton(stringResource(R.string.shelf_count), { act.ask(Ask.Count) }, Modifier.weight(1f).background(Ink.wall, RoundedCornerShape(12.dp)), Icons.Rounded.Checklist)
                }
                // With more than one brand the cards on top end with the same button.
                if (!brandCards && info.product.mayHaveBrands) QuietButton(stringResource(R.string.shelf_another), act.other, Modifier.fillMaxWidth().padding(horizontal = PAGE_SIDE).padding(bottom = 6.dp).background(Ink.wall, RoundedCornerShape(12.dp)), Icons.Rounded.Add)
                if (!info.product.hasPhoto) PhotoLine(act)
                if (info.past.isNotEmpty()) Lately(info, showCost) { act.ask(Ask.TakeBack(it)) }
            }
            // Kept above the sell button, so the next sale is never blocked by the last one's message.
            Undo(note, act.undo, Modifier.align(Alignment.BottomCenter))
        }
        SellPanel(info, cart, act)
    }
}

/** The same edge for everything on the page. */
private val PAGE_SIDE = 16.dp
private val Product.hasPhoto get() = photoPath != null || picture.isNotEmpty()

/** The ways to get a photo, on one quiet line. */
@Composable
private fun PhotoLine(act: ProductActions) = FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
    val small = MaterialTheme.typography.labelMedium
    QuietButton(stringResource(R.string.edit_find), act.find, Modifier, Icons.Rounded.ImageSearch, Ink.soft, small)
    QuietButton(stringResource(R.string.edit_camera), act.camera, Modifier, Icons.Outlined.PhotoCamera, Ink.soft, small)
    QuietButton(stringResource(R.string.edit_gallery), act.gallery, Modifier, Icons.Outlined.PhotoLibrary, Ink.soft, small)
}

/** Every size, and under them the brands in the open size side by side, with the price or a way to add them. */
@Composable
private fun Packets(product: Product, packets: List<Option>, size: String, onSize: (String) -> Unit, act: ProductActions) = Column(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
    val mine = sizeKey(product.sizeLabel)
    val sizes = packets.groupBy { it.key }.toSortedMap(compareBy({ inOrder(it) }, { it }))
    if (sizes.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        for ((key, same) in sizes) {
            // What the shop has in that size, this brand if it can: its own price, for 200 g is not always twice 100 g.
            val p = if (key == mine) product else same.filter { it.product != null }.let { have -> have.firstOrNull { it.brand.equals(product.brand, ignoreCase = true) } ?: have.firstOrNull() }?.product
            WayTile(same.first().let { o -> o.size.ifEmpty { stringResource(if (o.art.unit == SellUnit.PIECE) R.string.shelf_price_one else R.string.shelf_loose) } }, p?.pricePaise?.takeIf { it > 0 }?.rupees() ?: "–", key == size, Modifier.widthIn(min = 72.dp)) {
                if (p == null || key == mine) onSize(key) else act.size(p.id)
            }
        }
    }
    val here = sizes[size].orEmpty()
    if (here.size > 1 || size != mine) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        val card = Modifier.width(104.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp))
        for (o in here) {
            val p = o.product
            BrandCard(o.brand.ifEmpty { stringResource(R.string.shelf_no_brand) }, o.art, p?.id == product.id, card.clickable(role = Role.Button) { if (p == null) act.add(o.starter!!) else if (p.id != product.id) act.size(p.id) }) {
                if (p != null) PriceTag(p.pricePaise) else Text("+ " + stringResource(R.string.shelf_add_brand), style = MaterialTheme.typography.titleSmall, color = Ink.brand)
            }
        }
        BrandCard(stringResource(R.string.shelf_other_brand), null, false, card.clickable(role = Role.Button, onClick = act.other)) {}
    }
}

@Composable
private fun TopBar(product: Product, language: String, act: ProductActions) = Row(
    Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 4.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val (name, other) = product.names(language)
    TopIcon(Icons.AutoMirrored.Rounded.ArrowBack, R.string.back, act.back)
    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
        Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val second = listOfNotNull(product.sizeLabel.replace(' ', '\u00A0').ifBlank { null }, other).joinToString("   ")
        if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.bodySmall, color = Ink.soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    TopIcon(Icons.AutoMirrored.Rounded.VolumeUp, R.string.shelf_say, act.say)
    TopIcon(Icons.Rounded.Edit, R.string.shelf_edit, act.edit)
}

@Composable
private fun TopIcon(icon: ImageVector, label: Int, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, stringResource(label), Modifier.size(26.dp)) }

@Composable
private fun ExpiredBand(amount: String) = Row(
    Modifier.fillMaxWidth().background(Ink.redText).padding(horizontal = PAGE_SIDE, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Rounded.Block, null, Modifier.size(24.dp), Color.White)
    Text(stringResource(R.string.shelf_expired_band, amount), style = MaterialTheme.typography.titleSmall, color = Color.White)
}

/** The price shown is of one, or of the whole pack being sold. */
private val Cart.shown get() = pick as? Pick.Whole ?: Pick.Amount(ONE)

/** The item standing on its pale ground, with its price beside it and under that how much there is. */
@Composable
private fun Display(info: ProductInfo, cart: Cart, height: Dp, onPrice: () -> Unit) {
    val art = info.jar != null || info.product.hasPhoto
    Row(Modifier.fillMaxWidth().background(GROUND).padding(horizontal = PAGE_SIDE, vertical = 12.dp), Arrangement.spacedBy(16.dp), if (art) Alignment.CenterVertically else Alignment.Top) {
        if (art) {
            Rack(info, height)
            Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) { Price(info, cart, onPrice); InStock(info, Alignment.Start) }
        } else {
            Price(info, cart, onPrice)
            Box(Modifier.weight(1f), Alignment.TopEnd) { InStock(info, Alignment.End) }
        }
    }
}

@Composable
private fun Price(info: ProductInfo, cart: Cart, onPrice: () -> Unit) = Column {
    val product = info.product
    val shown = cart.shown
    val one = info.one(shown)!!
    val size = one.totalPaise.rupees().length.let { if (it <= 4) 56 else if (it <= 6) 46 else 36 }
    // A pack sold whole has its own price, set where packs are.
    Row((if (shown is Pick.Whole) Modifier else Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onPrice)).heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(if (one.totalPaise > 0) one.totalPaise.rupees() else "₹ –", Modifier.tight(), style = priceStyle(size.sp), maxLines = 1)
        if (shown !is Pick.Whole) Icon(Icons.Rounded.Edit, stringResource(R.string.shelf_change_price), Modifier.size(20.dp), Ink.brand)
    }
    val per = if (shown is Pick.Whole) "1 " + stringResource(info.packs.first { it.id == shown.packId }.kind.label())
    else if (product.unit != SellUnit.PIECE) unitName(product.unit) else null
    val onOffer = shown is Pick.Amount && info.unitPaise < product.pricePaise
    if (per != null || onOffer) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (per != null) Text(per, style = MaterialTheme.typography.titleSmall, color = Ink.soft)
        if (onOffer) {
            Text(product.pricePaise.rupees(), style = priceStyle(20.sp, Ink.soft).copy(textDecoration = TextDecoration.LineThrough))
            Text(stringResource(R.string.shelf_offer), style = MaterialTheme.typography.titleSmall, color = Ink.greenText)
        }
    }
}

/** Large figures without the empty room the font keeps above and below them for Tamil signs. */
private fun Modifier.tight() = layout { text, limits ->
    val it = text.measure(limits)
    layout(it.width, it.height * 62 / 100) { it.place(0, -it.height * 18 / 100) }
}

@Composable
private fun InStock(info: ProductInfo, side: Alignment.Horizontal) = Column(horizontalAlignment = side) {
    val product = info.product
    val align = if (side == Alignment.End) TextAlign.End else TextAlign.Start
    if (product.notCounted) Text(stringResource(R.string.voice_unknown_stock), style = MaterialTheme.typography.titleSmall, color = Ink.soft, textAlign = align)
    else if (product.finished) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(Ink.red); Text(stringResource(R.string.shelf_finished), style = MaterialTheme.typography.titleMedium, color = Ink.redText)
    } else {
        Text(stringResource(R.string.shelf_in_stock), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        Text(stockText(product, info.packs).unbroken(), style = MaterialTheme.typography.titleLarge, textAlign = align)
        if (product.stockMilli <= product.lowMilli) Text(stringResource(R.string.shelf_low), style = MaterialTheme.typography.titleSmall, color = Ink.amberText)
    }
}

/** Lines break only after a plus, never between a number and its pack. */
private fun String.unbroken() = replace(' ', '\u00A0').replace("+\u00A0", "+ ")

@Composable
private fun CostLine(info: ProductInfo, cart: Cart) {
    val one = info.one(cart.shown)!!
    if (info.product.costPaise == null || one.totalPaise <= 0) return
    val cost = amountFor(info.product.costPaise, one.qtyMilli)
    val gain = one.totalPaise - cost
    FlowRow(Modifier.fillMaxWidth().padding(start = PAGE_SIDE, end = PAGE_SIDE, top = 10.dp), Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.shelf_bought, cost.rupees()), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        if (gain >= 0) Text(stringResource(R.string.shelf_profit, gain.rupees()), style = MaterialTheme.typography.labelMedium, color = Ink.greenText)
        else Text(stringResource(R.string.shelf_loss, (-gain).rupees()), style = MaterialTheme.typography.labelMedium, color = Ink.redText)
    }
}

@Composable
private fun BatchRow(batch: Batch, info: ProductInfo, act: ProductActions) = Row(
    Modifier.fillMaxWidth().padding(start = PAGE_SIDE, end = 4.dp).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val expired = batch.expiryDay != null && batch.expiryDay < info.today
    Dot(expiryColor(batch.expiryDay, info.today), 13.dp)
    Text(LocalResources.current.stock(batch.qtyMilli, info.product.unit, info.packs).unbroken(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    Text(
        batch.expiryDay?.let { daysLeftText(it, info.today) } ?: stringResource(R.string.shelf_no_date),
        style = MaterialTheme.typography.bodyMedium, color = if (expired) Ink.redText else if (batch.expiryDay == null) Ink.soft else Ink.dark,
    )
    if (expired) IconButton({ act.ask(Ask.Throw(batch)) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.shelf_throw), tint = Ink.redText) }
    IconButton({ act.expiry(batch.id) }, Modifier.size(48.dp)) { Icon(Icons.Outlined.PhotoCamera, stringResource(R.string.shelf_read_date), Modifier.size(22.dp), Ink.soft) }
}

@Composable
private fun Undo(note: SaleNote?, onUndo: () -> Unit, modifier: Modifier) {
    // Keeps the words while the bar fades out.
    var last by remember { mutableStateOf(note) }
    if (note != null && note !== last) last = note
    AnimatedVisibility(note != null, modifier, enter = fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 2 }, exit = fadeOut(tween(120))) {
        ToastBar(last?.text.orEmpty(), Tone.DONE, stringResource(R.string.undo), onUndo)
    }
}

@Composable
private fun SellPanel(info: ProductInfo, cart: Cart, act: ProductActions) = Column(
    Modifier.background(Ink.wall).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp),
) {
    val loose = info.product.unit != SellUnit.PIECE
    val ready = picks(info.product.unit, info.packs, cart.pick, info.bundle)
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        for (p in ready) add { ReadyTile(p, info, p == cart.pick, it) { act.pick(p) } }
        if (loose) {
            add { MoneyTile(info, cart.pick as? Pick.Money, it) { act.ask(Ask.Money) } }
            add { OtherTile(info, (cart.pick as? Pick.Amount)?.takeIf { p -> p !in ready }, it) { act.ask(Ask.Weight) } }
        }
    }
    if (tiles.size > 1) for (row in tiles.chunked(4)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
        if (tiles.size > 4) repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val pay = Modifier.weight(1f).heightIn(min = 48.dp)
        PayTile(stringResource(R.string.cash), !cart.upi, pay) { act.upi(false) }
        PayTile(stringResource(R.string.upi), cart.upi, pay) { act.upi(true) }
        // Not a third way that stays chosen: it asks for a name and sells.
        QuietButton(stringResource(R.string.credit), act.credit, pay)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.background(Ink.paper, RoundedCornerShape(14.dp)), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ act.times(cart.times - 1) }, Modifier.size(48.dp, 60.dp), enabled = cart.times > 1) { Icon(Icons.Rounded.Remove, stringResource(R.string.shelf_less)) }
            Box(Modifier.heightIn(min = 60.dp).widthIn(min = 40.dp).clickable { act.ask(Ask.Times) }, Alignment.Center) { Text("${cart.times}", style = priceStyle(26.sp)) }
            IconButton({ act.times(cart.times + 1) }, Modifier.size(48.dp, 60.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.shelf_more)) }
        }
        val sale = info.sale(cart.pick, cart.times)!!
        val total = sale.totalPaise.rupees()
        BigButton(
            if (!sale.ready) stringResource(R.string.shelf_set_price) else stringResource(R.string.shelf_sold) + (if (total.length > 6) "\n" else " ") + total,
            act.sell, Modifier.weight(1f),
        )
    }
}

@Composable
private fun PayTile(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) = ChoiceTile(selected, onClick, modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = LocalContentColor.current)
}

@Composable
private fun ReadyTile(pick: Pick, info: ProductInfo, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val title = when (pick) {
        is Pick.Whole -> info.packs.first { it.id == pick.packId }.let { "${stringResource(it.kind.label())} ${it.holdsMilli.qty()}" }
        is Pick.Amount -> if (pick.qtyMilli == info.bundle?.qtyMilli) "${stringResource(R.string.shelf_offer)} ${pick.qtyMilli.qty()}"
        else if (info.product.unit == SellUnit.PIECE) stringResource(R.string.unit_piece) else LocalResources.current.measure(pick.qtyMilli, info.product.unit)
        is Pick.Money -> return
    }
    val paise = info.one(pick)!!.totalPaise
    WayTile(title, if (paise > 0) paise.rupees() else "₹ –", selected, modifier, onClick)
}

/** Opens the keys for "₹20 worth", then shows what was typed. */
@Composable
private fun MoneyTile(info: ProductInfo, typed: Pick.Money?, modifier: Modifier, onClick: () -> Unit) = WayTile(
    typed?.paise?.rupees() ?: stringResource(R.string.shelf_by_money),
    typed?.let { LocalResources.current.measure(info.one(it)!!.qtyMilli, info.product.unit) } ?: "₹ …", typed != null, modifier, onClick,
)

/** Opens the keys for any other weight, then shows what was typed. */
@Composable
private fun OtherTile(info: ProductInfo, typed: Pick.Amount?, modifier: Modifier, onClick: () -> Unit) = WayTile(
    typed?.let { LocalResources.current.measure(it.qtyMilli, info.product.unit) } ?: stringResource(R.string.shelf_other),
    typed?.let { info.one(it)!!.totalPaise.rupees() } ?: "…", typed != null, modifier, onClick,
)
