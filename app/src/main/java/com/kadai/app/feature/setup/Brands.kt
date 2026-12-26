package com.kadai.app.feature.setup

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.feature.shelf.GoodsArt
import com.kadai.app.feature.shelf.holder
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.ui.Ink
import com.kadai.app.ui.priceStyle

/** One item in every brand and size it is sold in. [rows] hold places in [ReadyList.all]; the first row is the one without a brand. */
data class Family(val rows: List<BrandRow>) { val members = rows.flatMap { it.places } }
data class BrandRow(val nameEn: String, val nameTa: String, val places: List<Int>)

/** One kind of thing in a group, such as soap in bath goods. [items] are English names, and may come from other groups. */
data class Section(val aisle: Aisle, val nameEn: String, val nameTa: String, val items: List<String>)

fun Context.readSections(): List<Section> = assets.open("sections.tsv").bufferedReader().useLines { lines ->
    lines.filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }.map { (aisle, en, ta, items) -> Section(Aisle.valueOf(aisle), en, ta, items.split(',')) }.toList()
}

/** The ready list with brands and sizes filled in. A family is shown once, at its key; its other members are [hidden]. */
data class ReadyList(val all: List<StarterItem>, val families: Map<Int, Family> = emptyMap(), val hidden: Set<Int> = emptySet(), val sections: List<Section> = emptyList()) {
    /** Lays and Kurkure are asked for by brand, so each one stands by itself in front of its family. Its place, and the family's. */
    val front: Map<Int, Int> = families.filterKeys { all[it].aisle == Aisle.SNACK }.flatMap { (key, f) ->
        f.rows.drop(1).map { row -> (row.places.firstOrNull { all[it].rupees == 10L } ?: row.places.first()) to key }
    }.toMap()

    private val brands by lazy { families.values.flatMap { f -> f.rows.drop(1).flatMap { r -> r.places.flatMap { listOf(all[it].nameEn, all[it].nameTa) }.distinct().map { it.lowercase() to r.nameEn } } }.toMap() }
    /** The brand an item is asked for by: Red Label, though Brooke Bond makes it. */
    fun brandOf(name: String, brand: String) = brands[name.trim().lowercase()] ?: brand
}

fun Context.readReady() = withBrands(readStarter(), readBrands()).copy(sections = readSections())

/** [picture] is the photo of its packet, in every size. [known] is its name in the ready list, when that is not "Brand item". */
class Brand(val nameEn: String, val nameTa: String, val sizes: List<String>, val picture: String = "", val known: String = "")
class BrandChart(val group: String, val brands: List<Brand>)

/** Which brands make an item, and in which sizes, by the item's English name. */
fun parseBrands(lines: Sequence<String>): Map<String, BrandChart> = lines.filter { it.isNotBlank() && !it.startsWith("#") }.flatMap { line ->
    val (group, items, brands) = line.split('\t')
    val chart = BrandChart(group, brands.split(',').map { Brand(it.substringBefore('='), it.substringAfter('=').substringBefore(':'), it.substringAfter(':').substringBefore('#').substringBefore('@').split('/'), it.substringBefore('#').substringAfter('@', ""), it.substringAfter('#', "")) })
    items.split(',').map { it to chart }
}.toMap()

fun Context.readBrands() = assets.open("brands.tsv").bufferedReader().useLines { parseBrands(it) }

/** Small to big, with packets sold by their price first. A size the owner typed may have no number in it. */
fun inOrder(size: String) = if (size.startsWith("₹")) (size.drop(1).toDoubleOrNull() ?: 0.0) / 1000 else (size.takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0) * if (size.endsWith("kg") || size.endsWith("litre")) 1000 else 1

/** Loose goods as they come in a packet. */
private fun StarterItem.packet() = if (unit == SellUnit.PIECE) this else copy(unit = SellUnit.PIECE, shape = if (unit == SellUnit.LITRE) PackShape.BOTTLE else PackShape.BAG, packs = emptyList(), lowMilli = 5_000)

/** Adds each brand and size after the plain items, so the places of the plain ones do not move. An item already in the list is used as it is. */
fun withBrands(items: List<StarterItem>, charts: Map<String, BrandChart>): ReadyList {
    val all = items.toMutableList()
    val at = HashMap<String, Int>()
    fun key(name: String, size: String) = "${name.lowercase()}|$size"
    items.forEachIndexed { i, item -> at[key(item.nameEn, item.size)] = i; at[key(item.nameTa, item.size)] = i }
    val named = items.indices.groupBy { items[it].nameEn.lowercase() }
    val families = HashMap<Int, Family>()
    val hidden = HashSet<Int>()
    items.withIndex()
        // Chips from the sack are not the packets on the hooks.
        .filter { (_, i) -> i.brand.isEmpty() && !i.ticked && !(i.aisle == Aisle.SNACK && i.unit != SellUnit.PIECE) }
        .groupBy { it.value.nameEn }.values.filter { it.size > 1 || it[0].value.nameEn in charts }.forEach { same ->
        val brands = charts[same[0].value.nameEn]?.brands.orEmpty()
        val everySize = (same.map { it.value.size } + brands.flatMap { it.sizes }).distinct().sortedBy(::inOrder)
        val plain = (same.firstOrNull { it.value.unit == SellUnit.PIECE } ?: same[0]).value.packet()
        fun row(brandEn: String, brandTa: String, sizes: List<String>, picture: String = "", called: String = ""): BrandRow {
            val name = if (called.isNotEmpty()) called else if (brandEn.isEmpty()) plain.nameEn else "$brandEn ${plain.nameEn.replaceFirstChar { it.lowercase() }}"
            val nameTa = if (brandTa.isEmpty()) plain.nameTa else "$brandTa ${plain.nameTa}"
            // The list may know it by another English name: Aashirvaad atta is Aashirvaad wheat flour.
            val known = (if (called.isNotEmpty()) named.getValue(called.lowercase()).first() else sizes.firstNotNullOfOrNull { at[key(name, it)] ?: at[key(nameTa, it)] })?.let { all[it] }
            val own = named[(known?.nameEn ?: name).lowercase()].orEmpty().filter { brandEn.isNotEmpty() || it in same.map { s -> s.index } }
            return BrandRow(brandEn, brandTa, (own + sizes.map { size ->
                at[key(name, size)] ?: at.getOrPut(key(if (called.isNotEmpty()) known!!.nameTa else nameTa, size)) {
                    all += plain.copy(nameEn = known?.nameEn ?: name, nameTa = if (called.isNotEmpty()) known!!.nameTa else nameTa, brand = known?.brand ?: brandEn, size = size, picture = known?.picture.orEmpty().ifEmpty { picture })
                        // Small packets hang in strips. A ten rupee soap in its box does not.
                        .let { if (it.rupees in 1..20 && it.shape != PackShape.SARAM && it.shape != PackShape.BOX) it.copy(shape = PackShape.SARAM, packs = listOf(PackKind.SARAM to 10_000L), lowMilli = 10_000) else it }
                    all.lastIndex
                }
            }).distinct().sortedBy { inOrder(all[it].size) })
        }
        val family = Family(listOf(row("", "", everySize)) + brands.map { row(it.nameEn, it.nameTa, it.sizes, it.picture, it.known) })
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
    return have.map { Option(it.sizeLabel, brandOf(it.nameEn, it.brand), it, null) } + more.sortedBy { it.brand.isEmpty() }.map { Option(it.size, brandOf(it.nameEn, it.brand), null, it) }
}

/** A brand as a card with its picture, so brands stand side by side. [under] is its price, or how to add it. */
@Composable
fun BrandCard(name: String, art: Product?, marked: Boolean, modifier: Modifier, under: @Composable () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(14.dp)).background(if (marked) Ink.brandSoft else Ink.paper)
        .border(if (marked) 2.dp else 1.dp, if (marked) Ink.brand else Ink.line, RoundedCornerShape(14.dp)).padding(horizontal = 6.dp, vertical = 8.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
) {
    if (art == null) Icon(Icons.Rounded.Add, null, Modifier.size(56.dp).padding(12.dp), Ink.brand)
    else if (art.brand.isNotEmpty() && art.picture.isEmpty() && art.photoPath == null && art.holder == null) BrandLetter(name) else GoodsArt(art, Modifier.size(56.dp))
    Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    under()
}

private val LETTER_COLORS = listOf(0xFFB3261E, 0xFF1F5FA8, 0xFF2E7D43, 0xFF8A4B12, 0xFF6A3D9A, 0xFF0B7285, 0xFFAD1F63, 0xFF4B5563).map { Color(it) }

/** A brand without a photo is told apart by its first letter, always in the same colour. */
@Composable
private fun BrandLetter(name: String) = Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(LETTER_COLORS[name.lowercase().hashCode().mod(LETTER_COLORS.size)]), Alignment.Center) {
    // A Tamil letter may be made of more than one character.
    val letter = name.take(1) + name.drop(1).takeWhile { it.category.code.startsWith("M") }
    Text(letter, style = priceStyle(28.sp, Color.White), maxLines = 1)
}
