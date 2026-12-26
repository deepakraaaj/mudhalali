package com.kadai.app.feature.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.rupees
import com.kadai.app.feature.brain.hasPhoto
import com.kadai.app.feature.brain.slab
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.MoneyLock
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.Pose
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stockText
import kotlin.math.abs

@Composable
internal fun ReadyScreen(onBack: () -> Unit, onListen: () -> Unit, onTyped: (String) -> Unit) = Page(stringResource(R.string.voice_title), onBack, Modifier.fillMaxHeight()) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Mudhalali(Pose.LISTEN)
        BigMic(onListen)
        Text(stringResource(R.string.voice_tap), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Examples()
    }
    TypeLine(onTyped)
}

@Composable
private fun BigMic(onListen: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .95f else 1f, tween(110), label = "mic")
    Surface(
        onListen, Modifier.size(176.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(Ink.brandSoft, CircleShape).padding(14.dp),
        shape = CircleShape, color = Ink.brand, contentColor = Color.White, interactionSource = touch,
    ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Mic, stringResource(R.string.voice_tap), Modifier.size(72.dp)) } }
}

@Composable
private fun Examples() = Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    for (line in stringArrayResource(R.array.voice_examples)) Text("“$line”", style = MaterialTheme.typography.bodyLarge, color = Ink.soft, textAlign = TextAlign.Center)
}

@Composable
private fun TypeLine(onTyped: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Line(text, { text = it }, stringResource(R.string.voice_type), Modifier.padding(16.dp), onGo = { if (text.isNotBlank()) onTyped(text.trim()) })
}

@Composable
internal fun LostScreen(s: VoiceState.Lost, onBack: () -> Unit, onListen: () -> Unit, onTyped: (String) -> Unit) = Page(s.said, onBack, Modifier.fillMaxHeight()) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Mudhalali(Pose.THINK, size = 112.dp)
        Text(stringResource(if (s.oneAtATime) R.string.voice_one else R.string.voice_lost), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        BigMic(onListen)
        Text(stringResource(R.string.voice_lost_try), style = MaterialTheme.typography.titleMedium)
        Examples()
    }
    TypeLine(onTyped)
}

@Composable
private fun AnswerPage(said: String, onBack: () -> Unit, onListen: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Page(said, onBack, Modifier.fillMaxHeight()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = content)
    BigButton(stringResource(R.string.voice_again), onListen, Modifier.padding(16.dp), Icons.Rounded.Mic)
}

@Composable
internal fun ItemAnswerScreen(
    s: VoiceState.ItemAnswer, language: String, onBack: () -> Unit, onListen: () -> Unit, onChoose: (Product) -> Unit, onOpen: (Long) -> Unit, onAdd: (String) -> Unit, onAsked: (String) -> Unit,
) = AnswerPage(s.said, onBack, onListen) {
    val p = s.item
    if (p != null) {
        Column(Modifier.slab().fillMaxWidth().background(Ink.paper).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            PackArt(p, Modifier.size(if (p.hasPhoto) 180.dp else 80.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(p.names(language).first, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                if (p.sizeLabel.isNotBlank()) Text(p.sizeLabel, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
            }
            if (!s.aboutStock) ItemPrice(p, 84.sp)
        }
        Spacer(Modifier.height(10.dp))
        // What was asked is large, the other small.
        if (s.aboutStock) StockSign(p, s) else StockLine(p, s)
        if (s.aboutStock) Row(Modifier.padding(top = 10.dp).slab().fillMaxWidth().background(Ink.paper).heightIn(min = 72.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ItemPrice(p, 34.sp) }
            TextButton({ onOpen(p.id) }) { Text(stringResource(R.string.voice_open_item), style = MaterialTheme.typography.titleSmall, color = Ink.brand) }
        } else LineButton(stringResource(R.string.voice_open_item), { onOpen(p.id) }, Modifier.padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth())
    } else if (s.options.isNotEmpty()) {
        Heading(stringResource(R.string.voice_which, s.words))
        Column(Modifier.slab()) { for (o in s.options) { ItemOption(o, language) { onChoose(o) }; if (o !== s.options.last()) HorizontalDivider(color = Ink.line) } }
    } else {
        Heading(stringResource(R.string.voice_no_item, s.words))
        Column(Modifier.slab()) {
            ActionRow(Icons.Rounded.EditNote, stringResource(R.string.voice_note_ask)) { onAsked(s.words) }
            HorizontalDivider(color = Ink.line)
            ActionRow(Icons.Rounded.Add, stringResource(R.string.voice_add_item)) { onAdd(s.words) }
        }
    }
}

@Composable
private fun ItemPrice(p: Product, size: TextUnit) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    PriceTag(p.pricePaise, size = size)
    if (p.unit != SellUnit.PIECE) Text(stringResource(if (p.unit == SellUnit.KG) R.string.voice_per_kg else R.string.voice_per_litre), style = MaterialTheme.typography.titleMedium, color = Ink.soft)
}

private class Have(val icon: ImageVector, val color: Color, val word: Int)

private fun have(p: Product) = when {
    p.stockMilli > 0 -> Have(Icons.Rounded.CheckCircle, Ink.greenText, R.string.voice_in_stock)
    p.countedAt == null -> Have(Icons.AutoMirrored.Rounded.Help, Ink.soft, R.string.voice_unknown_stock)
    else -> Have(Icons.Rounded.RemoveCircle, Ink.redText, R.string.voice_finished)
}

/** Yes or no as a sign that can be read from across the counter. */
@Composable
private fun StockSign(p: Product, s: VoiceState.ItemAnswer) {
    val have = have(p)
    Column(
        Modifier.slab().fillMaxWidth().background(have.color).heightIn(min = 190.dp).padding(horizontal = 16.dp, vertical = 20.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(have.icon, null, Modifier.size(48.dp), Color.White)
            Text(stringResource(have.word), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 40.sp, lineHeight = 48.sp), color = Color.White)
        }
        if (p.stockMilli > 0) Text(stockText(p, s.packs), style = priceStyle(52.sp, Color.White), textAlign = TextAlign.Center)
    }
}

@Composable
private fun StockLine(p: Product, s: VoiceState.ItemAnswer) = PaperRow(Modifier.slab()) {
    val have = have(p)
    Icon(have.icon, null, Modifier.size(28.dp), have.color)
    Text(stringResource(have.word), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = have.color)
    if (p.stockMilli > 0) Text(stockText(p, s.packs), style = priceStyle(26.sp))
}

@Composable
internal fun OwedAnswerScreen(
    s: VoiceState.OwedAnswer, moneyShown: Boolean, onBack: () -> Unit, onListen: () -> Unit, onChoose: (Party) -> Unit, onOpen: (Long) -> Unit, onAdd: () -> Unit,
) = AnswerPage(s.said, onBack, onListen) {
    val p = s.person
    if (p != null) {
        // The family can ask what a customer owes, but what the shop owes stays with the owner.
        if (p.kind == PartyKind.SUPPLIER && !moneyShown) MoneyLock {} else Owed(p, onOpen)
    } else if (s.options.isNotEmpty()) {
        Heading(stringResource(R.string.voice_which, s.words))
        Column(Modifier.slab()) { for (o in s.options) { PersonOption(o, moneyShown) { onChoose(o) }; if (o !== s.options.last()) HorizontalDivider(color = Ink.line) } }
    } else {
        Heading(stringResource(R.string.voice_no_person, s.words))
        Column(Modifier.slab()) { ActionRow(Icons.Rounded.Add, stringResource(R.string.voice_add_person, s.words), onAdd) }
    }
}

@Composable
private fun Owed(p: Party, onOpen: (Long) -> Unit) =
    Column(Modifier.slab().fillMaxWidth().background(Ink.paper).padding(horizontal = 20.dp, vertical = 32.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        val customer = p.kind == PartyKind.CUSTOMER
        Text(p.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        if (p.balancePaise == 0L) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(32.dp), Ink.greenText)
            Text(stringResource(if (customer) R.string.voice_no_debt else R.string.voice_we_no_debt), style = MaterialTheme.typography.headlineSmall, color = Ink.greenText)
        } else {
            Text(stringResource(if (p.balancePaise < 0) R.string.voice_advance else if (customer) R.string.voice_must_give else R.string.voice_must_pay), style = MaterialTheme.typography.titleMedium, color = Ink.soft)
            Text(abs(p.balancePaise).rupees(), style = priceStyle(76.sp))
        }
        LineButton(stringResource(R.string.voice_open_book), { onOpen(p.id) }, Modifier.padding(top = 8.dp))
    }

@Composable
internal fun TodayAnswerScreen(s: VoiceState.TodayAnswer, onBack: () -> Unit, onListen: () -> Unit) = AnswerPage(s.said, onBack, onListen) { MoneyLock { TodayCard(s) } }

@Composable
internal fun TodayCard(s: VoiceState.TodayAnswer) = Column {
    val r = s.day.result
    Column(Modifier.slab(last = false).fillMaxWidth().background(Ink.paper).padding(horizontal = 20.dp, vertical = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Text(stringResource(R.string.voice_today_sales), style = MaterialTheme.typography.titleLarge)
        if (!r.isClosed) Text(stringResource(R.string.voice_at_least), style = MaterialTheme.typography.titleMedium, color = Ink.soft)
        Text(r.total.rupees(), style = priceStyle(72.sp))
    }
    Column(Modifier.slab(first = false)) { for ((word, paise) in listOf(R.string.cash to r.cashSales, R.string.upi to r.upiSales, R.string.credit to r.creditSales)) {
        HorizontalDivider(color = Ink.line)
        PaperRow { Text(stringResource(word), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(paise.rupees(), style = priceStyle(24.sp)) }
    } }
    if (!r.isClosed) Text(stringResource(R.string.voice_at_least_why), Modifier.padding(18.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
}

@Composable
internal fun StockedScreen(s: VoiceState.Stocked, language: String, onBack: () -> Unit, onExpiry: () -> Unit) = Page(stringResource(R.string.voice_stocked), onBack, Modifier.fillMaxHeight()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Column(Modifier.slab().fillMaxWidth().background(Ink.paper).padding(horizontal = 20.dp, vertical = 24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            PackArt(s.item, Modifier.size(if (s.item.hasPhoto) 200.dp else 96.dp))
            Text(s.item.names(language).first, style = MaterialTheme.typography.titleLarge, color = Ink.soft, textAlign = TextAlign.Center)
            Text(stringResource(R.string.voice_expiry_ask), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        }
    }
    LineButton(stringResource(R.string.voice_expiry_skip), onBack, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    BigButton(stringResource(R.string.voice_expiry), onExpiry, Modifier.padding(16.dp), Icons.Rounded.CalendarMonth)
}
