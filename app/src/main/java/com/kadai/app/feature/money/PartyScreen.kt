package com.kadai.app.feature.money

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.kadai.app.R
import com.kadai.app.data.Bill
import com.kadai.app.data.EntryType
import com.kadai.app.data.Party
import com.kadai.app.data.PartyEntry
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Shop
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.MoneyLock
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.rememberListen
import java.io.File
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn

/** A bill of a supplier that still has something to pay, or whose photo is worth keeping at hand. */
data class OpenBill(val entry: PartyEntry, val leftPaise: Long, val bill: Bill?)

data class PartyState(
    val today: Long,
    val customer: Customer,
    val book: List<BookLine>,
    val dayOf: (Long) -> Long,
    val fromSales: Set<Long>,
    /** Suppliers only: newest first. */
    val bills: List<OpenBill>,
)

class PartyVm(shop: Shop, id: Long) : ViewModel() {
    val state: StateFlow<PartyState?> = combine(
        shop.todayFlow(), shop.party(id).filterNotNull(), shop.entries(id), shop.db.book().linesFromSales(id), shop.db.extra().watchBills(id),
    ) { today, party, entries, fromSales, bills ->
        val left = unpaid(entries).associate { it.entry.id to it.leftPaise }
        PartyState(
            today, customer(party, entries, today, shop::dayOf), passbook(entries), shop::dayOf, fromSales.toSet(),
            entries.filter { it.type == EntryType.BILL }.map { e -> OpenBill(e, left[e.id] ?: 0, bills.firstOrNull { it.id == e.billId }) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun PartyScreen(id: Long, nav: NavController) {
    val app = kadai()
    val context = LocalContext.current
    val state by viewModel { PartyVm(app.shop, id) }.state.collectAsStateWithLifecycle()
    var writing by rememberSaveable { mutableStateOf<Writing?>(null) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    var heard by rememberSaveable { mutableStateOf("") }
    val listen = rememberListen { heard = it.first() }
    val call = rememberCall()
    val save = rememberSaveLine()
    val write = rememberWrite()
    val toasts = LocalToasts.current
    val removed = stringResource(R.string.money_removed)

    val s = state ?: return
    val party = s.customer.party
    // The family can use the credit book, but what the shop owes stays with the owner.
    if (party.kind == PartyKind.SUPPLIER && !moneyVisible()) return MoneyLock {}
    val shopName = app.prefs.shopName
    val owed = party.balancePaise.coerceAtLeast(0).rupees()
    val reminder = if (shopName.isBlank()) stringResource(R.string.money_reminder_plain, party.name, owed) else stringResource(R.string.money_reminder, party.name, shopName, owed)
    PartyBook(
        s, onBack = { nav.navigateUp() }, onEdit = { nav.navigate(Go.editParty(party.kind.name, id)) },
        onRemind = { context.remind(party.phone, reminder) }, onCall = { call(party.phone) },
        onWrite = { heard = ""; writing = it }, onRemove = { removing = it }, onVisit = { nav.navigate(Go.salesman(id)) },
    )
    writing?.let { w ->
        Sheet({ writing = null }) {
            EntryPad(party.name, party.kind, party.balancePaise, party.limitPaise, w, details = true, heard = heard, onMic = listen) {
                writing = null
                save(id, party.name, it)
            }
        }
    }
    s.book.firstOrNull { it.entry.id == removing }?.entry?.let { e ->
        Confirm(
            stringResource(R.string.money_remove_line, e.amountPaise.rupees()), stringResource(removeWarning(e, e.id in s.fromSales)), stringResource(R.string.delete),
            onYes = { write { app.shop.deleteEntry(e.id); toasts.say(removed) } }, onClose = { removing = null },
        )
    }
}

private fun removeWarning(entry: PartyEntry, fromSale: Boolean): Int = when {
    fromSale -> R.string.money_remove_sale
    entry.type == EntryType.BILL && entry.billId != null -> R.string.money_remove_bill
    else -> R.string.money_remove_plain
}

@Composable
fun PartyBook(
    s: PartyState, onBack: () -> Unit, onEdit: () -> Unit, onRemind: () -> Unit, onCall: () -> Unit,
    onWrite: (Writing) -> Unit, onRemove: (Long) -> Unit, onVisit: () -> Unit,
) {
    val party = s.customer.party
    val isCustomer = party.kind == PartyKind.CUSTOMER
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        PartyTop(party, onBack, onEdit)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                Paper {
                    Balance(party.kind, party.balancePaise)
                    if (isCustomer && party.balancePaise > 0) StandingRemark(s.customer)
                    if (!isCustomer) s.bills.filter { it.leftPaise > 0 }.mapNotNull { it.entry.dueDay }.minOrNull()?.let { DueRemark(it, s.today) }
                    val remind = isCustomer && party.balancePaise > 0
                    if (remind || party.phone.isNotBlank()) Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
                        if (remind) LineButton(stringResource(R.string.money_remind), onRemind, Modifier.weight(1.3f), Icons.AutoMirrored.Rounded.Chat)
                        if (party.phone.isNotBlank()) LineButton(stringResource(R.string.money_call), onCall, Modifier.weight(1f), Icons.Rounded.Call)
                    }
                }
            }
            if (!isCustomer) {
                item { SupplierFacts(s, onVisit) }
                val shown = s.bills.filter { it.leftPaise > 0 || it.bill?.photoPath != null }
                if (shown.isNotEmpty()) item { Text(stringResource(R.string.money_bills), Modifier.padding(start = 26.dp, top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = Ink.soft) }
                itemsIndexed(shown, { _, it -> "bill" + it.entry.id }) { i, it ->
                    BillRow(it, s, Modifier.part(i == 0, i == shown.lastIndex)) { path -> photo = path }
                    if (i < shown.lastIndex) RowLine(62.dp)
                }
            }
            if (s.book.isEmpty()) item { Label(stringResource(R.string.money_empty_book), Modifier.fillMaxWidth().padding(26.dp)) }
            else item { BookHead(isCustomer) }
            itemsIndexed(s.book, { _, it -> it.entry.id }) { i, line ->
                Column(Modifier.animateItem()) {
                    BookRow(line, s, { onRemove(line.entry.id) }, Modifier.part(i == 0, i == s.book.lastIndex))
                    if (i < s.book.lastIndex) RowLine()
                }
            }
        }
        // What leaves the shop on the left, money for it on the right, like the columns above.
        Row(Modifier.height(IntrinsicSize.Min).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
            LineButton(stringResource(if (isCustomer) R.string.money_write_credit else R.string.money_add_bill), { onWrite(Writing.GOODS) }, Modifier.weight(1f).fillMaxHeight().heightIn(min = 60.dp))
            BigButton(stringResource(if (isCustomer) R.string.money_got_money else R.string.money_pay), { onWrite(Writing.MONEY) }, Modifier.weight(1f).fillMaxHeight())
        }
    }
    photo?.let { path ->
        Dialog({ photo = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { photo = null }, Alignment.Center) {
                AsyncImage(File(path), stringResource(R.string.money_bill_photo), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
}

/** The name may be long, so it has room above and below, and the same letter and colour as in the list. */
@Composable
private fun PartyTop(party: Party, onBack: () -> Unit, onEdit: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
    Face(party, 40.dp)
    Text(party.name, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    IconButton(onEdit, Modifier.size(48.dp)) { Icon(Icons.Rounded.Edit, stringResource(R.string.money_change_details), tint = Ink.brand) }
}

@Composable
private fun Balance(kind: PartyKind, paise: Long) {
    val customer = kind == PartyKind.CUSTOMER
    if (paise == 0L) return Row(Modifier.heightIn(min = 46.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp), Ink.greenText); Text(stringResource(R.string.money_settled), style = MaterialTheme.typography.headlineSmall)
    }
    val words = if (paise > 0) if (customer) R.string.money_to_come else R.string.money_to_pay else if (customer) R.string.money_advance_with_us else R.string.money_advance_with_them
    Label(stringResource(words))
    Amount(rolling(abs(paise)).rupees(), size = 50.sp, color = if (paise > 0) Ink.dark else Ink.greenText)
}

@Composable
private fun SupplierFacts(s: PartyState, onVisit: () -> Unit) {
    val party = s.customer.party
    val locale = LocalConfiguration.current.locales[0]
    PaperRow(Modifier.padding(top = 12.dp).part(first = true, last = true), onVisit) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.money_for_visit), style = MaterialTheme.typography.titleSmall, color = Ink.brand)
            val days = DayOfWeek.entries.filter { party.visitDays shr (it.value - 1) and 1 == 1 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
            Remark(
                when (nextVisitIn(party.visitDays, s.today)) { null -> stringResource(R.string.money_visit_unknown); 0 -> stringResource(R.string.money_comes_today); else -> stringResource(R.string.money_comes_on, days) },
                Icons.Rounded.Event, Ink.soft,
            )
            Remark(
                when {
                    party.takesReturns == null -> stringResource(R.string.money_returns_unknown)
                    !party.takesReturns -> stringResource(R.string.money_returns_no)
                    party.returnDaysBefore > 0 -> stringResource(R.string.money_returns_before, pluralStringResource(R.plurals.days, party.returnDaysBefore, party.returnDaysBefore))
                    else -> stringResource(R.string.money_returns_yes)
                },
                Icons.AutoMirrored.Rounded.AssignmentReturn, Ink.soft,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ink.brand)
    }
}

@Composable
private fun BillRow(b: OpenBill, s: PartyState, modifier: Modifier, onPhoto: (String) -> Unit) = PaperRow(modifier, onClick = b.bill?.photoPath?.let { { onPhoto(it) } }) {
    val path = b.bill?.photoPath
    if (path != null) AsyncImage(File(path), stringResource(R.string.money_bill_photo), Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
    else Icon(Icons.Rounded.ReceiptLong, null, Modifier.size(32.dp), Ink.soft)
    Column(Modifier.weight(1f)) {
        val day = b.bill?.billDay ?: s.dayOf(b.entry.at)
        Text(listOf(dayText(day, s.today), b.bill?.billNo.orEmpty()).filter { it.isNotBlank() }.joinToString("  "), style = MaterialTheme.typography.titleSmall)
        if (b.leftPaise == 0L) Remark(stringResource(R.string.money_paid), Icons.Rounded.Check, Ink.greenText)
        else {
            if (b.leftPaise < b.entry.amountPaise) Label(stringResource(R.string.money_left_of, b.entry.amountPaise.rupees()))
            b.entry.dueDay?.let { DueRemark(it, s.today) }
        }
    }
    Amount((if (b.leftPaise > 0) b.leftPaise else b.entry.amountPaise).rupees(), color = if (b.leftPaise > 0) Ink.dark else Ink.soft)
}

private val figureWidth = 94.dp

@Composable
private fun BookHead(customer: Boolean) = Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
    Text(stringResource(R.string.money_book), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
    for ((title, color) in listOf((if (customer) R.string.money_col_gave else R.string.money_col_bill) to Ink.dark, (if (customer) R.string.money_col_got else R.string.money_col_paid) to Ink.greenText)) {
        Text(stringResource(title), Modifier.width(figureWidth), style = MaterialTheme.typography.titleSmall, color = color, textAlign = TextAlign.End, maxLines = 1, softWrap = false)
    }
}

/** One line of the passbook: given on the left, got on the right, what was left owing under the day. Tapping it offers to remove it. */
@Composable
private fun BookRow(line: BookLine, s: PartyState, onRemove: () -> Unit, modifier: Modifier) = Row(
    modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(R.string.delete), onClick = onRemove).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val e = line.entry
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text(dayText(s.dayOf(e.at), s.today), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        val how = when {
            e.type == EntryType.OPENING -> stringResource(R.string.money_old_book)
            e.type == EntryType.RETURN -> stringResource(R.string.money_returned_goods)
            e.mode == PayMode.CASH -> stringResource(R.string.cash)
            e.mode == PayMode.UPI -> stringResource(R.string.upi)
            else -> ""
        }
        for (words in listOf(how, e.note)) if (words.isNotBlank()) Label(words, color = Ink.dark)
        Label(if (line.balancePaise < 0) stringResource(R.string.money_advance) + " " + (-line.balancePaise).rupees() else stringResource(R.string.money_col_balance) + " " + line.balancePaise.rupees())
    }
    val adds = e.type.sign > 0
    Figure(if (adds) e.amountPaise.rupees() else "", Ink.dark)
    Figure(if (adds) "" else e.amountPaise.rupees(), Ink.greenText)
}

/** Shrinks long amounts a little so ₹1,23,456.50 still fits its column. */
@Composable
private fun Figure(text: String, color: Color) = Text(
    text, Modifier.width(figureWidth), style = priceStyle(if (text.length > 10) 17.sp else 21.sp, color), textAlign = TextAlign.End, maxLines = 1,
)
