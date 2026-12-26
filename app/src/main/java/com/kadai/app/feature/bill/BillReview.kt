package com.kadai.app.feature.bill

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.ShelfEdge
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Stage { LIST, ASK, PAY }

data class ReviewUi(
    val loading: Boolean = true,
    val draft: Draft? = null,
    val items: Map<Long, Stocked> = emptyMap(),
    val stage: Stage = Stage.LIST,
    val suppliers: List<Party> = emptyList(),
    val saving: Boolean = false,
    /** Set once the bill is in stock. */
    val needDates: List<NeedsDate>? = null,
) {
    fun item(line: DraftLine): Stocked? = line.productId?.let { items[it] }
    fun step(line: DraftLine): Step? = draft!!.nextStep(line, item(line))
    val open: List<DraftLine> get() = draft?.goods.orEmpty().filter { step(it) != null }
    /** A line the owner reopened comes first, then the bill's own order. */
    val asking: DraftLine? get() = open.let { all -> all.firstOrNull { it.redo != null } ?: all.firstOrNull() }
}

class BillReviewVm(app: KadaiApp, private val id: Long) : ViewModel() {
    private val desk = BillDesk.of(app)
    private val shop = app.shop
    private val scope = app.scope
    private val stage = MutableStateFlow(Stage.LIST)
    private val saving = MutableStateFlow(false)
    private val saved = MutableStateFlow<List<NeedsDate>?>(null)
    private val known = HashMap<Long, Stocked>()
    /** Lines as they were before each answer, for the back button. */
    private val past = ArrayDeque<List<DraftLine>>()
    val twice = MutableStateFlow<Settle?>(null)
    val failed = MutableStateFlow(false)

    /** Batches still without a date: one disappears when the owner comes back from adding it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val needDates = saved.flatMapLatest { all ->
        if (all.isNullOrEmpty()) flowOf(all) else combine(all.map { shop.batches(it.product.id) }) { batches ->
            all.filterIndexed { i, need -> batches[i].any { it.id == need.batchId && it.expiryDay == null } }
        }
    }

    val ui: StateFlow<ReviewUi> = combine(desk.drafts, stage, saving, shop.people(PartyKind.SUPPLIER), needDates) { drafts, stage, saving, suppliers, dates ->
        val draft = drafts?.firstOrNull { it.id == id }
        for (l in draft?.lines.orEmpty()) for (pid in l.guesses + listOfNotNull(l.productId)) if (pid !in known) desk.stocked(pid)?.let { known[pid] = it }
        val now = ReviewUi(drafts == null, draft, known.toMap(), stage, suppliers, saving, dates)
        if (stage == Stage.ASK && now.draft != null && now.open.isEmpty()) { showList(); now.copy(stage = Stage.LIST) } else now
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUi())

    private fun showList() { stage.value = Stage.LIST }

    fun ask() { past.clear(); stage.value = Stage.ASK }
    fun pay() { past.clear(); stage.value = Stage.PAY }

    fun answer(key: Int, how: DraftLine.() -> DraftLine) {
        val draft = desk.draft(id) ?: return
        past.addLast(draft.lines)
        desk.change(id) { d -> d.copy(lines = d.lines.map { if (it.key == key) it.how() else it }) }
    }

    fun reopen(key: Int, step: Step) { past.clear(); answer(key) { copy(redo = step) }; stage.value = Stage.ASK }

    fun add() {
        val draft = desk.draft(id) ?: return
        past.clear(); past.addLast(draft.lines)
        desk.change(id) { it.copy(lines = it.lines + blankLine((it.lines.maxOfOrNull { l -> l.key } ?: -1) + 1)) }
        stage.value = Stage.ASK
    }

    fun byHand() { desk.change(id) { it.copy(state = DraftState.READY, lines = listOf(blankLine(0))) }; ask() }

    /** Steps back inside the bill. False when there is nothing left to step back from. */
    fun back(): Boolean = when (ui.value.stage) {
        Stage.PAY -> { stage.value = Stage.LIST; true }
        Stage.ASK -> {
            val before = past.removeLastOrNull()
            if (before != null) desk.change(id) { it.copy(lines = before) }
            // An empty line nobody filled in is not worth keeping.
            else { desk.change(id) { d -> d.copy(lines = d.lines.filterNot { it.read.name.isBlank() && it.productId == null && it.fresh == null }) }; stage.value = Stage.LIST }
            true
        }
        Stage.LIST -> false
    }

    fun discard() = desk.discard(id)

    fun save(settle: Settle, again: Boolean = false) {
        if (saving.value) return
        saving.value = true
        twice.value = null
        // Not tied to this screen: a bill half in stock must never happen because someone pressed Home.
        scope.launch {
            try {
                if (!again && settle.supplierId != null && desk.alreadySaved(settle.supplierId, desk.draft(id)?.billNo.orEmpty())) { twice.value = settle; saving.value = false }
                // Stays busy after success, so nothing else can be tapped until the last page shows.
                else desk.save(id, settle)?.let { saved.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Kadai", "Bill not saved", e)
                failed.value = true
                saving.value = false
            }
        }
    }

    fun undo(done: () -> Unit) {
        val bill = desk.lastBill ?: return
        scope.launch {
            try { shop.undoBill(bill); done() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.e("Kadai", "Bill not undone", e); failed.value = true }
        }
    }

    suspend fun find(text: String): List<Stocked> = shop.find(text, 20).mapNotNull { desk.stocked(it.id) }.onEach { known[it.product.id] = it }
}

@Composable
fun BillReviewScreen(id: Long, onBack: () -> Unit, onDone: () -> Unit, onExpiry: (Long) -> Unit) {
    val app = kadai()
    val vm = viewModel(key = "bill$id") { BillReviewVm(app, id) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val twice by vm.twice.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val notSaved = stringResource(R.string.bill_save_failed)
    LaunchedEffect(failed) { if (failed) { toasts.failed(notSaved); vm.failed.value = false } }

    val saved = ui.needDates
    val back: () -> Unit = { if (saved != null) onDone() else if (!vm.back()) onBack() }
    BackHandler(onBack = back)
    val draft = ui.draft
    when {
        saved != null -> {
            val undone = stringResource(R.string.bill_undone)
            BillSaved(saved, app.prefs.language, onExpiry, onDone) { vm.undo { toasts.say(undone); onDone() } }
        }
        draft == null -> if (!ui.loading && !ui.saving) LaunchedEffect(Unit) { onBack() }
        draft.state == DraftState.READING -> BillReading(draft, onBack)
        draft.state == DraftState.UNREADABLE -> BillUnreadable(draft, onBack, { vm.discard(); onBack() }, vm::byHand)
        ui.stage == Stage.PAY -> BillPay(ui, back, { vm.save(it) })
        ui.stage == Stage.ASK -> ui.asking?.let { line ->
            val cut by produceState<ImageBitmap?>(null, line.key) {
                value = null
                val page = draft.pages.getOrNull(line.read.page)
                value = if (page == null || line.read.area == null) null else withContext(Dispatchers.IO) { cutOut(page, line.read.area)?.asImageBitmap() }
            }
            BillAsk(ui, line, ui.step(line)!!, cut, app.prefs.language, back, vm::find) { how -> vm.answer(line.key, how) }
        }
        else -> {
            val removed = stringResource(R.string.bill_removed)
            BillList(
                ui, app.prefs.language, back, vm::ask, vm::pay, vm::add, vm::reopen,
                onDrop = { key -> vm.answer(key) { copy(dropped = true) }; toasts.say(removed) { vm.answer(key) { copy(dropped = false) } } },
                onDiscard = { vm.discard(); onBack() },
            )
        }
    }
    twice?.let { settle ->
        Sure(stringResource(R.string.bill_twice), stringResource(R.string.bill_again), { vm.twice.value = null }) { vm.save(settle, again = true) }
    }
}

@Composable
private fun Sure(question: String, yes: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onNo, { TextButton(onYes, Modifier.heightIn(min = 48.dp)) { Text(yes, style = MaterialTheme.typography.titleMedium) } },
    dismissButton = { TextButton(onNo, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) } },
    text = { Text(question, style = MaterialTheme.typography.bodyLarge) }, containerColor = Ink.paper,
)

@Composable
private fun PagePhoto(draft: Draft, modifier: Modifier) {
    if (draft.pages.isNotEmpty()) AsyncImage(File(draft.pages[0]), null, modifier.clip(RoundedCornerShape(10.dp)).background(Ink.field), contentScale = ContentScale.Crop)
}

@Composable
fun BillReading(draft: Draft, onBack: () -> Unit) = Page(stringResource(R.string.bill_title), onBack, Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).fillMaxWidth().padding(28.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        PagePhoto(draft, Modifier.weight(1f, fill = false).size(270.dp, 360.dp))
        LinearProgressIndicator(Modifier.size(270.dp, 6.dp), Ink.brand, Ink.line)
        Text(stringResource(R.string.bill_reading), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.bill_leave), style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center)
    }
}

@Composable
fun BillUnreadable(draft: Draft, onBack: () -> Unit, onRetake: () -> Unit, onByHand: () -> Unit) = Page(stringResource(R.string.bill_title), onBack, Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        PagePhoto(draft, Modifier.weight(1f, fill = false).size(180.dp, 240.dp))
        Text(stringResource(R.string.bill_unreadable), style = MaterialTheme.typography.titleLarge, color = Ink.redText, textAlign = TextAlign.Center)
        Text(stringResource(R.string.bill_unreadable_why), style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        BigButton(stringResource(R.string.bill_by_hand), onByHand, icon = Icons.Rounded.Edit)
        LineButton(stringResource(R.string.bill_retake), onRetake, Modifier.fillMaxWidth(), Icons.Rounded.PhotoCamera)
    }
}

/** One white block on the pale wall. */
@Composable
private fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.paper), content = content)

// ---- The whole bill ----

@Composable
internal fun DraftLine.title(item: Stocked?, language: String): String {
    val new = fresh
    return when {
        item != null -> item.product.names(language).first + item.product.sizeLabel.let { if (it.isBlank()) "" else " " + it.replace(' ', '\u00A0') }
        new != null -> new.nameTa.takeIf { language == "ta" && it.isNotBlank() } ?: listOf(new.nameEn, new.sizeLabel).filter { it.isNotBlank() }.joinToString(" ")
        else -> read.name
    }.ifBlank { stringResource(R.string.bill_new_item) }
}

@Composable
internal fun LineArt(line: DraftLine, item: Stocked?, modifier: Modifier) {
    val new = line.fresh ?: guessNew(line.read.name, line.read)
    if (item != null) PackArt(item.product, modifier) else PackSign(new.shape, modifier)
}

@Composable
fun BillList(
    ui: ReviewUi, language: String, onBack: () -> Unit, onAsk: () -> Unit, onPay: () -> Unit, onAdd: () -> Unit, onFix: (Int, Step) -> Unit, onDrop: (Int) -> Unit, onDiscard: () -> Unit,
) {
    val draft = ui.draft!!
    val open = ui.open
    val fine = draft.goods.filter { l -> open.none { it.key == l.key } }
    // With nothing left to ask, the whole bill is there to look over.
    var showFine by rememberSaveable { mutableStateOf(open.isEmpty()) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var throwAway by rememberSaveable { mutableStateOf(false) }
    val supplier = ui.suppliers.firstOrNull { it.id == draft.supplierId }?.name ?: draft.supplierName
    Page(stringResource(R.string.bill_title), onBack, Modifier.fillMaxSize(), actions = {
        IconButton({ throwAway = true }, Modifier.size(48.dp)) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.bill_throw)) }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
            if (draft.pages.isNotEmpty()) Block {
                PaperRow {
                    PagePhoto(draft, Modifier.size(54.dp, 72.dp))
                    Column(Modifier.weight(1f)) {
                        draft.totalPaise?.let { Text(it.rupees(), style = priceStyle(36.sp)) }
                        if (supplier.isNotBlank()) Text(supplier, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (draft.billNo.isNotBlank()) Text(stringResource(R.string.bill_number, draft.billNo), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
                    }
                }
                if (draft.check == SumCheck.DIFFERENT) {
                    ShelfEdge()
                    PaperRow {
                        Icon(Icons.Rounded.PriorityHigh, null, Modifier.size(24.dp), Ink.amberText)
                        Text(stringResource(R.string.bill_missing, draft.sumPaise.rupees(), draft.totalPaise!!.rupees()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Ink.amberText)
                    }
                }
            }
            if (draft.goods.isEmpty()) Text(stringResource(R.string.bill_nothing), Modifier.fillMaxWidth().padding(32.dp), style = MaterialTheme.typography.bodyLarge, color = Ink.soft, textAlign = TextAlign.Center)
            if (open.isNotEmpty()) Block {
                PaperRow {
                    Mark(false)
                    Text(stringResource(R.string.bill_ask, open.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
                for (l in open) { ShelfEdge(); LineRow(l, ui.item(l), language, ui.step(l), null) }
            }
            if (fine.isNotEmpty()) Block {
                PaperRow(onClick = { showFine = !showFine }) {
                    Mark(true)
                    Text(stringResource(R.string.bill_fine, fine.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (!showFine) for (l in fine.take(3)) LineArt(l, ui.item(l), Modifier.size(34.dp))
                    Icon(if (showFine) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Ink.soft)
                }
                AnimatedVisibility(showFine, enter = expandVertically(tween(200)) + fadeIn(tween(200)), exit = shrinkVertically(tween(160)) + fadeOut(tween(120))) {
                    Column {
                        for (l in fine) {
                            ShelfEdge()
                            LineRow(l, ui.item(l), language, null) { picked = if (picked == l.key) null else l.key }
                            AnimatedVisibility(picked == l.key) { Fixes(draft, l, ui.item(l), onFix) { picked = null; onDrop(l.key) } }
                        }
                    }
                }
            }
            LineButton(stringResource(R.string.bill_add), onAdd, Modifier.padding(horizontal = 14.dp).fillMaxWidth(), Icons.Rounded.Add)
        }
        Box(Modifier.background(Ink.paper).padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (open.isNotEmpty()) BigButton(stringResource(R.string.bill_start), onAsk) else BigButton(stringResource(R.string.bill_next), onPay, enabled = fine.isNotEmpty())
        }
    }
    if (throwAway) Sure(stringResource(R.string.bill_throw_sure), stringResource(R.string.bill_throw), { throwAway = false }) { if (throwAway) { throwAway = false; onDiscard() } }
}

@Composable
private fun Mark(good: Boolean) = Box(Modifier.size(32.dp).background(if (good) Ink.greenText else Ink.amberText, CircleShape), Alignment.Center) {
    Icon(if (good) Icons.Rounded.Check else Icons.Rounded.PriorityHigh, null, Modifier.size(20.dp), Ink.paper)
}

/** What is unclear about a line, in two or three words. */
private fun Step.unclear(): Int = when (this) {
    Step.ITEM -> R.string.bill_un_item
    Step.NEW -> R.string.bill_new_item
    Step.QTY, Step.RECEIVED -> R.string.bill_un_qty
    Step.UNIT, Step.HOLDS -> R.string.bill_un_pack
    Step.FREE -> R.string.bill_un_free
    Step.AMOUNT -> R.string.bill_un_amount
    Step.PRICE -> R.string.bill_un_price
}

@Composable
private fun LineRow(line: DraftLine, item: Stocked?, language: String, ask: Step?, onClick: (() -> Unit)?) = PaperRow(onClick = onClick) {
    LineArt(line, item, Modifier.size(52.dp))
    Column(Modifier.weight(1f)) {
        Text(line.title(item, language), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val units = line.units(item)
        if (units != null) Text(LocalResources.current.stock(units, item?.product?.unit ?: line.fresh?.unit ?: SellUnit.PIECE, item?.packs.orEmpty()), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        else line.qtyMilli?.let { Text(billed(it, line.unit), style = MaterialTheme.typography.bodySmall, color = Ink.soft) }
        if (ask != null) Text(stringResource(ask.unclear()), style = MaterialTheme.typography.labelMedium, color = Ink.amberText)
    }
    line.billedPaise()?.let { Text(it.rupees(), style = priceStyle(22.sp)) }
}

/** What can still be changed on a line that looked fine. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Fixes(draft: Draft, line: DraftLine, item: Stocked?, onFix: (Int, Step) -> Unit, onDrop: () -> Unit) = Column(Modifier.fillMaxWidth().background(Ink.wall).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
    draft.costOf(line, item)?.let { Text("${stringResource(R.string.bill_cost_each)} ${it.rupees()}", style = MaterialTheme.typography.bodyMedium) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(R.string.bill_fix_qty), false, { onFix(line.key, if (line.read.qtyMilli != null) Step.RECEIVED else Step.QTY) }, Modifier.heightIn(min = 48.dp))
        Choice(stringResource(R.string.bill_fix_cost), false, { onFix(line.key, Step.AMOUNT) }, Modifier.heightIn(min = 48.dp))
        Choice(stringResource(R.string.bill_other_item), false, { onFix(line.key, Step.ITEM) }, Modifier.heightIn(min = 48.dp))
        Choice(stringResource(R.string.bill_remove_line), false, onDrop, Modifier.heightIn(min = 48.dp), icon = Icons.Rounded.DeleteOutline)
    }
}

// ---- Who and how much ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillPay(ui: ReviewUi, onBack: () -> Unit, onSave: (Settle) -> Unit, startPaid: PayMode? = null) {
    val draft = ui.draft!!
    var supplierId by rememberSaveable { mutableStateOf(draft.supplierId) }
    var name by rememberSaveable { mutableStateOf(draft.supplierName) }
    var total by rememberSaveable { mutableStateOf(draft.totalPaise ?: draft.sumPaise) }
    var typing by rememberSaveable { mutableStateOf<String?>(null) }
    var takenOff by rememberSaveable { mutableStateOf(false) }
    // CREDIT stands for "not yet".
    var paid by rememberSaveable { mutableStateOf(startPaid) }
    var due by rememberSaveable { mutableStateOf<Int?>(null) }
    val chosen = ui.suppliers.firstOrNull { it.id == supplierId } ?: ui.suppliers.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    val scroll = rememberScrollState()
    LaunchedEffect(paid, scroll.maxValue) { if (paid == PayMode.CREDIT) scroll.animateScrollTo(scroll.maxValue, tween(200)) }
    val today = LocalDate.now().toEpochDay()

    Page(stringResource(R.string.bill_title), onBack, Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
            if (typing == null) {
                Block {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { typing = "" }.heightIn(min = 76.dp).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Text(stringResource(R.string.bill_total), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
                        Text(total.rupees(), style = priceStyle(42.sp, Ink.brand))
                        Icon(Icons.Rounded.Edit, stringResource(R.string.bill_change), Modifier.size(22.dp), Ink.soft)
                    }
                    val short = draft.shortPaise(ui.items)
                    if (short in 1 until total && !takenOff) Row(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Text(stringResource(R.string.bill_short, short.rupees()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Ink.amberText)
                        LineButton(stringResource(R.string.bill_take_off), { total -= short; takenOff = true })
                    }
                }
                Block {
                    Text(stringResource(R.string.bill_who), Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
                    if (chosen != null) Row(Modifier.padding(start = 18.dp, end = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Mark(true)
                        Text(chosen.name, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        TextButton({ supplierId = null; name = "" }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.bill_change), style = MaterialTheme.typography.titleSmall) }
                    } else {
                        WordsField(name, { name = it }, stringResource(R.string.bill_supplier_name), Modifier.fillMaxWidth().padding(horizontal = 18.dp))
                        val near = ui.suppliers.sortedByDescending { it.lastEntryAt ?: 0 }.let { all -> all.filter { name.isNotBlank() && it.name.contains(name.trim(), ignoreCase = true) }.ifEmpty { all } }.take(4)
                        // One row that slides, so the payment below stays in sight.
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                            for (p in near) Choice(p.name, false, { supplierId = p.id }, Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                Block {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.bill_paid), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((mode, word, wide) in listOf(Triple(PayMode.CASH, R.string.cash, 1.15f), Triple(PayMode.UPI, R.string.upi, .75f), Triple(PayMode.CREDIT, R.string.bill_not_yet, 1.15f))) {
                                Choice(stringResource(word), paid == mode, { paid = mode }, Modifier.weight(wide).heightIn(min = 54.dp))
                            }
                        }
                        AnimatedVisibility(paid == PayMode.CREDIT) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(stringResource(R.string.bill_due), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (d in listOf(7, 15, 30)) Choice(pluralStringResource(R.plurals.days, d, d), due == d, { due = d }, Modifier.heightIn(min = 48.dp))
                                    Choice(stringResource(R.string.bill_no_date), due == null, { due = null }, Modifier.heightIn(min = 48.dp))
                                }
                            }
                        }
                    }
                }
            } else NumberEntry(typing!!, { typing = it }, "₹", 2, Modifier.padding(16.dp)) { value -> parseRupees(value)?.takeIf { it > 0 }?.let { total = it; takenOff = true; typing = null } }
        }
        if (typing == null) Box(Modifier.background(Ink.paper).padding(horizontal = 16.dp, vertical = 14.dp)) {
            BigButton(
                stringResource(R.string.bill_save),
                { onSave(Settle(chosen?.id, name.trim(), total, if (paid == PayMode.CREDIT) due?.let { today + it } else null, paid?.takeIf { it != PayMode.CREDIT })) },
                enabled = !ui.saving && paid != null && total > 0 && (chosen != null || name.isNotBlank()),
            )
        }
    }
}

/** Typed figures in large print over the number keys. */
@Composable
internal fun NumberEntry(text: String, onText: (String) -> Unit, sign: String, decimals: Int, modifier: Modifier = Modifier, onOk: (String) -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(sign + text.ifEmpty { " –" }, Modifier.fillMaxWidth(), style = priceStyle(56.sp, if (text.isEmpty()) Ink.soft else Ink.brand), textAlign = TextAlign.Center)
    KeyPad(text, onText, decimals = decimals)
    BigButton(stringResource(R.string.bill_right), { onOk(text) }, enabled = text.any { it in '1'..'9' })
}

@Composable
fun BillSaved(need: List<NeedsDate>, language: String, onExpiry: (Long) -> Unit, onDone: () -> Unit, onUndo: () -> Unit = {}) = Page(stringResource(R.string.bill_title), null, Modifier.fillMaxSize()) {
    // Without dates to add there is only the good news, in the middle.
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 14.dp), if (need.isEmpty()) Arrangement.Center else Arrangement.Top, Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = 8.dp).size(76.dp).background(Ink.brandSoft, CircleShape), Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(42.dp), Ink.greenText) }
        Text(stringResource(R.string.bill_saved), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall)
        TextButton(onUndo, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.undo), style = MaterialTheme.typography.titleSmall) }
        if (need.isNotEmpty()) Block(Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.bill_dates), Modifier.padding(horizontal = 18.dp, vertical = 14.dp), style = MaterialTheme.typography.titleMedium, color = Ink.amberText)
            for (n in need) {
                ShelfEdge()
                PaperRow(onClick = { onExpiry(n.batchId) }) {
                    PackArt(n.product, Modifier.size(56.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.product.names(language).first, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (n.product.sizeLabel.isNotBlank()) Text(n.product.sizeLabel, style = MaterialTheme.typography.bodySmall, color = Ink.soft)
                    }
                    Icon(Icons.Rounded.Event, null, Modifier.size(28.dp), Ink.brand)
                }
            }
        }
    }
    Box(Modifier.background(Ink.paper).padding(horizontal = 16.dp, vertical = 14.dp)) { BigButton(stringResource(R.string.done), onDone) }
}
