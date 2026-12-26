package com.kadai.app.feature.money

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.data.DayClose
import com.kadai.app.data.MoneyType
import com.kadai.app.data.Shop
import com.kadai.app.domain.DayCount
import com.kadai.app.domain.DayResult
import com.kadai.app.domain.DayTotals
import com.kadai.app.domain.dayResult
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.Pose
import com.kadai.app.ui.openTab
import java.time.LocalTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CloseStep { OPENING, CASH, UPI, RESULT }

/** What was typed so far. Text, so half-typed amounts survive leaving for the UPI app. */
data class CloseForm(val step: CloseStep, val opening: String, val cash: String, val notes: Map<Int, String>, val byNotes: Boolean, val upi: String, val take: String) {
    val openingPaise get() = parseRupees(opening)
    val cashPaise get() = if (byNotes) countNotes(notes).takeIf { notes.values.any { n -> n.isNotBlank() } } else parseRupees(cash)
    val upiPaise get() = parseRupees(upi)
    val takePaise get() = parseRupees(take) ?: 0
}

data class CloseState(
    val today: Long, val day: Long, val form: CloseForm, val totals: DayTotals, val usual: Usual?,
    val lastClose: DayClose?, val askOpening: Boolean, val alreadyClosed: Boolean,
) {
    val count get() = form.openingPaise?.let { o -> form.cashPaise?.let { c -> form.upiPaise?.let { u -> DayCount(o, c, u) } } }
    val result: DayResult? get() = count?.let { dayResult(totals, it.openingCash, it) }
}

/** Typed values live in [saved]: the owner leaves for the UPI app halfway, and a small phone may stop this app then. */
@OptIn(ExperimentalCoroutinesApi::class)
class CloseVm(private val shop: Shop, private val saved: SavedStateHandle, asked: Long?) : ViewModel() {
    private val day = saved.getStateFlow<Long?>("closing", null)

    init {
        if (day.value == null) viewModelScope.launch {
            val today = shop.today()
            val dayBeforeClosed = shop.db.money().watchClose(today - 1).first() != null
            show(asked ?: dayToClose(today, LocalTime.now().hour, dayBeforeClosed))
        }
    }

    /** Starts on [newDay], with its figures filled in when it was closed before. */
    fun show(newDay: Long) = viewModelScope.launch {
        val close = shop.db.money().watchClose(newDay).first()
        val before = shop.db.money().watchCloseBefore(newDay).first()?.takeIf { it.day == newDay - 1 }
        val opening = close?.openingCash ?: before?.countedCash
        saved["opening"] = opening?.let(::plain).orEmpty()
        saved["cash"] = close?.countedCash?.let(::plain).orEmpty()
        saved["upi"] = close?.upiReceived?.let(::plain).orEmpty()
        saved["take"] = ""
        for (n in NOTES) saved["n$n"] = ""
        saved["byNotes"] = false
        saved["step"] = if (opening == null) "OPENING" else "CASH"
        saved["closing"] = newDay
    }

    private val form = combine((listOf("step", "opening", "cash", "upi", "take") + NOTES.map { "n$it" }).map { saved.getStateFlow(it, "") }) { v ->
        CloseForm(CloseStep.entries.firstOrNull { it.name == v[0] } ?: CloseStep.CASH, v[1], v[2], NOTES.withIndex().associate { (i, n) -> n to v[5 + i] }, false, v[3], v[4])
    }.combine(saved.getStateFlow("byNotes", false)) { f, byNotes -> f.copy(byNotes = byNotes) }

    val state: StateFlow<CloseState?> = day.filterNotNull().flatMapLatest { d ->
        combine(
            form, shop.day(d), shop.db.money().watchCloseBefore(d), shop.salesBetween(d - 45, d - 1).map { usualSales(it) }, shop.todayFlow(),
        ) { form, summary, before, usual, today ->
            CloseState(today, d, form, summary.totals, usual, before, askOpening = before?.day != d - 1, alreadyClosed = summary.count != null)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun go(step: CloseStep) { saved["step"] = step.name }
    fun type(key: String, text: String) { saved[key] = text }
    fun byNotes(on: Boolean) { saved["byNotes"] = on }

    private fun plain(paise: Long) = "${paise / 100}" + if (paise % 100 == 0L) "" else ".%02d".format(java.util.Locale.ROOT, paise % 100)
}

@Composable
fun CloseDayScreen(day: Long?, nav: NavController) {
    val shop = kadai().shop
    val vm = viewModel { CloseVm(shop, createSavedStateHandle(), day) }
    val state by vm.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf<MoneyType?>(null) }
    var saving by remember { mutableStateOf(false) }
    val saveMoney = rememberSaveMoney()
    val write = rememberWrite()
    val toasts = LocalToasts.current
    val closed = stringResource(R.string.money_closed_toast)
    val opened = stringResource(R.string.money_opened_toast)

    val s = state ?: return
    fun back() = when (s.form.step) {
        CloseStep.RESULT -> vm.go(CloseStep.UPI)
        CloseStep.UPI -> vm.go(CloseStep.CASH)
        CloseStep.CASH -> if (s.askOpening) vm.go(CloseStep.OPENING) else { nav.navigateUp(); Unit }
        CloseStep.OPENING -> { nav.navigateUp(); Unit }
    }
    // A second tap while the first is still being saved would leave two pages.
    fun once(work: suspend () -> Unit) {
        if (saving) return
        saving = true
        write {
            try {
                work()
            } catch (e: Exception) {
                // Only when it failed: the page still takes taps while it fades away.
                saving = false
                throw e
            }
        }
    }
    androidx.activity.compose.BackHandler(onBack = ::back)
    CloseDay(
        s, onBack = ::back, onDay = { vm.show(it) }, onStep = vm::go, onType = vm::type, onByNotes = vm::byNotes,
        onSave = {
            s.count?.let { count ->
                once {
                    val undo = shop.finishDay(s.day, count, s.form.takePaise)
                    nav.popBackStack()
                    toasts.say(closed) { write { undo() } }
                }
            }
        },
        onReopen = { once { shop.reopenDay(s.day); nav.popBackStack(); toasts.say(opened) } },
        onAdd = { adding = it }, onSuppliers = { nav.navigate(Go.SUPPLIERS) }, onCredit = { nav.openTab(Go.CREDIT) },
    )
    adding?.let { type -> Sheet({ adding = null }) { MoneyPad(type, dayText(s.day, s.today)) { adding = null; saveMoney(it, s.day) } } }
}

@Composable
fun CloseDay(
    s: CloseState, onBack: () -> Unit, onDay: (Long) -> Unit, onStep: (CloseStep) -> Unit, onType: (String, String) -> Unit, onByNotes: (Boolean) -> Unit,
    onSave: () -> Unit, onReopen: () -> Unit, onAdd: (MoneyType) -> Unit, onSuppliers: () -> Unit, onCredit: () -> Unit,
) = Page(stringResource(R.string.money_close_title, dayText(s.day, s.today)), onBack, actions = { Steps(s.form.step) }) {
    AnimatedContent(
        s.form.step, Modifier.weight(1f),
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { way * it / 10 }) togetherWith fadeOut(tween(90))
        }, label = "step",
    ) { step ->
        when (step) {
            CloseStep.OPENING -> OpeningStep(s, onType) { onStep(CloseStep.CASH) }
            CloseStep.CASH -> CashStep(s, onDay, onType, onByNotes, onOpening = { onStep(CloseStep.OPENING) }, onReopen) { onStep(CloseStep.UPI) }
            CloseStep.UPI -> UpiStep(s, onType) { onStep(CloseStep.RESULT) }
            CloseStep.RESULT -> ResultStep(s, onType, onStep, onSave, onAdd, onSuppliers, onCredit)
        }
    }
}

/** Three marks: cash, UPI, result. */
@Composable
private fun Steps(step: CloseStep) = Row(Modifier.padding(end = 14.dp), Arrangement.spacedBy(5.dp)) {
    val at = maxOf(step.ordinal, 1)
    for (i in 1..3) Box(Modifier.size(width = 18.dp, height = 5.dp).background(if (i <= at) Ink.brand else Ink.line, RoundedCornerShape(2.dp)))
}

@Composable
private fun Question(icon: ImageVector, text: String, under: String? = null, color: Color = Ink.brand) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Box(Modifier.size(44.dp).background(Ink.paper, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(26.dp), color) }
    Column { Text(text, style = MaterialTheme.typography.titleLarge); if (under != null) Label(under) }
}

/** One question: asked at the top, answered in the middle, with the keys at the bottom under the thumb. */
@Composable
private fun AskFrame(button: String, ready: Boolean, onNext: () -> Unit, answer: @Composable () -> Unit, keys: @Composable () -> Unit, question: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    BoxWithConstraints(Modifier.weight(1f)) {
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight), Arrangement.SpaceBetween) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) { question() }
            answer()
            Column(Modifier.background(Ink.paper, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).padding(start = 14.dp, end = 14.dp, top = 14.dp), Arrangement.spacedBy(12.dp)) { keys() }
        }
    }
    BigButton(button, onNext, Modifier.background(Ink.paper).padding(horizontal = 14.dp, vertical = 10.dp), enabled = ready)
}

@Composable
private fun BigTyped(text: String) = Amount(typedRupees(text), Modifier.fillMaxWidth().padding(vertical = 10.dp).wrapContentWidth(), 60.sp, if (text.isEmpty()) Ink.soft else Ink.dark)

@Composable
private fun OpeningStep(s: CloseState, onType: (String, String) -> Unit, onNext: () -> Unit) = AskFrame(
    stringResource(R.string.money_next), s.form.openingPaise != null, onNext, answer = { BigTyped(s.form.opening) },
    keys = {
        if (s.lastClose != null) {
            val was = s.lastClose.countedCash
            Choice(stringResource(R.string.money_same_as, dayText(s.lastClose.day, s.today), was.rupees()), s.form.openingPaise == was, { onType("opening", was.rupees().drop(1).replace(",", "")) }, Modifier.fillMaxWidth())
        }
        KeyPad(s.form.opening, { onType("opening", it) })
    },
) {
    Question(Icons.Rounded.WbSunny, stringResource(R.string.money_ask_opening), stringResource(if (s.lastClose == null) R.string.money_ask_opening_first else R.string.money_ask_opening_why))
}

@Composable
private fun CashStep(s: CloseState, onDay: (Long) -> Unit, onType: (String, String) -> Unit, onByNotes: (Boolean) -> Unit, onOpening: () -> Unit, onReopen: () -> Unit, onNext: () -> Unit) {
    val paise = s.form.cashPaise
    val notes = s.form.byNotes
    AskFrame(
        stringResource(R.string.money_next), paise != null, onNext,
        answer = {
            if (!notes) BigTyped(s.form.cash)
            // The notes need the room: their total stands beside the way back.
            else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Amount((paise ?: 0).rupees(), Modifier.weight(1f), 46.sp, if (paise == null) Ink.soft else Ink.dark)
                Choice(stringResource(R.string.money_total_only), false, { onByNotes(false) }, icon = Icons.Rounded.Dialpad)
            }
        },
        keys = {
            if (notes) NotesPad(s.form.notes) { note, n -> onType("n$note", n) } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(stringResource(R.string.money_by_notes), false, { onByNotes(true) }, Modifier.weight(1f))
                    s.form.openingPaise?.let { Choice(stringResource(R.string.money_morning, it.rupees()), false, onOpening, Modifier.weight(1f)) }
                }
                KeyPad(s.form.cash, { onType("cash", it) })
            }
        },
    ) {
        if (!notes) Question(Icons.Rounded.PointOfSale, stringResource(if (s.day == s.today) R.string.money_ask_cash else R.string.money_ask_cash_then))
        // Changing the day clears what was typed, so it is only offered before anything is.
        if (s.day >= s.today - 1 && paise == null || s.alreadyClosed) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (d in listOf(s.today, s.today - 1)) Choice(dayText(d, s.today), s.day == d, { if (s.day != d) onDay(d) }, Modifier.weight(1f))
        }
        if (s.alreadyClosed) LineButton(stringResource(R.string.money_reopen), onReopen, Modifier.fillMaxWidth())
    }
}

/** The colour each note is known by. */
private val noteColors = mapOf(500 to 0xFF8B8F86, 200 to 0xFFE0A03A, 100 to 0xFFA99BC4, 50 to 0xFF5FB3C9, 20 to 0xFFB9C04A, 10 to 0xFF9A6B4F, 1 to 0xFFB4BCC3)

@Composable
private fun NotesPad(notes: Map<Int, String>, onNote: (Int, String) -> Unit) {
    var at by rememberSaveable { mutableIntStateOf(NOTES.first()) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in NOTES.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (note in row) {
                val chosen = note == at
                Row(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(if (chosen) Ink.brand else Ink.field)
                        .selectable(chosen, role = Role.RadioButton) { at = note }.padding(horizontal = 8.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(width = 58.dp, height = 28.dp).background(Color(noteColors.getValue(note)), RoundedCornerShape(3.dp)), Alignment.Center) {
                        Text(if (note == 1) stringResource(R.string.money_coins) else "₹$note", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    val ink = if (chosen) Color.White else Ink.dark
                    Text(if (note == 1) "₹" else "×", style = MaterialTheme.typography.bodyMedium, color = ink)
                    Text(notes[note].orEmpty().ifEmpty { "–" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = ink, textAlign = TextAlign.End, maxLines = 1)
                }
            }
            if (row.size == 1) LineButtonNext(Modifier.weight(1f)) { at = NOTES[(NOTES.indexOf(at) + 1) % NOTES.size] }
        }
    }
    // Loose coins are typed as rupees, notes as how many.
    KeyPad(notes[at].orEmpty(), { onNote(at, it) }, decimals = 0, maxDigits = if (at == 1) 6 else 4)
}

@Composable
private fun LineButtonNext(modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.height(48.dp).clickable(role = Role.Button, onClick = onClick), Arrangement.Center, Alignment.CenterVertically,
) { Text(stringResource(R.string.money_next_note), style = MaterialTheme.typography.titleSmall); Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }

@Composable
private fun UpiStep(s: CloseState, onType: (String, String) -> Unit, onNext: () -> Unit) = AskFrame(
    stringResource(R.string.money_see_sales), s.form.upiPaise != null, onNext, answer = { BigTyped(s.form.upi) },
    keys = {
        Choice(stringResource(R.string.money_no_upi), s.form.upiPaise == 0L, { onType("upi", "0") }, Modifier.fillMaxWidth())
        KeyPad(s.form.upi, { onType("upi", it) })
    },
) { Question(Icons.Rounded.QrCode2, stringResource(R.string.money_ask_upi), stringResource(R.string.money_ask_upi_how)) }

@Composable
private fun ResultStep(
    s: CloseState, onType: (String, String) -> Unit, onStep: (CloseStep) -> Unit, onSave: () -> Unit,
    onAdd: (MoneyType) -> Unit, onSuppliers: () -> Unit, onCredit: () -> Unit,
) {
    val r = s.result ?: return
    val count = s.count ?: return
    if (r.looksWrong) return WrongStep(s, r, onStep, onSave, onAdd, onSuppliers, onCredit)
    var taking by rememberSaveable { mutableStateOf(false) }
    // The key pad needs the room the details take.
    val typing = taking || s.form.take.isNotEmpty()
    val takeFits = s.form.take.isEmpty() || (parseRupees(s.form.take)?.let { it <= count.countedCash } ?: false)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 4.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().background(Ink.brand, RoundedCornerShape(16.dp)).padding(18.dp), Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Label(stringResource(R.string.money_total_sales), color = onHead) }
                    if (!typing) Mudhalali(Pose.MEESAI, size = 72.dp)
                }
                Amount(rolling(r.total, start = 0).rupees(), size = if (typing) 40.sp else 64.sp, color = Color.White)
                if (!typing) s.usual?.let { Compared(r.total, it) }
            }
            if (!typing) Column(Modifier.part(first = true, last = true)) {
                for ((label, icon, paise) in listOf(Triple(R.string.cash, Icons.Rounded.Payments, r.cashSales), Triple(R.string.upi, Icons.Rounded.QrCode2, r.upiSales), Triple(R.string.money_on_credit, Icons.Rounded.MenuBook, r.creditSales))) {
                    Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Icon(icon, null, tint = Ink.soft); Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Amount(paise.rupees(), size = 26.sp)
                    }
                    if (label != R.string.money_on_credit) HorizontalDivider(Modifier.padding(start = 52.dp, end = 14.dp), color = Ink.line)
                }
            }
            Paper {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.money_carried), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Amount((count.countedCash - s.form.takePaise).coerceAtLeast(0).rupees(), size = 28.sp)
                }
                if (!typing) {
                    if (count.countedCash > 0) LineButton(stringResource(R.string.money_take_home), { taking = true }, Modifier.fillMaxWidth(), Icons.Rounded.Home)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.money_take_home), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Amount(typedRupees(s.form.take), size = 28.sp)
                    }
                    if (!takeFits) Remark(stringResource(R.string.money_take_too_much), Icons.Rounded.Warning, Ink.amberText)
                    KeyPad(s.form.take, { onType("take", it) })
                }
            }
        }
        BigButton(stringResource(R.string.save), onSave, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), enabled = takeFits)
    }
}

/** Rounded to whole rupees: an average does not deserve paise. */
@Composable
private fun Compared(total: Long, usual: Usual) {
    val diff = (total - usual.paise) / 100 * 100
    val average = pluralStringResource(R.plurals.money_usual, usual.days, (usual.paise / 100 * 100).rupees(), usual.days)
    Column {
        when {
            diff > 0 -> Remark(stringResource(R.string.money_more_than_usual, diff.rupees()), Icons.AutoMirrored.Rounded.TrendingUp, Color.White)
            diff < 0 -> Remark(stringResource(R.string.money_less_than_usual, (-diff).rupees()), Icons.AutoMirrored.Rounded.TrendingDown, warnOnHead)
            else -> Remark(stringResource(R.string.money_same_as_usual), Icons.Rounded.Check, Color.White)
        }
        Label(average, color = onHead)
    }
}

/** The count does not add up. Says what is usually behind that instead of showing sales below zero. */
@Composable
private fun WrongStep(s: CloseState, r: DayResult, onStep: (CloseStep) -> Unit, onSave: () -> Unit, onAdd: (MoneyType) -> Unit, onSuppliers: () -> Unit, onCredit: () -> Unit) =
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                Question(Icons.Rounded.Warning, stringResource(R.string.money_wrong_title), color = Ink.amberText)
                val short = if (r.cashSales < 0) -r.cashSales else -r.upiSales
                Text(stringResource(if (r.cashSales < 0) R.string.money_wrong_cash else R.string.money_wrong_upi, short.rupees()), style = MaterialTheme.typography.titleMedium)
                Label(stringResource(R.string.money_wrong_check), Modifier.padding(top = 10.dp, bottom = 6.dp))
            }
            val causes = buildList<Triple<ImageVector, Int, () -> Unit>> {
                if (r.cashSales < 0) {
                    add(Triple(Icons.Rounded.ShoppingBag, R.string.money_cause_expense) { onAdd(MoneyType.EXPENSE) })
                    add(Triple(Icons.Rounded.LocalShipping, R.string.money_cause_supplier, onSuppliers))
                    add(Triple(Icons.Rounded.Home, R.string.money_cause_took) { onAdd(MoneyType.OWNER_TOOK) })
                    add(Triple(Icons.Rounded.PointOfSale, R.string.money_cause_count) { onStep(CloseStep.CASH) })
                    add(Triple(Icons.Rounded.WbSunny, R.string.money_cause_opening) { onStep(CloseStep.OPENING) })
                }
                if (s.totals.creditReceivedCash > 0 && r.cashSales < 0 || r.upiSales < 0) add(Triple(Icons.Rounded.MenuBook, R.string.money_cause_mode, onCredit))
                if (r.upiSales < 0) add(Triple(Icons.Rounded.QrCode2, R.string.money_cause_upi) { onStep(CloseStep.UPI) })
            }
            causes.forEachIndexed { i, (icon, text, onClick) ->
                PaperRow(Modifier.part(i == 0, i == causes.lastIndex), onClick) {
                    Icon(icon, null, tint = Ink.soft)
                    Text(stringResource(text), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ink.soft)
                }
                if (i < causes.lastIndex) RowLine(54.dp)
            }
        }
        LineButton(stringResource(R.string.money_save_anyway), onSave, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp))
    }
