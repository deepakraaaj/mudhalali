package com.kadai.app.feature.scan

import android.database.SQLException
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text as SeenText
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.kadai.app.R
import com.kadai.app.data.Batch
import com.kadai.app.data.Product
import com.kadai.app.data.SOON_DAYS
import com.kadai.app.data.Shop
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Dot
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Page
import com.kadai.app.ui.daysLeftText
import com.kadai.app.ui.expiryColor
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExpiryState(
    val batch: Batch? = null,
    val product: Product? = null,
    val read: PrintedDate? = null,
    val picking: Boolean = false,
    val saving: Boolean = false,
)

sealed interface ExpiryEvent {
    data object Read : ExpiryEvent
    /** The batch was sold out and removed, or never existed. */
    data object Missing : ExpiryEvent
    data class Saved(val before: Long?) : ExpiryEvent
    data object Failed : ExpiryEvent
}

class ExpiryModel(private val shop: Shop, private val batchId: Long) : ViewModel() {
    private val _state = MutableStateFlow(ExpiryState())
    val state: StateFlow<ExpiryState> = _state
    private val _events = Channel<ExpiryEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var last: PrintedDate? = null

    init {
        viewModelScope.launch {
            try {
                val batch = shop.db.products().batch(batchId)
                val product = batch?.let { shop.db.products().get(it.productId) }
                if (product == null) _events.trySend(ExpiryEvent.Missing) else _state.update { it.copy(batch = batch, product = product) }
            } catch (_: SQLException) {
                _events.trySend(ExpiryEvent.Failed)
            }
        }
    }

    /** What one frame says. Two frames in a row must agree before it is shown. */
    fun saw(text: String) {
        val now = readExpiry(text, shop.today())
        val before = last
        last = now
        val s = state.value
        if (now == null || now != before || s.read != null || s.picking) return
        _events.trySend(ExpiryEvent.Read)
        _state.update { it.copy(read = now) }
    }

    fun again() { last = null; _state.update { it.copy(read = null, picking = false) } }
    fun pick(open: Boolean) { last = null; _state.update { it.copy(picking = open) } }

    fun save(day: Long) {
        val batch = state.value.batch ?: return
        if (state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                shop.setExpiry(batch.id, day)
                _events.trySend(ExpiryEvent.Saved(batch.expiryDay))
            } catch (_: SQLException) {
                _state.update { it.copy(saving = false) }
                _events.trySend(ExpiryEvent.Failed)
            }
        }
    }
}

@Composable
fun ExpiryScreen(batchId: Long, nav: NavController) {
    val app = kadai()
    val model = viewModel { ExpiryModel(app.shop, batchId) }
    val state by model.state.collectAsStateWithLifecycle()
    val camera = rememberCamera()
    val toasts = LocalToasts.current
    val view = LocalView.current
    val resources = LocalResources.current

    LaunchedEffect(model) {
        model.events.collect { event ->
            when (event) {
                ExpiryEvent.Read -> view.buzz()
                ExpiryEvent.Missing -> nav.popBackStack()
                ExpiryEvent.Failed -> toasts.failed(resources.getString(R.string.scan_date_failed))
                is ExpiryEvent.Saved -> {
                    nav.popBackStack()
                    toasts.say(resources.getString(R.string.scan_date_saved)) {
                        app.scope.launch {
                            try { app.shop.setExpiry(batchId, event.before) } catch (_: SQLException) { toasts.failed(resources.getString(R.string.scan_date_failed)) }
                        }
                    }
                }
            }
        }
    }
    BackHandler(state.picking) { model.pick(false) }
    BackHandler(!state.picking && state.read != null) { model.again() }

    val reader = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    DisposableEffect(reader) { onDispose { reader.close() } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (camera.allowed && !state.picking) CameraView(camera, state.read == null && state.product != null, { image, done ->
            reader.process(image).addOnSuccessListener { model.saw(it.middleRows(image)) }.addOnCompleteListener { done() }
        }, Modifier.fillMaxSize())
        ExpiryView(
            state, camera.lens, app.prefs.language, app.shop.today(),
            ExpiryActions(
                back = { if (state.read != null) model.again() else nav.popBackStack() },
                near = camera::toggleNear, light = camera::toggleLight, fix = camera::fix,
                pick = model::pick, again = model::again, save = model::save,
            ),
        )
    }
}

/** Only what is in the middle half of the picture, so the pack behind is not read. */
private fun SeenText.middleRows(image: InputImage): String {
    val height = if (image.rotationDegrees % 180 != 0) image.width else image.height
    return rowsOf(
        textBlocks.flatMap { it.lines }.mapNotNull { line -> line.boundingBox?.let { TextBox(line.text, it.left, it.top, it.right, it.bottom) } }
            .filter { (it.top + it.bottom) / 2 in height / 4..height * 3 / 4 },
    )
}

class ExpiryActions(
    val back: () -> Unit = {}, val near: () -> Unit = {}, val light: () -> Unit = {}, val fix: () -> Unit = {},
    val pick: (Boolean) -> Unit = {}, val again: () -> Unit = {}, val save: (Long) -> Unit = {},
)

/** "March 2027", or "5 March 2027". */
fun dateWords(day: Long, monthOnly: Boolean, locale: Locale): String {
    val date = LocalDate.ofEpochDay(day)
    return (if (monthOnly) "" else "${date.dayOfMonth} ") + "${date.month.words(locale)} ${date.year}"
}

private fun Month.words(locale: Locale) = getDisplayName(TextStyle.FULL_STANDALONE, locale)

@Composable
fun ExpiryView(state: ExpiryState, lens: Lens, language: String, today: Long, on: ExpiryActions) {
    if (state.picking) return DatePick(state, language, today, on)
    Box(Modifier.fillMaxSize()) {
        CameraTools(lens, on.back, on.near, on.light)
        if (state.read == null) {
            if (lens.trouble != null) TroubleCard(lens.trouble, stringResource(R.string.scan_date_why), on.fix, Modifier.align(Alignment.Center))
            else AimFrame(stringResource(R.string.scan_date_point), 300.dp, 130.dp, Modifier.align(Alignment.Center))
        }
        AnimatedContent(
            state.read, Modifier.align(Alignment.BottomCenter),
            transitionSpec = { (fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 5 }) togetherWith fadeOut(tween(90)) }, label = "panel",
        ) { read ->
            BottomPaper {
                state.product?.let { Item(it, language) }
                if (read == null) {
                    LineButton(stringResource(R.string.scan_date_pick), { on.pick(true) }, Modifier.fillMaxWidth(), Icons.Rounded.CalendarMonth)
                } else {
                    BigDate(read, today)
                    BigButton(stringResource(R.string.save), { on.save(read.day) }, icon = Icons.Rounded.Check, enabled = !state.saving)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LineButton(stringResource(R.string.scan_date_change), { on.pick(true) }, Modifier.weight(1f))
                        LineButton(stringResource(R.string.scan_date_again), on.again, Modifier.weight(1.5f), Icons.Rounded.PhotoCamera)
                    }
                }
            }
        }
    }
}

@Composable
private fun Item(product: Product, language: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    PackArt(product, Modifier.size(56.dp))
    Text(
        listOf(product.names(language).first, product.sizeLabel).filter { it.isNotBlank() }.joinToString(" "),
        Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

/** The date in large type, and how long that is from today with its colour. */
@Composable
private fun BigDate(date: PrintedDate, today: Long) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(dateWords(date.day, date.monthOnly, LocalConfiguration.current.locales[0]), style = priceStyle(38.sp, Ink.brand).copy(lineHeight = 46.sp))
    Row(Modifier.heightIn(min = 26.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Dot(expiryColor(date.day, today))
        val left = date.day - today
        Text(
            daysLeftText(date.day, today), style = MaterialTheme.typography.titleMedium,
            color = if (left <= 3) Ink.redText else if (left <= SOON_DAYS) Ink.amberText else Ink.greenText,
        )
    }
}

/** Year, month and, only if the pack prints one, the day. */
@Composable
private fun DatePick(state: ExpiryState, language: String, today: Long, on: ExpiryActions) {
    val now = LocalDate.ofEpochDay(today)
    val start = state.read ?: state.batch?.expiryDay?.let { PrintedDate(it, LocalDate.ofEpochDay(it).let { d -> d.dayOfMonth == d.lengthOfMonth() }) }
    val startDate = start?.let { LocalDate.ofEpochDay(it.day) }
    var year by rememberSaveable { mutableStateOf(startDate?.year) }
    var month by rememberSaveable { mutableStateOf(startDate?.monthValue) }
    var day by rememberSaveable { mutableStateOf(startDate?.dayOfMonth?.takeIf { !start.monthOnly }) }
    val length = if (year != null && month != null) YearMonth.of(year!!, month!!).lengthOfMonth() else 31
    val picked = if (year != null && month != null) {
        PrintedDate(LocalDate.of(year!!, month!!, minOf(day ?: length, length)).toEpochDay(), day == null)
    } else null
    val years = (minOf(now.year - 1, year ?: now.year)..now.year + 10).toList()
    val locale = LocalConfiguration.current.locales[0]

    Page(stringResource(R.string.scan_date_title), { on.pick(false) }, Modifier.fillMaxSize().background(Ink.wall), actions = {
        IconButton({ on.pick(false) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.PhotoCamera, stringResource(R.string.scan_date_again)) }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
            state.product?.let { Box(Modifier.padding(horizontal = 16.dp)) { Item(it, language) } }
            LazyRow(
                state = rememberLazyListState(years.indexOf(year ?: now.year).coerceAtLeast(0)),
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(years) { y -> Choice(y.toString(), y == year, { year = y }, Modifier.heightIn(min = 52.dp).widthIn(min = 74.dp)) }
            }
            Column(Modifier.padding(horizontal = 14.dp).background(Ink.paper, RoundedCornerShape(16.dp)).padding(10.dp), Arrangement.spacedBy(8.dp)) {
                for (row in (1..12).chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in row) MonthCell(m, Month.of(m).words(locale), m == month, Modifier.weight(1f)) {
                        month = m
                        // The next time that month comes round.
                        if (year == null) year = if (m >= now.monthValue) now.year else now.year + 1
                    }
                }
            }
            LazyRow(
                state = rememberLazyListState(day ?: 0),
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Choice(stringResource(R.string.scan_date_month_end), day == null, { day = null }, Modifier.heightIn(min = 52.dp)) }
                items((1..length).toList()) { d -> Choice(d.toString(), d == day?.coerceAtMost(length), { day = d }, Modifier.heightIn(min = 52.dp).widthIn(min = 52.dp)) }
            }
        }
        BottomPaper {
            Box(Modifier.heightIn(min = 74.dp), Alignment.CenterStart) {
                if (picked != null) BigDate(picked, today)
                else Text(stringResource(R.string.scan_date_choose), style = MaterialTheme.typography.titleMedium, color = Ink.soft)
            }
            BigButton(stringResource(R.string.save), { picked?.let { on.save(it.day) } }, icon = Icons.Rounded.Check, enabled = picked != null && !state.saving)
        }
    }
}

/** The number too, because packs print 03/27. */
@Composable
private fun MonthCell(number: Int, name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) = Surface(
    selected = selected, onClick = onClick, modifier = modifier.height(54.dp), shape = RoundedCornerShape(12.dp),
    color = if (selected) Ink.brand else Ink.field, contentColor = if (selected) Color.White else Ink.dark,
) {
    Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(number.toString(), style = MaterialTheme.typography.titleMedium, color = LocalContentColor.current)
        Text(name, style = MaterialTheme.typography.labelMedium, color = LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
