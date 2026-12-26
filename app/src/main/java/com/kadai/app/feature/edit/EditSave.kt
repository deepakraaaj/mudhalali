package com.kadai.app.feature.edit

import androidx.room.withTransaction
import com.kadai.app.data.Pack
import com.kadai.app.data.Product
import com.kadai.app.data.SOON_DAYS
import com.kadai.app.data.Shop

sealed interface SaveResult {
    data class Done(val id: Long, val batchId: Long?) : SaveResult
    /** The barcode already belongs to an item: open that one instead. */
    data class AlreadyThere(val id: Long, val packId: Long?) : SaveResult
    /** [by] is null when the same code is on this item twice. */
    data class CodeTaken(val code: String, val by: Product?) : SaveResult
}

/** Saves the item, and for a new one its first stock, together or not at all. */
suspend fun Shop.saveDraft(d: Draft): SaveResult = db.withTransaction {
    val own = d.barcode.trim()
    val packs = toPacks(d.packs)
    val codes = listOf(own).filter { it.isNotEmpty() } + packs.mapNotNull { it.barcode }
    codes.groupBy { it }.values.firstOrNull { it.size > 1 }?.let { return@withTransaction SaveResult.CodeTaken(it[0], null) }
    for (code in codes) {
        val found = findBarcode(code) ?: continue
        if (found.product.id == d.id) continue
        return@withTransaction if (d.id == 0L && code == own) SaveResult.AlreadyThere(found.product.id, found.pack?.id) else SaveResult.CodeTaken(code, found.product)
    }
    val id = saveProduct(d.product(if (d.id == 0L) null else db.products().get(d.id)), packs)
    val batch = if (d.id == 0L && d.qtyMilli > 0) addStock(id, d.qtyMilli, d.costPaise, d.expiryDay) else null
    SaveResult.Done(id, batch)
}

/** Gives the item a photo. Returns how to put the old one back. */
suspend fun Shop.setPhoto(id: Long, path: String): suspend () -> Unit = db.withTransaction {
    suspend fun put(photo: String?) { db.products().get(id)?.let { saveProduct(it.copy(photoPath = photo)) } }
    val old = db.products().get(id)?.photoPath
    put(path)
    suspend { db.withTransaction { put(old) } }
}

/** Takes the item off the shelf and returns how to put it back exactly as it was. */
suspend fun Shop.removeItem(id: Long): suspend () -> Unit {
    val product = requireNotNull(db.products().get(id))
    val packs = db.products().packs(id)
    archiveProduct(id)
    return { saveProduct(product, packs) }
}

/** Puts more stock in. Returns the new batch and how to take it back, buying cost included. */
suspend fun Shop.addWithUndo(id: Long, qtyMilli: Long, costPaise: Long?, expiryDay: Long?): Pair<Long, suspend () -> Unit> {
    val oldCost = db.products().get(id)?.costPaise
    val batch = addStock(id, qtyMilli, costPaise, expiryDay)
    return batch to {
        db.withTransaction {
            db.edit().moveIn(id, "$batch:$qtyMilli")?.let { undoMove(it) }
            if (costPaise != null) db.products().get(id)?.let { saveProduct(it.copy(costPaise = oldCost)) }
        }
    }
}

/** Writes all counts together. Returns how to take them back, or null when every count was already right. */
suspend fun Shop.saveCounts(counts: Map<Long, Long>): (suspend () -> Unit)? {
    val moves = db.withTransaction { counts.mapNotNull { (id, milli) -> setCount(id, milli) } }
    return if (moves.isEmpty()) null else suspend { db.withTransaction { moves.forEach { undoMove(it) } } }
}

/** An item to count, with its bigger packs. */
data class CountItem(val product: Product, val packs: List<Pack>)

/** The few items most worth counting. Nothing counted or first added in the last week is asked again. */
suspend fun Shop.toCount(limit: Int = 5): List<CountItem> =
    db.edit().toCount(startOf(today() - 7), today() + SOON_DAYS, limit).map { CountItem(it, db.products().packs(it.id)) }

suspend fun Shop.countItems(ids: LongArray): List<CountItem> =
    ids.toList().mapNotNull { db.products().get(it) }.filter { !it.archived }.map { CountItem(it, db.products().packs(it.id)) }
