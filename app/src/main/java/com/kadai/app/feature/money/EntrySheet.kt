package com.kadai.app.feature.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.EntryType
import com.kadai.app.data.MoneyType
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton

/** Which lines the sheet can write: goods or a bill, money, or both for quick writing from the list. */
enum class Writing { GOODS, MONEY, BOTH }

data class NewLine(val type: EntryType, val paise: Long, val mode: PayMode?, val note: String, val yesterday: Boolean, val dueInDays: Int?)

/**
 * The pencil for the notebook. [asked] is empty in the quick sheet; the person's own page also offers a note,
 * yesterday's date, and a due date for a supplier's bill.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryPad(
    name: String, kind: PartyKind, balancePaise: Long, limitPaise: Long?, writing: Writing, details: Boolean,
    heard: String = "", onMic: () -> Unit = {}, onSave: (NewLine) -> Unit,
) {
    val customer = kind == PartyKind.CUSTOMER
    var text by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable(heard) { mutableStateOf(heard) }
    var yesterday by rememberSaveable { mutableStateOf(false) }
    var dueIn by rememberSaveable { mutableStateOf<Int?>(null) }
    var sent by remember { mutableStateOf(false) }
    val paise = parseRupees(text) ?: 0
    fun save(type: EntryType, mode: PayMode?) {
        if (sent || paise <= 0) return
        sent = true
        onSave(NewLine(type, paise, mode, note, yesterday, dueIn.takeIf { type == EntryType.BILL }))
    }

    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Label(balanceWords(kind, balancePaise))
            }
            Amount(typedRupees(text), size = 42.sp, color = if (paise > 0) Ink.dark else Ink.soft)
        }
        if (writing != Writing.GOODS && balancePaise > 0) {
            Choice(stringResource(R.string.money_all_of_it, balancePaise.rupees()), paise == balancePaise, { text = plainRupees(balancePaise) })
        }
        if (writing == Writing.MONEY && paise > balancePaise) {
            Remark(stringResource(R.string.money_becomes_advance, (paise - balancePaise.coerceAtLeast(0)).rupees()), Icons.Rounded.Payments, Ink.greenText)
        }
        if (customer && writing != Writing.MONEY && paise > 0 && limitPaise != null && balancePaise + paise > limitPaise) {
            Remark(stringResource(R.string.money_over_limit_by, limitPaise.rupees()), Icons.Rounded.Warning, Ink.amberText)
        }
        if (details) {
            if (writing == Writing.GOODS && customer) Field(note, { note = it }, R.string.money_goods_note, onMic = onMic, color = Ink.field)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice(stringResource(R.string.today), !yesterday, { yesterday = false })
                Choice(stringResource(R.string.money_yesterday), yesterday, { yesterday = true })
            }
            if (writing == Writing.GOODS && !customer) {
                Label(stringResource(R.string.money_pay_within))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in listOf(7, 15, 30)) Choice("$d", dueIn == d, { dueIn = if (dueIn == d) null else d }, Modifier.weight(1f))
                }
            }
        }
        KeyPad(text, { text = it })
        if (writing != Writing.MONEY) {
            BigButton(stringResource(if (customer) R.string.money_gave_goods else R.string.money_add_bill), { save(if (customer) EntryType.CREDIT else EntryType.BILL, null) }, enabled = paise > 0)
        }
        if (writing != Writing.GOODS) {
            val type = if (customer) EntryType.PAYMENT else EntryType.PAID
            Label(stringResource(if (customer) R.string.money_got_money else R.string.money_pay))
            CashOrUpi(paise > 0) { save(type, it) }
        }
    }
}

/** Saves in one tap: how it was paid is the button. */
@Composable
private fun CashOrUpi(enabled: Boolean, onPaid: (PayMode) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    LineButton(stringResource(R.string.cash), { onPaid(PayMode.CASH) }, Modifier.weight(1f), Icons.Rounded.Payments, enabled)
    LineButton(stringResource(R.string.upi), { onPaid(PayMode.UPI) }, Modifier.weight(1f), Icons.Rounded.QrCode2, enabled)
}

private fun plainRupees(paise: Long): String = "${paise / 100}" + if (paise % 100 == 0L) "" else ".%02d".format(java.util.Locale.ROOT, paise % 100)

/** "Owes ₹500", "₹200 in advance", "Nothing owed". */
@Composable
fun balanceWords(kind: PartyKind, paise: Long): String = when {
    paise == 0L -> stringResource(R.string.money_settled)
    paise < 0 -> stringResource(R.string.money_advance_of, (-paise).rupees())
    kind == PartyKind.CUSTOMER -> stringResource(R.string.money_owes, paise.rupees())
    else -> stringResource(R.string.money_we_owe, paise.rupees())
}

// ---- Expenses and the owner's own money ----

class Category(val key: String, val label: Int, val icon: ImageVector)

val categories = listOf(
    Category("rent", R.string.money_rent, Icons.Rounded.Home), Category("power", R.string.money_power, Icons.Rounded.Bolt),
    Category("wages", R.string.money_wages, Icons.Rounded.People), Category("transport", R.string.money_transport, Icons.Rounded.LocalShipping),
    Category("tea", R.string.money_tea, Icons.Rounded.LocalCafe), Category("other", R.string.money_other, Icons.Rounded.MoreHoriz),
)

fun MoneyType.title(): Int = when (this) {
    MoneyType.EXPENSE -> R.string.money_expense
    MoneyType.OWNER_TOOK -> R.string.money_owner_took
    MoneyType.OWNER_ADDED -> R.string.money_owner_added
}

data class NewMoney(val type: MoneyType, val paise: Long, val mode: PayMode, val category: String)

/** The owner's own money is always cash: only the cash box needs it to add up. */
@Composable
fun MoneyPad(type: MoneyType, dayName: String, onSave: (NewMoney) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("other") }
    var sent by remember { mutableStateOf(false) }
    val paise = parseRupees(text) ?: 0
    fun save(mode: PayMode) {
        if (sent || paise <= 0) return
        sent = true
        onSave(NewMoney(type, paise, mode, if (type == MoneyType.EXPENSE) category else ""))
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(type.title()), style = MaterialTheme.typography.titleMedium)
                Label(dayName)
            }
            Amount(typedRupees(text), size = 42.sp, color = if (paise > 0) Ink.dark else Ink.soft)
        }
        if (type == MoneyType.EXPENSE) for (three in categories.chunked(3)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            for (c in three) Tile(c.icon, stringResource(c.label), Modifier.weight(1f).fillMaxHeight(), category == c.key) { category = c.key }
        }
        KeyPad(text, { text = it })
        if (type == MoneyType.EXPENSE) CashOrUpi(paise > 0, ::save)
        else BigButton(stringResource(R.string.save), { save(PayMode.CASH) }, enabled = paise > 0)
    }
}
