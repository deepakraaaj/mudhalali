package com.kadai.app.feature.voice

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.qty
import com.kadai.app.domain.rupees
import com.kadai.app.feature.brain.RoundSign
import com.kadai.app.feature.brain.hasPhoto
import com.kadai.app.feature.brain.slab
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stockText

/** "2", "2 saram", "0.5 kg". */
internal fun Resources.amountText(amount: Amount, unit: SellUnit): String {
    val word = amount.pack?.kind?.label() ?: unit.takeIf { it != SellUnit.PIECE }?.label()
    return amount.countMilli.qty() + if (word == null) "" else " " + getString(word)
}

/** One line for the message after saving: "Ravi, 2 Milk, ₹56". */
internal fun Resources.summary(d: Draft, language: String): String {
    val goods = d.item?.let { p -> listOfNotNull(d.amount?.let { amountText(it, p.unit) }, p.names(language).first).joinToString(" ") }
    val person = d.person?.name?.takeIf { d.kind == DraftKind.PERSON || d.mode == PayMode.CREDIT }
    val money = d.paise?.takeIf { d.kind != DraftKind.STOCK_IN }?.rupees()
    return listOfNotNull(person, goods, d.note.takeIf { it.isNotBlank() }, money).joinToString(", ")
}

@Composable
private fun buttonText(d: Draft): String {
    val money = d.paise?.rupees().orEmpty()
    return when (d.missing) {
        Part.PERSON -> stringResource(R.string.voice_who)
        Part.ITEM, Part.NOTE -> stringResource(R.string.voice_which_item)
        Part.AMOUNT -> stringResource(R.string.voice_how_much)
        Part.MONEY -> stringResource(R.string.voice_money)
        Part.BACK -> stringResource(directionQuestion(d))
        null -> when (d.kind) {
            DraftKind.SALE -> stringResource(if (d.mode == PayMode.CREDIT) R.string.voice_do_credit else R.string.voice_do_sold, money)
            DraftKind.PERSON -> stringResource(
                if (d.person!!.kind == PartyKind.CUSTOMER) { if (d.back == true) R.string.voice_do_got else R.string.voice_do_credit }
                else if (d.back == true) R.string.voice_do_paid else R.string.voice_do_bill,
                money,
            )
            DraftKind.STOCK_IN -> stringResource(R.string.voice_do_stock, LocalResources.current.amountText(d.amount!!, d.item!!.unit))
            DraftKind.EXPENSE -> stringResource(R.string.voice_do_expense, money)
            DraftKind.ASKED -> stringResource(R.string.voice_do_asked)
        }
    }
}

/** What was understood, before anything is saved. Tapping a part corrects it; the one button saves, or asks what is missing. */
@Composable
internal fun CardScreen(
    d: Draft, language: String, moneyShown: Boolean, onBack: () -> Unit, onListen: () -> Unit, onEdit: (Part) -> Unit, onChange: (Draft) -> Unit,
    onItem: (Product) -> Unit, onSave: (Draft) -> Unit,
) = Page(d.said, onBack, Modifier.fillMaxHeight(), actions = { MicAction(onListen) }) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        if (d.kind == DraftKind.PERSON || d.kind == DraftKind.SALE && d.mode == PayMode.CREDIT) {
            if (d.person != null) Column(Modifier.slab()) { PersonRow(d, moneyShown, onEdit) } else PersonQuestion(d, moneyShown, onEdit, onChange)
        }
        if (d.kind == DraftKind.SALE || d.kind == DraftKind.STOCK_IN) {
            if (d.item != null) ItemBlock(d.item, d, language, onEdit) else ItemQuestion(d, language, onEdit, onItem)
        }
        when (d.kind) {
            DraftKind.SALE -> if (d.item != null) {
                Money(d.paise, onEdit)
                PayChoices(d, onChange, withCredit = true)
            }
            DraftKind.PERSON -> {
                Money(d.paise, onEdit)
                Directions(d, onChange)
                if (d.back == true) PayChoices(d, onChange, withCredit = false)
                if (d.note.isNotEmpty()) NoteLine(d.note, onEdit)
            }
            // The buying price is shown while the PIN hides costs only when this person just said it.
            DraftKind.STOCK_IN -> if (d.item != null && (moneyShown || d.saidPaise != null)) PaperRow(Modifier.slab().heightIn(min = 76.dp), onClick = { onEdit(Part.MONEY) }) {
                Text(stringResource(if (d.paise == null) R.string.voice_cost_add else R.string.voice_cost), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                d.paise?.let { Text(it.rupees(), style = priceStyle(34.sp)) }
                Pencil(if (d.paise == null) Icons.Rounded.Add else Icons.Rounded.Edit)
            }
            DraftKind.EXPENSE -> {
                Heading(stringResource(R.string.voice_expense))
                NoteLine(d.note, onEdit)
                Money(d.paise, onEdit)
                PayChoices(d, onChange, withCredit = false)
            }
            DraftKind.ASKED -> {
                Heading(stringResource(R.string.voice_asked))
                NoteLine(d.note, onEdit)
            }
        }
    }
    BigButton(buttonText(d), { d.missing?.let(onEdit) ?: onSave(d) }, Modifier.padding(16.dp), enabled = d.missing != Part.BACK)
}

@Composable
private fun MicAction(onListen: () -> Unit) =
    IconButton(onListen, Modifier.size(52.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.voice_again), Modifier.size(28.dp), Ink.brand) }

@Composable
private fun Pencil(icon: ImageVector = Icons.Rounded.Edit) = Icon(icon, stringResource(R.string.voice_change), Modifier.size(22.dp), Ink.soft)

@Composable
internal fun Heading(text: String) = Text(text, Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)

@Composable
private fun PersonBadge(kind: PartyKind) = RoundSign(if (kind == PartyKind.CUSTOMER) Icons.Rounded.Person else Icons.Rounded.LocalShipping, 48.dp)

/** Below zero means money given in advance. */
@Composable
private fun balanceText(paise: Long) = if (paise < 0) stringResource(R.string.voice_advance_of, (-paise).rupees()) else paise.rupees()

@Composable
private fun PersonRow(d: Draft, moneyShown: Boolean, onEdit: (Part) -> Unit) = PaperRow(Modifier.heightIn(min = 84.dp), onClick = { onEdit(Part.PERSON) }) {
    val p = d.person!!
    PersonBadge(p.kind)
    Column(Modifier.weight(1f)) {
        Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
        val after = d.balanceAfter
        val customer = p.kind == PartyKind.CUSTOMER
        Text(
            when {
                p.id == 0L -> stringResource(R.string.voice_new)
                !customer && !moneyShown -> stringResource(R.string.voice_supplier)
                after == null -> stringResource(if (customer) R.string.voice_balance else R.string.voice_supplier_balance, balanceText(p.balancePaise))
                else -> stringResource(if (customer) R.string.voice_balance_after else R.string.voice_supplier_balance_after, balanceText(p.balancePaise), balanceText(after))
            },
            style = MaterialTheme.typography.bodyMedium, color = Ink.soft,
        )
        if (d.overLimit) Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Warning, null, Modifier.size(18.dp), Ink.amberText)
            Text(stringResource(R.string.voice_over_limit, p.limitPaise!!.rupees()), style = MaterialTheme.typography.bodyMedium, color = Ink.amberText)
        }
    }
    Pencil()
}

/** One person to choose. What the shop owes a supplier is left out unless [moneyShown]. */
@Composable
internal fun PersonOption(p: Party, moneyShown: Boolean, onClick: () -> Unit) = PaperRow(onClick = onClick) {
    PersonBadge(p.kind)
    Column(Modifier.weight(1f)) {
        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        if (p.kind == PartyKind.SUPPLIER) Text(stringResource(R.string.voice_supplier), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
    }
    if (p.balancePaise != 0L && (moneyShown || p.kind == PartyKind.CUSTOMER)) Text(p.balancePaise.rupees(), style = priceStyle(20.sp, Ink.soft))
}

/** One item to choose, with what an answer needs: price and stock. */
@Composable
internal fun ItemOption(p: Product, language: String, onClick: () -> Unit) = PaperRow(onClick = onClick) {
    PackArt(p, Modifier.size(56.dp))
    Column(Modifier.weight(1f)) {
        Text(p.names(language).first, style = MaterialTheme.typography.titleMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        val stock = when {
            p.stockMilli > 0 -> stringResource(R.string.voice_left, stockText(p))
            p.countedAt == null -> stringResource(R.string.voice_unknown_stock)
            else -> stringResource(R.string.voice_finished)
        }
        Text(
            listOf(p.sizeLabel, stock).filter { it.isNotBlank() }.joinToString("   "), style = MaterialTheme.typography.bodySmall,
            color = if (p.stockMilli <= 0 && p.countedAt != null) Ink.redText else Ink.soft,
        )
    }
    PriceTag(p.pricePaise, size = 18.sp)
}

@Composable
internal fun ActionRow(icon: ImageVector, text: String, onClick: () -> Unit) = PaperRow(onClick = onClick) {
    RoundSign(icon, 48.dp)
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun PersonQuestion(d: Draft, moneyShown: Boolean, onEdit: (Part) -> Unit, onChange: (Draft) -> Unit) = Column {
    Heading(
        when {
            d.personWords.isEmpty() -> stringResource(R.string.voice_who)
            d.personOptions.isEmpty() -> stringResource(R.string.voice_no_person, d.personWords)
            else -> stringResource(R.string.voice_which, d.personWords)
        },
    )
    Column(Modifier.slab()) {
        for (p in d.personOptions.take(4)) { PersonOption(p, moneyShown) { onChange(d.withPerson(p)) }; HorizontalDivider(color = Ink.line) }
        if (d.personWords.isNotEmpty()) {
            ActionRow(Icons.Rounded.Add, stringResource(R.string.voice_add_person, d.personWords)) { onChange(d.withNewPerson(d.personWords)) }
            HorizontalDivider(color = Ink.line)
        }
        ActionRow(Icons.Rounded.Search, stringResource(R.string.voice_other_person)) { onEdit(Part.PERSON) }
    }
}

@Composable
private fun ItemQuestion(d: Draft, language: String, onEdit: (Part) -> Unit, onItem: (Product) -> Unit) = Column {
    Heading(stringResource(if (d.itemOptions.isEmpty()) R.string.voice_no_item else R.string.voice_which, d.itemWords))
    Column(Modifier.slab()) {
        for (p in d.itemOptions.take(4)) { ItemOption(p, language) { onItem(p) }; HorizontalDivider(color = Ink.line) }
        ActionRow(Icons.Rounded.Search, stringResource(R.string.voice_other_item)) { onEdit(Part.ITEM) }
    }
}

/** The item and how much of it. */
@Composable
private fun ItemBlock(p: Product, d: Draft, language: String, onEdit: (Part) -> Unit) = Column(Modifier.slab().background(Ink.paper)) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onEdit(Part.ITEM) }.padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        PackArt(p, Modifier.size(if (p.hasPhoto) 104.dp else 72.dp))
        Column(Modifier.weight(1f)) {
            Text(p.names(language).first, style = MaterialTheme.typography.titleLarge, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (p.sizeLabel.isNotBlank()) Text(p.sizeLabel, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
            if (d.kind == DraftKind.SALE) PriceTag(d.amount?.pack?.pricePaise ?: p.pricePaise, Modifier.padding(top = 4.dp), 20.sp)
        }
        Pencil()
    }
    HorizontalDivider(color = Ink.line)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onEdit(Part.AMOUNT) }.heightIn(min = 76.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (d.amount == null) Text(stringResource(R.string.voice_how_much), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Ink.amberText)
        else Text(LocalResources.current.amountText(d.amount, p.unit), Modifier.weight(1f), style = priceStyle(40.sp), maxLines = 2)
        Pencil()
    }
}

@Composable
private fun Money(paise: Long?, onEdit: (Part) -> Unit) = Row(
    Modifier.slab().fillMaxWidth().background(Ink.paper).clickable(role = Role.Button) { onEdit(Part.MONEY) }.heightIn(min = 100.dp).padding(horizontal = 18.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    if (paise == null || paise <= 0) Text(stringResource(R.string.voice_money), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Ink.amberText)
    else Text(paise.rupees(), Modifier.weight(1f), style = priceStyle(64.sp), maxLines = 1)
    Pencil()
}

@Composable
private fun NoteLine(note: String, onEdit: (Part) -> Unit) = PaperRow(Modifier.slab().heightIn(min = 84.dp), onClick = { onEdit(Part.NOTE) }) {
    Text(note, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
    Pencil()
}

@Composable
private fun PayChoices(d: Draft, onChange: (Draft) -> Unit, withCredit: Boolean) = Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
    for (mode in PayMode.entries) if (withCredit || mode != PayMode.CREDIT) {
        val word = when (mode) { PayMode.CASH -> R.string.cash; PayMode.UPI -> R.string.upi; PayMode.CREDIT -> R.string.credit }
        Choice(stringResource(word), d.mode == mode, { onChange(d.copy(mode = mode)) }, Modifier.weight(1f).heightIn(min = 52.dp))
    }
}

private fun directionQuestion(d: Draft) = if ((d.person?.kind ?: d.partyKind) == PartyKind.CUSTOMER) R.string.voice_direction else R.string.voice_direction_supplier

/** Which way the money went. Nothing is chosen when that was not clear. */
@Composable
private fun ColumnScope.Directions(d: Draft, onChange: (Draft) -> Unit) {
    val customer = (d.person?.kind ?: d.partyKind) == PartyKind.CUSTOMER
    if (d.back == null) Text(
        stringResource(directionQuestion(d)), Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 16.dp),
        style = MaterialTheme.typography.titleMedium, color = Ink.amberText, textAlign = TextAlign.Center,
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(if (customer) R.string.voice_took else R.string.voice_we_owe), d.back == false, { onChange(d.copy(back = false)) }, Modifier.fillMaxWidth().heightIn(min = 54.dp), dot = Ink.amber)
        Choice(stringResource(if (customer) R.string.voice_gave else R.string.voice_we_paid), d.back == true, { onChange(d.copy(back = true)) }, Modifier.fillMaxWidth().heightIn(min = 54.dp), dot = Ink.green)
    }
}
