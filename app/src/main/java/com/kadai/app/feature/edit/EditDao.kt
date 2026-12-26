package com.kadai.app.feature.edit

import androidx.room.Dao
import androidx.room.Query
import com.kadai.app.data.Product

/** Read queries only this feature needs. */
@Dao
interface EditDao {
    /** Items worth counting: expiring by [soonDay] first, then sold or counted longest ago. Skips those counted after [before]. */
    @Query(
        """
        SELECT * FROM product
        WHERE archived = 0 AND stockMilli > 0 AND (countedAt IS NULL OR countedAt < :before)
        ORDER BY (nextExpiryDay IS NOT NULL AND nextExpiryDay <= :soonDay) DESC,
          MAX(COALESCE(countedAt, 0), COALESCE((SELECT MAX(at) FROM stock_move WHERE productId = product.id AND type = 'SOLD'), 0)), id
        LIMIT :limit
        """
    )
    suspend fun toCount(before: Long, soonDay: Long, limit: Int): List<Product>

    /** The stock-in move that filled exactly one batch. See encodeTaken. */
    @Query("SELECT id FROM stock_move WHERE productId = :productId AND type = 'IN' AND taken = :taken")
    suspend fun moveIn(productId: Long, taken: String): Long?
}
