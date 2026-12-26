package com.kadai.app.data

import androidx.paging.PagingSource
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.kadai.app.domain.rupeeSize
import com.kadai.app.domain.BatchQty
import com.kadai.app.domain.DayCount
import com.kadai.app.domain.DayResult
import com.kadai.app.domain.DayTotals
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.dayResult
import com.kadai.app.domain.decodeTaken
import com.kadai.app.domain.encodeTaken
import com.kadai.app.domain.takeFrom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Stock expiring within this many days is "sell first". */
const val SOON_DAYS = 30L

enum class ShelfFilter { ALL, SELL_FIRST, FINISHED, LOW }

/** What a scanned code means: the item itself, or a bigger [pack] of it. */
data class Found(val product: Product, val pack: Pack?)

data class DaySummary(val totals: DayTotals, val openingCash: Long, val count: DayCount?, val result: DayResult)

/** One confirmed line of a supplier bill. Quantity and cost are in the product's smallest unit. */
data class BillLine(val productId: Long, val qtyMilli: Long, val costPaise: Long?, val expiryDay: Long?)

/**
 * The only place that changes stock and money. Every change is one transaction, and the totals kept on
 * products and parties are recomputed from their rows each time, so they cannot drift.
 */
class Shop(val db: AppDb, private val clock: Clock = Clock.systemDefaultZone()) {
    private val products = db.products()
    private val parties = db.parties()
    private val money = db.money()
    private val extra = db.extra()

    fun now(): Long = clock.millis()
    fun today(): Long = LocalDate.now(clock).toEpochDay()
    fun dayOf(at: Long): Long = Instant.ofEpochMilli(at).atZone(clock.zone).toLocalDate().toEpochDay()
    fun startOf(day: Long): Long = LocalDate.ofEpochDay(day).atStartOfDay(clock.zone as ZoneId).toInstant().toEpochMilli()

    // ---- Products ----

    /** [group] and [brand] narrow it down; null means any. [toFill] are jars to fill from inside, shown with what is low. */
    fun shelf(search: String, filter: ShelfFilter, group: String? = null, brand: String? = null, toFill: List<Long> = emptyList()): PagingSource<Int, Product> =
        products.page(shelfQuery(search, filter, null, group, brand, toFill))

    suspend fun find(search: String, limit: Int = 8): List<Product> = products.list(shelfQuery(search, ShelfFilter.ALL, limit))

    private fun shelfQuery(search: String, filter: ShelfFilter, limit: Int?, group: String? = null, brand: String? = null, toFill: List<Long> = emptyList()): SimpleSQLiteQuery {
        val args = mutableListOf<Any>()
        val where = StringBuilder("archived = 0")
        when (filter) {
            ShelfFilter.ALL -> Unit
            ShelfFilter.SELL_FIRST -> { where.append(" AND stockMilli > 0 AND nextExpiryDay <= ?"); args += today() + SOON_DAYS }
            ShelfFilter.FINISHED -> where.append(" AND stockMilli <= 0 AND countedAt IS NOT NULL")
            ShelfFilter.LOW -> where.append(" AND (stockMilli > 0 AND stockMilli <= lowMilli OR id IN (${toFill.joinToString(",")}))")
        }
        if (group != null) { where.append(" AND category = ?"); args += group }
        if (brand != null) { where.append(" AND brand = ?"); args += brand }
        for (word in rupeeSize(search).lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            where.append(" AND instr(searchKey, ?) > 0"); args += word
        }
        val order = if (filter == ShelfFilter.SELL_FIRST) "nextExpiryDay, nameEn COLLATE NOCASE, id" else "nameEn COLLATE NOCASE, id"
        val tail = if (limit == null) "" else " LIMIT $limit"
        return SimpleSQLiteQuery("SELECT * FROM product WHERE $where ORDER BY $order$tail", args.toTypedArray())
    }

    fun product(id: Long): Flow<Product?> = products.watch(id)
    fun batches(productId: Long): Flow<List<Batch>> = products.watchBatches(productId)
    fun packs(productId: Long): Flow<List<Pack>> = products.watchPacks(productId)

    suspend fun findBarcode(code: String): Found? {
        products.byBarcode(code)?.let { if (!it.archived) return Found(it, null) }
        val pack = products.packByBarcode(code) ?: return null
        return products.get(pack.productId)?.takeIf { !it.archived }?.let { Found(it, pack) }
    }

    /**
     * Adds or changes a product. Stock fields on [product] are ignored: use [addStock] and [setCount].
     * [packs] replaces the product's bigger packs, or null leaves them alone.
     */
    suspend fun saveProduct(product: Product, packs: List<Pack>? = null): Long = db.withTransaction {
        val old = if (product.id == 0L) null else products.get(product.id)
        val clean = product.copy(
            barcode = product.barcode?.trim()?.ifEmpty { null },
            stockMilli = old?.stockMilli ?: 0,
            nextExpiryDay = old?.nextExpiryDay,
            countedAt = old?.countedAt,
            createdAt = old?.createdAt ?: now(),
            priceDay = if (product.pricePaise == (old?.pricePaise ?: 0)) old?.priceDay else today(),
            searchKey = listOfNotNull(product.nameEn, product.nameTa, product.brand, product.sizeLabel, product.barcode)
                .filter { it.isNotBlank() }.joinToString(" ").lowercase(),
        )
        val id = if (old == null) products.insert(clean.copy(id = 0)) else { products.update(clean); clean.id }
        if (packs != null) {
            // A pack that is still there keeps its id: a screen may have it chosen for selling.
            val before = products.packs(id)
            products.deletePacks(id)
            products.insertPacks(packs.map { p -> p.copy(id = before.firstOrNull { it.kind == p.kind && it.holdsMilli == p.holdsMilli }?.id ?: 0) }.map { it.copy(productId = id, barcode = it.barcode?.trim()?.ifEmpty { null }) })
        }
        id
    }

    suspend fun setPrice(productId: Long, pricePaise: Long) = db.withTransaction {
        products.get(productId)?.let { products.update(it.copy(pricePaise = pricePaise, priceDay = today())) }
    }

    /** Hides a product. Its past sales stay. The barcode is freed so it can be used again. */
    suspend fun archiveProduct(productId: Long) = db.withTransaction {
        products.get(productId)?.let { products.update(it.copy(archived = true, barcode = null)) }
        products.deletePacks(productId)
    }

    // ---- Stock ----

    /** [qtyMilli] and [costPaise] are in the smallest unit. Returns the new batch. */
    suspend fun addStock(
        productId: Long, qtyMilli: Long, costPaise: Long? = null, expiryDay: Long? = null,
        supplierId: Long? = null, billId: Long? = null,
    ): Long = db.withTransaction {
        require(qtyMilli > 0) { "Quantity must be more than zero" }
        // One moment for both: a count later than the delivery would stop the delivery from being undone.
        val at = now()
        val product = requireNotNull(products.get(productId))
        val batchId = products.insertBatch(
            Batch(0, productId, qtyMilli, expiryDay, costPaise ?: product.costPaise, supplierId ?: product.supplierId, billId, today()),
        )
        products.insertMove(StockMove(0, productId, MoveType.IN, qtyMilli, costPaise = costPaise?.let { amountFor(it, qtyMilli) }, taken = "$batchId:$qtyMilli", at = at))
        products.update(
            product.copy(
                costPaise = costPaise ?: product.costPaise,
                supplierId = supplierId ?: product.supplierId,
                countedAt = product.countedAt ?: at,
            ),
        )
        refreshStock(productId)
        batchId
    }

    suspend fun setExpiry(batchId: Long, expiryDay: Long?) = db.withTransaction {
        products.batch(batchId)?.let { products.updateBatch(it.copy(expiryDay = expiryDay)); refreshStock(it.productId) }
    }

    /**
     * Records a sale and returns its id for [undoSale]. [totalPaise] is what the customer pays, so a full
     * saram or an offer can cost less than its pieces. A CREDIT sale needs [customerId].
     */
    suspend fun sell(
        productId: Long, qtyMilli: Long, mode: PayMode = PayMode.CASH, customerId: Long? = null,
        totalPaise: Long? = null, note: String? = null,
    ): Long = db.withTransaction {
        require(qtyMilli > 0) { "Quantity must be more than zero" }
        val product = requireNotNull(products.get(productId))
        val total = totalPaise ?: amountFor(product.pricePaise, qtyMilli)
        val entryId = if (mode != PayMode.CREDIT) null else insertEntry(
            PartyEntry(0, requireNotNull(customerId) { "A credit sale needs a customer" }, EntryType.CREDIT, total, note = note ?: product.nameEn, at = now()),
        )
        val moveId = takeOut(product, MoveType.SOLD, qtyMilli, total, mode, entryId)
        // Sold because of an offer on expiring stock: money that would have gone in the bin.
        if (total > 0 && extra.offerNow(productId, today()) != null) {
            val soon = decodeTaken(products.move(moveId)!!.taken)
                .filter { t -> products.batch(t.batchId)?.expiryDay.let { it != null && it in today()..today() + SOON_DAYS } }.sumOf { it.qtyMilli }
            val saved = Math.round(total.toDouble() * soon / qtyMilli)
            if (saved > 0) extra.insertSaving(Saving(0, SavingKind.SOLD_BEFORE_EXPIRY, productId, saved, moveId, now()))
        }
        moveId
    }

    suspend fun undoSale(moveId: Long) = undoMove(moveId)

    /**
     * Takes back a sale, count, return or waste. Stock that came in leaves again, as far as it is still there.
     * When the shelf was counted after it, the stock stays as counted.
     */
    suspend fun undoMove(moveId: Long) = db.withTransaction {
        val move = products.move(moveId) ?: return@withTransaction
        val back = if (move.type == MoveType.IN || move.type == MoveType.COUNT_UP) -1 else 1
        val counted = products.get(move.productId)?.countedAt.let { it != null && it > move.at }
        if (!counted) for (t in decodeTaken(move.taken)) products.batch(t.batchId)?.let {
            val left = (it.qtyMilli + back * t.qtyMilli).coerceAtLeast(0)
            // Nothing was sold from it: as if it never came.
            if (move.type == MoveType.IN && it.qtyMilli == t.qtyMilli) products.deleteBatch(it.id) else products.updateBatch(it.copy(qtyMilli = left))
        }
        if (move.type == MoveType.IN) forgetCost(move)
        products.deleteMove(move.id)
        extra.deleteSavingFor(move.id)
        move.partyEntryId?.let { removeEntry(it) }
        if (move.type == MoveType.IN || move.type == MoveType.COUNT_UP || move.type == MoveType.COUNT_DOWN) {
            products.get(move.productId)?.let { products.update(it.copy(countedAt = products.lastCounted(it.id))) }
        }
        refreshStock(move.productId)
    }

    /** The buying cost goes back to the arrival before the one being taken back. */
    private suspend fun forgetCost(arrival: StockMove) {
        val product = products.get(arrival.productId) ?: return
        val gone = decodeTaken(arrival.taken).map { it.batchId }
        val latest = products.batches(product.id).maxOfOrNull { it.id } ?: 0
        if (arrival.costPaise == null || gone.any { it < latest }) return
        products.batches(product.id).filter { it.id !in gone }.maxByOrNull { it.id }?.costPaise
            ?.let { products.update(product.copy(costPaise = it)) }
    }

    /** The owner counted the shelf: make the app agree. Returns the change for [undoMove], or null when it was already right. */
    suspend fun setCount(productId: Long, countedMilli: Long): Long? = db.withTransaction {
        require(countedMilli >= 0) { "Count cannot be negative" }
        val product = requireNotNull(products.get(productId))
        val at = now()
        val diff = countedMilli - product.stockMilli
        val moveId = if (diff < 0) takeOut(product, MoveType.COUNT_DOWN, -diff, null, null, null) else if (diff == 0L) null else {
            val batchId = products.insertBatch(Batch(0, productId, diff, null, product.costPaise, product.supplierId, null, today()))
            products.insertMove(StockMove(0, productId, MoveType.COUNT_UP, diff, taken = "$batchId:$diff", at = at))
        }
        products.get(productId)?.let { products.update(it.copy(countedAt = at)) }
        refreshStock(productId)
        moveId
    }

    /** Throws away part of a batch. */
    suspend fun waste(batchId: Long, qtyMilli: Long): Long = leave(batchId, qtyMilli, MoveType.WASTED)

    /**
     * The supplier took goods back. [creditPaise] is what they agreed to give, taken off what the shop
     * owes them and counted as money saved.
     */
    suspend fun returnToSupplier(batchId: Long, qtyMilli: Long, supplierId: Long?, creditPaise: Long): Long = db.withTransaction {
        val batch = requireNotNull(products.batch(batchId))
        val entryId = if (creditPaise <= 0) null else supplierId?.let {
            insertEntry(PartyEntry(0, it, EntryType.RETURN, creditPaise, note = products.get(batch.productId)?.nameEn.orEmpty(), at = now()))
        }
        val moveId = leave(batchId, qtyMilli, MoveType.RETURNED, entryId)
        if (creditPaise > 0) {
            extra.insertSaving(Saving(0, SavingKind.RETURNED, batch.productId, creditPaise, moveId, now()))
        }
        moveId
    }

    private suspend fun leave(batchId: Long, qtyMilli: Long, type: MoveType, entryId: Long? = null): Long = db.withTransaction {
        val batch = requireNotNull(products.batch(batchId))
        val qty = minOf(qtyMilli, batch.qtyMilli)
        require(qty > 0) { "Nothing left in this batch" }
        products.updateBatch(batch.copy(qtyMilli = batch.qtyMilli - qty))
        val id = products.insertMove(
            StockMove(0, batch.productId, type, qty, costPaise = batch.costPaise?.let { amountFor(it, qty) }, partyEntryId = entryId, taken = "$batchId:$qty", at = now()),
        )
        refreshStock(batch.productId)
        id
    }

    private suspend fun takeOut(product: Product, type: MoveType, qtyMilli: Long, total: Long?, mode: PayMode?, entryId: Long?): Long {
        val batches = products.batches(product.id).associateBy { it.id }
        val taken = takeFrom(batches.values.map { BatchQty(it.id, it.qtyMilli, it.expiryDay, it.receivedDay) }, qtyMilli, if (type == MoveType.SOLD) today() else null)
        for (t in taken) batches.getValue(t.batchId).let { products.updateBatch(it.copy(qtyMilli = it.qtyMilli - t.qtyMilli)) }
        // Stock the app did not know about is costed at the product's latest cost.
        val unknown = qtyMilli - taken.sumOf { it.qtyMilli }
        val costs = taken.map { t -> (batches.getValue(t.batchId).costPaise ?: product.costPaise)?.let { amountFor(it, t.qtyMilli) } } +
            if (unknown > 0) listOf(product.costPaise?.let { amountFor(it, unknown) }) else emptyList()
        val cost = if (costs.any { it == null }) null else costs.sumOf { it!! }
        val id = products.insertMove(StockMove(0, product.id, type, qtyMilli, total, cost, mode, entryId, encodeTaken(taken), now()))
        refreshStock(product.id)
        return id
    }

    private suspend fun refreshStock(productId: Long) {
        val left = products.batches(productId).filter { it.qtyMilli > 0 }
        products.get(productId)?.let {
            products.update(it.copy(stockMilli = left.sumOf { b -> b.qtyMilli }, nextExpiryDay = left.mapNotNull { b -> b.expiryDay }.minOrNull()))
        }
    }

    // ---- Customers and suppliers ----

    fun people(kind: PartyKind): Flow<List<Party>> = parties.watchAll(kind)
    fun party(id: Long): Flow<Party?> = parties.watch(id)
    fun entries(partyId: Long): Flow<List<PartyEntry>> = parties.watchEntries(partyId)
    fun totalOwed(kind: PartyKind): Flow<Long> = parties.totalOwed(kind)

    /** Balance fields on [party] are ignored. [openingPaise] copies a balance from the old notebook. */
    suspend fun saveParty(party: Party, openingPaise: Long = 0): Long = db.withTransaction {
        val old = if (party.id == 0L) null else parties.get(party.id)
        val clean = party.copy(
            name = party.name.trim(), balancePaise = old?.balancePaise ?: 0,
            createdAt = old?.createdAt ?: now(), lastEntryAt = old?.lastEntryAt,
        )
        val id = if (old == null) parties.insert(clean.copy(id = 0)) else { parties.update(clean); clean.id }
        if (openingPaise > 0) insertEntry(PartyEntry(0, id, EntryType.OPENING, openingPaise, at = now()))
        id
    }

    /** Adds a line to a customer's or supplier's book. PAYMENT and PAID need a [mode] of CASH or UPI. */
    suspend fun addEntry(partyId: Long, type: EntryType, amountPaise: Long, mode: PayMode? = null, note: String = "", dueDay: Long? = null, at: Long = now()): Long =
        db.withTransaction {
            require(type !in setOf(EntryType.PAYMENT, EntryType.PAID) || mode == PayMode.CASH || mode == PayMode.UPI) { "Say how it was paid" }
            insertEntry(PartyEntry(0, partyId, type, amountPaise, mode, note.trim(), dueDay, at = at))
        }

    /**
     * Removes a line. When it came from a credit sale or a return, the goods go back on the shelf too.
     * Removing a photographed bill takes its goods off the shelf again.
     */
    suspend fun deleteEntry(entryId: Long) = db.withTransaction {
        val move = products.moveForEntry(entryId)
        val entry = parties.entry(entryId)
        if (entry?.type == EntryType.BILL && entry.billId != null) undoBill(entry.billId)
        else if (move != null) undoMove(move.id) else removeEntry(entryId)
    }

    private suspend fun insertEntry(entry: PartyEntry): Long {
        require(entry.amountPaise > 0) { "Amount must be more than zero" }
        val id = parties.insertEntry(entry)
        refreshBalance(entry.partyId)
        return id
    }

    private suspend fun removeEntry(entryId: Long) {
        val entry = parties.entry(entryId) ?: return
        parties.deleteEntry(entryId)
        refreshBalance(entry.partyId)
    }

    private suspend fun refreshBalance(partyId: Long) {
        val all = parties.entries(partyId)
        parties.get(partyId)?.let {
            parties.update(it.copy(balancePaise = all.sumOf { e -> e.type.sign * e.amountPaise }, lastEntryAt = all.maxOfOrNull { e -> e.at }))
        }
    }

    // ---- Bills ----

    /** Puts a whole supplier bill in: stock for every line, and the amount owed. */
    suspend fun saveBill(
        supplierId: Long?, lines: List<BillLine>, totalPaise: Long, billNo: String = "",
        billDay: Long = today(), dueDay: Long? = null, photoPath: String? = null, paid: PayMode? = null,
    ): Long = db.withTransaction {
        val billId = extra.insertBill(Bill(0, supplierId, billNo.trim(), billDay, totalPaise, photoPath, now()))
        for (l in lines) addStock(l.productId, l.qtyMilli, l.costPaise, l.expiryDay, supplierId, billId)
        if (supplierId != null && totalPaise > 0) {
            insertEntry(PartyEntry(0, supplierId, EntryType.BILL, totalPaise, note = billNo.trim(), dueDay = dueDay, billId = billId, at = now()))
            if (paid != null) insertEntry(PartyEntry(0, supplierId, EntryType.PAID, totalPaise, paid, billNo.trim(), billId = billId, at = now()))
        }
        billId
    }

    /** Takes a whole bill back: the goods still on the shelf, what is owed, and its payment. */
    suspend fun undoBill(billId: Long) = db.withTransaction {
        for (b in products.billBatches(billId).sortedByDescending { it.id }) products.arrival(b.productId, b.id)?.let { undoMove(it.id) }
        for (e in parties.billEntries(billId)) removeEntry(e.id)
        extra.deleteBill(billId)
    }

    // ---- Money ----

    suspend fun addMoney(type: MoneyType, amountPaise: Long, mode: PayMode = PayMode.CASH, category: String = "", note: String = "", at: Long = now()): Long {
        require(amountPaise > 0) { "Amount must be more than zero" }
        require(mode != PayMode.CREDIT) { "Cash or UPI only" }
        return money.insert(MoneyEntry(0, type, amountPaise, mode, category, note.trim(), at))
    }

    suspend fun deleteMoney(id: Long) = money.delete(id)
    fun moneyOn(day: Long): Flow<List<MoneyEntry>> = money.watch(startOf(day), startOf(day + 1))

    fun day(day: Long): Flow<DaySummary> = combine(
        money.watchTotals(startOf(day), startOf(day + 1)), money.watchClose(day), money.watchCloseBefore(day),
    ) { totals, close, before ->
        val opening = close?.openingCash ?: before?.countedCash ?: 0
        val count = close?.let { DayCount(it.openingCash, it.countedCash, it.upiReceived) }
        DaySummary(totals, opening, count, dayResult(totals, opening, count))
    }

    suspend fun closeDay(day: Long, count: DayCount, at: Long = now()) =
        money.saveClose(DayClose(day, count.openingCash, count.countedCash, count.upiReceived, at))

    /** Cash and UPI written since midnight move into [day], which is being closed late. Returns how to move them back. */
    suspend fun pullInto(day: Long): suspend () -> Unit = db.withTransaction {
        val from = startOf(day + 1)
        val moves = products.paidSince(from); val lines = parties.paidSince(from); val other = money.since(from)
        for (m in moves) products.setMoveTime(m.id, from - 1)
        for (l in lines) parties.setEntryTime(l.id, from - 1)
        for (o in other) money.setTime(o.id, from - 1);
        {
            for (m in moves) products.setMoveTime(m.id, m.at)
            for (l in lines) parties.setEntryTime(l.id, l.at)
            for (o in other) money.setTime(o.id, o.at)
        }
    }

    suspend fun reopenDay(day: Long) = money.deleteClose(day)

    // ---- Asked for, offers, savings ----

    suspend fun addAsk(text: String) = db.withTransaction {
        val clean = text.trim()
        if (clean.isNotEmpty() && extra.askAgain(clean, now()) == 0) extra.insertAsk(MissedAsk(text = clean, count = 1, lastAt = now()))
    }
    fun asks(): Flow<List<MissedAsk>> = extra.watchAsks()
    suspend fun deleteAsk(id: Long) = extra.deleteAsk(id)

    suspend fun startOffer(productId: Long, offerPaise: Long, untilDay: Long): Long = db.withTransaction {
        val product = requireNotNull(products.get(productId))
        extra.endOffers(productId)
        extra.insertOffer(Offer(0, productId, offerPaise, product.pricePaise, untilDay, true, now()))
    }

    suspend fun endOffer(productId: Long) = extra.endOffers(productId)
    fun offer(productId: Long): Flow<Offer?> = extra.watchOffer(productId, today())

    fun savedBetween(fromDay: Long, toDay: Long): Flow<Long> = extra.watchSaved(startOf(fromDay), startOf(toDay + 1))

    suspend fun dismiss(key: String, days: Long) = extra.dismiss(Dismissed(key, today() + days))
    fun dismissed(): Flow<List<String>> = extra.watchDismissed(today())
}
