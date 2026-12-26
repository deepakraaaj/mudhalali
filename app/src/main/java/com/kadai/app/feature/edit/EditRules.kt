package com.kadai.app.feature.edit

import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.parseQty
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.unitCost
import java.io.Serializable
import java.time.YearMonth

/**
 * A bigger pack the way the owner says it: [countMilli] of the pack at index [of], which is always an
 * earlier row, or of the smallest unit when [of] is null. "Box of 10 saram" = (BOX, 10000, of = 0).
 */
data class PackRow(
    val kind: PackKind, val countMilli: Long = 0, val of: Int? = null, val price: String = "", val barcode: String = "",
) : Serializable

/** What is typed so far. Amounts stay as typed text, so "1." is not lost. Serializable to survive the camera app. */
data class Draft(
    val id: Long = 0,
    val barcode: String = "",
    val nameTa: String = "",
    val nameEn: String = "",
    val size: String = "",
    val unit: SellUnit = SellUnit.PIECE,
    val shape: PackShape = PackShape.BAG,
    /** Kept as it is: nothing shows it any more. */
    val color: Int = 0x59636E,
    val photoPath: String? = null,
    val picture: String = "",
    val category: String = "",
    /** The owner chose [category], so it is not guessed any more. */
    val groupPicked: Boolean = false,
    val brand: String = "",
    val price: String = "",
    val mrp: String = "",
    val cost: String = "",
    /** Which pack [cost] buys. Null is one piece, kg or litre. */
    val costOf: Int? = null,
    val packs: List<PackRow> = emptyList(),
    val qty: String = "",
    /** Which pack [qty] counts. */
    val qtyOf: Int? = null,
    val expiryDay: Long? = null,
    /** The pack being made or changed. Not part of the item until accepted. */
    val editRow: PackRow? = null,
    val editIndex: Int = 0,
) : Serializable {
    val hasPhoto get() = photoPath != null || picture.isNotEmpty()
    /** The owner's own photo goes first, then the one that ships with the app. */
    fun withoutPhoto() = if (photoPath != null) copy(photoPath = null) else copy(picture = "")
    val hasName get() = nameTa.isNotBlank() || nameEn.isNotBlank()
    val pricePaise get() = parseRupees(price) ?: 0
    val mrpPaise get() = parseRupees(mrp)?.takeIf { it > 0 }
    /** For one smallest unit. */
    val costPaise get() = parseRupees(cost)?.takeIf { it > 0 }?.let { unitCost(it, holdsOf(costOf)) }
    /** In the smallest unit. */
    val qtyMilli get() = (parseQty(qty) ?: 0) * holdsOf(qtyOf) / ONE

    fun holdsOf(pack: Int?) = if (pack == null) ONE else holds(packs, pack)
}

/** A pack of 100,000 pieces is a typing mistake, and the limit keeps every sum far inside a Long. */
private const val MOST_HOLDS = 100_000 * ONE
const val MOST_QTY = 1_000_000 * ONE

/** How much of the smallest unit row [i] holds. 0 when it makes no sense yet. */
fun holds(rows: List<PackRow>, i: Int): Long {
    val inner = rows[i].of?.let { holds(rows, it) } ?: ONE
    return (rows[i].countMilli * inner / ONE).takeIf { it <= MOST_HOLDS } ?: 0
}

/** "1 box = 10 saram = 160 sachets": each kind, null for the smallest unit, with how many. */
fun chain(rows: List<PackRow>, i: Int): List<Pair<PackKind?, Long>> {
    val out = mutableListOf<Pair<PackKind?, Long>>(rows[i].kind to ONE)
    var at: Int? = i
    while (at != null) {
        val row = rows[at]
        out += row.of?.let { rows[it].kind } to out.last().second * row.countMilli / ONE
        at = row.of
    }
    return out
}

enum class PackProblem { EMPTY, NOT_BIGGER, NOT_WHOLE, SAME_SIZE, TOO_BIG }

fun packProblem(rows: List<PackRow>, i: Int): PackProblem? = when {
    rows[i].countMilli <= 0 -> PackProblem.EMPTY
    rows[i].countMilli <= ONE -> PackProblem.NOT_BIGGER
    rows[i].countMilli % ONE != 0L -> PackProblem.NOT_WHOLE
    holds(rows, i) == 0L -> PackProblem.TOO_BIG
    rows.indices.any { it != i && holds(rows, it) == holds(rows, i) } -> PackProblem.SAME_SIZE
    else -> null
}

fun toPacks(rows: List<PackRow>): List<Pack> = rows.mapIndexed { i, r ->
    Pack(0, 0, r.kind, holds(rows, i), parseRupees(r.price)?.takeIf { it > 0 }, r.barcode.trim().ifEmpty { null })
}.sortedBy { it.holdsMilli }

/** Says each pack in the biggest smaller pack that divides it evenly. */
fun toRows(packs: List<Pack>): List<PackRow> {
    val sorted = packs.sortedBy { it.holdsMilli }
    return sorted.mapIndexed { i, p ->
        val of = (0 until i).lastOrNull { sorted[it].holdsMilli.let { h -> h in 1 until p.holdsMilli && p.holdsMilli % h == 0L } }
        val count = if (of == null) p.holdsMilli else p.holdsMilli / sorted[of].holdsMilli * ONE
        PackRow(p.kind, count, of, typed(p.pricePaise), p.barcode.orEmpty())
    }
}

/** Removes a row. Packs that were made of it keep their size. */
fun removeRow(rows: List<PackRow>, i: Int): List<PackRow> = rows.mapNotNull { r ->
    if (r === rows[i]) null else {
        val r2 = if (r.of == i) r.copy(countMilli = r.countMilli * rows[i].countMilli / ONE, of = rows[i].of) else r
        r2.copy(of = r2.of?.let { if (it > i) it - 1 else it })
    }
}

/** Also clears a quantity or cost that was given in that pack, so it is never read as single pieces. */
fun Draft.withoutPack(i: Int): Draft {
    fun move(of: Int?) = of?.let { if (it > i) it - 1 else it }
    return copy(
        packs = removeRow(packs, i),
        qty = if (qtyOf == i) "" else qty, qtyOf = if (qtyOf == i) null else move(qtyOf),
        cost = if (costOf == i) "" else cost, costOf = if (costOf == i) null else move(costOf),
    )
}

fun isTamil(text: String) = text.any { it in '\u0B80'..'\u0BFF' }

/** Tamil and English names to save. One is enough: the English one is never empty when either is given. */
fun productNames(tamil: String, english: String): Pair<String, String> {
    val ta = tamil.trim()
    val en = english.trim()
    return when {
        en.isEmpty() -> (if (isTamil(ta)) ta else "") to ta
        ta.isEmpty() -> (if (isTamil(en)) en else "") to en
        else -> ta to en
    }
}

enum class PriceWarning { ABOVE_MRP, BELOW_COST }

/** For [qtyMilli] sold together at [pricePaise]. [mrpPaise] and [costPaise] are for one. */
fun priceWarning(pricePaise: Long, mrpPaise: Long?, costPaise: Long?, qtyMilli: Long = ONE): PriceWarning? = when {
    pricePaise <= 0 -> null
    mrpPaise != null && pricePaise > amountFor(mrpPaise, qtyMilli) -> PriceWarning.ABOVE_MRP
    costPaise != null && pricePaise < amountFor(costPaise, qtyMilli) -> PriceWarning.BELOW_COST
    else -> null
}

/** Without a [day] it is the last day of the month, as printed "best before" dates mean in India. */
fun expiryOf(year: Int, month: Int, day: Int?): Long =
    YearMonth.of(year, month).let { it.atDay(minOf(day ?: 31, it.lengthOfMonth())).toEpochDay() }

/** One line, no control or direction-changing characters, at most [max] long. */
fun cleanText(text: String, max: Int): String = text.take(max * 4)
    .map { if (it.isISOControl() || it.category == CharCategory.FORMAT) ' ' else it }.joinToString("")
    .replace(Regex("\\s+"), " ").trim().take(max).trim()

/** Paise as the person would have typed it. */
fun typed(paise: Long?): String = when {
    paise == null || paise <= 0 -> ""
    paise % 100 == 0L -> "${paise / 100}"
    else -> "${paise / 100}.${(paise % 100).toString().padStart(2, '0')}"
}

/** Counts close to what the app knows, for one-tap answers. */
fun quickCounts(stockMilli: Long): List<Long> {
    val n = stockMilli / ONE
    return listOf(n - 2, n - 1, n + 1, n + 2).filter { it > 0 }
}

fun draftOf(p: Product, packs: List<Pack>) = Draft(
    id = p.id, barcode = p.barcode.orEmpty(), nameTa = p.nameTa, nameEn = if (p.nameEn == p.nameTa) "" else p.nameEn, size = p.sizeLabel,
    unit = p.unit, shape = p.shape, color = p.color, photoPath = p.photoPath,
    picture = p.picture, category = p.category, groupPicked = true, brand = p.brand, price = typed(p.pricePaise), mrp = typed(p.mrpPaise),
    cost = typed(p.costPaise), packs = toRows(packs),
)

/** [this] laid over [old], which keeps everything this feature does not change. */
fun Draft.product(old: Product? = null): Product {
    val (ta, en) = productNames(nameTa, nameEn)
    return (old ?: Product(nameEn = en)).copy(
        barcode = barcode.trim().ifEmpty { null }, nameEn = en, nameTa = ta, sizeLabel = size.trim(), unit = unit, shape = shape, color = color,
        photoPath = photoPath, picture = picture, category = category, brand = brand.trim(), pricePaise = pricePaise, mrpPaise = mrpPaise, costPaise = costPaise,
    )
}
