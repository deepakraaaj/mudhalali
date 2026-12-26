package com.kadai.app.feature.shelf

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import com.kadai.app.data.Offer
import com.kadai.app.data.Product
import kotlinx.coroutines.flow.Flow

/** A group or a brand: how many items, and how many of them are finished or low. */
data class GroupCount(val name: String, val items: Int, val short: Int)

data class CounterRow(@Embedded val product: Product, val fullMilli: Long?, val lastBatch: Long?)

/** Read queries only this feature needs. */
@Dao
interface ShelfDao {
    @Query("SELECT category AS name, COUNT(*) AS items, COALESCE(SUM(stockMilli <= lowMilli), 0) AS short FROM product WHERE archived = 0 GROUP BY category")
    fun groups(): Flow<List<GroupCount>>

    @Query("SELECT brand AS name, COUNT(*) AS items, 0 AS short FROM product WHERE archived = 0 AND category = :group GROUP BY brand ORDER BY brand = '', brand COLLATE NOCASE")
    fun brands(group: String): Flow<List<GroupCount>>

    @Query("SELECT COUNT(*) FROM product WHERE archived = 0 AND stockMilli > 0 AND stockMilli <= lowMilli")
    fun countLow(): Flow<Int>

    /** One item in every brand and size the shop has, loose too: anything in [names], and "Brand item" for a brand of the shop's own. */
    @Query("SELECT * FROM product WHERE archived = 0 AND (sizeLabel != '' OR unit != 'PIECE') AND (nameEn IN (:names) OR nameTa IN (:names) OR nameEn = brand || ' ' || :item) ORDER BY brand = '', brand COLLATE NOCASE, id")
    fun packets(item: String, names: List<String>): Flow<List<Product>>

    /** What changes price every day: vegetables, fruit and eggs, and anything named in [always] wherever it stands. */
    @Query("SELECT * FROM product WHERE archived = 0 AND (category IN ('VEG', 'FRUIT') OR (category = 'DAIRY' AND shape = 'TRAY') OR nameEn IN (:always)) ORDER BY id")
    fun daily(always: List<String>): Flow<List<Product>>

    /** Goods on the counter and on hooks: sweets in jars and boxes, and anything in strips. [CounterRow.fullMilli] is what one full jar, box or strip holds. */
    @Query(
        """SELECT p.*, (SELECT MIN(holdsMilli) FROM pack WHERE productId = p.id AND kind = p.shape) AS fullMilli, (SELECT MAX(id) FROM batch WHERE productId = p.id) AS lastBatch
        FROM product p WHERE archived = 0 AND unit = 'PIECE' AND (shape = 'SARAM' OR (category = 'SWEET' AND sizeLabel = '' AND shape IN ('JAR', 'BOX'))) ORDER BY nameEn, id""",
    )
    fun counter(): Flow<List<CounterRow>>

    /** Every offer running now, so the shelf shows the same price as the sale. */
    @Query("SELECT * FROM offer WHERE active = 1 AND untilDay >= :today")
    fun watchOffers(today: Long): Flow<List<Offer>>
}
