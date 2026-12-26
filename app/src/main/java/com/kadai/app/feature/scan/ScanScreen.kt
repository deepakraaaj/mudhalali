package com.kadai.app.feature.scan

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.kadai.app.R
import com.kadai.app.data.finished
import com.kadai.app.data.notCounted
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.ShelfEdge
import com.kadai.app.ui.daysLeftText
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stockText
import kotlin.math.abs

@Composable
fun ScanScreen(nav: NavController) {
    val app = kadai()
    val model = viewModel { ScanModel(app.shop, createSavedStateHandle()) }
    val state by model.state.collectAsStateWithLifecycle()
    val camera = rememberCamera()
    val toasts = LocalToasts.current
    val view = LocalView.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val leave = { nav.popBackStack(); Unit }

    LaunchedEffect(model) {
        model.events.collect { event ->
            when (event) {
                ScanEvent.Read -> view.buzz()
                ScanEvent.Failed -> toasts.failed(resources.getString(R.string.scan_failed))
                is ScanEvent.Open -> {
                    event.expiryDay?.let { toasts.say(resources.getString(R.string.scan_pack_date, dateWords(it, false, locale))) }
                    nav.navigate(Go.product(event.found.product.id, event.found.pack?.id)) { popUpTo(Go.SCAN) { inclusive = true } }
                }
            }
        }
    }
    LifecycleResumeEffect(model) { model.refresh(); onPauseOrDispose { } }
    BackHandler(state.step == ScanStep.TYPE || state.step == ScanStep.UNKNOWN) { model.show(ScanStep.CAMERA) }
    // Leaving the camera with things on the list shows the list first, so it is not lost by accident.
    BackHandler(state.step == ScanStep.CAMERA && state.many && state.seen.isNotEmpty()) { model.show(ScanStep.LIST) }

    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128, Barcode.FORMAT_ITF, Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX,
            ).build(),
        )
    }
    DisposableEffect(scanner) { onDispose { scanner.close() } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (camera.allowed && state.step != ScanStep.LIST) CameraView(camera, state.step == ScanStep.CAMERA, { image, done ->
            scanner.process(image).addOnSuccessListener { model.saw(it.glimpses(image)) }.addOnCompleteListener { done() }
        }, Modifier.fillMaxSize())
        ScanView(
            state, camera.lens, app.prefs.language, app.shop.today(),
            ScanActions(
                back = {
                    when {
                        state.step == ScanStep.TYPE || state.step == ScanStep.UNKNOWN -> model.show(ScanStep.CAMERA)
                        state.step == ScanStep.CAMERA && state.many && state.seen.isNotEmpty() -> model.show(ScanStep.LIST)
                        else -> leave()
                    }
                },
                leave = leave, near = camera::toggleNear, light = camera::toggleLight, fix = camera::fix,
                show = model::show, many = model::setMany, type = model::type, find = model::findTyped,
                searchName = {
                    if (!nav.popBackStack(Go.SHELF, false)) nav.navigate(Go.SHELF) { popUpTo(Go.SCAN) { inclusive = true } }
                },
                open = { nav.navigate(Go.product(it.product.id, it.pack?.id)) },
                add = { code ->
                    nav.navigate(Go.edit(barcode = code.code)) { if (!state.many) popUpTo(Go.SCAN) { inclusive = true } }
                },
            ),
        )
    }
}

/** Nearest to the middle of the picture first, because that is where the person is pointing. */
private fun List<Barcode>.glimpses(image: InputImage): List<Glimpse> {
    val sideways = image.rotationDegrees % 180 != 0
    val midX = (if (sideways) image.height else image.width) / 2
    val midY = (if (sideways) image.width else image.height) / 2
    return filter { it.rawValue != null }
        .sortedBy { code -> code.boundingBox?.let { abs(it.centerX() - midX) + abs(it.centerY() - midY) } ?: Int.MAX_VALUE }
        .map {
            Glimpse(
                it.rawValue!!, it.format == Barcode.FORMAT_QR_CODE || it.format == Barcode.FORMAT_DATA_MATRIX,
                it.format == Barcode.FORMAT_EAN_8 || it.format == Barcode.FORMAT_UPC_E || it.format == Barcode.FORMAT_ITF || it.format == Barcode.FORMAT_CODE_128,
            )
        }
}

class ScanActions(
    val back: () -> Unit = {}, val leave: () -> Unit = {}, val near: () -> Unit = {}, val light: () -> Unit = {}, val fix: () -> Unit = {},
    val show: (ScanStep) -> Unit = {}, val many: (Boolean) -> Unit = {}, val type: (String) -> Unit = {}, val find: () -> Unit = {},
    val searchName: () -> Unit = {}, val open: (com.kadai.app.data.Found) -> Unit = {}, val add: (ScannedCode) -> Unit = {},
)

/** Everything drawn over the picture. */
@Composable
fun ScanView(state: ScanState, lens: Lens, language: String, today: Long, on: ScanActions) {
    if (state.step == ScanStep.LIST) return SeenList(state.seen, language, today, on)
    Box(Modifier.fillMaxSize()) {
        CameraTools(lens, on.back, on.near, on.light)
        if (state.step == ScanStep.CAMERA) {
            val place = Modifier.align(Alignment.Center).offset(y = (-64).dp)
            if (lens.trouble != null) TroubleCard(lens.trouble, stringResource(R.string.scan_why), on.fix, place)
            else AimFrame(stringResource(R.string.scan_point), 280.dp, 150.dp, place)
        }
        AnimatedContent(
            state.step, Modifier.align(Alignment.BottomCenter),
            transitionSpec = { (fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 5 }) togetherWith fadeOut(tween(90)) }, label = "panel",
        ) { step ->
            BottomPaper {
                when (step) {
                    ScanStep.TYPE -> TypePanel(state.typed, state.typedWrong, on)
                    ScanStep.UNKNOWN -> state.unknown?.let { UnknownPanel(it, on) }
                    else -> CameraPanel(state, language, on)
                }
            }
        }
    }
}

@Composable
private fun CameraPanel(state: ScanState, language: String, on: ScanActions) {
    if (state.many && state.seen.isNotEmpty()) SeenShelf(state.seen, language)
    Row(Modifier.background(Ink.field, RoundedCornerShape(14.dp)).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        Mode(R.string.scan_one, !state.many, Modifier.weight(1f)) { on.many(false) }
        Mode(R.string.scan_many, state.many, Modifier.weight(1f)) { on.many(true) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LineButton(stringResource(R.string.scan_type), { on.show(ScanStep.TYPE) }, Modifier.weight(1f), Icons.Rounded.Dialpad)
        if (state.many && state.seen.isNotEmpty()) {
            BigButton(stringResource(R.string.scan_see_list, state.seen.size), { on.show(ScanStep.LIST) }, Modifier.weight(1.5f), Icons.AutoMirrored.Rounded.List)
        } else LineButton(stringResource(R.string.scan_by_name), on.searchName, Modifier.weight(1f), Icons.Rounded.Search)
    }
}

/** One side of the switch between one item and many. */
@Composable
private fun Mode(word: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) = Surface(
    selected, onClick, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(11.dp), color = if (selected) Ink.brand else Color.Transparent, contentColor = if (selected) Color.White else Ink.dark,
) {
    Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), Alignment.Center) {
        Text(stringResource(word), style = MaterialTheme.typography.titleSmall, color = if (selected) Color.White else Ink.dark, textAlign = TextAlign.Center)
    }
}

/** What was scanned so far, newest first. */
@Composable
private fun SeenShelf(seen: List<Seen>, language: String) = LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    items(seen, { it.code.code }) { line ->
        Column(Modifier.animateItem(tween(160), tween(200), tween(90)).width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                Picture(line, Modifier.size(64.dp))
                if (line.times > 1) Text(
                    "×${line.times}", Modifier.align(Alignment.TopEnd).background(Ink.brand, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, color = Color.White,
                )
            }
            Text(
                line.found?.product?.names(language)?.first ?: line.code.code.takeLast(5), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Picture(line: Seen, modifier: Modifier) {
    if (line.found != null) PackArt(line.found.product, modifier)
    else Box(modifier.background(Ink.brandSoft, RoundedCornerShape(12.dp)), Alignment.Center) { Icon(Icons.Rounded.Add, null, Modifier.size(28.dp), Ink.brand) }
}

@Composable
private fun TypePanel(typed: String, wrong: Boolean, on: ScanActions) {
    Text(
        stringResource(if (wrong) R.string.scan_type_wrong else R.string.scan_type_title), style = MaterialTheme.typography.titleSmall,
        color = if (wrong) Ink.redText else Ink.soft,
    )
    Text(typed.ifEmpty { "–" }, style = priceStyle(34.sp, if (typed.isEmpty()) Ink.line else Ink.dark), maxLines = 1)
    KeyPad(typed, on.type, decimals = 0, maxDigits = 14, keepZeros = true)
    BigButton(stringResource(R.string.search), on.find, icon = Icons.Rounded.Search, enabled = typed.length >= 4)
}

@Composable
private fun UnknownPanel(code: ScannedCode, on: ScanActions) {
    Text(stringResource(R.string.scan_unknown), style = MaterialTheme.typography.titleLarge)
    Text(code.code, style = priceStyle(20.sp, Ink.soft), maxLines = 2, overflow = TextOverflow.Ellipsis)
    BigButton(stringResource(R.string.scan_add), { on.add(code) }, icon = Icons.Rounded.Add)
    LineButton(stringResource(R.string.scan_again), { on.show(ScanStep.CAMERA) }, Modifier.fillMaxWidth(), Icons.Rounded.QrCodeScanner)
}

@Composable
private fun SeenList(seen: List<Seen>, language: String, today: Long, on: ScanActions) =
    Page(pluralStringResource(R.plurals.scan_items, seen.size, seen.size), on.leave, Modifier.fillMaxSize().background(Ink.wall)) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
            itemsIndexed(seen, { _, line -> line.code.code }) { i, line -> SeenRow(line, i == 0, i == seen.lastIndex, language, today, on) }
        }
        Column(Modifier.background(Ink.paper).padding(16.dp), Arrangement.spacedBy(10.dp)) {
            LineButton(stringResource(R.string.scan_more), { on.show(ScanStep.CAMERA) }, Modifier.fillMaxWidth(), Icons.Rounded.QrCodeScanner)
            BigButton(stringResource(R.string.done), on.leave)
        }
    }

@Composable
private fun SeenRow(line: Seen, first: Boolean, last: Boolean, language: String, today: Long, on: ScanActions) {
    val found = line.found
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    Column(Modifier.clip(RoundedCornerShape(top, top, bottom, bottom))) {
        PaperRow(onClick = { if (found != null) on.open(found) else on.add(line.code) }) {
            Picture(line, Modifier.size(56.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    found?.product?.names(language)?.first ?: stringResource(R.string.scan_new_item), style = MaterialTheme.typography.titleSmall,
                    color = if (found == null) Ink.brand else Ink.dark, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                val about = when {
                    found == null -> line.code.code
                    found.pack != null -> stringResource(found.pack.kind.label())
                    else -> found.product.sizeLabel
                }
                if (about.isNotBlank()) Text(about, style = MaterialTheme.typography.bodySmall, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (found != null && found.pack == null) {
                    val none = found.product.finished
                    Text(if (none) stringResource(R.string.scan_none_left) else if (found.product.notCounted) stringResource(R.string.voice_unknown_stock) else stringResource(R.string.scan_have, stockText(found.product)), style = MaterialTheme.typography.bodySmall, color = if (none) Ink.redText else Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (line.code.expiryDay != null) Text(
                    daysLeftText(line.code.expiryDay, today), style = MaterialTheme.typography.labelMedium,
                    color = if (line.code.expiryDay < today) Ink.redText else Ink.soft,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val price = if (found?.pack != null) found.pack.pricePaise else found?.product?.pricePaise
                if (price != null) PriceTag(price, size = 22.sp)
                if (line.times > 1) Text("×${line.times}", style = MaterialTheme.typography.titleSmall, color = Ink.brand)
            }
        }
        if (!last) ShelfEdge()
    }
}
