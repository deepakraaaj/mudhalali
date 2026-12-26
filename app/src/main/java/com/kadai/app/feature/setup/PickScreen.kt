package com.kadai.app.feature.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavController
import com.kadai.app.feature.shelf.GoodsArt
import com.kadai.app.feature.shelf.holder
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.feature.shelf.OtherBrand
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.Page
import com.kadai.app.ui.Photo
import com.kadai.app.ui.Pose
import com.kadai.app.ui.label
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.rememberListen
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [chosen] and [onShelf] hold places in [all]. */
data class PickState(
    val all: List<StarterItem> = emptyList(), val chosen: Set<Int> = emptySet(), val onShelf: Set<Int> = emptySet(),
    val aisle: Aisle = Aisle.RICE, val search: String = "", val unpriced: Int = 0, val working: Boolean = false,
    /** Set once the items are on the shelf. */
    val added: List<Long>? = null, val shown: List<ShownPack> = emptyList(),
    val families: Map<Int, Family> = emptyMap(), val hidden: Set<Int> = emptySet(),
    /** What the shop asks for the items in [onShelf]. */
    val prices: Map<Int, Long> = emptyMap(),
    /** The shop's own item for each one in [onShelf]. */
    val owned: Map<Int, Long> = emptyMap(), val front: Map<Int, Int> = emptyMap(),
) {
    // Above the list, which needs it while being made.
    private val brandOf: Map<Int, String> by lazy { families.values.flatMap { f -> f.rows.drop(1).flatMap { r -> r.places.map { it to "${r.nameEn} ${r.nameTa}".lowercase().replace(quotes, "") } } }.toMap() }
    val visible: List<Int> = all.indices.filter { if (search.isBlank()) all[it].aisle == aisle && (it !in hidden || it in front) else all[it].matches(search.trim()) && (it !in hidden || it in front || asksFor(it)) }
        .sortedWith(compareBy({ front[it] ?: it }, { it !in front }))
    val choosable: List<Int> = visible.filter { it !in onShelf && it !in front }

    /** A brand's own packets show up in a search only when the brand was typed. */
    private fun asksFor(item: Int) = brandOf[item]?.let { brand -> search.trim().lowercase().replace(quotes, "").split(' ').any { w -> w.length > 1 && w in brand } } == true
}

class PickVm(private val app: KadaiApp, private val saved: SavedStateHandle) : ViewModel() {
    private val local = MutableStateFlow(PickState(
        chosen = saved.get<IntArray>("chosen")?.toSet().orEmpty(), aisle = Aisle.entries.firstOrNull { it.name == saved.get<String>("aisle") } ?: Aisle.RICE,
        search = saved.get<String>("search").orEmpty(),
    ))
    private val items = flow { emit(withBrands(app.readStarter(), app.readBrands())) }.flowOn(Dispatchers.IO)
    private val shelf = combine(items, app.db.setup().watchNames()) { ready, names ->
        val shelf = names.byKey()
        ready to ready.all.indices.mapNotNull { i -> ready.all[i].priceIn(shelf)?.let { i to it } }.toMap()
    }.flowOn(Dispatchers.Default)

    val state = combine(local, shelf, app.db.setup().countUnpriced()) { s, (ready, own), unpriced ->
        s.copy(all = ready.all, families = ready.families, hidden = ready.hidden, front = ready.front, onShelf = own.keys, prices = own.mapValues { it.value.pricePaise }, owned = own.mapValues { it.value.id }, chosen = s.chosen - own.keys, unpriced = unpriced)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PickState())

    fun open(aisle: Aisle) { local.value = local.value.copy(aisle = aisle, search = "") }
    fun search(text: String) { local.value = local.value.copy(search = text) }
    fun toggle(item: Int) = choose(local.value.chosen.let { if (item in it) it - item else it + item })

    /** Chooses every item in the open group, or lets them all go when they already are. */
    fun toggleAll() = state.value.choosable.let { all ->
        val chosen = local.value.chosen
        choose(if (chosen.containsAll(all)) chosen - all.toSet() else chosen + all)
    }

    private fun choose(chosen: Set<Int>) { saved["chosen"] = chosen.toIntArray(); local.value = local.value.copy(chosen = chosen) }

    /** Runs in the app's scope so leaving the screen cannot cut it short. */
    fun add(onFail: () -> Unit) {
        if (local.value.working) return
        val items = state.value.run { chosen.sorted().map { all[it] } }
        local.value = local.value.copy(working = true)
        app.scope.launch {
            try {
                val ids = app.shop.addStarters(items)
                choose(emptySet())
                local.value = local.value.copy(added = ids, shown = items.showcase())
            } catch (_: Exception) {
                onFail()
            }
            local.value = local.value.copy(working = false)
        }
    }

    fun undo(onFail: () -> Unit) {
        val ids = local.value.added ?: return
        app.scope.launch {
            try { app.shop.removeStarters(ids); local.value = local.value.copy(added = null) } catch (_: Exception) { onFail() }
        }
    }
}

/** Six or three photos that differ from each other, or the signs of a few packs when none has a photo. */
private fun List<StarterItem>.showcase() = filter { it.picture.isNotEmpty() }.distinctBy { it.picture }.let { it.take(if (it.size >= 6) 6 else 3) }.ifEmpty { distinctBy { it.shape }.take(3) }
    .map { ShownPack(it.shape, it.picture) }

@Composable
fun PickRoute(nav: NavController) {
    val app = kadai()
    val vm: PickVm = viewModel(factory = viewModelFactory { initializer { PickVm(app, createSavedStateHandle()) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.setup_not_saved)
    val listen = rememberListen { heard -> vm.search(heard.firstOrNull { h -> state.all.any { it.matches(h) } } ?: heard.first()) }
    var other by remember { mutableStateOf<Product?>(null) }
    val added = state.added
    if (added != null) {
        PickedScreen(
            added.size, state.shown, state.unpriced > 0,
            onNext = {
                // The prices come on top, so closing them leads on to how many there are.
                val prices = state.unpriced > 0
                nav.navigate(Go.count(added)) { popUpTo(Go.PICK) { inclusive = true } }
                if (prices) nav.navigate(PRICES)
            },
            onLater = { nav.popBackStack() }, onUndo = { vm.undo { toasts.failed(failed) } },
        )
    } else {
        PickScreen(
            state, app.prefs.language, onBack = { nav.popBackStack() }, onAisle = vm::open, onSearch = vm::search, onListen = listen,
            onToggle = vm::toggle, onToggleAll = vm::toggleAll, onPrices = { nav.navigate(PRICES) }, onAdd = { vm.add { toasts.failed(failed) } }, onOwned = { i -> state.owned[i]?.let { nav.navigate(Go.product(it)) } }, onOther = { other = it },
        )
        other?.let { item -> OtherBrand(item, { other = null }) { nav.navigate(Go.product(it)) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickScreen(
    state: PickState, language: String, onBack: () -> Unit, onAisle: (Aisle) -> Unit, onSearch: (String) -> Unit, onListen: () -> Unit,
    onToggle: (Int) -> Unit, onToggleAll: () -> Unit, onPrices: () -> Unit, onAdd: () -> Unit, onOwned: (Int) -> Unit = {}, onOther: (Product) -> Unit = {},
) = Page(stringResource(R.string.setup_pick_title), onBack, Modifier.fillMaxSize()) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    SearchField(state.search, onSearch, onListen)
    if (state.search.isBlank()) AisleRow(state, onAisle)
    val list = rememberLazyListState()
    LaunchedEffect(state.aisle, state.search) { list.scrollToItem(0) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(start = 12.dp, end = 12.dp, top = if (state.search.isBlank()) 0.dp else 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.search.isBlank() && (state.choosable.isNotEmpty() || state.unpriced > 0)) item(key = "all") {
            val all = state.chosen.containsAll(state.choosable)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (state.unpriced > 0) QuietButton(stringResource(R.string.setup_price_some, state.unpriced), onPrices, icon = Icons.Rounded.Sell) else Box(Modifier)
                if (state.choosable.isNotEmpty()) QuietButton(stringResource(R.string.setup_take_all, state.choosable.size), onToggleAll, icon = if (all) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked)
            }
        }
        items(state.visible.chunked(3), key = { it.first() }) { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
                for (i in row) {
                    val family = state.families[i]
                    if (family == null) PickCell(state.all[i], i in state.chosen, i in state.onShelf, language, { if (i in state.onShelf) onOwned(i) else onToggle(i) }, Modifier.weight(1f).fillMaxHeight())
                    else FamilyCell(state.all[i], family.rows.drop(1).take(2).joinToString(", ") { if (language == "ta") it.nameTa else it.nameEn } + if (family.rows.size > 3) "…" else "", family.members.count { it in state.chosen }, family.members.count { it in state.onShelf }, language, { open = i }, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        if (state.all.isNotEmpty() && state.visible.isEmpty()) item { Empty(stringResource(R.string.setup_not_in_list)) }
    }
    if (state.chosen.isNotEmpty()) Box(Modifier.background(Ink.paper).padding(horizontal = 16.dp, vertical = 10.dp)) {
        BigButton(stringResource(if (state.working) R.string.setup_putting else R.string.setup_put, state.chosen.size), onAdd, enabled = !state.working)
    }
    val family = open?.let { state.families[it] }
    if (family != null) ModalBottomSheet({ open = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper) {
        FamilySheet(state, family, language, onToggle, { open = null; onOwned(it) }, { open = null }) { open = null; onOther(it) }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, onListen: () -> Unit) = OutlinedTextField(
    text, onText, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge,
    placeholder = { Text(stringResource(R.string.search), style = MaterialTheme.typography.bodyLarge, color = Ink.soft) },
    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Ink.soft) },
    trailingIcon = {
        if (text.isEmpty()) IconButton(onListen, Modifier.size(48.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.setup_speak)) }
        else IconButton({ onText("") }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.setup_clear)) }
    },
    shape = RoundedCornerShape(14.dp), colors = fieldColors(Ink.paper), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
)

@Composable
private fun AisleRow(state: PickState, onAisle: (Aisle) -> Unit) {
    val picked = remember(state.chosen, state.all) { state.chosen.mapNotNull { state.all.getOrNull(it)?.aisle }.groupingBy { it }.eachCount() }
    val row = rememberLazyListState()
    // The group that opens by itself may be far along the row.
    LaunchedEffect(state.aisle) { if (row.layoutInfo.visibleItemsInfo.none { it.key == state.aisle }) row.scrollToItem((state.aisle.ordinal - 1).coerceAtLeast(0)) }
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 10.dp), row, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Aisle.entries, key = { it }) { aisle ->
            val name = stringResource(aisle.label)
            Choice(picked[aisle]?.let { "$name  $it" } ?: name, aisle == state.aisle, { onAisle(aisle) }, Modifier.heightIn(min = 48.dp))
        }
    }
}

/** An item sold in many brands and sizes: a tap opens them instead of choosing one. */
@Composable
private fun FamilyCell(item: StarterItem, brands: String, chosen: Int, onShelf: Int, language: String, onOpen: () -> Unit, modifier: Modifier) = Box(
    modifier.clip(RoundedCornerShape(16.dp)).background(if (chosen > 0) Ink.brandSoft else Ink.paper).clickable(role = Role.Button, onClick = onOpen).padding(8.dp),
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(88.dp), Alignment.Center) { GoodsArt(item.product(), Modifier.size(if (item.picture.isEmpty() && item.product().holder == null) 56.dp else 88.dp)) }
        Text(if (language == "ta") item.nameTa else item.nameEn, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis)
        Text(
            if (onShelf > 0) stringResource(R.string.setup_have_some, onShelf) else brands,
            style = MaterialTheme.typography.labelSmall, color = if (onShelf > 0) Ink.greenText else Ink.brand, textAlign = TextAlign.Center,
        )
    }
    if (chosen > 0) Box(Modifier.align(Alignment.TopEnd).size(26.dp).background(Ink.brand, CircleShape), Alignment.Center) { Text("$chosen", style = priceStyle(15.sp, Color.White)) }
}

/** A chosen item keeps its look: its card turns pale green and a tick lands on the photo. */
@Composable
private fun PickCell(item: StarterItem, chosen: Boolean, onShelf: Boolean, language: String, onToggle: () -> Unit, modifier: Modifier) {
    val pick by animateFloatAsState(if (chosen) 1f else 0f, tween(140), label = "pick")
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).drawBehind { drawRect(lerp(Ink.paper, Ink.brandSoft, pick)) }
            .then(if (onShelf) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier.toggleable(chosen, role = Role.Checkbox, onValueChange = { onToggle() })).padding(8.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(88.dp), Alignment.Center) {
                GoodsArt(item.product(), Modifier.size(if (item.picture.isEmpty() && item.product().holder == null) 56.dp else 88.dp))
            }
            Text(
                if (language == "ta") item.nameTa else item.nameEn, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
            )
            val under = when {
                onShelf -> stringResource(R.string.setup_have_it)
                item.size.isNotEmpty() -> item.size
                item.unit != SellUnit.PIECE -> stringResource(item.unit.label())
                else -> null
            }
            if (under != null) Text(under, style = MaterialTheme.typography.labelSmall, color = if (onShelf) Ink.greenText else Ink.soft, textAlign = TextAlign.Center)
        }
        Box(Modifier.align(Alignment.TopEnd).size(26.dp).background(Ink.paper, CircleShape), Alignment.Center) {
            if (onShelf) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), Ink.greenText)
            else {
                Box(Modifier.size(24.dp).border(1.5.dp, Ink.line, CircleShape))
                Box(Modifier.size(26.dp).graphicsLayer { scaleX = pick; scaleY = pick }.background(Ink.brand, CircleShape), Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), Color.White) }
            }
        }
    }
}

/** What was just put on the shelf: its photos settle in, and the count runs up. */
@Composable
fun PickedScreen(count: Int, packs: List<ShownPack>, askPrices: Boolean, onNext: () -> Unit, onLater: () -> Unit, onUndo: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val come = remember { Animatable(0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, tween(420, easing = LinearOutSlowInEasing)) }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.Center, Alignment.CenterHorizontally) {
        Block(Modifier.padding(top = 14.dp)) {
            for (row in packs.chunked(3)) Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                for (pack in row) Box(Modifier.weight(1f, fill = false).size(96.dp).graphicsLayer { translationY = (1 - come.value) * -24.dp.toPx(); alpha = come.value }, Alignment.Center) {
                    if (pack.photo.isEmpty()) PackSign(pack.shape, Modifier.size(64.dp)) else Photo(pack.photo, Modifier.fillMaxSize())
                }
            }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Mudhalali(Pose.THUMB, size = 88.dp)
            Text("${(count * come.value).roundToInt()}", style = priceStyle(76.sp, Ink.brand))
        }
        Text(pluralStringResource(R.plurals.setup_added, count), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        QuietButton(stringResource(R.string.setup_undo_added), onUndo)
    }
    Foot {
        Text(stringResource(if (askPrices) R.string.setup_price_why else R.string.setup_count_why), style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center)
        BigButton(stringResource(if (askPrices) R.string.setup_price_now else R.string.setup_count_now), onNext, icon = if (askPrices) Icons.Rounded.Sell else Icons.Rounded.Inventory2)
        LineButton(stringResource(R.string.setup_price_later), onLater, Modifier.fillMaxWidth())
    }
}
