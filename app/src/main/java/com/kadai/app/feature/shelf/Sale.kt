package com.kadai.app.feature.shelf

import com.kadai.app.data.Batch
import com.kadai.app.data.MoveType
import com.kadai.app.data.Pack
import com.kadai.app.data.SellUnit
import com.kadai.app.data.StockMove
import com.kadai.app.domain.ONE
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.qtyForAmount
import com.kadai.app.feature.brain.bundleOf

/** What the customer asked for. */
sealed interface Pick {
    /** Pieces, or a weight or volume of loose goods. */
    data class Amount(val qtyMilli: Long) : Pick
    data class Whole(val packId: Long) : Pick
    /** "₹20 worth". */
    data class Money(val paise: Long) : Pick
}

data class Sale(val qtyMilli: Long, val totalPaise: Long) {
    /** False while the price is not known. */
    val ready get() = qtyMilli > 0 && totalPaise > 0
    operator fun times(n: Int) = Sale(qtyMilli * n, totalPaise * n)
}

val quickWeights = listOf(50L, 100L, 250L, 500L, ONE)

/** The offer counts only while it is really cheaper: the normal price may have dropped since. */
private fun cheaper(pricePaise: Long, offerPaise: Long?): Long? = offerPaise?.takeIf { it in 1 until pricePaise }

/** The price of one. A "4 for ₹7" offer leaves it alone: see [bundle]. */
fun unitPrice(pricePaise: Long, offerPaise: Long?): Long =
    cheaper(pricePaise, offerPaise)?.takeIf { bundleOf(it) == 1 } ?: pricePaise

/** "4 for ₹7", when the running offer is for several together. */
fun bundle(pricePaise: Long, offerPaise: Long?): Sale? =
    cheaper(pricePaise, offerPaise)?.let { offer -> bundleOf(offer).takeIf { it > 1 }?.let { Sale(it * ONE, it * offer) } }

/** Ways to sell shown as ready choices. [current] stays in the list even when its pack is not normally sold whole. */
fun picks(unit: SellUnit, packs: List<Pack>, current: Pick?, bundle: Sale? = null): List<Pick> =
    ((if (unit == SellUnit.PIECE) listOf(ONE) else quickWeights) + listOfNotNull(bundle?.qtyMilli)).map { Pick.Amount(it) } +
        packs.filter { it.pricePaise != null || current == Pick.Whole(it.id) }.map { Pick.Whole(it.id) }

/** Price of loose pieces or weight: as many whole bundles as fit at the bundle's price, the rest at the price of one. */
fun loosePrice(qtyMilli: Long, unitPaise: Long, bundle: Sale?): Long {
    val bundles = if (bundle == null) 0 else qtyMilli / bundle.qtyMilli
    val rest = qtyMilli - bundles * (bundle?.qtyMilli ?: 0)
    return bundles * (bundle?.totalPaise ?: 0) + amountFor(unitPaise, rest).let { if (rest % ONE == 0L) it else wholeRupees(it) }
}

/** Quantity and total for [pick] taken [times] times, or null when its pack no longer exists. */
fun saleFor(pick: Pick, unitPaise: Long, packs: List<Pack>, bundle: Sale? = null, times: Int = 1): Sale? {
    fun loose(qtyMilli: Long) =
        if (bundle == null) Sale(qtyMilli, loosePrice(qtyMilli, unitPaise, null)) * times
        else Sale(qtyMilli * times, loosePrice(qtyMilli * times, unitPaise, bundle))
    return when (pick) {
        is Pick.Amount -> loose(pick.qtyMilli)
        is Pick.Money -> Sale(qtyForAmount(pick.paise, unitPaise), pick.paise) * times
        is Pick.Whole -> packs.find { it.id == pick.packId }?.let { pack -> pack.pricePaise?.let { Sale(pack.holdsMilli, it) * times } ?: loose(pack.holdsMilli) }
    }
}

/** Part-kilo prices go to the nearest rupee, because nobody hands over 25 paise. Never free. */
private fun wholeRupees(paise: Long): Long = if (paise <= 0) 0 else ((paise + 50) / 100 * 100).coerceAtLeast(100)

fun expiredMilli(batches: List<Batch>, today: Long): Long =
    batches.filter { it.expiryDay != null && it.expiryDay < today }.sumOf { it.qtyMilli }

/** Total of a count made in packs and loose: pairs of what one pack holds and how many there are. */
fun countTotal(parts: List<Pair<Long, Long>>): Long = parts.sumOf { (holds, count) -> amountFor(holds, count) }

/**
 * One line of what happened lately. [who] is the name in the credit or supplier book it was written in, [goodsMilli]
 * is what an undo puts back or takes off the shelf, and [billed] means it came in on a supplier's bill.
 */
data class PastMove(val move: StockMove, val who: String? = null, val goodsMilli: Long = move.qtyMilli, val billed: Boolean = false) {
    val cameIn get() = move.type == MoveType.IN || move.type == MoveType.COUNT_UP
}

/** Everything since [from], and the last three whenever they were. [moves] is newest first. */
fun lately(moves: List<StockMove>, from: Long): List<StockMove> = moves.filterIndexed { i, m -> i < 3 || m.at >= from }
