package com.kadai.app.feature.brain

import androidx.room.Dao
import androidx.room.Query
import com.kadai.app.data.Batch
import com.kadai.app.data.Offer
import com.kadai.app.data.Pack
import com.kadai.app.data.PartyEntry
import com.kadai.app.data.Product
import com.kadai.app.data.StockMove
import kotlinx.coroutines.flow.Flow

data class LastOut(val productId: Long, val at: Long)

/** One delivery of an item, for comparing buying costs. */
data class Bought(val productId: Long, val costPaise: Long, val receivedDay: Long)

/** Read queries only this feature needs. */
@Dao
interface BrainDao {
    /** The value means nothing. It arrives again whenever one of these tables changes. */
    @Query(
        """SELECT (SELECT COUNT(*) FROM product) + (SELECT COUNT(*) FROM pack) + (SELECT COUNT(*) FROM batch) + (SELECT COUNT(*) FROM stock_move) +
        (SELECT COUNT(*) FROM party) + (SELECT COUNT(*) FROM party_entry) + (SELECT COUNT(*) FROM offer) + (SELECT COUNT(*) FROM dismissed) +
        (SELECT COUNT(*) FROM day_close) + (SELECT COUNT(*) FROM saving) + (SELECT COUNT(*) FROM missed_ask) + (SELECT COUNT(*) FROM money_entry)""",
    )
    fun changes(): Flow<Long>

    /** Items that are or were in the shop. The ready list can hold thousands that never were. */
    @Query("SELECT * FROM product WHERE archived = 0 AND (countedAt IS NOT NULL OR id IN (SELECT productId FROM stock_move))")
    suspend fun stocked(): List<Product>
    @Query("SELECT * FROM batch WHERE qtyMilli > 0") suspend fun batches(): List<Batch>
    @Query("SELECT * FROM pack") suspend fun packs(): List<Pack>
    @Query("SELECT * FROM stock_move WHERE at >= :from") suspend fun moves(from: Long): List<StockMove>
    @Query("SELECT productId, MAX(at) AS at FROM stock_move WHERE type IN ('SOLD','COUNT_DOWN') GROUP BY productId")
    suspend fun lastOut(): List<LastOut>
    @Query("SELECT * FROM offer WHERE active = 1 AND untilDay >= :today") suspend fun offers(today: Long): List<Offer>
    @Query("SELECT e.* FROM party_entry e JOIN party p ON p.id = e.partyId WHERE p.archived = 0 AND p.balancePaise > 0")
    suspend fun openLines(): List<PartyEntry>

    /** Deliveries from one supplier with a cost, oldest first. The IN move names its batch as "id:quantity". */
    @Query(
        """SELECT b.productId, b.costPaise, b.receivedDay FROM stock_move m JOIN batch b ON b.productId = m.productId AND m.taken = b.id || ':' || m.qtyMilli
        WHERE m.type = 'IN' AND m.costPaise IS NOT NULL AND b.supplierId = :supplierId AND b.costPaise IS NOT NULL ORDER BY b.receivedDay, b.id""",
    )
    suspend fun bought(supplierId: Long): List<Bought>

    @Query("SELECT COUNT(*) FROM product WHERE archived = 0") suspend fun productCount(): Int
    @Query("SELECT EXISTS(SELECT 1 FROM day_close WHERE day = :day)") suspend fun isClosed(day: Long): Boolean
    /** Anything written that day, or the shop closes its days as a habit. */
    @Query(
        """SELECT EXISTS(SELECT 1 FROM stock_move WHERE type = 'SOLD' AND at >= :from AND at < :to) OR EXISTS(SELECT 1 FROM money_entry WHERE at >= :from AND at < :to)
        OR EXISTS(SELECT 1 FROM party_entry WHERE type != 'OPENING' AND at >= :from AND at < :to) OR EXISTS(SELECT 1 FROM day_close WHERE day BETWEEN :day - 7 AND :day)""",
    )
    suspend fun wasOpen(day: Long, from: Long, to: Long): Boolean
}
