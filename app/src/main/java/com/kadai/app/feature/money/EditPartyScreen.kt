package com.kadai.app.feature.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.data.EntryType
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.Shop
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import com.kadai.app.ui.rememberListen
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/** What is on the page. Amounts stay as text until saved. */
class PartyForm(name: String = "", phone: String = "", limit: String = "", opening: String = "", visitDays: Int = 0, takesReturns: Boolean? = null, returnDays: Int = 0) {
    var name by mutableStateOf(name)
    var phone by mutableStateOf(phone)
    var limit by mutableStateOf(limit)
    var opening by mutableStateOf(opening)
    var visitDays by mutableStateOf(visitDays)
    var takesReturns by mutableStateOf(takesReturns)
    var returnDays by mutableStateOf(returnDays)

    /** Amounts may be left empty but not half typed. */
    val ready get() = name.isNotBlank() && listOf(limit, opening).all { it.isBlank() || parseRupees(it) != null }
    val openingPaise get() = parseRupees(opening) ?: 0

    fun over(party: Party) = party.copy(
        name = name, phone = phone.trim(), limitPaise = parseRupees(limit)?.takeIf { it > 0 },
        visitDays = visitDays, takesReturns = takesReturns, returnDaysBefore = if (takesReturns == true) returnDays else 0,
    )

    companion object {
        fun of(p: Party) = PartyForm(p.name, p.phone, p.limitPaise?.let { it.rupees().drop(1) }.orEmpty(), "", p.visitDays, p.takesReturns, p.returnDaysBefore)
        val saver = listSaver<PartyForm, Any?>(
            { listOf(it.name, it.phone, it.limit, it.opening, it.visitDays, it.takesReturns, it.returnDays) },
            { PartyForm(it[0] as String, it[1] as String, it[2] as String, it[3] as String, it[4] as Int, it[5] as Boolean?, it[6] as Int) },
        )
    }
}

data class EditState(val party: Party, val hasOpening: Boolean, val others: List<Party>)

class EditPartyVm(shop: Shop, id: Long, kind: PartyKind, name: String) : ViewModel() {
    val state: StateFlow<EditState?> = combine(
        if (id == 0L) flowOf(Party(kind = kind, name = name)) else shop.party(id), shop.entries(id), shop.people(kind),
    ) { party, entries, all ->
        party?.let { EditState(it, entries.any { e -> e.type == EntryType.OPENING }, all.filter { p -> p.id != id }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun EditPartyScreen(id: Long, kind: PartyKind, name: String, nav: NavController) {
    val shop = kadai().shop
    val state by viewModel { EditPartyVm(shop, id, kind, name) }.state.collectAsStateWithLifecycle()
    val write = rememberWrite()
    val toasts = LocalToasts.current
    val removed = stringResource(R.string.money_removed)
    val settleFirst = stringResource(R.string.money_settle_first)

    val s = state ?: return
    val form = rememberSaveable(saver = PartyForm.saver) { PartyForm.of(s.party) }
    var saving by remember { mutableStateOf(false) }
    val listen = rememberListen { form.name = it.first() }
    val contacts = rememberPickContact { n, p -> if (form.name.isBlank()) form.name = n; form.phone = indianMobile(p) ?: p }
    PartyEdit(
        s, form, saving, onBack = { nav.navigateUp() }, onMic = listen, onContacts = contacts,
        onSave = {
            if (!saving) {
                saving = true
                write {
                    try {
                        val saved = shop.saveParty(form.over(s.party), form.openingPaise)
                        nav.popBackStack()
                        if (id == 0L) nav.navigate(Go.party(saved))
                    } catch (e: Exception) {
                        // Only when it failed: the page still takes taps while it fades away.
                        saving = false
                        throw e
                    }
                }
            }
        },
        onDelete = {
            if (s.party.balancePaise != 0L) toasts.warn(settleFirst) else write {
                shop.saveParty(s.party.copy(archived = true))
                toasts.say(removed) { write { shop.saveParty(s.party) } }
                nav.popBackStack()
                // The page of the person who is gone.
                if (nav.currentDestination?.route == Go.PARTY) nav.popBackStack()
            }
        },
    )
}

@Composable
fun PartyEdit(s: EditState, form: PartyForm, saving: Boolean, onBack: () -> Unit, onMic: () -> Unit, onContacts: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit) {
    val customer = s.party.kind == PartyKind.CUSTOMER
    val isNew = s.party.id == 0L
    val title = if (!isNew) R.string.money_change_details else if (customer) R.string.money_new_customer else R.string.money_new_supplier
    val sameName = s.others.any { it.name.trim().equals(form.name.trim(), ignoreCase = true) }
    val oddPhone = form.phone.isNotBlank() && indianMobile(form.phone) == null
    val amount = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Page(stringResource(title), onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
            // First, because it fills in both fields below.
            LineButton(stringResource(R.string.money_from_contacts), onContacts, Modifier.fillMaxWidth(), Icons.Rounded.Contacts)
            Field(form.name, { form.name = it }, R.string.money_name, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words), onMic = onMic, warning = if (sameName) stringResource(R.string.money_same_name) else null)
            Field(form.phone, { form.phone = it }, R.string.money_phone, keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone), warning = if (oddPhone) stringResource(R.string.money_phone_odd) else null)
            Spacer(Modifier.height(6.dp))
            if (!s.hasOpening) Field(form.opening, { form.opening = it }, if (customer) R.string.money_old_owes else R.string.money_old_we_owe, keyboard = amount)
            if (customer) Field(form.limit, { form.limit = it }, R.string.money_limit, keyboard = amount) else SupplierRules(form)
            if (!isNew) TextButton(onDelete, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                Text(stringResource(if (customer) R.string.money_remove_customer else R.string.money_remove_supplier), style = MaterialTheme.typography.titleSmall, color = Ink.redText)
            }
        }
        BigButton(stringResource(R.string.save), onSave, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), enabled = form.ready && !saving)
    }
}

@Composable
private fun SupplierRules(form: PartyForm) {
    val locale = LocalConfiguration.current.locales[0]
    Column(Modifier.fillMaxWidth().background(Ink.paper, RoundedCornerShape(16.dp)).padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.money_visit_days), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (d in DayOfWeek.entries) {
                val bit = 1 shl (d.value - 1)
                DayChip(d.getDisplayName(TextStyle.NARROW, locale), d.getDisplayName(TextStyle.FULL, locale), form.visitDays and bit != 0, Modifier.weight(1f)) { form.visitDays = form.visitDays xor bit }
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(Ink.paper, RoundedCornerShape(16.dp)).padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.money_takes_returns), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((word, takes) in listOf(R.string.money_yes to true, R.string.money_no to false)) {
                Choice(stringResource(word), form.takesReturns == takes, { form.takesReturns = if (form.takesReturns == takes) null else takes }, Modifier.weight(1f))
            }
        }
        if (form.takesReturns == true) {
            Text(stringResource(R.string.money_how_early), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
            Choice(stringResource(R.string.money_any_time), form.returnDays == 0, { form.returnDays = 0 }, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in listOf(7, 15, 30, 60, 90)) Choice("$d", form.returnDays == d, { form.returnDays = d }, Modifier.weight(1f))
            }
        }
    }
}

/** A weekday by its first letter, as on a calendar: all seven fit in one row. */
@Composable
private fun DayChip(letter: String, name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Ink.brand else Ink.field)
        .toggleable(on, role = Role.Checkbox) { onClick() }.semantics { contentDescription = name },
    Alignment.Center,
) { Text(letter, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleSmall, color = if (on) Color.White else Ink.dark, maxLines = 1) }
