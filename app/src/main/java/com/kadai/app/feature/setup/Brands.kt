package com.kadai.app.feature.setup

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kadai.app.feature.shelf.GoodsArt
import com.kadai.app.R
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.PriceTag

/** One item in every brand and size it is sold in. [rows] hold places in [ReadyList.all]; the first row is the one without a brand. */
data class Family(val rows: List<BrandRow>) { val members = rows.flatMap { it.places } }
data class BrandRow(val nameEn: String, val nameTa: String, val places: List<Int>)

/** The ready list with brands and sizes filled in. A family is shown once, at its key; its other members are [hidden]. */
data class ReadyList(val all: List<StarterItem>, val families: Map<Int, Family> = emptyMap(), val hidden: Set<Int> = emptySet()) {
    /** Lays and Kurkure are asked for by brand, so each one stands by itself in front of its family. Its place, and the family's. */
    val front: Map<Int, Int> = families.filterKeys { all[it].aisle == Aisle.SNACK }.flatMap { (key, f) ->
        f.rows.drop(1).map { row -> (row.places.firstOrNull { all[it].rupees == 10L } ?: row.places.first()) to key }
    }.toMap()
}

/** [picture] is the photo of its packet, in every size. */
class Brand(val nameEn: String, val nameTa: String, val sizes: List<String>, val picture: String = "")
class BrandChart(val group: String, val brands: List<Brand>)

/** Which brands make an item, and in which sizes, by the item's English name. */
fun parseBrands(lines: Sequence<String>): Map<String, BrandChart> = lines.filter { it.isNotBlank() && !it.startsWith("#") }.flatMap { line ->
    val (group, items, brands) = line.split('\t')
    val chart = BrandChart(group, brands.split(',').map { Brand(it.substringBefore('='), it.substringAfter('=').substringBefore(':'), it.substringAfter(':').substringBefore('@').split('/'), it.substringAfter('@', "")) })
    items.split(',').map { it to chart }
}.toMap()

fun Context.readBrands() = assets.open("brands.tsv").bufferedReader().useLines { parseBrands(it) }

/** Small to big, with packets sold by their price first. A size the owner typed may have no number in it. */
fun inOrder(size: String) = if (size.startsWith("₹")) (size.drop(1).toDoubleOrNull() ?: 0.0) / 1000 else (size.takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0) * if (size.endsWith("kg") || size.endsWith("litre")) 1000 else 1

/** Adds each brand and size after the plain items, so the places of the plain ones do not move. An item already in the list is used as it is. */
fun withBrands(items: List<StarterItem>, charts: Map<String, BrandChart>): ReadyList {
    val all = items.toMutableList()
    val at = HashMap<String, Int>()
    fun key(name: String, size: String) = "${name.lowercase()}|$size"
    items.forEachIndexed { i, item -> at[key(item.nameEn, item.size)] = i; at[key(item.nameTa, item.size)] = i }
    val families = HashMap<Int, Family>()
    val hidden = HashSet<Int>()
    items.withIndex().filter { (_, i) -> i.nameEn in charts && i.brand.isEmpty() && i.unit == SellUnit.PIECE && i.size.isNotEmpty() }.groupBy { it.value.nameEn }.values.forEach { same ->
        val chart = charts.getValue(same[0].value.nameEn)
        val everySize = (same.map { it.value.size } + chart.brands.flatMap { it.sizes }).distinct().sortedBy(::inOrder)
        fun row(brandEn: String, brandTa: String, sizes: List<String>, picture: String = ""): BrandRow {
            val plain = same[0].value
            val name = if (brandEn.isEmpty()) plain.nameEn else "$brandEn ${plain.nameEn.replaceFirstChar { it.lowercase() }}"
            val nameTa = if (brandTa.isEmpty()) plain.nameTa else "$brandTa ${plain.nameTa}"
            // The list may know it by another English name: Aashirvaad atta is Aashirvaad wheat flour.
            val known = sizes.firstNotNullOfOrNull { at[key(name, it)] ?: at[key(nameTa, it)] }?.let { all[it] }
            return BrandRow(brandEn, brandTa, sizes.map { size ->
                at[key(name, size)] ?: at.getOrPut(key(nameTa, size)) {
                    all += plain.copy(nameEn = known?.nameEn ?: name, nameTa = nameTa, brand = brandEn, size = size, picture = known?.picture.orEmpty().ifEmpty { picture })
                        // Small packets hang in strips.
                        .let { if (it.rupees > 0 && it.shape != PackShape.SARAM) it.copy(shape = PackShape.SARAM, packs = listOf(PackKind.SARAM to 10_000L), lowMilli = 10_000) else it }
                    all.lastIndex
                }
            })
        }
        val family = Family(listOf(row("", "", everySize)) + chart.brands.map { row(it.nameEn, it.nameTa, it.sizes, it.picture) })
        families[same[0].index] = family
        hidden += family.members - same[0].index
    }
    return ReadyList(all, families, hidden)
}

/** The item's plain name, and every name it goes by with a brand: Aashirvaad atta is wheat flour. An item that is not in the list loses its brand's name. */
fun ReadyList.itemOf(product: Product): Pair<String, List<String>> {
    val at = familyOf(product)
    val item = at?.let { all[it].nameEn } ?: if (product.brand.isEmpty()) product.nameEn else product.nameEn.replaceFirst("${product.brand} ", "", ignoreCase = true)
    return item to at?.let { families.getValue(it) }?.members.orEmpty().flatMap { listOf(all[it].nameEn, all[it].nameTa) }.distinct() + item + product.nameEn
}

/** The family [product] belongs to, by its English or Tamil name. A snack may carry only its brand's name: "Lay's". */
fun ReadyList.familyOf(product: Product): Int? {
    fun plain(name: String) = name.trim().lowercase().replace(quotes, "")
    val mine = listOf(product.nameEn, product.nameTa).filter { it.isNotBlank() }.map(::plain)
    return families.entries.firstOrNull { (key, f) ->
        f.members.any { plain(all[it].nameEn) in mine || plain(all[it].nameTa) in mine } ||
            key in front.values && f.rows.drop(1).any { plain(it.nameEn) in mine || plain(it.nameTa) in mine }
    }?.key
}

/** What [search] finds in the ready list, each name once, leaving out what is on the [shelf]. Names that begin with it come first. */
fun ReadyList.find(search: String, shelf: Map<String, Long>): List<StarterItem> = PickState(all, search = search, families = families, hidden = hidden, front = front).visible
    // A family stays while any brand or size of it is missing.
    .filter { i -> (families[i]?.members ?: listOf(i)).any { all[it].priceIn(shelf) == null } }.map { all[it] }.distinctBy { it.nameEn }
    .sortedBy { item -> listOf(item.nameEn, item.nameTa).none { name -> name.lowercase().split(' ').any { it.startsWith(search.trim().lowercase().substringBefore(' ')) } } }

/** One brand in one size: [product] when the shop has it, otherwise [starter], ready to add. */
class Option(val size: String, val brand: String, val product: Product?, val starter: StarterItem?) {
    val key = sizeKey(size)
    val art get() = product ?: starter!!.product()
}

fun sizeKey(size: String) = size.filterNot { it == ' ' }.lowercase()

/** The item in every brand and size: what the shop [have], then the rest of the ready list, brands before the one without. */
fun ReadyList.options(have: List<Product>, names: List<String>): List<Option> {
    val shelf = have.map { ShelfName(it.nameEn, it.nameTa, it.sizeLabel, it.pricePaise) }.shelfPrices()
    val more = all.filter { it.nameEn in names && (it.size.isNotEmpty() || it.unit != SellUnit.PIECE) && it.priceIn(shelf) == null }
    return have.map { Option(it.sizeLabel, it.brand, it, null) } + more.sortedBy { it.brand.isEmpty() }.map { Option(it.size, it.brand, null, it) }
}

/** A brand as a card with its picture, so brands stand side by side. [under] is its price, or how to add it. */
@Composable
fun BrandCard(name: String, art: Product?, marked: Boolean, modifier: Modifier, under: @Composable () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(14.dp)).background(if (marked) Ink.brandSoft else Ink.paper)
        .border(if (marked) 2.dp else 1.dp, if (marked) Ink.brand else Ink.line, RoundedCornerShape(14.dp)).padding(horizontal = 6.dp, vertical = 8.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
) {
    if (art == null) Icon(Icons.Rounded.Add, null, Modifier.size(56.dp).padding(12.dp), Ink.brand) else GoodsArt(art, Modifier.size(56.dp))
    Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    under()
}

/** The sizes on top, and under them every brand that comes in the open size, with its price once the shop has it. */
@Composable
fun FamilySheet(state: PickState, family: Family, language: String, onToggle: (Int) -> Unit, onOwned: (Int) -> Unit, onDone: () -> Unit, onOther: (Product) -> Unit = {}) = Column(Modifier.fillMaxWidth()) {
    // The item as the ready list has it, in its usual size.
    val plain = state.all[family.rows.first().places.min()]
    val sizes = family.rows.first().places.map { state.all[it].size }
    var size by rememberSaveable { mutableStateOf(plain.size) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        GoodsArt(plain.product(), Modifier.size(52.dp))
        Text(if (language == "ta") plain.nameTa else plain.nameEn, style = MaterialTheme.typography.titleLarge)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
        for (s in sizes) {
            val chosen = family.members.count { it in state.chosen && state.all[it].size == s }
            Choice(if (chosen > 0) "$s  ($chosen)" else s, s == size, { size = s }, Modifier.heightIn(min = 48.dp))
        }
    }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        // Known brands first: that is what most packets are.
        val here = (family.rows.drop(1) + family.rows.first()).mapNotNull { row -> row.places.firstOrNull { state.all[it].size == size }?.let { row to it } }
        for (three in here.chunked(3)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            for ((row, i) in three) {
                val have = i in state.onShelf
                val chosen = i in state.chosen
                BrandCard(
                    if (row.nameEn.isEmpty()) stringResource(R.string.shelf_no_brand) else if (language == "ta") row.nameTa else row.nameEn, state.all[i].product(), chosen,
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).then(if (have) Modifier.clickable(role = Role.Button) { onOwned(i) } else Modifier.toggleable(chosen, role = Role.Checkbox, onValueChange = { onToggle(i) })),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (have) PriceTag(state.prices[i] ?: 0)
                        Icon(
                            if (have) Icons.Rounded.Check else if (chosen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(26.dp),
                            if (have) Ink.greenText else if (chosen) Ink.brand else Ink.soft,
                        )
                    }
                }
            }
            repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
        }
        LineButton(stringResource(R.string.shelf_other_brand), { onOther(plain.copy(size = size).product()) }, Modifier.fillMaxWidth(), Icons.Rounded.Add)
    }
    BigButton(stringResource(R.string.done), onDone, Modifier.padding(16.dp))
}
