package com.kadai.app.feature.money

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.data.DayClose
import com.kadai.app.data.DaySummary
import com.kadai.app.data.MoneyEntry
import com.kadai.app.data.MoneyType
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Shop
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Dot
import com.kadai.app.ui.Go
import com.kadai.app.ui.Head
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.openTab
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

data class DayView(
    val today: Long, val day: Long, val summary: DaySummary, val entries: List<MoneyEntry>, val profit: Profit,
    /** The last close before [day]: where its opening cash comes from. */
    val before: DayClose?, val recount: Boolean,
)

data class ChartView(val month: Boolean, val days: List<DaySales>)

data class MoneyState(val view: DayView, val chart: ChartView, val toCollect: Long, val toPay: Long)

@OptIn(ExperimentalCoroutinesApi::class)
class MoneyVm(private val shop: Shop) : ViewModel() {
    /** Null follows today, so the screen moves on at midnight. */
    private val chosen = MutableStateFlow<Long?>(null)
    val month = MutableStateFlow(false)

    fun show(day: Long) { chosen.value = day.takeIf { it < shop.today() } }

    private val now = combine(shop.todayFlow(), chosen) { today, day -> today to (day ?: today) }

    private val view = now.flatMapLatest { (today, day) ->
        val from = shop.startOf(day)
        val to = shop.startOf(day + 1)
        combine(
            shop.day(day), shop.moneyOn(day), shop.db.book().profit(from, to), shop.db.money().watchCloseBefore(day), shop.db.book().changedAfterClose(day, to),
        ) { summary, entries, profit, before, recount -> DayView(today, day, summary, entries, profit, before, recount) }
    }

    private val chart = combine(now, month) { (today, day), month -> month to if (month) monthOf(day) else weekOf(day, today) }
        .flatMapLatest { (month, days) -> combine(shop.salesBetween(days.first, days.last), MutableStateFlow(month)) { list, m -> ChartView(m, list) } }

    val state: StateFlow<MoneyState?> = combine(view, chart, shop.totalOwed(PartyKind.CUSTOMER), shop.totalOwed(PartyKind.SUPPLIER), ::MoneyState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun MoneyScreen(nav: NavController) {
    val app = kadai()
    val vm = viewModel { MoneyVm(app.shop) }
    val state by vm.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf<MoneyType?>(null) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    val saveMoney = rememberSaveMoney()
    val write = rememberWrite()
    val toasts = LocalToasts.current
    val removed = stringResource(R.string.money_removed)

    val s = state ?: return
    MoneyDay(
        s, onDay = vm::show, onMonth = { vm.month.value = it }, onAdd = { adding = it }, onRemove = { removing = it },
        // Today is left out so that just after midnight it still means the evening before.
        onClose = { nav.navigate(if (it == s.view.today) Go.CLOSE_DAY else closeDay(it)) }, onCollect = { nav.openTab(Go.CREDIT) }, onPay = { nav.navigate(Go.SUPPLIERS) },
    )
    adding?.let { type ->
        Sheet({ adding = null }) { MoneyPad(type, dayText(s.view.day, s.view.today)) { adding = null; saveMoney(it, s.view.day) } }
    }
    s.view.entries.firstOrNull { it.id == removing }?.let { e ->
        Confirm(
            stringResource(R.string.money_remove_line, e.amountPaise.rupees()), stringResource(R.string.money_remove_money), stringResource(R.string.delete),
            onYes = { write { app.shop.deleteMoney(e.id); toasts.say(removed) { write { app.shop.addMoney(e.type, e.amountPaise, e.mode, e.category, e.note, e.at) } } } },
            onClose = { removing = null },
        )
    }
}

@Composable
fun rememberSaveMoney(): (NewMoney, day: Long) -> Unit {
    val shop = kadai().shop
    val write = rememberWrite()
    val toasts = LocalToasts.current
    val words = LocalResources.current
    return { m, day ->
        write {
            val id = shop.addMoney(m.type, m.paise, m.mode, m.category, at = shop.momentIn(day))
            toasts.say(words.getString(R.string.money_written, words.getString(m.type.title()), m.paise.rupees())) { write { shop.deleteMoney(id) } }
        }
    }
}

@Composable
fun MoneyDay(
    s: MoneyState, onDay: (Long) -> Unit, onMonth: (Boolean) -> Unit, onAdd: (MoneyType) -> Unit, onRemove: (Long) -> Unit,
    onClose: (Long) -> Unit, onCollect: () -> Unit, onPay: () -> Unit,
) = Column(Modifier.fillMaxSize()) {
    val v = s.view
    DayHead(v, onDay)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        // Only a shop that closes its days is told about a missed one.
        if (v.day == v.today && v.before != null && v.before.day < v.today - 1) PaperRow(Modifier.part(first = true, last = true), { onClose(v.today - 1) }) {
            Icon(Icons.Rounded.Warning, null, tint = Ink.amberText)
            Text(stringResource(R.string.money_yesterday_open), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ink.soft)
        }
        ClosePaper(v, onClose)
        FlowPaper(v)
        if (v.day >= v.today - 1) AddTiles(onAdd)
        Entries(v, onRemove)
        SalesChart(s.chart, v.day, v.today, onDay, onMonth)
        Column {
            LinkRow(Icons.Rounded.MenuBook, stringResource(R.string.money_to_collect), s.toCollect, Modifier.part(first = true, last = false), onCollect)
            RowLine()
            LinkRow(Icons.Rounded.LocalShipping, stringResource(R.string.money_to_pay), s.toPay, Modifier.part(first = false, last = true), onPay)
        }
        if (v.profit.known > 0) Paper {
            val loss = v.profit.paise < 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (loss) R.string.money_known_loss else R.string.money_known_profit), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Amount(abs(v.profit.paise).rupees(), size = 26.sp, color = if (loss) Ink.redText else Ink.greenText)
            }
            Label(stringResource(R.string.money_profit_from, v.profit.known, v.profit.tapped))
        }
    }
}

/** The day and its sales. An open day says that the figure is only what was written, not the day's sales. */
@Composable
private fun DayHead(v: DayView, onDay: (Long) -> Unit) = Head(
    if (v.day >= v.today - 1) dayText(v.day, v.today) + "  " + dateText(v.day, v.today) else dateText(v.day, v.today),
    actions = {
        IconButton({ onDay(v.day - 1) }, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.money_day_before), Modifier.size(34.dp)) }
        IconButton({ onDay(v.day + 1) }, Modifier.size(48.dp), enabled = v.day < v.today) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.money_day_after), Modifier.size(34.dp), Color.White.copy(alpha = if (v.day < v.today) 1f else .3f))
        }
    },
) {
    val r = v.summary.result
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 16.dp), Arrangement.spacedBy(6.dp)) {
        if (r.looksWrong) {
            Label(stringResource(R.string.money_sales), color = onHead)
            Text(stringResource(R.string.money_not_sure), style = MaterialTheme.typography.headlineMedium, color = Color.White)
            return@Column Remark(stringResource(R.string.money_something_missing), Icons.Rounded.Warning, warnOnHead)
        }
        Label(stringResource(if (r.isClosed) R.string.money_sales else if (v.day == v.today) R.string.money_sales_so_far else R.string.money_sales_written), color = onHead)
        Amount(rolling(r.total).rupees(), size = 50.sp, color = Color.White)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
            for ((label, paise) in listOf(R.string.cash to r.cashSales, R.string.upi to r.upiSales, R.string.money_on_credit to r.creditSales)) {
                Column(Modifier.weight(1f)) { Label(stringResource(label), color = onHead); Amount(paise.rupees(), size = 21.sp, color = Color.White) }
            }
        }
    }
}

/** Whether the day is counted, and the way to count it. */
@Composable
private fun ClosePaper(v: DayView, onClose: (Long) -> Unit) = Paper {
    val closed = v.summary.result.isClosed
    val canClose = v.day >= v.today - 1
    if (v.recount) Remark(stringResource(R.string.money_count_again_after), Icons.Rounded.Warning, Ink.amberText)
    if (closed) Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(24.dp), Ink.greenText)
        Text(stringResource(R.string.money_day_closed), Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall, color = Ink.greenText)
        if (canClose) LineButton(stringResource(R.string.money_correct), { onClose(v.day) }, icon = Icons.Rounded.Edit)
    } else {
        Label(stringResource(if (canClose) R.string.money_only_tapped else R.string.money_only_tapped_past))
        if (canClose) BigButton(stringResource(R.string.money_close_day), { onClose(v.day) }, icon = Icons.Rounded.PointOfSale)
    }
}

@Composable
private fun AddTiles(onAdd: (MoneyType) -> Unit) = Row(Modifier.part(first = true, last = true).fillMaxWidth().height(IntrinsicSize.Min).padding(4.dp)) {
    for ((type, icon) in listOf(MoneyType.EXPENSE to Icons.Rounded.ShoppingBag, MoneyType.OWNER_TOOK to Icons.Rounded.Home, MoneyType.OWNER_ADDED to Icons.Rounded.AddCard)) {
        Tile(icon, stringResource(type.title()), Modifier.weight(1f).fillMaxHeight()) { onAdd(type) }
    }
}

/** In against out on one scale, and what that leaves in the box. */
@Composable
private fun FlowPaper(v: DayView) = Paper {
    val r = v.summary.result
    val m = moved(v.summary.totals, r)
    val top = maxOf(m.cashIn + m.upiIn, m.cashOut + m.upiOut)
    // When the count is wrong the sales are unknown, and so is what came in.
    if (!r.looksWrong && top > 0) {
        FlowBar(Icons.Rounded.SouthWest, stringResource(R.string.money_in), m.cashIn, m.upiIn, top, Ink.greenText)
        FlowBar(Icons.Rounded.NorthEast, stringResource(R.string.money_out), m.cashOut, m.upiOut, top, Ink.soft)
        HorizontalDivider(color = Ink.line)
    }
    val counted = v.summary.count?.countedCash
    val count = counted ?: r.expectedCash
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(if (counted != null) R.string.money_box_counted else R.string.money_box_should), style = MaterialTheme.typography.titleSmall)
            val opening = v.summary.count?.openingCash
            // An open day only knows tapped sales, so the box normally holds more than this.
            Label(
                when {
                    opening != null -> stringResource(R.string.money_started_with, opening.rupees())
                    v.before == null -> stringResource(R.string.money_box_unknown)
                    count < 0 -> stringResource(R.string.money_box_low)
                    else -> stringResource(R.string.money_box_from, v.before.countedCash.rupees(), dayText(v.before.day, v.today))
                },
            )
        }
        if (counted != null || v.before != null && count >= 0) Amount(rolling(count).rupees(), size = 30.sp)
    }
}

/** Cash is the solid part of the bar, UPI the pale one. */
@Composable
private fun FlowBar(icon: ImageVector, title: String, cash: Long, upi: Long, top: Long, color: Color) = Column(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(6.dp)) {
    val pale = color.copy(alpha = .4f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), color)
        Text(title, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall)
        Amount(rolling(cash + upi).rupees(), size = 26.sp, color = if (color == Ink.greenText) color else Ink.dark)
    }
    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Ink.field)) {
        if (cash > 0) Box(Modifier.weight(cash.toFloat()).fillMaxHeight().background(color))
        if (upi > 0) Box(Modifier.weight(upi.toFloat()).fillMaxHeight().background(pale))
        if (top > cash + upi) Spacer(Modifier.weight((top - cash - upi).toFloat()))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for ((label, paise, dot) in listOf(Triple(R.string.cash, cash, color), Triple(R.string.upi, upi, pale))) if (paise > 0) {
            Row(Modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Dot(dot, 10.dp); Label(stringResource(label) + " " + paise.rupees()) }
        }
    }
}

/** Every line behind the two bars. Those written by hand can be removed. */
@Composable
private fun Entries(v: DayView, onRemove: (Long) -> Unit) {
    val t = v.summary.totals
    val r = v.summary.result
    val rows = buildList<@Composable () -> Unit> {
        if (!r.looksWrong && r.cashSales + r.upiSales > 0) add { EntryRow(Icons.Rounded.Storefront, stringResource(R.string.money_from_sales), split(r.cashSales, r.upiSales), r.cashSales + r.upiSales, true) }
        val old = t.creditReceivedCash + t.creditReceivedUpi
        if (old > 0) add { EntryRow(Icons.Rounded.MenuBook, stringResource(R.string.money_old_credit_in), split(t.creditReceivedCash, t.creditReceivedUpi), old, true) }
        for (e in v.entries.filter { it.type == MoneyType.OWNER_ADDED }) add { MoneyLine(e, onRemove) }
        val suppliers = t.supplierPaidCash + t.supplierPaidUpi
        if (suppliers > 0) add { EntryRow(Icons.Rounded.LocalShipping, stringResource(R.string.money_suppliers), split(t.supplierPaidCash, t.supplierPaidUpi), suppliers, false) }
        for (e in v.entries.filter { it.type != MoneyType.OWNER_ADDED }) add { MoneyLine(e, onRemove) }
    }
    if (rows.isNotEmpty()) Column(Modifier.part(first = true, last = true).padding(vertical = 4.dp)) {
        rows.forEachIndexed { i, row ->
            row()
            if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(start = 50.dp, end = 14.dp), color = Ink.line)
        }
    }
}

@Composable
private fun split(cash: Long, upi: Long): String =
    listOfNotNull(cash.takeIf { it > 0 }?.let { stringResource(R.string.cash) + "\u00A0" + it.rupees() }, upi.takeIf { it > 0 }?.let { stringResource(R.string.upi) + "\u00A0" + it.rupees() }).joinToString("   ")

@Composable
private fun EntryRow(icon: ImageVector, text: String, under: String, paise: Long, cameIn: Boolean, onRemove: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().then(if (onRemove != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.delete), onClick = onRemove) else Modifier)
        .heightIn(min = 60.dp).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(24.dp), Ink.soft)
    Column(Modifier.weight(1f)) { Text(text, style = MaterialTheme.typography.titleSmall); Label(under) }
    Amount((if (cameIn) "+" else "−") + paise.rupees(), color = if (cameIn) Ink.greenText else Ink.dark)
    // The same width without a cross, so the amounts stay in line.
    if (onRemove != null) Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), Ink.soft) else Spacer(Modifier.width(18.dp))
}

@Composable
private fun MoneyLine(e: MoneyEntry, onRemove: (Long) -> Unit) {
    val category = categories.firstOrNull { it.key == e.category }
    val icon = when (e.type) { MoneyType.EXPENSE -> category?.icon ?: Icons.Rounded.MoreHoriz; MoneyType.OWNER_TOOK -> Icons.Rounded.Home; MoneyType.OWNER_ADDED -> Icons.Rounded.AddCard }
    val name = stringResource(if (e.type == MoneyType.EXPENSE) category?.label ?: R.string.money_expense else e.type.title())
    val under = listOf(stringResource(if (e.mode == PayMode.UPI) R.string.upi else R.string.cash), e.note).filter { it.isNotBlank() }.joinToString("   ")
    EntryRow(icon, name, under, e.amountPaise, e.type == MoneyType.OWNER_ADDED) { onRemove(e.id) }
}

@Composable
private fun LinkRow(icon: ImageVector, text: String, paise: Long, modifier: Modifier, onClick: () -> Unit) = PaperRow(modifier, onClick) {
    Icon(icon, null, tint = Ink.soft)
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    Amount(paise.rupees())
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ink.soft)
}

private val otherBar = Color(0xFF7FACA7)

/** Solid bars are closed days. Open days are dashed outlines of what was tapped: the real sale was higher. */
@Composable
private fun SalesChart(chart: ChartView, day: Long, today: Long, onDay: (Long) -> Unit, onMonth: (Boolean) -> Unit) = Paper {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(R.string.money_sales), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Choice(pluralStringResource(R.plurals.days, 7, 7), !chart.month, { onMonth(false) })
        Choice(stringResource(R.string.money_month), chart.month, { onMonth(true) })
    }
    val good = chart.days.filter { it.result.isClosed && !it.result.looksWrong }
    val usual = usualSales(chart.days, chart.days.size)
    if (usual == null) Label(stringResource(R.string.money_no_closed)) else Row(verticalAlignment = Alignment.CenterVertically) {
        Label(pluralStringResource(R.plurals.money_closed_days, usual.days, usual.days), Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Amount(good.sumOf { it.result.total }.rupees())
            if (usual.days > 1) Label(stringResource(R.string.money_average, (usual.paise / 100 * 100).rupees()))
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val words = MaterialTheme.typography.labelSmall
    val grow = remember { Animatable(1f) }
    LaunchedEffect(chart.month, chart.days.first().day) { grow.snapTo(.6f); grow.animateTo(1f, tween(220)) }
    val latest by rememberUpdatedState(chart.days)
    val tap by rememberUpdatedState(onDay)
    val top = chart.days.maxOf { if (it.result.looksWrong) 0 else it.result.total }.coerceAtLeast(1)
    val chartName = stringResource(R.string.money_chart, good.size)
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = chartName }
            .pointerInput(Unit) { detectTapGestures { at -> latest.getOrNull((at.x / size.width * latest.size).toInt())?.let { if (it.day <= today) tap(it.day) } } },
    ) {
        val slot = size.width / chart.days.size
        val base = size.height - 24.dp.toPx()
        val width = minOf(slot * .66f, 30.dp.toPx())
        val round = CornerRadius(4.dp.toPx())
        drawLine(Ink.line, Offset(0f, base), Offset(size.width, base), 1.5.dp.toPx())
        chart.days.forEachIndexed { i, d ->
            val x = i * slot + (slot - width) / 2
            if (d.day == day) drawRect(Ink.field, Offset(i * slot, 0f), Size(slot, size.height))
            val high = d.result.total.coerceAtLeast(0).toFloat() / top * (base - 6.dp.toPx()) * grow.value
            val at = Offset(x, base - high)
            when {
                d.result.looksWrong -> measurer.measure("?", words.copy(color = Ink.amberText, fontSize = 18.sp)).let { drawText(it, topLeft = Offset(i * slot + (slot - it.size.width) / 2, base - it.size.height)) }
                d.result.total == 0L -> Unit
                d.result.isClosed -> drawRoundRect(if (d.day == day) Ink.brand else otherBar, at, Size(width, high), round)
                else -> drawRoundRect(Ink.soft, at, Size(width, high), round, Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
            }
            val date = LocalDate.ofEpochDay(d.day)
            val label = if (!chart.month) date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) else if (date.dayOfMonth == 1 || date.dayOfMonth % 5 == 0) "${date.dayOfMonth}" else null
            if (label != null) measurer.measure(label, words.copy(color = if (d.day == day) Ink.dark else Ink.soft), maxLines = 1).let {
                drawText(it, topLeft = Offset((i * slot + (slot - it.size.width) / 2).coerceIn(0f, size.width - it.size.width), size.height - it.size.height))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(12.dp).background(otherBar, RoundedCornerShape(3.dp))); Label(stringResource(R.string.money_legend_closed)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(12.dp).border(1.5.dp, Ink.soft, RoundedCornerShape(3.dp))); Label(stringResource(R.string.money_legend_open)) }
    }
}
