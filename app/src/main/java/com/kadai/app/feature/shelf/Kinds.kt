package com.kadai.app.feature.shelf

import android.content.Context
import com.kadai.app.data.Pack
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.Shop
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.rupeeSize
import com.kadai.app.feature.edit.cleanText
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.setup.Option
import com.kadai.app.feature.setup.ReadyList
import com.kadai.app.feature.setup.familyOf
import com.kadai.app.feature.setup.inOrder
import com.kadai.app.feature.setup.itemOf
import com.kadai.app.feature.setup.options
import com.kadai.app.feature.setup.readBrands
import com.kadai.app.feature.setup.readSections
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.sizeKey
import com.kadai.app.feature.setup.withBrands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
    OtherBrands(withBrands(starters, charts).copy(sections = context.readSections()), here.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.map { name -> known.firstOrNull { it.isCalled(name) } ?: BrandName(name, name) })
}

/** Vegetables and fruit have no brands. */
val Product.mayHaveBrands get() = category != Aisle.VEG.name && category != Aisle.FRUIT.name

/** Parle-G is a brand by itself, not a brand of something: there is no other to ask for. */
fun ReadyList.standsAlone(product: Product) = product.brand.isNotEmpty() && familyOf(product) == null && (itemOf(product).first == product.nameEn || all.any { it.nameEn.equals(product.nameEn, true) })

/** [product] from another maker or in another size, not on the shelf yet. They are found together by their names, so a new brand is "Brand item". */
fun ReadyList.fromBrand(product: Product, brand: BrandName, size: String): Product {
    val clean = rupeeSize(cleanText(size, 20))
    val item = itemOf(product).first
    val family = familyOf(product)
    val known = family?.let { f -> families.getValue(f).rows.drop(1).firstOrNull { it.nameEn.equals(brand.en, true) } }?.let { all[it.places.first()] }
    val own = family?.let { all[it].nameTa } ?: product.nameTa.let { ta -> all.firstOrNull { it.nameEn.equals(item, true) }?.nameTa ?: ta.removePrefix("${product.brand} ") }
    // The ready list knows how this size is packed.
    val like = all.firstOrNull { it.nameEn.equals(item, true) && sizeKey(it.size) == sizeKey(clean) }?.product()?.copy(category = product.category) ?: product
    val packed = if (like.unit == SellUnit.PIECE || clean.isEmpty()) like else like.copy(unit = SellUnit.PIECE, shape = if (like.unit == SellUnit.LITRE) PackShape.BOTTLE else PackShape.BAG, lowMilli = 5_000)
    val made = packed.copy(
        id = 0, barcode = null, sizeLabel = clean, stockMilli = 0, photoPath = null, picture = "",
        pricePaise = if (clean.startsWith("₹")) parseRupees(clean.drop(1)) ?: 0 else 0, mrpPaise = null, costPaise = null, supplierId = null,
    )
    return when {
        known != null -> made.copy(nameEn = known.nameEn, nameTa = known.nameTa, brand = known.brand, picture = known.picture)
        standsAlone(product) -> made.copy(nameEn = product.nameEn, nameTa = product.nameTa, brand = product.brand, picture = product.picture)
        else -> made.copy(nameEn = if (brand.en.isEmpty()) item else "${brand.en} ${item.replaceFirstChar { it.lowercase() }}", nameTa = if (own.isBlank()) "" else "${brand.ta} $own".trim(), brand = brand.en, picture = if (brand.en.isEmpty()) like.picture else "")
    }
}

/** The same brand and size, when the shop has it or the ready list knows it. */
suspend fun Shop.sameAs(new: Product, list: ReadyList): Option? = list.itemOf(new).let { (item, names) ->
    list.options(db.shelf().packets(item, names).first(), names).firstOrNull { it.brand.equals(list.brandOf(new.nameEn, new.brand), true) && it.key == sizeKey(new.sizeLabel) }
}

/** Puts [product] on the shelf in this brand and size for [paise], or gives the one that is there its new price. Returns its id. */
suspend fun Shop.addSize(list: ReadyList, product: Product, brand: BrandName, paise: Long, size: String): Long {
    val made = list.fromBrand(product, brand, size)
    val same = sameAs(made, list)
    if (same?.product != null) return same.product.id.also { setPrice(it, paise) }
    val item = list.itemOf(product).first
    fun ready(name: String) = list.all.firstOrNull { it.nameEn.equals(name, true) && sizeKey(it.size) == sizeKey(made.sizeLabel) }
    (same?.starter ?: ready(made.nameEn))?.let { return setDaily(Daily(it.product(), it), paise) }
    val packs = if (product.id > 0 && sizeKey(product.sizeLabel) == sizeKey(made.sizeLabel)) packs(product.id).first().map { it.copy(id = 0, pricePaise = null, barcode = null) }
        else ready(item)?.packs.orEmpty().map { (kind, holds) -> Pack(0, 0, kind, holds) }
    return saveProduct(made.copy(pricePaise = paise), packs)
}

/** The sizes to offer: those it is known in, or else what its neighbours in the list come in. */
fun ReadyList.sizesFor(product: Product, options: List<Option>, brand: String): List<String> {
    val known = options.filter { it.brand.equals(brand, true) }.ifEmpty { options }.map { it.size }.filter { it.isNotEmpty() }
    if (known.isNotEmpty()) return known.distinctBy(::sizeKey).sortedBy(::inOrder)
    if (product.category == Aisle.BISCUIT.name) return listOf("50 g", "100 g", "200 g", "250 g", "500 g")
    if (product.unit != SellUnit.PIECE) return listOf("250 g", "500 g", "1 kg", "2 kg", "5 kg")
    if (product.shape == PackShape.BOX) return emptyList()
    val item = itemOf(product).first
    val near = sections.filter { item in it.items }.flatMap { it.items }.toSet()
    return all.filter { it.nameEn in near && it.size.isNotEmpty() && it.rupees == 0L }.groupingBy { it.size }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key }.sortedBy(::inOrder)
}
