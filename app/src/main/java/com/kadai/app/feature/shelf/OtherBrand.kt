package com.kadai.app.feature.shelf

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kadai.app.R
import com.kadai.app.data.Product
import com.kadai.app.data.Shop
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupeeSize
import com.kadai.app.feature.edit.Field
import com.kadai.app.feature.edit.cleanText
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.setup.Option
import com.kadai.app.feature.setup.ReadyList
import com.kadai.app.feature.setup.familyOf
import com.kadai.app.feature.setup.itemOf
import com.kadai.app.feature.setup.options
import com.kadai.app.feature.setup.readBrands
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.sizeKey
import com.kadai.app.feature.setup.withBrands
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.names
import com.kadai.app.ui.rememberListen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A brand in both languages. One the owner typed is the same in both. */
data class BrandName(val en: String, val ta: String) { fun isCalled(name: String) = en.equals(name, true) || ta.equals(name, true) }

class OtherBrands(val list: ReadyList, val names: List<BrandName>) {
    fun named(typed: String) = cleanText(typed, 40).let { clean -> names.firstOrNull { it.isCalled(clean) } ?: BrandName(clean, clean) }
}

/** Every brand the shop may mean for something in [group]: its own first, then those of the ready list. */
suspend fun Shop.otherBrands(context: Context, group: String): OtherBrands = withContext(Dispatchers.IO) {
    val starters = context.readStarter()
    val charts = context.readBrands()
    val known = charts.values.flatMap { c -> c.brands.map { BrandName(it.nameEn, it.nameTa) } }.distinctBy { it.en.lowercase() }
    val here = db.shelf().brands(group).first().map { it.name } + charts.values.filter { it.group == group }.flatMap { c -> c.brands.map { it.nameEn } } + starters.filter { it.aisle.name == group }.map { it.brand }
    OtherBrands(withBrands(starters, charts), here.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.map { name -> known.firstOrNull { it.isCalled(name) } ?: BrandName(name, name) })
}

/** Vegetables and fruit have no brands. */
val Product.mayHaveBrands get() = category != Aisle.VEG.name && category != Aisle.FRUIT.name

/** [product] from another maker, not on the shelf yet. The two are found together by their names, so the new one is "Brand item". */
fun ReadyList.fromBrand(product: Product, brand: BrandName, size: String): Product {
    val item = itemOf(product).first
    val own = familyOf(product)?.let { all[it].nameTa } ?: product.nameTa.let { ta -> all.firstOrNull { it.nameEn.equals(item, true) }?.nameTa ?: ta.removePrefix("${product.brand} ") }
    val clean = rupeeSize(cleanText(size, 20))
    return product.copy(
        id = 0, barcode = null, nameEn = if (brand.en.isEmpty()) item else "${brand.en} ${item.replaceFirstChar { it.lowercase() }}", nameTa = if (own.isBlank()) "" else "${brand.ta} $own".trim(), brand = brand.en, sizeLabel = clean,
        photoPath = null, picture = "", pricePaise = if (clean.startsWith("₹")) parseRupees(clean.drop(1)) ?: 0 else 0, mrpPaise = null, costPaise = null, supplierId = null,
    )
}

/** The same brand and size, when the shop has it or the ready list knows it. */
suspend fun Shop.sameAs(new: Product, list: ReadyList): Option? = list.itemOf(new).let { (item, names) ->
    list.options(db.shelf().packets(item, names).first(), names).firstOrNull { it.brand.equals(new.brand, true) && it.key == sizeKey(new.sizeLabel) }
}

/** Asks for the brand and size, then the price, and puts it beside [product]. An item the shop already has opens instead. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtherBrand(product: Product, onClose: () -> Unit, onOpen: (Long) -> Unit) {
    val app = kadai()
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.shelf_failed)
    val already = stringResource(R.string.edit_already)
    val brands by produceState<OtherBrands?>(null, product.category) { value = app.shop.otherBrands(app, product.category) }
    var new by remember { mutableStateOf<Daily?>(null) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = if (new == null) Ink.wall else Ink.paper) {
        val asked = new
        if (asked != null) DailySheet(asked, app.prefs.language) { paise ->
            onClose()
            app.write(toasts, failed) {
                val id = if (asked.starter != null) app.shop.setDaily(asked, paise)
                else app.shop.saveProduct(asked.product.copy(pricePaise = paise), app.shop.packs(product.id).first().filter { asked.product.sizeLabel == product.sizeLabel }.map { it.copy(id = 0, pricePaise = null, barcode = null) })
                withContext(Dispatchers.Main) { onOpen(id) }
            }
        } else BrandQuestion(product, brands?.names.orEmpty(), app.prefs.language) { brand, size ->
            val known = brands ?: return@BrandQuestion
            scope.launch {
                val made = known.list.fromBrand(product, known.named(brand), size)
                val same = app.shop.sameAs(made, known.list)
                if (same?.product != null) { onClose(); toasts.warn(already); onOpen(same.product.id) }
                else new = same?.starter?.let { Daily(it.product(), it) } ?: Daily(made)
            }
        }
    }
}

@Composable
fun BrandQuestion(product: Product, brands: List<BrandName>, language: String, onNext: (brand: String, size: String) -> Unit) {
    var brand by rememberSaveable { mutableStateOf("") }
    var size by rememberSaveable { mutableStateOf(product.sizeLabel) }
    val focus = LocalFocusManager.current
    val listen = rememberListen { brand = cleanText(it.first(), 40) }
    Column(Modifier.fillMaxWidth().background(Ink.wall).imePadding().padding(horizontal = 16.dp).padding(bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GoodsArt(product, Modifier.size(52.dp))
            Column {
                Text(product.names(language).first, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
                Text(stringResource(R.string.edit_brand_q), style = MaterialTheme.typography.titleLarge)
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            Field(brand, { brand = it }, stringResource(R.string.edit_brand_new), max = 40) { focus.clearFocus() }
            LineButton(stringResource(R.string.edit_say), listen, Modifier.fillMaxWidth(), Icons.Rounded.Mic)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                for (b in brands) (if (language == "ta") b.ta else b.en).let { name -> Choice(name, b.isCalled(brand.trim()), { brand = name; focus.clearFocus() }, Modifier.heightIn(min = 48.dp)) }
            }
            Field(size, { size = it }, stringResource(R.string.edit_size), max = 20) { focus.clearFocus() }
        }
        // The same thing again is not a new item. Another size may have no brand.
        BigButton(stringResource(R.string.edit_next), { onNext(brand, size) }, enabled = brand.isNotBlank() || sizeKey(size) != sizeKey(product.sizeLabel))
    }
}
