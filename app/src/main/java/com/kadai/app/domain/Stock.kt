package com.kadai.app.domain

/** What was taken from one batch. */
data class Taken(val batchId: Long, val qtyMilli: Long)

data class BatchQty(val id: Long, val qtyMilli: Long, val expiryDay: Long?, val receivedDay: Long)

/** Batches in the order they should leave the shelf: earliest expiry first, unknown expiry last, then oldest. */
val sellFirst: Comparator<BatchQty> =
    compareBy<BatchQty> { it.expiryDay ?: Long.MAX_VALUE }.thenBy { it.receivedDay }.thenBy { it.id }

/**
 * Takes up to [qtyMilli], expiring stock first. Stops at zero when the shop had more than the app knew about.
 * For a sale pass [saleDay]: stock already expired by then is touched only when nothing else is left.
 */
fun takeFrom(batches: List<BatchQty>, qtyMilli: Long, saleDay: Long? = null): List<Taken> {
    var left = qtyMilli
    val expiredLast = compareBy<BatchQty> { saleDay != null && it.expiryDay != null && it.expiryDay < saleDay }
    return batches.filter { it.qtyMilli > 0 }.sortedWith(expiredLast.then(sellFirst)).mapNotNull {
        val take = minOf(left, it.qtyMilli)
        left -= take
        if (take > 0) Taken(it.id, take) else null
    }
}

fun encodeTaken(taken: List<Taken>): String = taken.joinToString(",") { "${it.batchId}:${it.qtyMilli}" }

fun decodeTaken(text: String): List<Taken> = text.split(',').filter { it.isNotBlank() }
    .map { Taken(it.substringBefore(':').toLong(), it.substringAfter(':').toLong()) }
