package com.kadai.app.feature.setup

import android.content.Context
import androidx.annotation.StringRes
import androidx.room.withTransaction
import com.kadai.app.R
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.Shop
import com.kadai.app.domain.parseQty
import com.kadai.app.feature.shelf.counterTotal
import com.kadai.app.domain.rupeeSize

/** The groups of the ready list, in the order they are shown. Names match the first column of starter.tsv. */
enum class Aisle(@StringRes val label: Int) {
    RICE(R.string.setup_aisle_rice), DAL(R.string.setup_aisle_dal), MILLET(R.string.setup_aisle_millet),
    FLOUR(R.string.setup_aisle_flour), SUGAR(R.string.setup_aisle_sugar), MASALA(R.string.setup_aisle_masala),
    SPICE(R.string.setup_aisle_spice), OIL(R.string.setup_aisle_oil), DAIRY(R.string.setup_aisle_dairy),
    BAKERY(R.string.setup_aisle_bakery), BISCUIT(R.string.setup_aisle_biscuit), SNACK(R.string.setup_aisle_snack),
    SWEET(R.string.setup_aisle_sweet), TEA(R.string.setup_aisle_tea), DRINK(R.string.setup_aisle_drink),
    NOODLE(R.string.setup_aisle_noodle), PICKLE(R.string.setup_aisle_pickle), DRYFRUIT(R.string.setup_aisle_dryfruit),
    VEG(R.string.setup_aisle_veg), FRUIT(R.string.setup_aisle_fruit), BATH(R.string.setup_aisle_bath),
    WASH(R.string.setup_aisle_wash), CLEAN(R.string.setup_aisle_clean), POOJA(R.string.setup_aisle_pooja),
    STATIONERY(R.string.setup_aisle_stationery), BABY(R.string.setup_aisle_baby), HOME(R.string.setup_aisle_home),
}

/** One line of the ready list. [brand] is only filled when the name itself is a brand people ask for. */
data class StarterItem(
    val aisle: Aisle, val nameEn: String, val nameTa: String, val brand: String, val size: String, val unit: SellUnit,
    val shape: PackShape, val color: Int, val packs: List<Pair<PackKind, Long>>, val trackExpiry: Boolean, val lowMilli: Long, val picture: String = "",
) {
    /** What people call the kind of thing, so "candy" finds Eclairs too. */
    private val kind = when {
        aisle == Aisle.SWEET && shape == PackShape.JAR -> "candy toffee mittai மிட்டாய்"
        aisle == Aisle.SWEET && shape == PackShape.BOX && unit == SellUnit.PIECE -> "candy chocolate சாக்லேட்"
        aisle == Aisle.SNACK && shape == PackShape.SARAM -> "chips சிப்ஸ்"
        else -> ""
    }
    private val words = "$nameEn $nameTa $brand $size $kind".lowercase().replace(quotes, "")
    fun matches(search: String) = rupeeSize(search).lowercase().replace(quotes, "").split(' ').all { it in words }
    fun isIn(shelf: Set<String>) = shelfKey(nameEn, size) in shelf || shelfKey(nameTa, size) in shelf

    /** What a packet sold by its price costs: 10 for "₹10", otherwise 0. */
    val rupees = size.substringAfter('₹', "0").toLong()

    /** Vegetables, fruit and candy in jars have no brand or weight to ask for: a tap is enough. */
    val ticked = aisle == Aisle.VEG || aisle == Aisle.FRUIT || aisle == Aisle.SWEET && unit == SellUnit.PIECE && size.isEmpty() && (shape == PackShape.JAR || shape == PackShape.BOX)

    /** What [shelf] says about it, or null when the shop does not have it. */
    fun <T> priceIn(shelf: Map<String, T>): T? = shelf[shelfKey(nameEn, size)] ?: shelf[shelfKey(nameTa, size)]

    fun product() = Product(
        // A strip is low when a quarter of the last one is left, not while a full one hangs there.
        lowMilli = packs.firstOrNull { shape == PackShape.SARAM && it.first == PackKind.SARAM }?.let { counterTotal(it.second, 1, 0) } ?: lowMilli,
        nameEn = nameEn, nameTa = nameTa, sizeLabel = size, unit = unit, shape = shape, color = color,
        trackExpiry = trackExpiry, pricePaise = rupees * 100, category = aisle.name, brand = brand, picture = picture,
    )
}

/** "Lay's" and "Lays" are the same brand. */
internal val quotes = Regex("['’]")

private fun shelfKey(name: String, size: String) = "${name.trim().lowercase()}|${size.filterNot { it == ' ' }.lowercase()}"

fun List<ShelfName>.shelfKeys(): Set<String> = shelfPrices().keys

fun List<ShelfName>.byKey(): Map<String, ShelfName> = flatMap { n ->
    listOf(n.nameEn, n.nameTa).filter { it.isNotBlank() }.map { shelfKey(it, n.sizeLabel) to n }
}.toMap()

fun List<ShelfName>.shelfPrices(): Map<String, Long> = byKey().mapValues { it.value.pricePaise }

/** Reads starter.tsv. A bad line throws: the file ships with the app and a test reads all of it. */
fun parseStarter(lines: Sequence<String>): List<StarterItem> = lines.filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
    val c = line.split('\t')
    require(c.size == 12) { "Expected 12 columns: $line" }
    StarterItem(
        aisle = Aisle.valueOf(c[0]), nameEn = c[1], nameTa = c[2], brand = c[3], size = c[4],
        unit = when (c[5]) { "P" -> SellUnit.PIECE; "K" -> SellUnit.KG; "L" -> SellUnit.LITRE; else -> error("Unit: $line") },
        shape = PackShape.valueOf(c[6]), color = c[7].toInt(16),
        packs = c[8].split(',').filter { it.isNotEmpty() }
            .map { PackKind.valueOf(it.substringBefore(':')) to requireNotNull(parseQty(it.substringAfter(':'))) { "Pack: $line" } },
        trackExpiry = c[9] == "1", lowMilli = requireNotNull(parseQty(c[10])) { "Low stock: $line" }, picture = c[11],
    )
}.toList()

fun Context.readStarter(): List<StarterItem> = assets.open("starter.tsv").bufferedReader().useLines { parseStarter(it) }

/** Puts [items] on the shelf in one go, leaving out any already there. Returns the new product ids. */
suspend fun Shop.addStarters(items: List<StarterItem>): List<Long> = db.withTransaction {
    val shelf = db.setup().names().shelfKeys()
    items.filterNot { it.isIn(shelf) }.map { item ->
        saveProduct(item.product(), item.packs.map { (kind, holds) -> Pack(0, 0, kind, holds) })
    }
}

/** Gives items that have no group yet the group, brand and photo of the same item in the ready list. */
suspend fun Shop.matchStarters(items: List<StarterItem>) = db.withTransaction {
    val known = items.asReversed().flatMap { i -> listOf(shelfKey(i.nameEn, i.size) to i, shelfKey(i.nameTa, i.size) to i) }.toMap()
    for (p in db.setup().unsorted()) {
        val item = known[shelfKey(p.nameEn, p.sizeLabel)] ?: known[shelfKey(p.nameTa.ifBlank { p.nameEn }, p.sizeLabel)] ?: continue
        saveProduct(p.copy(category = p.category.ifEmpty { item.aisle.name }, brand = p.brand.ifEmpty { item.brand }, picture = item.picture))
    }
}

suspend fun Shop.removeStarters(ids: List<Long>) = db.withTransaction { ids.forEach { archiveProduct(it) } }
