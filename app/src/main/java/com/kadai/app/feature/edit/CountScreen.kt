package com.kadai.app.feature.edit

import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.paging.map
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.PackKind
import com.kadai.app.data.SellUnit
import com.kadai.app.data.notCounted
import com.kadai.app.domain.ONE
import com.kadai.app.domain.PackSize
import com.kadai.app.domain.breakDown
import com.kadai.app.domain.parseQty
import com.kadai.app.domain.qty
import com.kadai.app.feature.shelf.HoldsAsk
import com.kadai.app.feature.shelf.fullOf
import com.kadai.app.feature.shelf.holder
import com.kadai.app.feature.shelf.setHolds
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.stock
import com.kadai.app.ui.stockText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [items] is null while loading. Nothing is written until the owner accepts the summary, so any answer can be changed. */
data class CountUi(val items: List<CountItem>? = null, val at: Int = 0, val answers: Map<Long, Long> = emptyMap(), val busy: Boolean = false)

/** [undo] is null when saving failed or when every count was already right. */
class Saved(val ok: Boolean, val undo: (suspend () -> Unit)?)

class CountViewModel(private val app: KadaiApp, private val saved: SavedStateHandle) : ViewModel() {
    private val _ui = MutableStateFlow(CountUi())
    val ui: StateFlow<CountUi> = _ui
    private val _done = Channel<Saved>(Channel.BUFFERED)
    val done = _done.receiveAsFlow()

    init {
        viewModelScope.launch {
            // The same items as before when Android closed the app halfway through.
            val items = saved.get<LongArray>("items")?.let { app.shop.countItems(it) } ?: saved.get<String>("ids")?.takeIf { it.isNotEmpty() }?.let { ids -> app.shop.countItems(ids.split(',').map { it.toLong() }.toLongArray()) } ?: app.shop.toCount()
            val answers = (saved.get<LongArray>("answers") ?: longArrayOf()).toList().chunked(2) { it[0] to it[1] }.toMap()
            _ui.value = CountUi(items, (saved["at"] ?: 0).coerceAtMost(items.size), answers.filterKeys { id -> items.any { it.product.id == id } })
            saved["items"] = items.map { it.product.id }.toLongArray()
        }
    }

    private fun move(change: (CountUi) -> CountUi) {
        _ui.update(change)
        saved["at"] = _ui.value.at
        saved["answers"] = _ui.value.answers.flatMap { (id, milli) -> listOf(id, milli) }.toLongArray()
    }

    /** Null skips the item. A second quick tap still names the item before, so it is left out. */
    fun answer(id: Long, milli: Long?) = move {
        if (it.items?.getOrNull(it.at)?.product?.id != id) it
        else it.copy(at = it.at + 1, answers = if (milli == null) it.answers - id else it.answers + (id to milli))
    }

    /** What one jar, box or strip holds is kept at once: it is no count, and stays true. */
    fun holds(id: Long, holder: PackKind, milli: Long) {
        viewModelScope.launch {
            try { app.shop.setHolds(id, holder, milli) } catch (e: CancellationException) { throw e } catch (_: Exception) { return@launch _done.send(Saved(false, null)) }
            val fresh = app.shop.countItems(longArrayOf(id)).single()
            _ui.update { it.copy(items = it.items?.map { i -> if (i.product.id == id) fresh else i }) }
        }
    }

    fun goTo(index: Int) = move { it.copy(at = index) }

    fun save() {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true) }
        app.scope.launch {
            try {
                _done.send(Saved(true, app.shop.saveCounts(_ui.value.answers)))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
                _ui.update { it.copy(busy = false) }
                _done.send(Saved(false, null))
            }
        }
    }
}

@Composable
fun CountRoute(nav: NavController) {
    val app = kadai()
    val vm = viewModel { CountViewModel(app, createSavedStateHandle()) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val done = stringResource(R.string.edit_count_saved)
    val failed = stringResource(R.string.edit_failed)
    LaunchedEffect(vm) { 
        vm.done.collect { s ->
            if (!s.ok) toasts.failed(failed) else toasts.say(done, s.undo?.let { undo -> { app.scope.launch { try { undo() } catch (_: Exception) { toasts.failed(failed) } } } })
            if (s.ok) nav.popBackStack()
        }
    }
    val back = { if (ui.at > 0) vm.goTo(ui.at - 1) else nav.popBackStack(); Unit }
    BackHandler(onBack = back)
    CountContent(ui, back, vm::answer, vm::goTo, vm::holds) { if (ui.answers.isEmpty()) nav.popBackStack() else vm.save() }
}

@Composable
fun CountContent(ui: CountUi, onBack: () -> Unit, onAnswer: (Long, Long?) -> Unit, onGoTo: (Int) -> Unit, onHolds: (Long, PackKind, Long) -> Unit = { _, _, _ -> }, onDone: () -> Unit) {
    val items = ui.items ?: return
    when {
        items.isEmpty() -> Page(stringResource(R.string.edit_count_title), onBack) { Empty(stringResource(R.string.edit_count_none), action = stringResource(R.string.back), onAction = onBack) }
        ui.at < items.size -> Page(
            stringResource(R.string.edit_count_q), onBack, Modifier.fillMaxSize(),
            { Text("${ui.at + 1} / ${items.size}", Modifier.padding(end = 18.dp), style = MaterialTheme.typography.titleMedium, color = Ink.soft) },
        ) { val item = items[ui.at]; key(ui.at, item.packs) { CountOne(item, { onHolds(item.product.id, it.first, it.second) }, if (items.size > 5) ({ onGoTo(items.size) }) else null) { onAnswer(item.product.id, it) } } }
        else -> Page(stringResource(R.string.edit_count_title), onBack, Modifier.fillMaxSize()) { Summary(ui, items, onGoTo, onDone) }
    }
}

@Composable
private fun ColumnScope.CountOne(item: CountItem, onHolds: (Pair<PackKind, Long>) -> Unit, onStop: (() -> Unit)?, onAnswer: (Long?) -> Unit) {
    val p = item.product
    val holder = p.holder
    var pieces by rememberSaveable { mutableStateOf(false) }
    if (holder != null && item.packs.fullOf(holder) == null && !pieces) {
        Typing({ Stand(p) {} }) { HoldsAsk(holder, { pieces = true }) { onHolds(holder to it) } }
        return Skips(onStop) { onAnswer(null) }
    }
    val (name, _) = p.names(LocalConfiguration.current.locales[0].language)
    // Biggest pack first, then loose. Each holds its own typed number.
    val sizes = item.packs.sortedByDescending { it.holdsMilli }.map { it.kind.label() to it.holdsMilli } +
        ((if (p.unit == SellUnit.PIECE) (if (item.packs.isEmpty()) R.string.edit_piece else R.string.edit_loose) else p.unit.label()) to ONE)
    // Nothing is known about a new item, so there is nothing to say yes to.
    var typing by rememberSaveable { mutableStateOf(p.notCounted) }
    var typed by rememberSaveable { mutableStateOf(startingCounts(item).toTypedArray()) }
    var field by rememberSaveable { mutableIntStateOf(if (p.notCounted) 0 else sizes.lastIndex) }
    // The first key replaces the number shown instead of adding to it.
    var fresh by rememberSaveable { mutableStateOf(true) }
    val total = sizes.indices.sumOf { (parseQty(typed[it]) ?: 0) * sizes[it].second / ONE }
    val res = LocalResources.current

    if (typing) Typing({ Stand(p) { Text(res.stock(total, p.unit, item.packs), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center) } }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sizes.forEachIndexed { i, (label, _) -> Choice("${typed[i].ifEmpty { "0" }} ${stringResource(label)}", field == i, { field = i; fresh = true }, Modifier.height(48.dp)) }
        }
        KeyPad(
            if (fresh) "" else typed[field], { typed = typed.copyOf().apply { this[field] = it }; fresh = false },
            decimals = if (field == sizes.lastIndex && p.unit != SellUnit.PIECE) 3 else 0, maxDigits = 5,
        )
    } else Typing({
        Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(Ink.paper, Card).padding(18.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            PackArt(p, Modifier.size(if (p.photoPath != null || p.picture.isNotEmpty()) 190.dp else 80.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (p.sizeLabel.isNotBlank()) Text(p.sizeLabel, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
            }
        }
    }) {
        if (p.unit == SellUnit.PIECE && item.packs.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in quickCounts(p.stockMilli)) Tile("$n", false, Modifier.weight(1f).height(60.dp), 24.sp) { onAnswer(n * ONE) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LineButton(stringResource(R.string.edit_none), { onAnswer(0) }, Modifier.weight(1f))
            LineButton(stringResource(R.string.edit_other_number), { typing = true }, Modifier.weight(1.6f), Icons.Rounded.Dialpad)
        }
    }
    Column(Modifier.padding(horizontal = 14.dp).padding(top = 10.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val shown = if (typing) res.stock(total, p.unit, item.packs) else stockText(p, item.packs)
        BigButton(if (typing) shown else stringResource(R.string.edit_yes_count, shown), { onAnswer(if (typing) total else p.stockMilli) }, icon = Icons.Rounded.Check, enabled = total <= MOST_QTY && !(p.notCounted && fresh && total == 0L))
    }
    Skips(onStop) { onAnswer(null) }
}

/** Skip this one, or with many to go, all the rest. */
@Composable
private fun Skips(onStop: (() -> Unit)?, onSkip: () -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.Center) {
    TextButton(onSkip, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_skip), style = MaterialTheme.typography.titleSmall, color = Ink.soft) }
    if (onStop != null) TextButton(onStop, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_skip_rest), style = MaterialTheme.typography.titleSmall, color = Ink.soft) }
}

/** What the app knows, split into packs, as text for the keys. */
fun startingCounts(item: CountItem): List<String> {
    val packs = item.packs.sortedByDescending { it.holdsMilli }
    val b = breakDown(item.product.stockMilli, packs.map { PackSize(it.id, it.holdsMilli) })
    return packs.map { p -> (b.packs.firstOrNull { it.first == p.id }?.second ?: 0).toString() } + b.looseMilli.qty()
}

@Composable
private fun ColumnScope.Summary(ui: CountUi, items: List<CountItem>, onGoTo: (Int) -> Unit, onDone: () -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    val res = LocalResources.current
    Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) { Column(Modifier.clip(Card).background(Ink.line), Arrangement.spacedBy(1.dp)) {
        items.forEachIndexed { i, item ->
            val p = item.product
            val counted = ui.answers[p.id]
            PaperRow(onClick = { onGoTo(i) }) {
                PackArt(p, Modifier.size(52.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.names(language).first, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    when (counted) {
                        null -> Text(stringResource(R.string.edit_skipped), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
                        p.stockMilli -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), Ink.greenText)
                            Text(stockText(p, item.packs), style = MaterialTheme.typography.titleSmall, color = Ink.greenText)
                        }
                        else -> {
                            Text(stockText(p, item.packs), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), Ink.dark)
                                Text(res.stock(counted, p.unit, item.packs), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
    } }
    Bottom { BigButton(stringResource(if (ui.answers.isEmpty()) R.string.done else R.string.save), onDone, enabled = !ui.busy) }
}
