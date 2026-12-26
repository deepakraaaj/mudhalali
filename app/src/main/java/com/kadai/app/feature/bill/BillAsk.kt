package com.kadai.app.feature.bill

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.parseQty
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.qty
import com.kadai.app.domain.rupees
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.Page
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.rememberListen

private typealias Answer = (DraftLine.() -> DraftLine) -> Unit

/** "2 box", as the bill counts it. */
@Composable
internal fun billed(qtyMilli: Long, unit: BillUnit?): String {
    val word = when (unit) { null, BillUnit.PIECE -> null; BillUnit.KG -> R.string.unit_kg; BillUnit.LITRE -> R.string.unit_litre; else -> unit.pack!!.label() }
    return if (word == null) qtyMilli.qty() else "${qtyMilli.qty()} ${stringResource(word)}"
}

/** One question about one line. The next one slides in when it is answered. */
@Composable
fun BillAsk(
    ui: ReviewUi, line: DraftLine, step: Step, cut: ImageBitmap?, language: String, onBack: () -> Unit, find: suspend (String) -> List<Stocked>, answer: Answer,
) = Page(stringResource(R.string.bill_ask, ui.open.size), onBack, Modifier.fillMaxSize()) {
    AnimatedContent(
        Triple(line, step, ui), Modifier.fillMaxSize(), contentKey = { it.first.key to it.second },
        transitionSpec = { (slideInHorizontally(tween(220)) { it / 6 } + fadeIn(tween(180))) togetherWith fadeOut(tween(100)) }, label = "question",
    ) { (l, s, now) ->
        val item = now.item(l)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp)) {
            if (l.read.name.isNotBlank()) Said(l, cut.takeIf { l.key == line.key })
            if (s != Step.ITEM && s != Step.NEW) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LineArt(l, item, Modifier.size(if (item != null && (item.product.photoPath != null || item.product.picture.isNotEmpty())) 72.dp else 56.dp))
                Text(l.title(item, language), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            when (s) {
                Step.ITEM -> AskItem(l, now, language, find, answer)
                Step.NEW -> AskNew(l, answer)
                Step.QTY -> AskNumber(
                    stringResource(R.string.bill_q_qty), if (l.redo == Step.QTY || l.read.name.isBlank()) emptyList() else l.qtyChoices(), { billed(it, l.unit) }, "", if (item?.product?.unit.let { it == null || it == SellUnit.PIECE }) 0 else 3,
                    ::parseQty,
                ) { answer { qtyIs(it) } }
                Step.UNIT -> AskUnit(stringResource(R.string.bill_q_unit, l.qtyMilli!!.qty()), l.qtyMilli, l.unitChoices(item), item) { answer { unitIs(it) } }
                Step.HOLDS -> AskNumber(stringResource(R.string.bill_q_holds, stringResource(l.unit!!.pack!!.label())), listOfNotNull(l.read.packOf?.let { it * ONE }), { it.qty() }, "", if (item?.product?.unit.let { it == null || it == SellUnit.PIECE }) 0 else 3, ::parseQty) { answer { holdsIs(it) } }
                Step.FREE -> AskUnit(stringResource(R.string.bill_q_free, l.read.freeMilli!!.qty()), l.read.freeMilli, l.unitChoices(item).filter { it.holdsMilli != null }, item) { answer { freeIs(it.holdsMilli!!) } }
                Step.AMOUNT -> {
                    AskNumber(stringResource(R.string.bill_q_amount), if (l.redo == Step.AMOUNT) emptyList() else l.amountChoices(), { it.rupees() }, "₹", 2, ::parseRupees) { answer { amountIs(it) } }
                    TextButton({ answer { amountIs(null) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.bill_dont_know), style = MaterialTheme.typography.titleSmall) }
                }
                Step.RECEIVED -> AskReceived(l, item, answer)
                Step.PRICE -> now.draft!!.priceRise(l, item)?.let { AskPrice(it, answer) }
            }
            Box(Modifier.size(12.dp))
        }
    }
}

/** What the bill says: the strip of the photo, or its words when there is no photo of it. */
@Composable
private fun Said(line: DraftLine, cut: ImageBitmap?) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Text(stringResource(R.string.bill_said), style = MaterialTheme.typography.labelMedium, color = Ink.soft)
    if (cut != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.paper).padding(6.dp)) {
        // A whole printed line is too small to read across a phone: show its two halves, slightly overlapping.
        val half = if (cut.width > cut.height * 7) cut.width * 54 / 100 else cut.width
        for (x in listOf(0, cut.width - half).distinct()) Image(
            remember(cut, x) { BitmapPainter(cut, IntOffset(x, 0), IntSize(half, cut.height)) }, null, Modifier.fillMaxWidth().heightIn(max = 110.dp), contentScale = ContentScale.FillWidth,
        )
    }
    val figures = listOfNotNull(line.read.qtyMilli?.let { billed(it, line.read.unit) }, line.read.ratePaise?.let { "× ${it.rupees()}" }, line.read.amountPaise?.let { "= ${it.rupees()}" }).joinToString(" ")
    // The photo already shows the name; the figures are what the app understood from it.
    val said = listOfNotNull(line.read.name.takeIf { cut == null || figures.isEmpty() }, figures.ifEmpty { null }).joinToString("\n")
    Text(said, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Ask(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)

/** A large white answer. */
@Composable
private fun AnswerCard(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Ink.paper) {
    Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { content() }
}

@Composable
private fun AskItem(line: DraftLine, ui: ReviewUi, language: String, find: suspend (String) -> List<Stocked>, answer: Answer) {
    val byHand = line.read.name.isBlank()
    val guesses = line.guesses.mapNotNull { ui.items[it] }
    var searching by remember(line.key) { mutableStateOf(byHand || guesses.isEmpty()) }
    var text by remember(line.key) { mutableStateOf("") }
    Ask(stringResource(if (byHand) R.string.bill_q_item_hand else if (guesses.size == 1 && !searching) R.string.bill_q_item_one else R.string.bill_q_item))
    if (searching) {
        val listen = rememberListen { text = it.first() }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        WordsField(text, { text = it }, stringResource(R.string.bill_item_name), Modifier.fillMaxWidth().focusRequester(focus)) {
            IconButton(listen, Modifier.size(48.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.bill_speak), tint = Ink.brand) }
        }
    }
    val found by produceState(emptyList<Stocked>(), text, searching) { value = if (searching && text.isNotBlank()) find(text.trim()) else emptyList() }
    for (s in if (searching && text.isNotBlank()) found else guesses) AnswerCard({ answer { itemIs(s.product.id) } }) {
        PackArt(s.product, Modifier.size(64.dp))
        Column(Modifier.weight(1f)) {
            val (first, second) = s.product.names(language)
            Text(first, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (s.product.sizeLabel.isNotBlank()) Text(s.product.sizeLabel, style = MaterialTheme.typography.titleSmall, color = Ink.soft)
            if (second != null) Text(second, style = MaterialTheme.typography.bodySmall, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (s.product.pricePaise > 0) PriceTag(s.product.pricePaise, size = 22.sp)
    }
    if (!searching) LineButton(stringResource(R.string.bill_other_item), { searching = true }, Modifier.fillMaxWidth(), Icons.Rounded.Search)
    if (!byHand || text.isNotBlank()) LineButton(stringResource(R.string.bill_new_item), { answer { if (byHand) itemIsNew(text.trim()) else itemIsNew() } }, Modifier.fillMaxWidth(), Icons.Rounded.Add)
    if (!byHand) TextButton({ answer { copy(dropped = true, redo = null) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.bill_not_goods), style = MaterialTheme.typography.titleSmall) }
}

@Composable
private fun AskNew(line: DraftLine, answer: Answer) {
    val first = line.fresh!!
    val tamil = first.nameTa.isNotBlank()
    var name by remember(line.key) { mutableStateOf(if (tamil) first.nameTa else first.nameEn) }
    var size by remember(line.key) { mutableStateOf(first.sizeLabel) }
    var price by remember(line.key) { mutableStateOf(if (first.pricePaise > 0) first.pricePaise.rupees().drop(1).replace(",", "") else "") }
    var shape by remember(line.key) { mutableStateOf(first.shape) }
    var unit by remember(line.key) { mutableStateOf(first.unit) }
    Ask(stringResource(R.string.bill_q_new))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PackSign(shape, Modifier.size(64.dp))
        WordsField(name, { name = it }, stringResource(R.string.bill_item_name), Modifier.weight(1f), lines = 3)
    }
    val words = stringResource(R.string.bill_shape_of)
    Row(Modifier.horizontalScroll(rememberScrollState()).semantics { contentDescription = words }, Arrangement.spacedBy(6.dp)) {
        for (s in PackShape.entries) Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(if (s == shape) Ink.brand else Ink.paper)
                .clickable(role = Role.RadioButton) { shape = s }.semantics { contentDescription = s.name.lowercase() }.padding(7.dp),
        ) { PackSign(s, Modifier.size(44.dp)) }
    }
    if (shape == PackShape.SACK || shape == PackShape.TIN || unit != SellUnit.PIECE) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.bill_sold_by), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (u in SellUnit.entries) Choice(stringResource(u.label()), unit == u, { unit = u }, Modifier.heightIn(min = 48.dp)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WordsField(size, { size = it }, stringResource(R.string.bill_size), Modifier.weight(1f))
        WordsField(price, { price = it }, stringResource(R.string.bill_price), Modifier.weight(1.4f), number = true)
    }
    val mrp = line.read.mrpPaise
    if (mrp != null) Choice("MRP ${mrp.rupees()}", price == mrp.rupees().drop(1).replace(",", ""), { price = mrp.rupees().drop(1).replace(",", "") }, Modifier.heightIn(min = 48.dp))
    else if (price.isBlank()) Text(stringResource(R.string.bill_price_later), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
    val paise = if (price.isBlank()) 0L else parseRupees(price)
    BigButton(stringResource(R.string.bill_right), {
        val clean = name.trim()
        val isTamil = clean.any { it in '\u0B80'..'\u0BFF' }
        answer { newIs(NewItem(if (isTamil) read.name.ifBlank { clean } else clean, if (isTamil) clean else "", size.trim(), unit, shape, paise!!)) }
    }, enabled = name.isNotBlank() && paise != null)
}

/** Likely figures as big answers, or the number keys. */
@Composable
private fun AskNumber(question: String, choices: List<Long>, show: @Composable (Long) -> String, sign: String, decimals: Int, parse: (String) -> Long?, onAnswer: (Long) -> Unit) {
    var typing by remember { mutableStateOf(choices.isEmpty()) }
    var text by remember { mutableStateOf("") }
    Ask(question)
    if (typing) NumberEntry(text, { text = it }, sign, decimals) { t -> parse(t)?.takeIf { it > 0 }?.let(onAnswer) }
    else {
        for (c in choices) AnswerCard({ onAnswer(c) }) { Text(show(c), Modifier.weight(1f), style = priceStyle(38.sp, Ink.brand), textAlign = TextAlign.Center) }
        LineButton(stringResource(R.string.bill_other_number), { typing = true }, Modifier.fillMaxWidth())
    }
}

private fun PackKind?.shape(): PackShape? = when (this) {
    null -> null
    PackKind.SARAM -> PackShape.SARAM
    PackKind.BOX, PackKind.BUNDLE, PackKind.DOZEN -> PackShape.BOX
    PackKind.TRAY -> PackShape.TRAY
    PackKind.SACK -> PackShape.SACK
    PackKind.TIN -> PackShape.TIN
    PackKind.JAR -> PackShape.JAR
    PackKind.PACKET -> PackShape.BAG
}

@Composable
private fun AskUnit(question: String, count: Long, choices: List<UnitChoice>, item: Stocked?, onAnswer: (UnitChoice) -> Unit) {
    Ask(question)
    val base = item?.product?.unit ?: SellUnit.PIECE
    for (c in choices) AnswerCard({ onAnswer(c) }) {
        val product = item?.product
        PackSign(c.kind.shape() ?: product?.shape?.takeIf { it != PackShape.SARAM } ?: PackShape.BAG, Modifier.size(52.dp))
        val word = stringResource(c.kind?.label() ?: base.label())
        Text(if (c.kind == null && base == SellUnit.PIECE) stringResource(R.string.bill_single, count.qty()) else "${count.qty()} $word", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (c.kind != null && c.holdsMilli != null) Text("= ${(count * c.holdsMilli / ONE).qty()}", style = priceStyle(24.sp, Ink.soft))
    }
}

@Composable
private fun AskReceived(line: DraftLine, item: Stocked?, answer: Answer) {
    val billed = line.billedUnits(item) ?: return
    val holds = line.holds(item) ?: ONE
    // Count in the bill's own packs unless loose free ones are mixed in.
    val inPacks = billed % holds == 0L
    val each = if (inPacks) holds else ONE
    val unit = if (inPacks) line.unit else null
    val choices = line.receivedChoices(item)
    var typing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val whole = item?.product?.unit.let { it == null || it == SellUnit.PIECE }
    if (typing) {
        Ask(stringResource(R.string.bill_q_qty))
        NumberEntry(text, { text = it }, "", if (whole) 0 else 3) { t -> parseQty(t)?.let { answer { receivedIs(it * each / ONE, item) } } }
    } else if (choices.size > 1) {
        Ask(stringResource(R.string.bill_q_scheme))
        for (c in choices) AnswerCard({ answer { receivedIs(c, item) } }) { Text(billed(c * ONE / each, unit), Modifier.weight(1f), style = priceStyle(38.sp, Ink.brand), textAlign = TextAlign.Center) }
        LineButton(stringResource(R.string.bill_other_number), { typing = true }, Modifier.fillMaxWidth())
    } else {
        Ask(stringResource(R.string.bill_q_received, billed(billed * ONE / each, unit)))
        BigButton(stringResource(R.string.bill_all_came), { answer { receivedIs(billed, item) } })
        LineButton(stringResource(R.string.bill_less_came), { typing = true }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AskPrice(rise: PriceRise, answer: Answer) {
    var typing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Ask(stringResource(R.string.bill_q_price))
    if (typing) return NumberEntry(text, { text = it }, "₹", 2) { t -> parseRupees(t)?.takeIf { it > 0 }?.let { answer { priceIs(it) } } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Text(rise.oldCost.rupees(), style = priceStyle(30.sp, Ink.soft))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(26.dp), Ink.redText)
        Text(rise.newCost.rupees(), style = priceStyle(40.sp, Ink.redText))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.bill_your_price), style = MaterialTheme.typography.titleMedium)
        PriceTag(rise.price)
    }
    rise.suggested?.let { BigButton(stringResource(R.string.bill_change_to, it.rupees()), { answer { priceIs(it) } }) }
    LineButton(stringResource(R.string.bill_keep, rise.price.rupees()), { answer { priceIs(null) } }, Modifier.fillMaxWidth())
    LineButton(stringResource(R.string.bill_other_price), { typing = true }, Modifier.fillMaxWidth())
}

@Composable
internal fun WordsField(text: String, onText: (String) -> Unit, label: String, modifier: Modifier = Modifier, lines: Int = 1, number: Boolean = false, end: (@Composable () -> Unit)? = null) = OutlinedTextField(
    text, onText, modifier, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink.soft) }, singleLine = lines == 1, maxLines = lines,
    textStyle = MaterialTheme.typography.titleMedium, shape = RoundedCornerShape(14.dp), trailingIcon = end,
    keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Ink.paper, unfocusedContainerColor = Ink.paper, focusedBorderColor = Ink.brand, unfocusedBorderColor = Ink.line),
)
