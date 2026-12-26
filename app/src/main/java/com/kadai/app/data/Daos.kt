package com.kadai.app.data

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.kadai.app.domain.DayTotals
import kotlinx.coroutines.flow.Flow

/** When something was written down. */
data class Dated(val id: Long, val at: Long)

@Dao
interface ProductDao {
    @RawQuery(observedEntities = [Product::class])
    fun page(query: SupportSQLiteQuery): PagingSource<Int, Product>

    @RawQuery
    suspend fun list(query: SupportSQLiteQuery): List<Product>

    @Query("SELECT * FROM product WHERE id = :id") fun watch(id: Long): Flow<Product?>
    @Query("SELECT * FROM product WHERE id = :id") suspend fun get(id: Long): Product?
    @Query("SELECT * FROM product WHERE barcode = :barcode") suspend fun byBarcode(barcode: String): Product?
    @Query("SELECT COUNT(*) FROM product WHERE archived = 0") fun count(): Flow<Int>
    @Query("SELECT COUNT(*) FROM product WHERE archived = 0 AND stockMilli > 0 AND nextExpiryDay <= :untilDay")
    fun countSellFirst(untilDay: Long): Flow<Int>
    @Query("SELECT COUNT(*) FROM product WHERE archived = 0 AND stockMilli <= 0 AND countedAt IS NOT NULL") fun countFinished(): Flow<Int>
    @Insert suspend fun insert(product: Product): Long
    @Update suspend fun update(product: Product)

    @Query("SELECT * FROM pack WHERE productId = :id ORDER BY holdsMilli") fun watchPacks(id: Long): Flow<List<Pack>>
    @Query("SELECT * FROM pack WHERE productId = :id ORDER BY holdsMilli") suspend fun packs(id: Long): List<Pack>
    @Query("SELECT * FROM pack WHERE barcode = :barcode") suspend fun packByBarcode(barcode: String): Pack?
    @Query("DELETE FROM pack WHERE productId = :id") suspend fun deletePacks(id: Long)
    @Insert suspend fun insertPacks(packs: List<Pack>)

    @Query("SELECT * FROM batch WHERE productId = :id AND qtyMilli > 0 ORDER BY expiryDay IS NULL, expiryDay, receivedDay, id")
    fun watchBatches(id: Long): Flow<List<Batch>>
    @Query("SELECT * FROM batch WHERE productId = :id") suspend fun batches(id: Long): List<Batch>
    @Query("SELECT * FROM batch WHERE id = :id") suspend fun batch(id: Long): Batch?
    @Query("SELECT * FROM batch WHERE billId = :billId") suspend fun billBatches(billId: Long): List<Batch>
    @Query("DELETE FROM batch WHERE id = :id") suspend fun deleteBatch(id: Long)
    @Query("SELECT * FROM stock_move WHERE productId = :productId AND type = 'IN' AND taken LIKE :batchId || ':%' LIMIT 1")
    suspend fun arrival(productId: Long, batchId: Long): StockMove?
    @Insert suspend fun insertBatch(batch: Batch): Long
    @Update suspend fun updateBatch(batch: Batch)

    /** When the shelf was last counted, or first stocked, going by what is still on record. */
    @Query("SELECT COALESCE((SELECT MAX(at) FROM stock_move WHERE productId = :id AND type IN ('COUNT_UP', 'COUNT_DOWN')), (SELECT MIN(at) FROM stock_move WHERE productId = :id AND type = 'IN'))")
    suspend fun lastCounted(id: Long): Long?
    /** Cash and UPI sales since [from], for closing late at night. */
    @Query("SELECT id, at FROM stock_move WHERE type = 'SOLD' AND payMode != 'CREDIT' AND at >= :from") suspend fun paidSince(from: Long): List<Dated>
    @Query("UPDATE stock_move SET at = :at WHERE id = :id") suspend fun setMoveTime(id: Long, at: Long)
    @Insert suspend fun insertMove(move: StockMove): Long
    @Query("SELECT * FROM stock_move WHERE id = :id") suspend fun move(id: Long): StockMove?
    @Query("SELECT * FROM stock_move WHERE partyEntryId = :entryId LIMIT 1") suspend fun moveForEntry(entryId: Long): StockMove?
    @Query("DELETE FROM stock_move WHERE id = :id") suspend fun deleteMove(id: Long)
    @Query("SELECT * FROM stock_move WHERE productId = :id ORDER BY at DESC, id DESC LIMIT :limit")
    fun watchMoves(id: Long, limit: Int): Flow<List<StockMove>>
}

@Dao
interface PartyDao {
    @Query("SELECT * FROM party WHERE kind = :kind AND archived = 0 ORDER BY balancePaise DESC, name COLLATE NOCASE")
    fun watchAll(kind: PartyKind): Flow<List<Party>>
    @Query("SELECT * FROM party WHERE kind = :kind AND archived = 0") suspend fun all(kind: PartyKind): List<Party>
    @Query("SELECT * FROM party WHERE id = :id") fun watch(id: Long): Flow<Party?>
    @Query("SELECT * FROM party WHERE id = :id") suspend fun get(id: Long): Party?
    @Query("SELECT COALESCE(SUM(balancePaise), 0) FROM party WHERE kind = :kind AND archived = 0 AND balancePaise > 0")
    fun totalOwed(kind: PartyKind): Flow<Long>
    @Insert suspend fun insert(party: Party): Long
    @Update suspend fun update(party: Party)

    @Query("SELECT * FROM party_entry WHERE partyId = :id ORDER BY at DESC, id DESC") fun watchEntries(id: Long): Flow<List<PartyEntry>>
    @Query("SELECT * FROM party_entry WHERE partyId = :id ORDER BY at, id") suspend fun entries(id: Long): List<PartyEntry>
    @Query("SELECT * FROM party_entry WHERE id = :id") suspend fun entry(id: Long): PartyEntry?
    @Query("SELECT * FROM party_entry WHERE billId = :billId") suspend fun billEntries(billId: Long): List<PartyEntry>
    @Query("SELECT id, at FROM party_entry WHERE mode IN ('CASH', 'UPI') AND at >= :from") suspend fun paidSince(from: Long): List<Dated>
    @Query("UPDATE party_entry SET at = :at WHERE id = :id") suspend fun setEntryTime(id: Long, at: Long)
    @Insert suspend fun insertEntry(entry: PartyEntry): Long
    @Query("DELETE FROM party_entry WHERE id = :id") suspend fun deleteEntry(id: Long)
}

@Dao
interface MoneyDao {
    @Insert suspend fun insert(entry: MoneyEntry): Long
    @Query("DELETE FROM money_entry WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM money_entry WHERE at >= :from AND at < :to ORDER BY at DESC, id DESC")
    fun watch(from: Long, to: Long): Flow<List<MoneyEntry>>

    @Query("SELECT id, at FROM money_entry WHERE at >= :from") suspend fun since(from: Long): List<Dated>
    @Query("UPDATE money_entry SET at = :at WHERE id = :id") suspend fun setTime(id: Long, at: Long)

    @Upsert suspend fun saveClose(close: DayClose)
    @Query("DELETE FROM day_close WHERE day = :day") suspend fun deleteClose(day: Long)
    @Query("SELECT * FROM day_close WHERE day = :day") fun watchClose(day: Long): Flow<DayClose?>
    @Query("SELECT * FROM day_close WHERE day < :day ORDER BY day DESC LIMIT 1") fun watchCloseBefore(day: Long): Flow<DayClose?>
    @Query("SELECT * FROM day_close WHERE day BETWEEN :from AND :to ORDER BY day") fun watchCloses(from: Long, to: Long): Flow<List<DayClose>>

    @Query(
        """
        SELECT
          (SELECT COALESCE(SUM(totalPaise),0) FROM stock_move WHERE type='SOLD' AND payMode='CASH' AND at>=:from AND at<:to) AS tappedCash,
          (SELECT COALESCE(SUM(totalPaise),0) FROM stock_move WHERE type='SOLD' AND payMode='UPI' AND at>=:from AND at<:to) AS tappedUpi,
          (SELECT COALESCE(SUM(amountPaise),0) FROM party_entry WHERE type='CREDIT' AND at>=:from AND at<:to) AS creditGiven,
          (SELECT COALESCE(SUM(amountPaise),0) FROM party_entry WHERE type='PAYMENT' AND mode='CASH' AND at>=:from AND at<:to) AS creditReceivedCash,
          (SELECT COALESCE(SUM(amountPaise),0) FROM party_entry WHERE type='PAYMENT' AND mode='UPI' AND at>=:from AND at<:to) AS creditReceivedUpi,
          (SELECT COALESCE(SUM(amountPaise),0) FROM party_entry WHERE type='PAID' AND mode='CASH' AND at>=:from AND at<:to) AS supplierPaidCash,
          (SELECT COALESCE(SUM(amountPaise),0) FROM party_entry WHERE type='PAID' AND mode='UPI' AND at>=:from AND at<:to) AS supplierPaidUpi,
          (SELECT COALESCE(SUM(amountPaise),0) FROM money_entry WHERE type='EXPENSE' AND mode='CASH' AND at>=:from AND at<:to) AS expenseCash,
          (SELECT COALESCE(SUM(amountPaise),0) FROM money_entry WHERE type='EXPENSE' AND mode='UPI' AND at>=:from AND at<:to) AS expenseUpi,
          (SELECT COALESCE(SUM(amountPaise),0) FROM money_entry WHERE type='OWNER_TOOK' AND mode='CASH' AND at>=:from AND at<:to) AS ownerTookCash,
          (SELECT COALESCE(SUM(amountPaise),0) FROM money_entry WHERE type='OWNER_ADDED' AND mode='CASH' AND at>=:from AND at<:to) AS ownerAddedCash
        """
    )
    fun watchTotals(from: Long, to: Long): Flow<DayTotals>
}

@Dao
interface ExtraDao {
    @Insert suspend fun insertBill(bill: Bill): Long
    @Query("SELECT * FROM bill WHERE supplierId = :supplierId ORDER BY billDay DESC, id DESC") fun watchBills(supplierId: Long): Flow<List<Bill>>
    @Query("DELETE FROM bill WHERE id = :id") suspend fun deleteBill(id: Long)
    @Query("SELECT * FROM bill WHERE id = :id") suspend fun bill(id: Long): Bill?

    // Two steps: the SQLite in Android 8 to 10 has no "ON CONFLICT DO UPDATE".
    @Query("UPDATE missed_ask SET count = count + 1, lastAt = :at WHERE text = :text") suspend fun askAgain(text: String, at: Long): Int
    @Insert suspend fun insertAsk(ask: MissedAsk)
    @Query("SELECT * FROM missed_ask ORDER BY count DESC, lastAt DESC") fun watchAsks(): Flow<List<MissedAsk>>
    @Query("DELETE FROM missed_ask WHERE id = :id") suspend fun deleteAsk(id: Long)

    @Insert suspend fun insertSaving(saving: Saving): Long
    @Query("SELECT COALESCE(SUM(amountPaise),0) FROM saving WHERE at >= :from AND at < :to") fun watchSaved(from: Long, to: Long): Flow<Long>

    @Query("DELETE FROM saving WHERE moveId = :moveId") suspend fun deleteSavingFor(moveId: Long)
    @Query("SELECT * FROM offer WHERE productId = :productId AND active = 1 AND untilDay >= :today ORDER BY id DESC LIMIT 1")
    suspend fun offerNow(productId: Long, today: Long): Offer?

    @Insert suspend fun insertOffer(offer: Offer): Long
    @Query("UPDATE offer SET active = 0 WHERE productId = :productId") suspend fun endOffers(productId: Long)
    @Query("SELECT * FROM offer WHERE productId = :productId AND active = 1 AND untilDay >= :today ORDER BY id DESC LIMIT 1")
    fun watchOffer(productId: Long, today: Long): Flow<Offer?>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun dismiss(dismissed: Dismissed)
    @Query("SELECT `key` FROM dismissed WHERE untilDay >= :today") fun watchDismissed(today: Long): Flow<List<String>>
}

/*
 * One extra DAO per feature. A feature adds the queries only it needs here and never touches the DAOs
 * above. Queries here read. All writes to stock and money go through Shop.
 */
