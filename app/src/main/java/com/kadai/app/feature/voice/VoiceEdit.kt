package com.kadai.app.feature.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.parseQty
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.feature.brain.RowLine
import com.kadai.app.feature.brain.slab
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.Page
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import kotlinx.coroutines.delay

/** Corrects one part of a card. */
@Composable
internal fun PartEditor(
    part: Part, d: Draft, people: List<Party>, language: String, moneyShown: Boolean, search: suspend (String) -> List<Product>,
    onClose: () -> Unit, onChange: (Draft) -> Unit, onItem: (Product) -> Unit,
) = when (part) {
    Part.PERSON -> PersonChooser(
        if (d.kind == DraftKind.SALE) people.filter { it.kind == PartyKind.CUSTOMER } else people, d.personWords, moneyShown, onClose, { onChange(d.withPerson(it)) },
    ) { onChange(d.withNewPerson(it)) }
    Part.ITEM -> {
        var text by remember { mutableStateOf("") }
        val found by produceState(d.itemOptions, text) {
            value = if (text.isNotBlank()) { delay(120); search(text) } else d.itemOptions.takeIf { it.size > 1 } ?: search("")
        }
        ItemChooser(text, { text = it }, found, language, onClose, onItem)
    }
    Part.AMOUNT -> AmountEditor(d.item!!, d, language, onClose) { onChange(d.withAmount(it)) }
    Part.MONEY, Part.BACK -> MoneyEditor(d.paise, onClose) { onChange(d.copy(typedPaise = it)) }
    Part.NOTE -> NoteEditor(d.note, onClose) { onChange(d.copy(note = it)) }
}

/** A single line of typing on paper. With [onGo], a send button appears once something is typed. */
@Composable
internal fun Line(text: String, onText: (String) -> Unit, hint: String, modifier: Modifier = Modifier, lead: ImageVector? = null, onGo: (() -> Unit)? = null) = Row(
    modifier.fillMaxWidth().background(Ink.paper, RoundedCornerShape(14.dp)).heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    if (lead != null) Icon(lead, null, Modifier.size(24.dp), Ink.soft)
    BasicTextField(
        text, onText, Modifier.weight(1f).padding(vertical = 14.dp), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge, cursorBrush = SolidColor(Ink.brand),
        keyboardOptions = KeyboardOptions(imeAction = if (onGo == null) ImeAction.Done else ImeAction.Go), keyboardActions = KeyboardActions(onGo = { onGo?.invoke() }),
        decorationBox = { field -> Box { if (text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Ink.soft); field() } },
    )
    if (onGo != null && text.isNotBlank()) IconButton(onGo, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.voice_ok), Modifier.size(28.dp), Ink.brand) }
}

@Composable
internal fun PersonChooser(people: List<Party>, said: String, moneyShown: Boolean, onBack: () -> Unit, onPick: (Party) -> Unit, onNew: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val shown = remember(people, text) {
        val typed = text.trim()
        people.filter { typed.isEmpty() || it.name.contains(typed, ignoreCase = true) || soundOf(typed) in it.name.split(' ').joinToString(" ", transform = ::soundOf) }
    }
    Page(stringResource(R.string.voice_who), onBack, Modifier.fillMaxHeight()) {
        Line(text, { text = it }, stringResource(R.string.search), Modifier.padding(horizontal = 16.dp), Icons.Rounded.Search)
        Spacer(Modifier.size(12.dp))
        LazyColumn(Modifier.weight(1f)) {
            val new = text.trim().ifEmpty { said }
            if (new.isNotEmpty()) item { Box(Modifier.slab(last = shown.isEmpty())) { ActionRow(Icons.Rounded.Add, stringResource(R.string.voice_add_person, new)) { onNew(new) } } }
            itemsIndexed(shown, { _, p -> p.id }) { i, p ->
                val first = i == 0 && new.isEmpty()
                if (!first) RowLine()
                Box(Modifier.slab(first, i == shown.lastIndex)) { PersonOption(p, moneyShown) { onPick(p) } }
            }
        }
    }
}

@Composable
internal fun ItemChooser(text: String, onText: (String) -> Unit, found: List<Product>, language: String, onBack: () -> Unit, onPick: (Product) -> Unit) =
    Page(stringResource(R.string.voice_which_item), onBack, Modifier.fillMaxHeight()) {
        Line(text, onText, stringResource(R.string.search), Modifier.padding(horizontal = 16.dp), Icons.Rounded.Search)
        Spacer(Modifier.size(12.dp))
        LazyColumn(Modifier.weight(1f)) { itemsIndexed(found, { _, p -> p.id }) { i, p -> if (i > 0) RowLine(); Box(Modifier.slab(i == 0, i == found.lastIndex)) { ItemOption(p, language) { onPick(p) } } } }
    }

@Composable
internal fun AmountEditor(p: Product, d: Draft, language: String, onBack: () -> Unit, onDone: (Amount) -> Unit) {
    var typed by remember { mutableStateOf("") }
    var pack by remember { mutableStateOf(d.amount?.pack) }
    val now = (if (typed.isEmpty()) d.amount?.countMilli else parseQty(typed))?.let { Amount(it, pack) }
    val valid = now?.takeIf { it.qtyMilli > 0 && (p.unit != SellUnit.PIECE || it.qtyMilli % ONE == 0L) }
    val words = LocalResources.current
    Page(p.names(language).first, onBack, Modifier.fillMaxHeight()) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), Alignment.Center) {
            Text(now?.let { words.amountText(it, p.unit) } ?: stringResource(R.string.voice_how_much), style = priceStyle(56.sp, if (typed.isEmpty()) Ink.soft else Ink.dark), maxLines = 1)
        }
        if (d.packs.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(p.unit.label()), pack == null, { pack = null }, Modifier.heightIn(min = 48.dp))
            for (k in d.packs) Choice(stringResource(k.kind.label()), pack == k, { pack = k; typed = typed.substringBefore('.') }, Modifier.heightIn(min = 48.dp))
        }
        KeyPad(typed, { typed = it }, Modifier.padding(horizontal = 16.dp), decimals = if (p.unit != SellUnit.PIECE && pack == null) 3 else 0, maxDigits = 4)
        BigButton(stringResource(R.string.voice_ok), { valid?.let(onDone) }, Modifier.padding(16.dp), enabled = valid != null)
    }
}

@Composable
internal fun MoneyEditor(paise: Long?, onBack: () -> Unit, onDone: (Long) -> Unit) {
    var typed by remember { mutableStateOf("") }
    val now = if (typed.isEmpty()) paise else parseRupees(typed)
    Page(stringResource(R.string.voice_money), onBack, Modifier.fillMaxHeight()) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Text(if (typed.isEmpty()) (paise ?: 0).rupees() else "₹$typed", style = priceStyle(60.sp, if (typed.isEmpty()) Ink.soft else Ink.dark), maxLines = 1)
        }
        KeyPad(typed, { typed = it }, Modifier.padding(horizontal = 16.dp))
        BigButton(stringResource(R.string.voice_ok), { now?.let(onDone) }, Modifier.padding(16.dp), enabled = (now ?: 0) > 0)
    }
}

@Composable
private fun NoteEditor(note: String, onBack: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(note) }
    Page(stringResource(R.string.voice_change), onBack, Modifier.fillMaxHeight()) {
        Line(text, { text = it }, "", Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.weight(1f))
        BigButton(stringResource(R.string.voice_ok), { onDone(text.trim()) }, Modifier.padding(16.dp), enabled = text.isNotBlank())
    }
}
