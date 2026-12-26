package com.kadai.app.domain

/** A pack size, smallest unit in thousandths. [T] is whatever the caller wants back. */
data class PackSize<T>(val tag: T, val holdsMilli: Long)

/** "2 box + 3 saram + 4": whole packs, largest first, and what is left in the smallest unit. */
data class Breakdown<T>(val packs: List<Pair<T, Long>>, val looseMilli: Long)

fun <T> breakDown(stockMilli: Long, sizes: List<PackSize<T>>): Breakdown<T> {
    var left = stockMilli.coerceAtLeast(0)
    val packs = sizes.filter { it.holdsMilli > 0 }.sortedByDescending { it.holdsMilli }.mapNotNull {
        val n = left / it.holdsMilli
        left -= n * it.holdsMilli
        if (n > 0) it.tag to n else null
    }
    return Breakdown(packs, left)
}

/** How much of a loose item ₹[amountPaise] buys, rounded to the nearest gram or millilitre. */
fun qtyForAmount(amountPaise: Long, unitPaise: Long): Long =
    if (unitPaise <= 0) 0 else (amountPaise * ONE + unitPaise / 2) / unitPaise

/** Cost of one smallest unit when [holdsMilli] of it cost [packCostPaise] together. */
fun unitCost(packCostPaise: Long, holdsMilli: Long): Long =
    if (holdsMilli <= 0) 0 else (packCostPaise * ONE + holdsMilli / 2) / holdsMilli
