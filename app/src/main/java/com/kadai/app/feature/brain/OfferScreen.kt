package com.kadai.app.feature.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.Offer
import com.kadai.app.data.Product
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import com.kadai.app.ui.Pose
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [lastDay] is the earliest date among stock that can still be sold; an offer never runs past it. */
data class OfferState(
    val today: Long, val shopName: String, val product: Product, val qtyMilli: Long, val lastDay: Long?, val costPaise: Long?,
    val idea: OfferIdea?, val running: Offer?, val allExpired: Boolean = false,
) {
    val topPaise get() = minOf(product.pricePaise, product.mrpPaise?.takeIf { it > 0 } ?: product.pricePaise)
}

class OfferModel(private val app: KadaiApp, private val productId: Long) : ViewModel() {
    private val shop = app.shop
    val state = combine(shop.product(productId), shop.batches(productId), shop.offer(productId)) { product, batches, running ->
        val today = shop.today()
        val good = batches.filter { it.expiryDay == null || it.expiryDay >= today }
        val first = good.filter { it.expiryDay != null }.minByOrNull { it.expiryDay!! }
        // Everything with that same first date, or all of it when there are no dates.
        val qty = good.filter { it.expiryDay == first?.expiryDay }.sumOf { it.qtyMilli }
        val cost = first?.costPaise ?: product?.costPaise
        product?.let {
            OfferState(
                today, app.prefs.shopName, it, qty, first?.expiryDay, cost,
                suggestOffer(it.pricePaise, it.mrpPaise, cost, first?.expiryDay?.minus(today) ?: 30, qty), running, good.isEmpty() && batches.isNotEmpty(),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), null)

    fun start(unitPaise: Long, untilDay: Long, onError: () -> Unit, onDone: () -> Unit) = app.write(onError) { shop.startOffer(productId, unitPaise, untilDay); onDone() }
    fun end(onError: () -> Unit, onDone: () -> Unit = {}) = app.write(onError) { shop.endOffer(productId); onDone() }
}

@Composable
fun OfferScreen(nav: NavController, productId: Long) {
    val app = kadai()
    val model = viewModel { OfferModel(app, productId) }
    val state = model.state.collectAsStateWithLifecycle().value ?: return
    val toasts = LocalToasts.current
    val words = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val fail = { toasts.failed(words.getString(R.string.brain_error)) }
    OfferPage(
        state, moneyVisible(), layer, nav::popBackStack,
        onStart = { unit, until -> model.start(unit, until, fail) { toasts.say(words.getString(R.string.brain_started)) { model.end(fail) } } },
        onEnd = { o -> model.end(fail) { toasts.say(words.getString(R.string.brain_ended)) { model.start(o.offerPaise, o.untilDay, fail) {} } } },
        onShare = {
            scope.launch { try { sharePoster(context, layer, productId) } catch (e: CancellationException) { throw e } catch (_: Exception) { fail() } }
        },
        onSetPrice = { nav.navigate(Go.edit(productId)) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfferPage(
    s: OfferState, showMoney: Boolean, layer: GraphicsLayer = rememberGraphicsLayer(), onBack: () -> Unit = {}, onStart: (Long, Long) -> Unit = { _, _ -> },
    onEnd: (Offer) -> Unit = {}, onShare: () -> Unit = {}, onSetPrice: () -> Unit = {},
) = Page(stringResource(R.string.brain_offer_title), onBack, Modifier.fillMaxSize()) {
    if (s.product.pricePaise <= 0) return@Page Empty(stringResource(R.string.brain_no_price), pose = Pose.POINT, action = stringResource(R.string.brain_set_price), onAction = onSetPrice)
    if (s.allExpired) return@Page Empty(stringResource(R.string.brain_all_expired))

    val running = s.running
    val count = if (running != null) bundleOf(running.offerPaise) else s.idea?.count ?: 1
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    var total by rememberSaveable { mutableStateOf(s.idea?.totalPaise ?: s.topPaise) }
    val nearest = s.lastDay ?: (s.today + 30)
    var until by rememberSaveable { mutableStateOf(minOf(nearest, s.today + 7)) }

    val shownTotal = running?.let { it.offerPaise * count } ?: total
    val shownUntil = running?.untilDay ?: until
    val normal = running?.normalPaise ?: s.topPaise
    val valid = running != null || (total > 0 && total < s.topPaise * count)

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Poster(s.product, count, shownTotal, normal, shownUntil, s.shopName, layer, Modifier.widthIn(max = if (running == null) 200.dp else 320.dp).clip(RoundedCornerShape(12.dp)))
        if (running == null) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                StepKey(Icons.Rounded.Remove, stringResource(R.string.brain_less), total > 100) { typed = null; total = (total - 1) / 100 * 100 }
                Column(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Ink.paper).clickable(role = Role.Button) { typed = if (typed == null) "" else null }
                        .widthIn(min = 150.dp).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    if (count > 1) Text(stringResource(R.string.brain_bundle, count), style = MaterialTheme.typography.bodySmall)
                    Text(total.rupees(), style = priceStyle(44.sp))
                }
                StepKey(Icons.Rounded.Add, stringResource(R.string.brain_add), total + 100 < s.topPaise * count) { typed = null; total = total / 100 * 100 + 100 }
            }
            typed?.let { t -> KeyPad(t, { typed = it; total = parseRupees(it) ?: 0 }, decimals = 0) }
            Notes(s, total, count, valid, showMoney)
            Text(stringResource(R.string.brain_till_when), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                for (day in listOf(s.today + 2, s.today + 7, s.today + 14, nearest).filter { it <= nearest }.distinct().sorted()) {
                    Choice(dateWords(day, appLocale), until == day, { until = day }, Modifier.heightIn(min = 48.dp))
                }
            }
        } else LineButton(stringResource(R.string.brain_end_offer), { onEnd(running) }, Modifier.fillMaxWidth())
    }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
        if (running == null) BigButton(stringResource(R.string.brain_start_offer), { onStart(total / count, until) }, enabled = valid)
        else BigButton(stringResource(R.string.brain_share_poster), onShare, icon = Icons.Rounded.Share)
    }
}

/** What this price brings back, and any reason to think again. */
@Composable
private fun Notes(s: OfferState, total: Long, count: Int, valid: Boolean, showMoney: Boolean) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    val centre = TextAlign.Center
    if (!valid) {
        Text(stringResource(if (s.idea == null) R.string.brain_no_room else R.string.brain_too_high, (s.topPaise * count).rupees()), style = MaterialTheme.typography.bodyMedium, color = Ink.amberText, textAlign = centre)
        return@Column
    }
    if (s.qtyMilli > 0) {
        val back = amountFor(total / count, s.qtyMilli).wholeRupees()
        Text(stringResource(R.string.brain_back_if, back, LocalResources.current.stock(s.qtyMilli, s.product.unit)), style = MaterialTheme.typography.titleSmall, color = Ink.greenText, textAlign = centre)
        if (s.lastDay != null) Text(stringResource(R.string.brain_else_zero), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
    }
    if (showMoney && s.costPaise != null && total < s.costPaise * count) {
        Text(stringResource(R.string.brain_below_cost), style = MaterialTheme.typography.bodyMedium, color = Ink.amberText, textAlign = centre)
    }
}
