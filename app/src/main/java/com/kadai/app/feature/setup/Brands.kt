package com.kadai.app.feature.setup

import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kadai.app.R
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PriceTag

/** One item in every brand and size it is sold in. [rows] hold places in [ReadyList.all]; the first row is the one without a brand. */
data class Family(val rows: List<BrandRow>) { val members = rows.flatMap { it.places } }
data class BrandRow(val nameEn: String, val nameTa: String, val places: List<Int>)

/** The ready list with brands and sizes filled in. A family is shown once, at its key; its other members are [hidden]. */
data class ReadyList(val all: List<StarterItem>, val families: Map<Int, Family> = emptyMap(), val hidden: Set<Int> = emptySet())

class Brand(val nameEn: String, val nameTa: String, val sizes: List<String>)
class BrandChart(val group: String, val brands: List<Brand>)

/** Which brands make an item, and in which sizes, by the item's English name. */
fun parseBrands(lines: Sequence<String>): Map<String, BrandChart> = lines.filter { it.isNotBlank() && !it.startsWith("#") }.flatMap { line ->
    val (group, items, brands) = line.split('\t')
    val chart = BrandChart(group, brands.split(',').map { Brand(it.substringBefore('='), it.substringAfter('=').substringBefore(':'), it.substringAfter(':').split('/')) })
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
        fun row(brandEn: String, brandTa: String, sizes: List<String>): BrandRow {
            val plain = same[0].value
            val name = if (brandEn.isEmpty()) plain.nameEn else "$brandEn ${plain.nameEn.replaceFirstChar { it.lowercase() }}"
            val nameTa = if (brandTa.isEmpty()) plain.nameTa else "$brandTa ${plain.nameTa}"
            // The list may know it by another English name: Aashirvaad atta is Aashirvaad wheat flour.
            val known = sizes.firstNotNullOfOrNull { at[key(name, it)] ?: at[key(nameTa, it)] }?.let { all[it] }
            return BrandRow(brandEn, brandTa, sizes.map { size ->
                at[key(name, size)] ?: at.getOrPut(key(nameTa, size)) {
                    all += plain.copy(nameEn = known?.nameEn ?: name, nameTa = nameTa, brand = brandEn, size = size, picture = known?.picture.orEmpty())
                        // Small packets hang in strips.
                        .let { if (it.rupees > 0) it.copy(shape = PackShape.SARAM, packs = listOf(PackKind.SARAM to 10_000L), lowMilli = 10_000) else it }
                    all.lastIndex
                }
            })
        }
        val family = Family(listOf(row("", "", everySize)) + chart.brands.map { row(it.nameEn, it.nameTa, it.sizes) })
        families[same[0].index] = family
        hidden += family.members - same[0].index
    }
    return ReadyList(all, families, hidden)
}

/** The item's plain name, and every name it goes by with a brand: Aashirvaad atta is wheat flour. An item that is not in the list loses its brand's name. */
fun ReadyList.itemOf(product: Product): Pair<String, List<String>> {
    val names = families.mapValues { (_, f) -> f.members.map { all[it].nameEn }.distinct() }
    val at = names.entries.firstOrNull { (_, all) -> all.any { it.equals(product.nameEn, ignoreCase = true) } }
    val item = at?.let { all[it.key].nameEn } ?: if (product.brand.isEmpty()) product.nameEn else product.nameEn.replaceFirst("${product.brand} ", "", ignoreCase = true)
    return item to at?.value.orEmpty() + item + product.nameEn
}

/** The sizes on top, and under them every brand that comes in the open size, with its price once the shop has it. */
@Composable
fun FamilySheet(state: PickState, family: Family, language: String, onToggle: (Int) -> Unit, onDone: () -> Unit) = Column(Modifier.fillMaxWidth()) {
    // The item as the ready list has it, in its usual size.
    val plain = state.all[family.rows.first().places.min()]
    val sizes = family.rows.first().places.map { state.all[it].size }
    var size by rememberSaveable { mutableStateOf(plain.size) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        PackArt(plain.product(), Modifier.size(52.dp))
        Text(if (language == "ta") plain.nameTa else plain.nameEn, style = MaterialTheme.typography.titleLarge)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
        for (s in sizes) {
            val chosen = family.members.count { it in state.chosen && state.all[it].size == s }
            Choice(if (chosen > 0) "$s  ($chosen)" else s, s == size, { size = s }, Modifier.heightIn(min = 48.dp))
        }
    }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        // Known brands first: that is what most packets are.
        for (row in family.rows.drop(1) + family.rows.first()) {
            val i = row.places.firstOrNull { state.all[it].size == size } ?: continue
            val have = i in state.onShelf
            val chosen = i in state.chosen
            HorizontalDivider(color = Ink.line)
            Row(
                Modifier.fillMaxWidth().background(if (chosen) Ink.brandSoft else Ink.paper).toggleable(chosen || have, enabled = !have, role = Role.Checkbox, onValueChange = { onToggle(i) })
                    .heightIn(min = 58.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Text(if (row.nameEn.isEmpty()) stringResource(R.string.shelf_no_brand) else if (language == "ta") row.nameTa else row.nameEn, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (have) PriceTag(state.prices[i] ?: 0)
                Icon(
                    if (have) Icons.Rounded.Check else if (chosen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(26.dp),
                    if (have) Ink.greenText else if (chosen) Ink.brand else Ink.soft,
                )
            }
        }
    }
    BigButton(stringResource(R.string.done), onDone, Modifier.padding(16.dp))
}
