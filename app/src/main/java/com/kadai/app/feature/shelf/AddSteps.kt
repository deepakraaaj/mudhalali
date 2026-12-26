package com.kadai.app.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupees
import com.kadai.app.feature.edit.Field
import com.kadai.app.feature.edit.cleanText
import com.kadai.app.feature.setup.BrandCard
import com.kadai.app.feature.setup.Option
import com.kadai.app.feature.setup.itemOf
import com.kadai.app.feature.setup.options
import com.kadai.app.feature.setup.sizeKey
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.label
import com.kadai.app.ui.names
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.rememberListen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/** Which brand, what price, what weight. After one is on the shelf the brands are shown again for the next, unless [onSaved] leads elsewhere. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSteps(product: Product, onClose: () -> Unit, onSaved: ((Long) -> Unit)? = null) {
    val app = kadai()
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.shelf_failed)
    val saved = stringResource(R.string.setup_have_it)
    val known by produceState<OtherBrands?>(null, product) { value = app.shop.otherBrands(app, product.category) }
    val options by produceState<List<Option>?>(null, known) {
        val list = known?.list ?: return@produceState
        val (item, names) = list.itemOf(product)
        flow { emitAll(app.db.shelf().packets(item, names)) }.collect { value = list.options(it, names) }
    }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.wall) {
        val brands = known
        val sizes = options
        if (brands != null && sizes != null) StepsContent(product, brands, sizes, app.prefs.language, onClose) { brand, paise, size, last ->
            if (last || onSaved != null) onClose()
            app.write(toasts, failed) {
                val id = app.shop.addSize(brands.list, product, brand, paise, size)
                withContext(Dispatchers.Main) { if (onSaved != null) onSaved(id) else toasts.say(saved) }
            }
        }
    }
}

private enum class Step(val label: Int) { BRAND(R.string.edit_brand), PRICE(R.string.steps_price), SIZE(R.string.steps_size) }

/** [onSave] is told whether there is nothing more to ask for: a brand that stands alone has no others. */
@Composable
fun StepsContent(product: Product, known: OtherBrands, options: List<Option>, language: String, onDone: () -> Unit, onSave: (BrandName, Long, String, Boolean) -> Unit) {
    val alone = known.list.standsAlone(product)
    var brand by rememberSaveable { mutableStateOf(if (alone || product.id == 0L && product.brand.isNotEmpty()) known.list.brandOf(product.nameEn, product.brand) else null) }
    var step by rememberSaveable { mutableStateOf(if (brand == null) Step.BRAND else Step.PRICE) }
    var price by rememberSaveable { mutableStateOf("") }
    val paise = parseRupees(price) ?: 0
    val name = brand?.let(known::named)
    val brandText = name?.let { if (language == "ta") it.ta else it.en }?.ifEmpty { stringResource(R.string.edit_brand_none) }
    Column(Modifier.fillMaxWidth().background(Ink.wall).imePadding().padding(horizontal = 16.dp).padding(bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            GoodsArt(options.firstOrNull { it.brand.equals(brand, true) }?.art ?: product, Modifier.size(56.dp))
            Column(Modifier.weight(1f)) {
                Text(product.copy(brand = "").names(language).first, style = MaterialTheme.typography.bodyMedium, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(when (step) { Step.BRAND -> R.string.edit_brand_q; Step.PRICE -> R.string.steps_price_q; Step.SIZE -> R.string.steps_size_q }), style = MaterialTheme.typography.titleLarge)
            }
        }
        // What was answered stays in sight, and a tap goes back to it.
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (s in Step.entries) {
                val answer = when (s) { Step.BRAND -> brandText; Step.PRICE -> paise.takeIf { it > 0 }?.rupees(); Step.SIZE -> null }
                val shape = RoundedCornerShape(10.dp)
                Text(
                    answer ?: stringResource(s.label),
                    Modifier.weight(1f).clip(shape).background(if (s == step) Ink.brand else if (s < step) Ink.brandSoft else Ink.paper)
                        .then(if (s < step && !(s == Step.BRAND && alone)) Modifier.clickable(role = Role.Button) { step = s } else Modifier).padding(horizontal = 6.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.labelMedium, color = if (s == step) Ink.paper else if (s < step) Ink.brand else Ink.soft, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (step) {
            Step.BRAND -> BrandStep(product, known, options, language, onDone) { brand = it; price = ""; step = Step.PRICE }
            Step.PRICE -> {
                Text("₹" + price.ifEmpty { " –" }, Modifier.fillMaxWidth(), style = priceStyle(52.sp, if (price.isEmpty()) Ink.soft else Ink.brand), textAlign = TextAlign.Center, maxLines = 1)
                KeyPad(price, { price = it }, maxDigits = 5)
                BigButton(stringResource(R.string.edit_next), { step = Step.SIZE }, enabled = paise > 0)
            }
            Step.SIZE -> SizeStep(product, known, options, name ?: BrandName("", ""), paise) { size ->
                onSave(name ?: BrandName("", ""), paise, size, alone)
                step = Step.BRAND; brand = null; price = ""
            }
        }
    }
}

/** Every brand side by side, with its price once the shop has it. */
@Composable
private fun BrandStep(product: Product, known: OtherBrands, options: List<Option>, language: String, onDone: () -> Unit, onBrand: (String) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    if (typing) return OtherBrandName(known.names, language, onBrand)
    // The one without a brand is always there to choose.
    val brands = options.groupBy { it.brand.lowercase() }.let { if ("" in it) it else it + ("" to emptyList()) }.toList()
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        val card = Modifier.fillMaxHeight().clip(RoundedCornerShape(14.dp))
        for (three in (brands + null).chunked(3)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            for (one in three) {
                if (one == null) { BrandCard(stringResource(R.string.shelf_other_brand), null, false, card.weight(1f).clickable(role = Role.Button) { typing = true }) {}; continue }
                val (key, all) = one
                val own = all.mapNotNull { it.product }
                val brand = all.firstOrNull()?.brand.orEmpty()
                val title = if (key.isEmpty()) stringResource(if (brands.size > 1) R.string.shelf_no_brand else R.string.edit_brand_none) else known.named(brand).let { if (language == "ta") it.ta else it.en }
                BrandCard(title, (all.firstOrNull { it.product != null } ?: all.firstOrNull())?.art ?: product.copy(brand = "", photoPath = null), own.isNotEmpty(), card.weight(1f).clickable(role = Role.Button) { onBrand(brand) }) {
                    if (own.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), Ink.greenText)
                        if (own.size == 1) PriceTag(own[0].pricePaise, size = 18.sp) else Text(stringResource(R.string.setup_have_some, own.size), style = MaterialTheme.typography.labelSmall, color = Ink.greenText)
                    }
                }
            }
            repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    LineButton(stringResource(R.string.done), onDone, Modifier.fillMaxWidth(), Icons.Rounded.Check)
}

@Composable
private fun OtherBrandName(brands: List<BrandName>, language: String, onBrand: (String) -> Unit) {
    var brand by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val listen = rememberListen { brand = cleanText(it.first(), 40) }
    Field(brand, { brand = it }, stringResource(R.string.edit_brand_new), max = 40) { focus.clearFocus() }
    LineButton(stringResource(R.string.edit_say), listen, Modifier.fillMaxWidth(), Icons.Rounded.Mic)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for (b in brands) (if (language == "ta") b.ta else b.en).let { name -> Choice(name, b.isCalled(brand.trim()), { brand = name; focus.clearFocus() }, Modifier.heightIn(min = 48.dp)) }
    }
    BigButton(stringResource(R.string.edit_next), { focus.clearFocus(); onBrand(cleanText(brand, 40)) }, enabled = brand.isNotBlank())
}

/** The weights this brand comes in. One the shop has shows its price now, which the new one takes the place of. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SizeStep(product: Product, known: OtherBrands, options: List<Option>, brand: BrandName, paise: Long, onSize: (String) -> Unit) {
    val own = options.filter { it.brand.equals(brand.en, true) && it.product != null }.associate { it.key to it.product!!.pricePaise }
    // Sold by its price, a packet is as big as its price says.
    val (byPrice, sizes) = known.list.sizesFor(product, options, brand.en).partition { it.startsWith("₹") }
    val packet = byPrice.firstOrNull { parseRupees(it.drop(1)) == paise }
    val loose = (listOf(product) + options.map { it.art }).firstOrNull { it.unit != SellUnit.PIECE }
    val offered = listOfNotNull(packet) + sizes + ""
    var size by rememberSaveable { mutableStateOf(packet ?: "".takeIf { offered.size == 1 }) }
    var typed by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (s in offered) {
            val title = if (s.isNotEmpty()) s else if (loose != null) stringResource(R.string.steps_loose, stringResource(loose.unit.label())) else stringResource(R.string.steps_no_size)
            Choice(own[sizeKey(s)]?.let { "$title  (${it.rupees()})" } ?: title, s == size && typed.isBlank(), { size = s; typed = ""; focus.clearFocus() }, Modifier.heightIn(min = 52.dp))
        }
    }
    Field(typed, { typed = it }, stringResource(R.string.edit_size), max = 20) { focus.clearFocus() }
    BigButton(stringResource(R.string.save), { onSize(typed.ifBlank { size.orEmpty() }) }, enabled = typed.isNotBlank() || size != null)
}
