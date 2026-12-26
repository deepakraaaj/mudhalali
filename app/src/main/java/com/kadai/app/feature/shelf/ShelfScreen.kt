package com.kadai.app.feature.shelf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Soap
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.paging.filter
import androidx.paging.map
import com.kadai.app.R
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.Product
import com.kadai.app.data.SOON_DAYS
import com.kadai.app.data.SellUnit
import com.kadai.app.data.ShelfFilter
import com.kadai.app.data.Shop
import com.kadai.app.data.finished
import com.kadai.app.data.notCounted
import com.kadai.app.domain.rupees
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.setup.StarterItem
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Photo
import com.kadai.app.ui.Pose
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.daysLeftText
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.rememberListen
import com.kadai.app.ui.stockText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [key] differs between searches, so a new search starts at the top instead of following an old item down. */
data class ShelfItem(val key: String, val product: Product)

data class ShelfInfo(
    val today: Long, val counts: Map<ShelfFilter, Int> = emptyMap(), val offers: Map<Long, Long> = emptyMap(), val groups: List<GroupCount> = emptyList(),
    val daily: List<Daily> = emptyList(), /** Jars, boxes and strips by item. */ val jars: Map<Long, Counter> = emptyMap(),
)

/** Where the owner is standing: one group (one brand of it), or everything a filter lets through. Null is the front, with all groups. */
data class Place(val group: String? = null, val brand: String? = null, val filter: ShelfFilter = ShelfFilter.ALL)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ShelfViewModel(private val shop: Shop, starters: () -> List<StarterItem>, private val home: Place? = null) : ViewModel() {
    /** Compose state, not a flow: a text field fed through a flow can lose letters while typing Tamil. */
    var search by mutableStateOf("")
        private set
    val place = MutableStateFlow(home)
    private val today = MutableStateFlow(shop.today())

    private val jars = shop.counter().map { all -> all.associateBy { it.product.id } }
    private val toFill = jars.map { all -> all.values.filter { it.need == Need.FILL }.map { it.product.id } }.distinctUntilChanged()

    val items = combine(
        snapshotFlow { search.trim() }.debounce { if (it.isEmpty()) 0 else 200 }.distinctUntilChanged(), place, today, ::Triple,
    ).flatMapLatest { (search, place, day) ->
        if (place == null && search.isEmpty()) flowOf(PagingData.empty()) else {
            val at = place ?: Place()
            (if (at.filter == ShelfFilter.LOW) toFill else flowOf(emptyList())).flatMapLatest { fill ->
                Pager(PagingConfig(pageSize = 60, initialLoadSize = 120, prefetchDistance = 60, maxSize = 600, jumpThreshold = 240)) { shop.shelf(search, at.filter, at.group, at.brand, fill) }.flow
            }.map { page ->
                // In a group they stand on the rack instead.
                (if (at.group != null && search.isEmpty()) page.filter { it.holder == null } else page).map { ShelfItem("$at/$day/$search/${it.id}", it) }
            }
        }
    }.cachedIn(viewModelScope)

    private val always = flow { val all = starters(); emit(ALWAYS_DAILY.map { name -> all.first { it.nameEn == name } }) }.flowOn(Dispatchers.IO)
    private val daily = combine(shop.db.shelf().daily(ALWAYS_DAILY), always, ::dailyList)

    val info = today.flatMapLatest { day ->
        val products = shop.db.products()
        val counts = combine(products.count(), products.countSellFirst(day + SOON_DAYS), shop.db.shelf().countLow(), products.countFinished()) { all, soon, low, finished ->
            mapOf(ShelfFilter.ALL to all, ShelfFilter.SELL_FIRST to soon, ShelfFilter.LOW to low, ShelfFilter.FINISHED to finished)
        }
        combine(counts, shop.db.shelf().watchOffers(day), shop.db.shelf().groups(), daily, jars) { n, offers, groups, daily, jars ->
            ShelfInfo(day, n + (ShelfFilter.LOW to n.getValue(ShelfFilter.LOW) + jars.values.count { it.need == Need.FILL }), offers.associate { it.productId to it.offerPaise }, groups, daily, jars)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShelfInfo(shop.today()))

    val brands = place.map { it?.group }.distinctUntilChanged().flatMapLatest { if (it == null) flowOf(emptyList()) else shop.db.shelf().brands(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Starting to type looks through the whole shop, wherever the owner was. */
    fun type(text: String) {
        if (search.isBlank() && text.isNotBlank()) place.value = null
        if (search.isNotBlank() && text.isBlank()) place.value = home
        search = text
    }

    /** Takes the first version of what was heard that is on the shelf. */
    fun heard(versions: List<String>) {
        viewModelScope.launch { type(versions.firstOrNull { shop.find(it, 1).isNotEmpty() } ?: versions.first()) }
    }

    /** The app can stay open past midnight. */
    fun refreshDay() { today.value = shop.today() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(nav: NavController, group: String? = null) {
    val app = kadai()
    val model = viewModel { ShelfViewModel(app.shop, app::readStarter, group?.let { Place(it) }) }
    val place by model.place.collectAsStateWithLifecycle()
    val info by model.info.collectAsStateWithLifecycle()
    val brands by model.brands.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val noted = stringResource(R.string.shelf_asked_noted, model.search.trim())
    val failed = stringResource(R.string.shelf_failed)
    val allSet = stringResource(R.string.shelf_daily_done)
    val saved = stringResource(R.string.edit_saved)
    var pricing by remember { mutableStateOf<Daily?>(null) }
    LifecycleResumeEffect(model) { model.refreshDay(); onPauseOrDispose { } }
    val back = { if (model.search.isNotEmpty()) model.type("") else if (group != null) { nav.popBackStack(); Unit } else model.place.value = null }
    BackHandler(model.search.isNotEmpty() || (place != null && group == null), back)
    ShelfContent(
        model.items.collectAsLazyPagingItems(), info, app.prefs.shopName, model.search, place, brands, app.prefs.language,
        onSearch = model::type, onSpeak = rememberListen(model::heard), onPlace = { model.place.value = it }, onBack = back, open = { nav.navigate(it) },
        onAsked = {
            val text = model.search
            app.write(toasts, failed) { app.shop.addAsk(text); model.type(""); toasts.say(noted) }
        },
        onPrice = { pricing = it },
    )
    val item = pricing ?: return
    ModalBottomSheet({ pricing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper) {
        DailySheet(item, app.prefs.language) { paise ->
            // On the morning round the next old price opens by itself. Changing one again later just closes.
            val round = !item.isSet(info.today)
            pricing = if (round) info.daily.after(item, info.today) else null
            // Not "all set" while one of the usual four still has no price at all.
            val done = if (info.daily.all { it.key == item.key || it.isSet(info.today) }) allSet else saved
            val over = pricing == null
            app.write(toasts, failed) { app.shop.setDaily(item, paise); if (over) toasts.say(done) }
        }
    }
}

@Composable
fun ShelfContent(
    items: LazyPagingItems<ShelfItem>, info: ShelfInfo, shopName: String, search: String, place: Place?, brands: List<GroupCount>, language: String,
    onSearch: (String) -> Unit, onSpeak: () -> Unit, onPlace: (Place?) -> Unit, onBack: () -> Unit, open: (String) -> Unit, onAsked: () -> Unit,
    onPrice: (Daily) -> Unit = {},
) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.background(Ink.brand).padding(bottom = 14.dp)) {
        Row(Modifier.heightIn(min = 60.dp).padding(start = if (place == null) 18.dp else 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (place != null) IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = Color.White) }
            val title = when {
                place == null -> shopName.ifBlank { stringResource(R.string.app_name) }
                place.group != null -> groupName(place.group)
                else -> stringResource(place.filter.word())
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton({ open(Go.add()) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.shelf_goods), Modifier.size(30.dp), Color.White) }
            IconButton({ open(Go.SETTINGS) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Settings, stringResource(R.string.shelf_settings), Modifier.size(25.dp), Color.White) }
        }
        SearchBox(search, onSearch, onSpeak, stringResource(R.string.search), Modifier.padding(horizontal = 14.dp), Ink.paper)
    }
    if (place?.group != null && brands.size > 1) LazyRow(
        Modifier.background(Ink.paper).padding(vertical = 10.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Choice(stringResource(R.string.shelf_all), place.brand == null, { onPlace(place.copy(brand = null)) }) }
        items(brands, { it.name }) { b ->
            Choice(b.name.ifEmpty { stringResource(R.string.shelf_no_brand) }, place.brand == b.name, { onPlace(place.copy(brand = b.name)) })
        }
    }
    val loaded = items.loadState.refresh is LoadState.NotLoading
    val filter = place?.filter ?: ShelfFilter.ALL
    val rack = remember(info.jars, place, search.isBlank()) {
        if (place?.group == null || search.isNotBlank()) emptyList() else rackRows(info.jars.values.filter { it.product.category == place.group && (place.brand == null || it.product.brand == place.brand) })
    }
    when {
        place == null && search.isBlank() -> Groups(info, language, onPlace, onPrice, open)
        // The rack and the other items come together: one after the other, the page would open scrolled past the rack.
        place?.group != null && search.isBlank() && info.counts.isEmpty() -> Unit
        items.itemCount > 0 || !loaded || rack.isNotEmpty() -> Items(items, info, rack, search, place, language, open)
        search.isNotBlank() -> NotFound(search.trim(), { open(Go.add(search.trim())) }, onAsked)
        filter == ShelfFilter.SELL_FIRST -> Empty(stringResource(R.string.shelf_none_soon), pose = Pose.THUMB)
        filter == ShelfFilter.LOW -> Empty(stringResource(R.string.shelf_none_low), pose = Pose.THUMB)
        filter == ShelfFilter.FINISHED -> Empty(stringResource(R.string.shelf_none_finished), pose = Pose.THUMB)
        else -> EmptyShop(open)
    }
}

@Composable
private fun groupName(group: String): String = stringResource(Aisle.entries.firstOrNull { it.name == group }?.label ?: R.string.shelf_other_group)

/** A search field with a microphone, or a cross once something is typed. */
@Composable
fun SearchBox(text: String, onText: (String) -> Unit, onSpeak: () -> Unit, hint: String, modifier: Modifier = Modifier, color: Color = Ink.field) {
    val focus = LocalFocusManager.current
    BasicTextField(
        text, onText, modifier, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge, cursorBrush = SolidColor(Ink.brand),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    ) { field ->
        Row(Modifier.height(52.dp).background(color, RoundedCornerShape(14.dp)).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (text.isEmpty()) IconButton(onSpeak, Modifier.size(50.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.shelf_speak), Modifier.size(26.dp)) }
            else IconButton({ onText("") }, Modifier.size(50.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.shelf_clear), Modifier.size(24.dp)) }
        }
    }
}

private fun ShelfFilter.word() = when (this) {
    ShelfFilter.ALL -> R.string.shelf_all
    ShelfFilter.SELL_FIRST -> R.string.shelf_soon
    ShelfFilter.LOW -> R.string.shelf_low
    ShelfFilter.FINISHED -> R.string.shelf_finished
}

private val card = RoundedCornerShape(16.dp)

/** Squeezes a little under the finger. */
@Composable
private fun Modifier.press(label: String, onClick: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .95f else 1f, tween(110), label = "press")
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }.clip(card).background(Ink.paper)
        .clickable(touch, LocalIndication.current, role = Role.Button, onClick = onClick)
        .clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { onClick(); true } }
}

/** The front of the shop: today's prices, what needs a look, then the groups it has goods in. The rest of the ready list waits in [AddScreen]. */
@Composable
private fun Groups(info: ShelfInfo, language: String, onPlace: (Place) -> Unit, onPrice: (Daily) -> Unit, open: (String) -> Unit) = LazyVerticalGrid(
    GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    if (info.daily.isNotEmpty()) item(span = { GridItemSpan(3) }) { DailyRow(info.daily, info.today, language, onPrice) { open(Go.pick(Aisle.VEG.name)) } }
    item(span = { GridItemSpan(3) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in ShelfFilter.entries) FilterTile(f, info.counts[f], Modifier.weight(if (f == ShelfFilter.SELL_FIRST) 1.5f else 1f)) { onPlace(Place(filter = f)) }
        }
    }
    val have = info.groups.associate { it.name to it.items }
    items(Aisle.entries.filter { it.name in have }, { it.name }, contentType = { 1 }) { aisle -> GroupTile(aisle, stringResource(aisle.label), have[aisle.name]) { onPlace(Place(aisle.name)) } }
    val other = info.groups.filter { g -> Aisle.entries.none { it.name == g.name } }
    items(other, { "other ${it.name}" }, contentType = { 1 }) { g -> GroupTile(null, stringResource(R.string.shelf_other_group), g.items) { onPlace(Place(g.name)) } }
    item(span = { GridItemSpan(3) }) { LineButton(stringResource(R.string.shelf_add_goods), { open(Go.add()) }, Modifier.fillMaxWidth(), Icons.Rounded.Add) }
}

@Composable
internal fun GroupTile(aisle: Aisle?, name: String, count: Int?, onClick: () -> Unit) = Box(Modifier.press(if (count == null) name else "$name, $count", onClick)) {
    Column(Modifier.padding(8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.12f), Alignment.Center) {
            val icon = if (aisle == null) Icons.Rounded.Inventory2 else groupIcon(aisle)
            if (icon == null) Photo("group_${aisle!!.name.lowercase()}", Modifier.fillMaxSize())
            else Box(Modifier.size(72.dp).background(Ink.brandSoft, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(38.dp), Ink.brand) }
        }
        Text(name, Modifier.padding(top = 6.dp).heightIn(min = 36.dp), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    val corner = Modifier.align(Alignment.TopEnd).padding(7.dp)
    if (count == null) Icon(Icons.Rounded.Add, null, corner.size(24.dp).background(Ink.brandSoft, CircleShape).padding(3.dp), Ink.brand)
    else Text("$count", corner.background(Ink.field, RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 1.dp), style = priceStyle(14.sp, Ink.soft).copy(lineHeight = 18.sp))
}

/** For groups that have no good photo yet. Null when there is one. */
private fun groupIcon(aisle: Aisle): ImageVector? = when (aisle) {
    Aisle.MILLET -> Icons.Rounded.Grain
    Aisle.BAKERY -> Icons.Rounded.BakeryDining
    Aisle.TEA -> Icons.Rounded.Coffee
    Aisle.DRINK -> Icons.Rounded.LocalDrink
    Aisle.PICKLE -> Icons.Rounded.SoupKitchen
    Aisle.DRYFRUIT -> Icons.Rounded.Spa
    Aisle.VEG -> Icons.Rounded.Eco
    Aisle.FRUIT -> Icons.Rounded.ShoppingBasket
    Aisle.BATH -> Icons.Rounded.Soap
    Aisle.WASH -> Icons.Rounded.LocalLaundryService
    Aisle.CLEAN -> Icons.Rounded.CleaningServices
    Aisle.POOJA -> Icons.Rounded.LocalFireDepartment
    Aisle.STATIONERY -> Icons.Rounded.EditNote
    Aisle.BABY -> Icons.Rounded.ChildCare
    Aisle.HOME -> Icons.Rounded.Lightbulb
    else -> null
}

/** The count over the word, so four fit side by side in Tamil on a narrow phone. */
@Composable
private fun FilterTile(filter: ShelfFilter, count: Int?, modifier: Modifier, onClick: () -> Unit) {
    val word = stringResource(filter.word())
    val color = if (count == 0) Ink.dark else when (filter) {
        ShelfFilter.SELL_FIRST -> Ink.amberText
        ShelfFilter.FINISHED -> Ink.redText
        else -> Ink.dark
    }
    Column(modifier.press("$word, ${count ?: ""}", onClick).height(60.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(count?.let { "%,d".format(java.util.Locale.ROOT, it) } ?: "–", style = priceStyle(22.sp, color), maxLines = 1)
        Text(word, style = MaterialTheme.typography.labelSmall, color = Ink.soft, maxLines = 1)
    }
}

@Composable
private fun Items(items: LazyPagingItems<ShelfItem>, info: ShelfInfo, rack: List<RackRow>, search: String, place: Place?, language: String, open: (String) -> Unit) {
    val grid = rememberLazyGridState()
    val looking by rememberUpdatedState(Triple(search.trim(), place, rack.isEmpty()))
    LaunchedEffect(Unit) { snapshotFlow { looking }.drop(1).collect { grid.scrollToItem(0) } }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize(), grid, contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rack.size, { "rack $it" }, { GridItemSpan(3) }, { 3 }) { i -> RackShelf(rack[i], i == 0, i == rack.lastIndex, info, language) { open(Go.product(it)) } }
        items(items.itemCount, items.itemKey { it.key }, contentType = { 0 }) { i -> ItemCard(items[i]?.product, info, language, open) }
        if (place?.group != null) item(contentType = 2) { MoreCard { open(Go.pick(place.group)) } }
    }
}

private val CELL = 206.dp

@Composable
private fun MoreCard(onClick: () -> Unit) = Column(
    Modifier.press(stringResource(R.string.shelf_add_more), onClick).background(Ink.brandSoft).height(CELL).fillMaxWidth().padding(8.dp), Arrangement.Center, Alignment.CenterHorizontally,
) {
    Icon(Icons.Rounded.Add, null, Modifier.size(36.dp), Ink.brand)
    Text(stringResource(R.string.shelf_add_more), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Ink.brand, textAlign = TextAlign.Center)
}

@Composable
private fun ItemCard(product: Product?, info: ShelfInfo, language: String, open: (String) -> Unit) {
    if (product == null) { Box(Modifier.height(CELL).background(Ink.paper, card)); return }
    val name = product.names(language).first
    val price = unitPrice(product.pricePaise, info.offers[product.id])
    val jar = info.jars[product.id]
    val stock = if (product.notCounted) stringResource(R.string.voice_unknown_stock) else stringResource(R.string.shelf_have, stockText(product, jar?.fullMilli?.let { listOf(Pack(0, 0, PackKind.valueOf(product.shape.name), it)) }.orEmpty()))
    val fill = if (jar?.need == Need.FILL) stringResource(R.string.counter_fill) else null
    Box(Modifier.press(listOfNotNull(stringResource(R.string.shelf_cell, name, price.rupees(), stock), fill).joinToString(", ")) { open(Go.product(product.id)) }.height(CELL)) {
        Column(Modifier.padding(8.dp)) {
            Box(Modifier.fillMaxWidth().height(94.dp)) {
                if (jar != null) CounterArt(jar, Modifier.fillMaxSize())
                else PackArt(product, Modifier.fillMaxSize().graphicsLayer { alpha = if (product.finished) .35f else 1f })
            }
            Text(name, Modifier.padding(top = 6.dp).weight(1f), style = MaterialTheme.typography.labelSmall.copy(lineHeight = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stock, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal), color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PriceTag(price, size = 21.sp)
                val per = if (product.unit == SellUnit.PIECE) product.sizeLabel else stringResource(product.unit.label())
                Text(per, style = MaterialTheme.typography.labelSmall, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Mark(product, info.today, fill, Modifier.align(Alignment.TopStart).padding(6.dp))
    }
}

/** Only on what needs a look: days left for sell first, and a word for expired or finished. Nothing covers a healthy item. */
@Composable
internal fun Mark(product: Product, today: Long, fill: String?, modifier: Modifier) {
    val left = product.nextExpiryDay?.minus(today)
    val finished = product.finished
    val (text, ink, back) = when {
        finished -> Triple(stringResource(R.string.shelf_finished), Ink.redText, Color(0xFFFBE3E2))
        left != null && left < 0 -> Triple(stringResource(R.string.shelf_expired), Color.White, Ink.redText)
        left != null && left <= SOON_DAYS -> Triple(daysLeftText(product.nextExpiryDay, today), Ink.amberText, Color(0xFFFDEBC8))
        fill != null -> Triple(fill, Ink.amberText, Color(0xFFFDEBC8))
        else -> return
    }
    Row(modifier.background(back, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        if (!finished && left != null && left <= SOON_DAYS) Icon(if (left < 0) Icons.Rounded.Block else Icons.Rounded.Schedule, null, Modifier.size(13.dp), ink)
        Text(text, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
    }
}

@Composable
private fun NotFound(text: String, onAdd: () -> Unit, onAsked: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
) {
    Mudhalali(Pose.ILLA)
    Text(stringResource(R.string.shelf_not_found, text), Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    BigButton(stringResource(R.string.shelf_add_it), onAdd, icon = Icons.Rounded.Add)
    LineButton(stringResource(R.string.shelf_asked), onAsked, Modifier.fillMaxWidth())
}

@Composable
private fun EmptyShop(open: (String) -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    Column(Modifier.padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Mudhalali(Pose.POINT, size = 168.dp)
        Text(stringResource(R.string.shelf_empty), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        BigButton(stringResource(R.string.shelf_from_list), { open(Go.pick()) }, icon = Icons.Rounded.Checklist)
        LineButton(stringResource(R.string.shelf_from_bill), { open(Go.BILL) }, Modifier.fillMaxWidth(), Icons.Rounded.ReceiptLong)
        LineButton(stringResource(R.string.shelf_by_scan), { open(Go.SCAN) }, Modifier.fillMaxWidth(), Icons.Rounded.QrCodeScanner)
    }
}
