package com.kadai.app.feature.bill

import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.unitCost
import com.kadai.app.feature.shelf.holder
import kotlin.math.abs
import kotlin.math.ln

/** One question about a line, in the order they are asked. */
enum class Step { ITEM, NEW, QTY, UNIT, HOLDS, FREE, AMOUNT, RECEIVED, PRICE }

data class Stocked(val product: Product, val packs: List<Pack> = emptyList())

/** An item the shop has not had before. Created when the bill is saved. */
data class NewItem(
    val nameEn: String, val nameTa: String = "", val sizeLabel: String = "", val unit: SellUnit = SellUnit.PIECE,
    val shape: PackShape = PackShape.BAG, val pricePaise: Long = 0,
)

/** A bill line on its way into stock. Quantities are in the unit the bill uses until [holdsMilli] turns them into the smallest unit. */
data class DraftLine(
    val key: Int,
    val read: ReadLine,
    /** Items that might be this one, best first. */
    val guesses: List<Long> = emptyList(),
    val productId: Long? = null,
    val fresh: NewItem? = null,
    val qtyMilli: Long? = read.qtyMilli,
    val unit: BillUnit? = read.unit,
    /** Smallest units in one billed unit, once told. */
    val holdsMilli: Long? = null,
    val freeHoldsMilli: Long? = null,
    /** A pack size the owner told us that the item did not have yet. */
    val newPack: PackKind? = null,
    val amountPaise: Long? = read.amountPaise,
    val ratePaise: Long? = read.ratePaise,
    /** What came, in smallest units, when it differs from the bill. */
    val receivedMilli: Long? = null,
    val newPricePaise: Long? = null,
    val answered: Set<Step> = emptySet(),
    /** A question the owner opened again. */
    val redo: Step? = null,
    val dropped: Boolean = false,
)

enum class DraftState { READING, READY, UNREADABLE }

data class Draft(
    val id: Long,
    val state: DraftState,
    val pages: List<String> = emptyList(),
    /** As printed on the bill. */
    val supplierName: String = "",
    val supplierId: Long? = null,
    val billNo: String = "",
    val day: Long? = null,
    val totalPaise: Long? = null,
    val taxPaise: Long? = null,
    val discountPaise: Long? = null,
    val lines: List<DraftLine> = emptyList(),
) {
    val goods get() = lines.filter { !it.dropped }
    private val asBill get() = ReadBill(totalPaise = totalPaise, taxPaise = taxPaise, discountPaise = discountPaise, lines = goods.map { it.read.copy(amountPaise = it.billedPaise()) })
    val sumPaise: Long get() = asBill.sumPaise
    val check: SumCheck get() = asBill.check

    /** What a line really cost, with its share of the tax or discount printed only at the bottom. */
    fun landed(line: DraftLine): Long? {
        val billed = line.billedPaise() ?: return null
        val total = totalPaise ?: return billed
        val sum = sumPaise
        return when (check) {
            SumCheck.SAME -> if (closeTotals(sum, total)) billed else billed * total / sum
            SumCheck.SAME_WITH_TAX -> {
                val taxed = { l: DraftLine -> l.billedPaise()!! * (10_000 + (l.read.gst ?: 0)) / 10_000 }
                if (closeTotals(goods.sumOf(taxed), total)) taxed(line) else billed * total / sum
            }
            else -> billed
        }
    }

    /** Big enough that a short delivery hurts: counted even when the bill was read perfectly. */
    fun isLarge(line: DraftLine): Boolean = pages.isNotEmpty() && line.read.amountPaise != null && (line.billedPaise() ?: 0) >= maxOf(100_000L, sumPaise / 4)
}

fun DraftLine.billedPaise(): Long? = amountPaise ?: if (ratePaise != null && qtyMilli != null) amountFor(ratePaise, qtyMilli) else null

// ---- Packs ----

private fun DraftLine.sellUnit(item: Stocked?) = item?.product?.unit ?: fresh?.unit ?: SellUnit.PIECE

/** Dearer than one piece can be sold for, so the bill must mean a bigger pack. */
private fun DraftLine.looksBig(item: Stocked?): Boolean {
    val top = maxOf(read.mrpPaise ?: 0, item?.product?.mrpPaise ?: 0, item?.product?.pricePaise ?: 0)
    return top > 0 && ratePaise != null && ratePaise > top * 105 / 100
}

/** How many smallest units one [unit] holds when there is only one possible answer, otherwise null. */
private fun DraftLine.sizeOf(unit: BillUnit?, item: Stocked?): Long? {
    val sell = sellUnit(item)
    val packs = item?.packs.orEmpty()
    val pieces = sell == SellUnit.PIECE
    val same = packs.filter { it.kind == unit?.pack }
    return when {
        unit == null -> ONE.takeIf { packs.isEmpty() && pieces && !looksBig(item) }
        unit == BillUnit.PIECE -> ONE.takeIf { pieces }
        unit == BillUnit.KG -> ONE.takeIf { sell == SellUnit.KG }
        unit == BillUnit.LITRE -> ONE.takeIf { sell == SellUnit.LITRE }
        read.packOf != null -> same.firstOrNull { it.holdsMilli == read.packOf * ONE }?.holdsMilli ?: (read.packOf * ONE).takeIf { packs.isEmpty() && pieces }
        same.size == 1 -> same[0].holdsMilli
        same.isNotEmpty() -> null
        unit == BillUnit.DOZEN && pieces -> 12 * ONE
        // "10 PKT" or "5 BAG" of something sold by the packet is the packet itself.
        // A jar of honey is one piece. Only candy is counted by what is in the jar.
        unit == BillUnit.JAR && pieces && item?.product?.holder != PackKind.JAR -> ONE
        unit in setOf(BillUnit.PACKET, BillUnit.SACK, BillUnit.TIN) && pieces && packs.isEmpty() && !looksBig(item) -> ONE
        else -> null
    }
}

fun DraftLine.holds(item: Stocked?): Long? = holdsMilli ?: sizeOf(unit, item)

fun DraftLine.freeHolds(item: Stocked?): Long? = freeHoldsMilli ?: holds(item)?.let { h ->
    if (h == ONE || read.freeSame) h else read.freeUnit?.let { sizeOf(it, item) }
}

/** A choice for "2 what?". Null [kind] is the smallest unit. Null [holdsMilli] means the size must be asked next. */
data class UnitChoice(val kind: PackKind?, val holdsMilli: Long?)

/** The likeliest first, judged by which one comes closest to the last buying cost. */
fun DraftLine.unitChoices(item: Stocked?): List<UnitChoice> {
    val own = item?.packs.orEmpty().map { UnitChoice(it.kind, it.holdsMilli) }
    val bigger = own.ifEmpty {
        when (sellUnit(item)) {
            SellUnit.PIECE -> listOf(UnitChoice(PackKind.BOX, null), UnitChoice(PackKind.SARAM, null), UnitChoice(PackKind.DOZEN, 12 * ONE))
            SellUnit.KG -> listOf(UnitChoice(PackKind.SACK, null))
            SellUnit.LITRE -> listOf(UnitChoice(PackKind.TIN, null))
        }
    }
    val all = bigger.reversed() + UnitChoice(null, ONE)
    val cost = item?.product?.costPaise?.takeIf { it > 0 } ?: return all
    val rate = ratePaise?.takeIf { it > 0 } ?: return all
    return all.sortedBy { c -> c.holdsMilli?.let { abs(ln(unitCost(rate, it).coerceAtLeast(1).toDouble() / cost)) } ?: Double.MAX_VALUE }
}

/** Everything on the bill for this line, free ones too, in smallest units. */
fun DraftLine.billedUnits(item: Stocked?): Long? {
    val holds = holds(item) ?: return null
    val free = read.freeMilli?.let { it * (freeHolds(item) ?: return null) / ONE } ?: 0
    return (qtyMilli ?: return null) * holds / ONE + free
}

fun DraftLine.units(item: Stocked?): Long? = receivedMilli ?: billedUnits(item)

/** Buying cost of one smallest unit. Free goods make each one cheaper; missing goods do not make them dearer. */
fun Draft.costOf(line: DraftLine, item: Stocked?): Long? {
    val billed = line.billedUnits(item) ?: return null
    return landed(line)?.takeIf { it > 0 && billed > 0 }?.let { unitCost(it, maxOf(billed, line.receivedMilli ?: 0)) }
}

/** What the missing goods cost, so the owner can take it off the bill. */
fun Draft.shortPaise(items: Map<Long, Stocked>): Long = goods.sumOf { l ->
    val item = items[l.productId]
    val missing = (l.billedUnits(item) ?: 0) - (l.units(item) ?: 0)
    if (missing > 0) amountFor(costOf(l, item) ?: 0, missing) else 0
}

// ---- Questions ----

fun Draft.nextStep(line: DraftLine, item: Stocked?): Step? {
    if (line.dropped) return null
    line.redo?.let { return it }
    fun open(s: Step) = s !in line.answered
    val doubts = line.read.doubts
    val sums = line.qtyMilli != null && line.ratePaise != null && line.amountPaise != null &&
        addsUp(line.qtyMilli / 1000.0, line.ratePaise / 100.0, line.amountPaise / 100.0, gst = line.read.gst?.let { it / 100.0 }, anyTax = line.read.gst == null)
    return when {
        line.productId == null && line.fresh == null -> Step.ITEM
        line.fresh != null && open(Step.NEW) -> Step.NEW
        line.qtyMilli == null || open(Step.QTY) && doubts.any { it == Doubt.MATH || it == Doubt.SMUDGED } -> Step.QTY
        line.holds(item) == null -> if (line.unit?.pack != null && item?.packs.orEmpty().none { it.kind == line.unit.pack }) Step.HOLDS else Step.UNIT
        line.read.freeMilli != null && line.freeHolds(item) == null -> Step.FREE
        open(Step.AMOUNT) && (line.billedPaise() == null || Doubt.MATH in doubts && !sums) -> Step.AMOUNT
        open(Step.RECEIVED) && (Doubt.SCHEME in doubts || isLarge(line)) -> Step.RECEIVED
        open(Step.PRICE) && priceRise(line, item) != null -> Step.PRICE
        else -> null
    }
}

data class PriceRise(val oldCost: Long, val newCost: Long, val price: Long, val suggested: Long?)

/** Set when this delivery cost over 2% more than the last. The suggestion keeps the same share of profit, never above MRP. */
fun Draft.priceRise(line: DraftLine, item: Stocked?): PriceRise? {
    val p = item?.product ?: return null
    val old = p.costPaise?.takeIf { it > 0 } ?: return null
    val now = costOf(line, item) ?: return null
    if (p.pricePaise <= 0 || now * 100 <= old * 102) return null
    val same = (p.pricePaise * now + old - 1) / old
    val step = if (p.pricePaise < 1_000) 50L else 100L
    val top = (if (line.holds(item) == ONE) line.read.mrpPaise else null) ?: p.mrpPaise ?: Long.MAX_VALUE
    val suggested = minOf((same + step - 1) / step * step, top)
    return PriceRise(old, now, p.pricePaise, suggested.takeIf { it > p.pricePaise })
}

/** Amounts worth offering as answers: what was read, and what the other two figures say. */
fun DraftLine.qtyChoices(): List<Long> {
    val worked = if (amountPaise != null && (ratePaise ?: 0) > 0) (amountPaise * ONE + ratePaise!! / 2) / ratePaise else null
    return listOfNotNull(read.qtyMilli, worked?.takeIf { it % ONE == 0L && it > 0 && addsUp(it / 1000.0, ratePaise!! / 100.0, amountPaise!! / 100.0) }).distinct()
}

fun DraftLine.amountChoices(): List<Long> =
    listOfNotNull(read.amountPaise, if (qtyMilli != null && read.ratePaise != null) amountFor(read.ratePaise, qtyMilli) else null).filter { it > 0 }.distinct()

/** With "Scheme 10+1" and 20 billed: 20, or 22 when the free ones came. In smallest units. */
fun DraftLine.receivedChoices(item: Stocked?): List<Long> {
    val billed = billedUnits(item) ?: return emptyList()
    val s = read.scheme?.takeIf { Doubt.SCHEME in read.doubts } ?: return listOf(billed)
    val free = (qtyMilli ?: 0) / ONE / s.buy * s.free * (holds(item) ?: ONE)
    return listOf(billed + free, billed).distinct()
}

// ---- Answers ----

private fun DraftLine.done(vararg step: Step) = copy(answered = answered + step, redo = null)

/** Another item means other packs, so what was said about units no longer counts. */
fun DraftLine.itemIs(id: Long) = copy(productId = id, fresh = null, holdsMilli = null, freeHoldsMilli = null, newPack = null, receivedMilli = null, newPricePaise = null, unit = read.unit, answered = answered - setOf(Step.RECEIVED, Step.PRICE)).done(Step.ITEM)
fun DraftLine.itemIsNew(name: String = read.name) = itemIs(0).copy(productId = null, fresh = guessNew(name, read), answered = answered + Step.ITEM - Step.NEW)
fun DraftLine.newIs(item: NewItem) = copy(fresh = item).done(Step.NEW)
fun DraftLine.qtyIs(milli: Long) = copy(qtyMilli = milli, receivedMilli = null).done(Step.QTY, Step.RECEIVED)
fun DraftLine.unitIs(choice: UnitChoice) = copy(
    unit = choice.kind?.let { k -> BillUnit.entries.first { it.pack == k } } ?: BillUnit.PIECE, holdsMilli = choice.holdsMilli, receivedMilli = null,
).done(Step.UNIT)
fun DraftLine.holdsIs(milli: Long) = copy(holdsMilli = milli, newPack = unit?.pack).done(Step.HOLDS)
fun DraftLine.freeIs(holdsMilli: Long) = copy(freeHoldsMilli = holdsMilli).done(Step.FREE)
/** Null when the owner does not know: the stock goes in without a cost. */
fun DraftLine.amountIs(paise: Long?) = copy(amountPaise = paise, ratePaise = if (paise != null && (qtyMilli ?: 0) > 0) unitCost(paise, qtyMilli!!) else null).done(Step.AMOUNT)
fun DraftLine.receivedIs(milli: Long, item: Stocked?) = copy(receivedMilli = milli.takeIf { it != billedUnits(item) }).done(Step.RECEIVED)
fun DraftLine.priceIs(paise: Long?) = copy(newPricePaise = paise).done(Step.PRICE)

/** A line the owner adds by hand. */
fun blankLine(key: Int) = DraftLine(key, ReadLine("", doubts = setOf(Doubt.NO_QTY, Doubt.NO_AMOUNT)))

// ---- New items ----

private val sizeInName = Regex("""\b(\d+(?:\.\d+)?)\s*(kgs?|gms?|grms?|g|ml|ltrs?|litres?|lit|lt|l)\b\.?""", RegexOption.IGNORE_CASE)

/** A first guess at a new item from its billed name. The owner sees and can change all of it. */
fun guessNew(name: String, read: ReadLine): NewItem {
    val found = sizeInName.findAll(name).lastOrNull()
    val number = found?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
    val measure = found?.groupValues?.get(2)?.lowercase()?.let { if (it.startsWith("k")) "kg" else if (it.startsWith("g")) "g" else if (it == "ml") "ml" else "litre" }
    val clean = (if (found != null) name.removeRange(found.range) else name).replace(Regex("""\s+"""), " ").trim(' ', '-', ',')
        .split(' ').joinToString(" ") { w -> if (w.length > 2 && w.all { it.isUpperCase() || !it.isLetter() }) w.lowercase().replaceFirstChar { it.uppercase() } else w }
    val tamil = clean.any { it in '\u0B80'..'\u0BFF' }
    val unit = if (found != null) SellUnit.PIECE else when (read.unit) { BillUnit.KG -> SellUnit.KG; BillUnit.LITRE -> SellUnit.LITRE; else -> SellUnit.PIECE }
    val low = name.lowercase()
    fun has(vararg words: String) = words.any { it in low }
    val shape = when {
        unit == SellUnit.KG || measure == "kg" && number >= 10 -> PackShape.SACK
        unit == SellUnit.LITRE || measure == "litre" && number >= 5 -> PackShape.TIN
        read.unit == BillUnit.SARAM || has("sachet") || has("shampoo", "shmp", "hair oil") && measure == "ml" && number <= 12 -> PackShape.SARAM
        has("egg") -> PackShape.TRAY
        has("ghee", "jam", "pickle", "honey", "horlicks", "boost", "bournvita") -> PackShape.JAR
        measure == "ml" || measure == "litre" || has(" oil", "phenyl", "sauce") -> PackShape.BOTTLE
        has("soap", "paste", "agarbath", "match", "bulb", "cornflakes") -> PackShape.BOX
        else -> PackShape.BAG
    }
    return NewItem(if (tamil) read.name.ifBlank { clean } else clean, if (tamil) clean else "", if (found == null) "" else "${found.groupValues[1]} $measure", unit, shape)
}
