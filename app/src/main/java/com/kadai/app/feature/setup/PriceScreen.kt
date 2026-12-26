package com.kadai.app.feature.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.parseRupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.Page
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** One item at a time. [items] is fixed when the round starts, so going back shows what was just typed. */
data class PriceState(val items: List<Product>? = null, val at: Int = 0, val typed: String = "") {
    val item get() = items?.getOrNull(at)
    val isOver get() = items != null && at >= items.size

    /** The same round with item [index] open and its price, if it has one, already typed. */
    fun openAt(index: Int) = copy(at = index, typed = items?.getOrNull(index)?.pricePaise?.takeIf { it > 0 }?.typed().orEmpty())
    fun priced(paise: Long) = copy(items = items?.mapIndexed { i, p -> if (i == at) p.copy(pricePaise = paise) else p })
}

/** 2850 as "28.5", the way it would be typed on the number keys. */
private fun Long.typed() = if (this % 100 == 0L) "${this / 100}" else "${this / 100}.${(this % 100).toString().padStart(2, '0')}"

class PriceVm(private val app: KadaiApp) : ViewModel() {
    private val _state = MutableStateFlow(PriceState())
    val state: StateFlow<PriceState> = _state

    init { viewModelScope.launch { _state.value = PriceState(app.db.setup().unpriced()) } }

    fun type(text: String) { _state.value = _state.value.copy(typed = text) }
    fun back() { _state.value.let { if (it.at > 0) _state.value = it.openAt(it.at - 1) } }

    /** Saves what was typed, if anything, and moves on at once. A failure brings the item back. */
    fun next(onFail: () -> Unit) {
        val now = _state.value
        val item = now.item ?: return
        val paise = parseRupees(now.typed)?.takeIf { it > 0 }
        _state.value = (if (paise != null) now.priced(paise) else now).openAt(now.at + 1)
        if (paise != null && paise != item.pricePaise) app.scope.launch {
            try { app.shop.setPrice(item.id, paise) } catch (_: Exception) { _state.value = now; onFail() }
        }
    }
}

@Composable
fun PriceRoute(nav: NavController) {
    val app = kadai()
    val vm: PriceVm = viewModel { PriceVm(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.setup_not_saved)
    PriceScreen(state, app.prefs.language, onClose = { nav.popBackStack() }, onType = vm::type, onBack = vm::back, onNext = { vm.next { toasts.failed(failed) } })
}

@Composable
fun PriceScreen(state: PriceState, language: String, onClose: () -> Unit, onType: (String) -> Unit, onBack: () -> Unit, onNext: () -> Unit) {
    val item = state.item
    val total = state.items?.size ?: 0
    Page(stringResource(R.string.setup_price_title), onClose, Modifier.fillMaxSize(), actions = {
        if (item != null) Text(stringResource(R.string.setup_of, state.at + 1, total), Modifier.padding(end = 16.dp), style = MaterialTheme.typography.titleMedium, color = Ink.soft)
    }) {
        if (state.isOver) return@Page PricesOver(state.items.orEmpty(), onClose)
        if (item == null) return@Page
        Box(Modifier.fillMaxWidth().height(4.dp).background(Ink.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(state.at / total.toFloat()).background(Ink.brand)) }
        val slide = remember(state.at) { Animatable(0f) }
        LaunchedEffect(state.at) { slide.animateTo(1f, tween(160)) }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).graphicsLayer { translationX = (1 - slide.value) * 40.dp.toPx(); alpha = slide.value },
            Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            // The photo takes the room that is left, so the name and the price are whole on a short phone.
            if (item.photoPath != null || item.picture.isNotEmpty()) BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                if (maxHeight >= 64.dp) PackArt(item, Modifier.size(minOf(maxHeight, 168.dp)).clip(RoundedCornerShape(16.dp)).background(Ink.paper).padding(8.dp))
            }
            else PackSign(item.shape, Modifier.size(64.dp))
            Text(item.names(language).first, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.sizeLabel.isNotBlank()) Text(item.sizeLabel, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
            Text("₹" + state.typed.ifEmpty { " –" }, Modifier.padding(top = 4.dp), style = priceStyle(60.sp, if (state.typed.isEmpty()) Ink.soft else Ink.brand), maxLines = 1)
            Text(stringResource(item.priceOf()), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
        }
        Column(Modifier.fillMaxWidth().background(Ink.paper, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
            KeyPad(state.typed, onType, maxDigits = 6)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                if (state.at > 0) LineButton(stringResource(R.string.setup_previous), onBack)
                val hasPrice = (parseRupees(state.typed) ?: 0) > 0
                BigButton(stringResource(if (hasPrice) R.string.setup_next else R.string.setup_skip_item), onNext, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PricesOver(items: List<Product>, onClose: () -> Unit) {
    val left = items.count { it.pricePaise == 0L }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            RoundIcon(if (left == 0) Icons.Rounded.Check else Icons.Rounded.Sell)
            Text(
                if (left == 0) stringResource(R.string.setup_prices_done) else stringResource(R.string.setup_prices_some_left, left),
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
        }
        Foot { BigButton(stringResource(R.string.done), onClose) }
    }
}

private fun Product.priceOf(): Int = when {
    unit == SellUnit.KG -> R.string.setup_price_kg
    unit == SellUnit.LITRE -> R.string.setup_price_litre
    shape == PackShape.SARAM -> R.string.setup_price_sachet
    else -> R.string.setup_price_one
}
