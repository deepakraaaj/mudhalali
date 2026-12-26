package com.kadai.app.feature.brain

import android.content.res.Resources
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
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
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.PartyKind
import com.kadai.app.domain.qty
import com.kadai.app.domain.rupees
import com.kadai.app.feature.money.closeDay
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Go
import com.kadai.app.ui.Head
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.Pose
import com.kadai.app.ui.daysLeft
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.openTab
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class Step(val title: Int, val why: Int, val icon: ImageVector) {
    ITEMS(R.string.brain_step_items, R.string.brain_step_items_why, Icons.Rounded.Inventory2),
    STOCK(R.string.brain_step_stock, R.string.brain_step_stock_why, Icons.AutoMirrored.Rounded.ReceiptLong),
    SUPPLIER(R.string.brain_step_supplier, R.string.brain_step_supplier_why, Icons.Rounded.LocalShipping),
    CREDIT(R.string.brain_step_credit, R.string.brain_step_credit_why, Icons.AutoMirrored.Rounded.MenuBook),
}

data class TodayState(
    val today: Long,
    val shopName: String,
    val cards: List<Action> = emptyList(),
    val visits: List<Visit> = emptyList(),
    val savedPaise: Long = 0,
    val asks: Int = 0,
    val festival: Coming? = null,
    val more: List<Action> = emptyList(),
    val best: List<Best> = emptyList(),
    val steps: List<Step> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayModel(private val app: KadaiApp) : ViewModel() {
    private val shop = app.shop

    // Conflated: while one look is being worked out, any number of changes lead to only one more.
    val state: StateFlow<TodayState?> = shop.db.brain().changes().conflate().map { load() }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), null)

    private suspend fun load(): TodayState {
        val look = shop.look()
        val thoughts = think(look)
        val cards = topCards(thoughts.actions, shop.dismissed().first().toSet())
        val shown = cards.map { it.key }.toSet()
        val monthStart = LocalDate.ofEpochDay(look.today).withDayOfMonth(1).toEpochDay()
        return TodayState(
            look.today, app.prefs.shopName, cards, thoughts.visits,
            shop.savedBetween(monthStart, look.today).first(), shop.asks().first().size, festivalsAhead(look.today, 3).firstOrNull { it.to > look.today },
            thoughts.actions.filter { groupKey(it) !in shown }, thoughts.best,
            listOfNotNull(
                Step.ITEMS.takeIf { look.noData }, Step.STOCK.takeIf { look.items.all { it.batches.isEmpty() } },
                Step.SUPPLIER.takeIf { look.suppliers.isEmpty() }, Step.CREDIT.takeIf { look.customers.isEmpty() },
            ),
        )
    }

    fun hide(action: Action, days: Long, onError: () -> Unit, onDone: () -> Unit) = app.write(onError) { shop.dismiss(action.key, days); onDone() }
    fun unhide(action: Action, onError: () -> Unit) = app.write(onError) { shop.dismiss(action.key, -1) }
    fun takeOff(action: Action, onError: () -> Unit, onDone: (Long) -> Unit) = app.write(onError) {
        action.batch?.let { onDone(shop.waste(it.id, it.qtyMilli)) }
    }
    fun putBack(moveId: Long, onError: () -> Unit) = app.write(onError) { shop.undoMove(moveId) }
}

/** How long "not now" keeps quiet. 0 is until tomorrow. */
private fun Kind.quietDays() = when (this) {
    Kind.EXPIRED, Kind.PAY, Kind.CLOSE -> 0L
    Kind.REORDER -> 1L
    Kind.RETURN, Kind.OFFER -> 2L
    Kind.ASK_RETURN, Kind.COLLECT, Kind.COUNT, Kind.FRONT -> 7L
    Kind.SLOW -> 30L
}

private fun Action.route(today: Long): String = when (kind) {
    Kind.EXPIRED, Kind.FRONT -> Go.product(product!!.id)
    Kind.OFFER -> Go.offer(product!!.id)
    Kind.RETURN, Kind.ASK_RETURN, Kind.REORDER -> Go.salesman(party?.id ?: 0)
    Kind.SLOW -> if (sure) Go.offer(product!!.id) else Go.count()
    Kind.COLLECT, Kind.PAY -> Go.party(party!!.id)
    Kind.CLOSE -> closeDay(today - 1)
    Kind.COUNT -> Go.count()
}

@Composable
fun TodayScreen(nav: NavController) {
    val app = kadai()
    val model = viewModel { TodayModel(app) }
    val state by model.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val words = LocalResources.current
    val fail = { toasts.failed(words.getString(R.string.brain_error)) }
    Today(
        state ?: return, moneyVisible(),
        onDo = { a ->
            when (a.kind) {
                Kind.EXPIRED -> model.takeOff(a, fail) { move -> toasts.say(words.getString(R.string.brain_took_off)) { model.putBack(move, fail) } }
                Kind.FRONT -> model.hide(a, 14, fail) { toasts.say(words.getString(R.string.brain_noted)) { model.unhide(a, fail) } }
                else -> nav.navigate(a.route(app.shop.today()))
            }
        },
        onNotNow = { a -> model.hide(a, a.kind.quietDays(), fail) { toasts.say(words.getString(R.string.brain_hidden)) { model.unhide(a, fail) } } },
        onStep = {
            when (it) {
                Step.ITEMS -> nav.navigate(Go.pick())
                Step.STOCK -> nav.navigate(Go.BILL)
                Step.SUPPLIER -> nav.navigate(Go.editParty(PartyKind.SUPPLIER.name))
                Step.CREDIT -> nav.openTab(Go.CREDIT)
            }
        },
        go = { nav.navigate(it) },
    )
}

@Composable
fun Today(
    state: TodayState, showMoney: Boolean, onDo: (Action) -> Unit = {}, onNotNow: (Action) -> Unit = {}, onStep: (Step) -> Unit = {},
    go: (String) -> Unit = {}, openGroup: Int? = null,
) = Column(Modifier.fillMaxSize()) {
    var open by rememberSaveable { mutableStateOf(openGroup) }
    val groups = remember(state.more) { moreGroups(state.more) }
    val best = state.best.takeIf { showMoney }.orEmpty()
    val calm = state.cards.isEmpty() && state.steps.isEmpty()
    TodayHead(state, calm, showMoney) { go(Go.VOICE) }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)) {
        if (state.cards.isEmpty() && state.steps.isNotEmpty()) item { Steps(state.steps, onStep) }
        items(state.cards, { it.key }) { a ->
            ActionCard(a, state.today, showMoney, a === state.cards.first(), { onDo(a) }, { onNotNow(a) }, Modifier.animateItem())
        }
        if (state.visits.isNotEmpty()) {
            item { Heading(stringResource(R.string.brain_who_comes)) }
            itemsIndexed(state.visits, { _, v -> "visit${v.party.id}" }) { i, v ->
                if (i > 0) RowLine()
                VisitRow(v, Modifier.slab(i == 0, i == state.visits.lastIndex)) { go(Go.salesman(v.party.id)) }
            }
        }
        val saved = state.savedPaise > 0 && showMoney && !calm
        val asks = state.asks > 0
        if (saved || asks || state.festival != null) item {
            Column(Modifier.padding(top = if (calm) 0.dp else 12.dp).slab()) {
                if (saved) PaperRow {
                    Text(stringResource(R.string.brain_saved), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(state.savedPaise.rupees(), style = priceStyle(26.sp, Ink.greenText))
                }
                if (asks) {
                    if (saved) Line()
                    PaperRow(onClick = { go(Go.ASKS) }) {
                        Text(stringResource(R.string.brain_asks), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(state.asks.toString(), style = priceStyle(26.sp))
                        Next()
                    }
                }
                state.festival?.let {
                    if (saved || asks) Line()
                    FestivalRow(it, state.today, showGoods = calm) { go(Go.FESTIVALS) }
                }
            }
        }
        if (groups.isNotEmpty() || best.isNotEmpty()) item { Heading(stringResource(R.string.brain_more)) }
        groups.forEachIndexed { g, (title, list) ->
            val lastGroup = g == groups.lastIndex && best.isEmpty()
            item(title) {
                Column(Modifier.animateItem()) {
                    if (g > 0) RowLine()
                    GroupHead(title, list.size, open == title, Modifier.slab(g == 0, lastGroup && open != title)) { open = if (open == title) null else title }
                }
            }
            // Each row is its own item: a group can hold thousands.
            if (open == title) itemsIndexed(list, { _, a -> "more:${a.key}" }) { i, a ->
                Box(Modifier.animateItem()) { SmallAction(a, state.today, showMoney, Modifier.slab(false, lastGroup && i == list.lastIndex)) { go(a.route(state.today)) } }
            }
        }
        if (best.isNotEmpty()) item("best") {
            val title = R.string.brain_g_best
            if (groups.isNotEmpty()) RowLine()
            Column(Modifier.slab(groups.isEmpty()).animateContentSize(tween(220))) {
                GroupHead(title, best.size, open == title) { open = if (open == title) null else title }
                if (open == title) for (b in best) PaperRow(onClick = { go(Go.product(b.product.id)) }) {
                    PackArt(b.product, Modifier.size(52.dp))
                    Column(Modifier.weight(1f)) {
                        Text(b.product.title(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.brain_best_line, (b.per100Paise / 100 * 100).rupees()), style = MaterialTheme.typography.bodySmall, color = Ink.greenText)
                    }
                }
            }
        }
    }
}

/** The day, and how much there is to do. On a calm day it says so, with what was saved this month. */
@Composable
private fun TodayHead(state: TodayState, calm: Boolean, showMoney: Boolean, onSpeak: () -> Unit) = Head(
    dateWords(state.today, appLocale, "EEEE, d MMMM"),
    actions = { IconButton(onSpeak, Modifier.size(52.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.brain_speak), Modifier.size(28.dp), Color.White) } },
) {
    Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp), Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val words = MaterialTheme.typography.headlineSmall
            if (calm) {
                Mudhalali(Pose.MEESAI, size = 84.dp)
                Text(stringResource(R.string.brain_calm), Modifier.weight(1f), style = words, color = Color.White)
            } else if (state.cards.isEmpty()) { Mudhalali(Pose.VANAKKAM, size = 84.dp); Column {
                Text(stringResource(R.string.brain_hello), style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(stringResource(R.string.brain_start), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            } } else {
                Text(state.cards.size.toString(), style = priceStyle(56.sp, Color.White))
                Text(stringResource(R.string.brain_jobs), Modifier.weight(1f), style = words, color = Color.White)
            }
        }
        if (calm && state.savedPaise > 0 && showMoney) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(state.savedPaise.rupees(), style = priceStyle(44.sp, Color.White))
            Text(stringResource(R.string.brain_saved), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Color.White)
        }
    }
}

/** Photo, what is wrong, the money, one button. The first card is the largest. */
@Composable
private fun ActionCard(a: Action, today: Long, showMoney: Boolean, main: Boolean, onDo: () -> Unit, onNotNow: () -> Unit, modifier: Modifier) = Column(
    modifier.padding(bottom = 10.dp).slab().fillMaxWidth().background(Ink.paper).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (main) 4.dp else 12.dp),
) {
    val (problem, advice) = LocalResources.current.sentence(a, today, appLocale.language)
    // Money to come is green, but waiting this long for it is not.
    val color = if (a.kind == Kind.COLLECT) Ink.amberText else a.color()
    val type = MaterialTheme.typography
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            a.product == null -> RoundSign(a.icon(), if (main) 84.dp else 60.dp)
            a.product.hasPhoto -> PackArt(a.product, Modifier.size(if (main) 112.dp else 76.dp))
            else -> PackArt(a.product, Modifier.size(if (main) 84.dp else 60.dp))
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(a.title(), style = if (main) type.titleLarge else type.titleMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(a.sign(), null, Modifier.padding(top = 2.dp).size(20.dp), color)
                Text(problem, style = type.titleSmall, color = color)
            }
            if (advice != null) Text(advice, style = type.bodyMedium, color = Ink.soft)
            if (!main) AtStake(a, showMoney, false)
        }
    }
    if (main) AtStake(a, showMoney, true)
    if (main) {
        BigButton(stringResource(a.button()), onDo, Modifier.padding(top = 16.dp))
        NotNow(onNotNow, Modifier.fillMaxWidth())
    } else Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        NotNow(onNotNow, Modifier.weight(.5f))
        LineButton(stringResource(a.button()), onDo, Modifier.weight(1.5f))
    }
}

@Composable
private fun NotNow(onClick: () -> Unit, modifier: Modifier) = Box(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
    Text(stringResource(R.string.brain_not_now), style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center)
}

/** "about ₹870 may go to waste", the number large. */
@Composable
private fun AtStake(a: Action, showMoney: Boolean, large: Boolean) {
    if (a.amountPaise == null || a.amountPaise <= 0 || (a.secret && !showMoney)) return
    val how = if (a.atLeast) R.string.brain_at_least else if (a.estimate) R.string.brain_about else null
    val small = if (large) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium
    FlowRow(Modifier.padding(top = if (large) 12.dp else 2.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (how != null) Text(stringResource(how, "").trim(), style = small, color = Ink.soft)
        Text(a.amountPaise.wholeRupees(a.estimate), style = priceStyle(if (large) 50.sp else 28.sp, a.color()))
        Text(stringResource(a.meaning()), style = small, color = Ink.soft)
    }
}

@Composable
private fun SmallAction(a: Action, today: Long, showMoney: Boolean, modifier: Modifier, onClick: () -> Unit) = PaperRow(modifier, onClick) {
    if (a.product != null) PackArt(a.product, Modifier.size(52.dp)) else RoundSign(a.icon(), 52.dp)
    Column(Modifier.weight(1f)) {
        Text(a.title(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(LocalResources.current.sentence(a, today, appLocale.language).first, style = MaterialTheme.typography.bodySmall, color = Ink.soft)
    }
    if (a.amountPaise != null && a.amountPaise > 0 && (showMoney || !a.secret)) Column(horizontalAlignment = Alignment.End) {
        if (a.estimate) Text(stringResource(R.string.brain_about, "").trim(), style = MaterialTheme.typography.labelSmall, color = Ink.soft)
        Text(a.amountPaise.wholeRupees(a.estimate), style = priceStyle(20.sp, a.color()))
    }
}

@Composable
private fun GroupHead(title: Int, count: Int, open: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(220), label = "open")
    PaperRow(modifier, onToggle) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(count.toString(), style = priceStyle(22.sp, Ink.soft))
        Icon(Icons.Rounded.ExpandMore, null, Modifier.size(26.dp).graphicsLayer { rotationZ = turn }, Ink.soft)
    }
}

@Composable
private fun VisitRow(v: Visit, modifier: Modifier, onClick: () -> Unit) {
    val words = LocalResources.current
    val todo = listOfNotNull(
        v.toBuy.takeIf { it > 0 }?.let { words.getQuantityString(R.plurals.brain_n_buy, it, it) },
        v.toReturn.takeIf { it > 0 }?.let { words.getQuantityString(R.plurals.brain_n_return, it, it) },
    )
    PaperRow(modifier, onClick) {
        RoundSign(Icons.Rounded.LocalShipping, 48.dp)
        Column(Modifier.weight(1f)) {
            Text(v.party.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            for (t in todo.ifEmpty { listOf(stringResource(R.string.brain_nothing_due)) }) Text(t, style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        }
        Next()
    }
}

@Composable
private fun Next() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ink.soft)

@Composable
private fun FestivalRow(f: Coming, today: Long, showGoods: Boolean, onClick: () -> Unit) = Column(Modifier.background(Ink.paper).clickable(role = Role.Button, onClick = onClick)) {
    PaperRow {
        CalendarLeaf(f)
        Column(Modifier.weight(1f)) {
            Text(stringResource(f.festival.title), style = MaterialTheme.typography.titleMedium)
            if (today >= f.startDay) Text(stringResource(R.string.brain_fest_now), style = MaterialTheme.typography.bodyMedium, color = Ink.amberText)
            else Text(festivalDate(f), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
        }
        Next()
    }
    if (showGoods) Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp)) { Goods(f.festival) }
}

/** The first step is the one to do now. */
@Composable
private fun Steps(steps: List<Step>, onStep: (Step) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val now = steps.first()
    Column(Modifier.slab().fillMaxWidth().background(Ink.paper).padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundSign(now.icon, 72.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(now.title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(now.why), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
            }
        }
        BigButton(stringResource(R.string.brain_begin), { onStep(now) })
    }
    if (steps.size > 1) Column(Modifier.slab()) {
        for ((i, step) in steps.drop(1).withIndex()) {
            if (i > 0) Line()
            PaperRow(onClick = { onStep(step) }) {
                RoundSign(step.icon, 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(step.title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(step.why), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
                }
            }
        }
    }
}

@Composable
internal fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.line))

// ---- Words ----

private fun moreGroups(actions: List<Action>): List<Pair<Int, List<Action>>> = listOf(
    R.string.brain_g_expired to setOf(Kind.EXPIRED), R.string.brain_g_return to setOf(Kind.RETURN, Kind.ASK_RETURN),
    R.string.brain_g_sell to setOf(Kind.FRONT, Kind.OFFER), R.string.brain_g_buy to setOf(Kind.REORDER),
    R.string.brain_g_collect to setOf(Kind.COLLECT), R.string.brain_g_pay to setOf(Kind.PAY), R.string.brain_g_close to setOf(Kind.CLOSE),
    R.string.brain_g_slow to setOf(Kind.SLOW), R.string.brain_g_count to setOf(Kind.COUNT),
).map { (title, kinds) -> title to actions.filter { it.kind in kinds } }.filter { it.second.isNotEmpty() }

@Composable
private fun Action.title(): String = when {
    kind == Kind.CLOSE -> stringResource(R.string.brain_close_title)
    count > 1 && kind == Kind.COUNT -> stringResource(R.string.brain_count_title)
    count > 1 -> party?.name ?: stringResource(R.string.brain_no_supplier)
    product != null -> product.title()
    else -> party?.name.orEmpty()
}

/** What is wrong, and what to do about it when the button does not already say so. */
private fun Resources.sentence(a: Action, today: Long, language: String): Pair<String, String?> {
    val days = (a.days ?: 0).toInt()
    val left = a.batch?.expiryDay?.let { if (it == today) getString(R.string.brain_last_day) else getString(R.string.brain_left, daysLeft(it, today)) }.orEmpty()
    fun amount(milli: Long) = a.product?.let { stock(milli, it.unit) } ?: milli.qty()
    fun many(id: Int, n: Int) = getQuantityString(id, n, n)
    return when (a.kind) {
        Kind.EXPIRED -> getString(R.string.brain_say_expired, amount(a.qtyMilli)) to null
        Kind.RETURN -> if (a.count > 1) many(R.plurals.brain_n_return, a.count) to null else left to getString(R.string.brain_say_return, a.party?.name.orEmpty())
        Kind.ASK_RETURN -> if (a.count > 1) getString(R.string.brain_say_ask) to null else left to getString(R.string.brain_say_ask)
        Kind.FRONT -> left to getString(R.string.brain_say_front)
        Kind.OFFER -> left to if (a.sure) getString(R.string.brain_say_offer, amount(a.qtyMilli)) else getString(R.string.brain_say_offer_soon)
        Kind.REORDER -> when {
            a.count > 1 -> many(R.plurals.brain_n_buy, a.count) to getString(R.string.brain_comes_today).takeIf { a.party != null && comesOn(today, a.party.visitDays) }
            a.qtyMilli <= 0 -> getString(R.string.brain_finished) to null
            else -> getString(R.string.brain_say_low, amount(a.qtyMilli)) to null
        }
        Kind.SLOW -> if (a.sure) many(R.plurals.brain_n_slow, days) to getString(R.string.brain_slow_stop) else many(R.plurals.brain_n_slow_unsure, days) to getString(R.string.brain_slow_count)
        Kind.COLLECT -> many(R.plurals.brain_n_credit, days) to null
        Kind.PAY -> (if (days == 0) getString(R.string.brain_bill_today) else many(if (days < 0) R.plurals.brain_n_bill_late else R.plurals.brain_n_bill, kotlin.math.abs(days))) to null
        Kind.CLOSE -> getString(R.string.brain_say_close) to null
        Kind.COUNT -> many(R.plurals.brain_n_count, a.count) to null
    }
}

/** Estimates never show paise: that would look exact. */
internal fun Long.wholeRupees(estimate: Boolean = true) = if (estimate) ((this + 50) / 100 * 100).rupees() else rupees()

private fun Action.color() = when (kind) {
    Kind.EXPIRED -> Ink.redText
    Kind.RETURN, Kind.ASK_RETURN, Kind.FRONT, Kind.OFFER -> Ink.amberText
    Kind.PAY -> if ((days ?: 0) < 0) Ink.redText else Ink.amberText
    Kind.COLLECT -> Ink.greenText
    else -> Ink.dark
}

/** Stands beside the problem, so the colour is never the only sign. */
private fun Action.sign() = when (kind) {
    Kind.EXPIRED -> Icons.Rounded.Block
    Kind.REORDER -> Icons.Rounded.ShoppingCart
    Kind.SLOW -> Icons.Rounded.HourglassEmpty
    Kind.CLOSE, Kind.COUNT -> Icons.Rounded.EditNote
    else -> Icons.Rounded.Schedule
}

private fun Action.icon() = when (kind) {
    Kind.CLOSE -> Icons.Rounded.PointOfSale
    Kind.COLLECT -> Icons.Rounded.Person
    Kind.PAY -> Icons.AutoMirrored.Rounded.ReceiptLong
    else -> Icons.Rounded.LocalShipping
}

private fun Action.meaning() = when (kind) {
    Kind.EXPIRED -> R.string.brain_lost
    Kind.REORDER -> R.string.brain_missed
    Kind.SLOW -> R.string.brain_stuck
    Kind.COLLECT -> R.string.brain_to_come
    Kind.PAY -> R.string.brain_to_give
    else -> R.string.brain_risk
}

private fun Action.button() = when (kind) {
    Kind.EXPIRED -> R.string.brain_do_expired
    Kind.RETURN, Kind.REORDER -> R.string.brain_do_list
    Kind.ASK_RETURN -> R.string.brain_do_ask
    Kind.FRONT -> R.string.brain_do_front
    Kind.OFFER -> R.string.brain_do_offer
    Kind.SLOW -> if (sure) R.string.brain_do_offer else R.string.brain_do_count
    Kind.COLLECT, Kind.PAY -> R.string.brain_do_book
    Kind.CLOSE -> R.string.brain_do_close
    Kind.COUNT -> R.string.brain_do_count
}
