package com.kadai.app.feature.money

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.Shop
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Head
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import com.kadai.app.ui.Pose
import com.kadai.app.ui.rememberListen
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class CreditState(val people: List<Customer>, val totalPaise: Long, val latePaise: Long)

class CreditVm(shop: Shop) : ViewModel() {
    val search = MutableStateFlow("")

    private val everyone = combine(
        shop.todayFlow(), shop.people(PartyKind.CUSTOMER), shop.db.book().openEntries(PartyKind.CUSTOMER),
    ) { today, people, entries ->
        val lines = entries.groupBy { it.partyId }
        people.map { customer(it, lines[it.id].orEmpty(), today, shop::dayOf) }.sortedWith(worstFirst)
    }.flowOn(Dispatchers.Default)

    /** Null until read. */
    val state: StateFlow<CreditState?> = combine(everyone, shop.totalOwed(PartyKind.CUSTOMER)) { all, total ->
        CreditState(all, total, all.sumOf { it.latePaise })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun CreditScreen(nav: NavController) {
    val app = kadai()
    val vm = viewModel { CreditVm(app.shop) }
    val state by vm.state.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    var writingFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val listen = rememberListen { heard -> vm.search.value = bestHeard(heard, state?.people.orEmpty().map { it.party.name }) }
    val save = rememberSaveLine()

    val s = state ?: return
    CreditList(
        s, search, { vm.search.value = it }, listen, onOpen = { nav.navigate(Go.party(it)) }, onWrite = { writingFor = it },
        onNew = { nav.navigate(newParty(PartyKind.CUSTOMER, it)) }, onSuppliers = { nav.navigate(Go.SUPPLIERS) },
    )
    s.people.firstOrNull { it.party.id == writingFor }?.party?.let { p ->
        Sheet({ writingFor = null }) {
            EntryPad(p.name, p.kind, p.balancePaise, p.limitPaise, Writing.BOTH, details = false) { line ->
                writingFor = null
                save(p.id, p.name, line)
            }
        }
    }
}

/** Writes a line into a book, says what was written, and offers to take it back. */
@Composable
fun rememberSaveLine(): (partyId: Long, name: String, line: NewLine) -> Unit {
    val shop = kadai().shop
    val write = rememberWrite()
    val toasts = LocalToasts.current
    val words = LocalResources.current
    return { partyId, name, line ->
        write {
            val today = shop.today()
            val day = if (line.yesterday) today - 1 else today
            val id = shop.addEntry(partyId, line.type, line.paise, line.mode, line.note, line.dueInDays?.let { day + it }, shop.momentIn(day))
            toasts.say(words.getString(R.string.money_written, name, line.paise.rupees())) { write { shop.deleteEntry(id) } }
        }
    }
}

@Composable
fun CreditList(
    state: CreditState, search: String, onSearch: (String) -> Unit, onMic: () -> Unit,
    onOpen: (Long) -> Unit, onWrite: (Long) -> Unit, onNew: (String) -> Unit, onSuppliers: () -> Unit,
) = Column(Modifier.fillMaxSize()) {
    Head(stringResource(R.string.money_credit_book), actions = { SuppliersLink(onSuppliers) }) {
        if (state.people.isEmpty()) return@Head
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
            // While searching, the keyboard needs this room for the names.
            AnimatedVisibility(search.isBlank()) {
                Column(Modifier.padding(start = 4.dp, bottom = 14.dp), Arrangement.spacedBy(6.dp)) {
                    Label(stringResource(R.string.money_to_come), color = Ink.soft)
                    Amount(rolling(state.totalPaise).rupees(), size = 50.sp, color = Ink.dark)
                    if (state.latePaise > 0) Remark(stringResource(R.string.money_late_total, state.latePaise.rupees(), LATE_DAYS.toInt()), Icons.Rounded.Warning, Ink.amberText)
                }
            }
            SearchField(search, onSearch, onMic, R.string.money_find_person)
        }
    }
    if (state.people.isEmpty()) {
        Empty(stringResource(R.string.money_no_customers), pose = Pose.WRITE)
        return@Column BigButton(stringResource(R.string.money_new_customer), { onNew("") }, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Icons.Rounded.PersonAdd)
    }
    val shown = state.people.filter { matches(it.party, search) }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp)) {
        if (search.isBlank()) item { AddRow(R.string.money_new_customer, last = false) { onNew("") } }
        itemsIndexed(shown, { _, it -> it.party.id }) { i, person ->
            Column(Modifier.animateItem()) {
                PartyRow(person.party, search.isNotBlank() && i == 0, i == shown.lastIndex, { onOpen(person.party.id) }, { onWrite(person.party.id) }) { StandingRemark(person) }
                if (i < shown.lastIndex) RowLine(70.dp)
            }
        }
        if (shown.isEmpty()) item {
            Empty(stringResource(R.string.money_nobody_called, search.trim()), action = stringResource(R.string.money_add_named, search.trim()), onAction = { onNew(search.trim()) })
        }
    }
}

@Composable
private fun SuppliersLink(onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Rounded.LocalShipping, null, Modifier.size(24.dp), Ink.brand)
    Text(stringResource(R.string.money_suppliers), style = MaterialTheme.typography.titleSmall, color = Ink.brand)
}

/** The first row of a list of people: someone new. */
@Composable
private fun AddRow(@StringRes text: Int, last: Boolean, onClick: () -> Unit) = Column {
    Row(
        Modifier.part(first = true, last).fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(Ink.brand, CircleShape), Alignment.Center) { Icon(Icons.Rounded.PersonAdd, null, Modifier.size(24.dp), Color.White) }
        Text(stringResource(text), style = MaterialTheme.typography.titleMedium, color = Ink.brand)
    }
    if (!last) RowLine(70.dp)
}

/** A person or supplier in a list: who, how much, and [standing] says how it stands. */
@Composable
private fun PartyRow(party: Party, first: Boolean, last: Boolean, onOpen: () -> Unit, onWrite: (() -> Unit)? = null, standing: @Composable () -> Unit) = Row(
    Modifier.part(first, last).fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 72.dp).padding(start = 14.dp, end = if (onWrite != null) 2.dp else 16.dp, top = 10.dp, bottom = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val balance = party.balancePaise
    Face(party)
    Column(Modifier.weight(1f).padding(start = 12.dp, end = 6.dp), Arrangement.spacedBy(2.dp)) {
        Text(party.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        standing()
    }
    val figure = abs(balance).rupees()
    // A lakh is long enough to stand out, and leaves the name some room.
    Amount(figure, size = if (figure.length > 8) 21.sp else 25.sp, color = if (balance > 0) Ink.dark else if (balance < 0) Ink.greenText else Ink.soft)
    if (onWrite != null) IconButton(onWrite, Modifier.size(48.dp)) { Icon(Icons.Rounded.Edit, stringResource(R.string.money_write), Modifier.size(22.dp), Ink.brand) }
}

@Composable
fun StandingRemark(person: Customer) {
    val balance = person.party.balancePaise
    if (balance < 0) return Remark(stringResource(R.string.money_advance), Icons.Rounded.Check, Ink.greenText)
    if (balance == 0L) return Remark(stringResource(R.string.money_settled), Icons.Rounded.Check, Ink.soft)
    val days = (person.days ?: 0).toInt()
    val age = when {
        days == 0 && person.atLeast -> stringResource(R.string.money_old_book)
        days == 0 -> stringResource(R.string.today)
        person.atLeast -> pluralStringResource(R.plurals.money_over_days, days, days)
        else -> pluralStringResource(R.plurals.days, days, days)
    }
    val text = if (person.overLimit) stringResource(R.string.money_over_limit) + "\n" + age else age
    when (person.standing) {
        Standing.LATE -> Remark(text, Icons.Rounded.Warning, Ink.redText)
        Standing.SLOW -> Remark(text, Icons.Rounded.Schedule, Ink.amberText)
        else -> Remark(text, Icons.Rounded.Schedule, Ink.soft)
    }
}

// ---- Suppliers ----

data class SuppliersState(val today: Long, val suppliers: List<Supplier>, val totalPaise: Long)

class SuppliersVm(shop: Shop) : ViewModel() {
    val state: StateFlow<SuppliersState?> = combine(
        shop.todayFlow(), shop.people(PartyKind.SUPPLIER), shop.db.book().openEntries(PartyKind.SUPPLIER), shop.totalOwed(PartyKind.SUPPLIER),
    ) { today, people, entries, total ->
        val lines = entries.groupBy { it.partyId }
        val all = people.map { supplier(it, lines[it.id].orEmpty(), today) }
        SuppliersState(today, all.sortedWith(compareBy<Supplier> { it.visitIn != 0 }.thenBy { it.dueDay ?: Long.MAX_VALUE }.thenByDescending { it.party.balancePaise }), total)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun SuppliersScreen(nav: NavController) {
    val app = kadai()
    val state by viewModel { SuppliersVm(app.shop) }.state.collectAsStateWithLifecycle()
    SupplierList(state ?: return, { nav.navigateUp() }, { nav.navigate(Go.party(it)) }, { nav.navigate(newParty(PartyKind.SUPPLIER, "")) })
}

@Composable
fun SupplierList(state: SuppliersState, onBack: () -> Unit, onOpen: (Long) -> Unit, onNew: () -> Unit) = Page(stringResource(R.string.money_suppliers), onBack) {
    val (comingToday, others) = state.suppliers.partition { it.visitIn == 0 }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (state.suppliers.isEmpty()) item { Empty(stringResource(R.string.money_no_suppliers)) } else item {
            Paper(Modifier.padding(bottom = 12.dp)) {
                Label(stringResource(R.string.money_to_pay))
                Amount(rolling(state.totalPaise).rupees(), size = 50.sp)
                state.suppliers.sumOf { it.latePaise }.let { if (it > 0) Remark(stringResource(R.string.money_past_due_total, it.rupees()), Icons.Rounded.Warning, Ink.redText) }
            }
        }
        for ((title, list) in listOf(R.string.money_comes_today to comingToday, R.string.money_others to others)) if (list.isNotEmpty()) {
            if (comingToday.isNotEmpty()) item { Text(stringResource(title), Modifier.padding(start = 26.dp, top = 6.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = Ink.soft) }
            itemsIndexed(list, { _, it -> it.party.id }) { i, it ->
                PartyRow(it.party, i == 0, i == list.lastIndex, { onOpen(it.party.id) }) { SupplierStanding(it, state.today) }
                if (i < list.lastIndex) RowLine(70.dp)
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
        item { AddRow(R.string.money_new_supplier, last = true, onNew) }
    }
}

@Composable
private fun SupplierStanding(s: Supplier, today: Long) = when {
    s.party.balancePaise < 0 -> Remark(stringResource(R.string.money_advance), Icons.Rounded.Check, Ink.greenText)
    s.party.balancePaise == 0L -> Remark(stringResource(R.string.money_settled), Icons.Rounded.Check, Ink.soft)
    s.dueDay != null -> DueRemark(s.dueDay, today)
    else -> Unit
}

@Composable
fun DueRemark(dueDay: Long, today: Long) = when {
    dueDay < today -> (today - dueDay).toInt().let { Remark(stringResource(R.string.money_past_due, pluralStringResource(R.plurals.days, it, it)), Icons.Rounded.Warning, Ink.redText) }
    dueDay - today <= 3 -> Remark(stringResource(R.string.money_pay_by, dayText(dueDay, today)), Icons.Rounded.Schedule, Ink.amberText)
    else -> Remark(stringResource(R.string.money_pay_by, dayText(dueDay, today)), Icons.Rounded.Schedule, Ink.soft)
}
