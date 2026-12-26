package com.kadai.app.feature.setup

import androidx.room.Dao
import androidx.room.Query
import com.kadai.app.data.Product
import kotlinx.coroutines.flow.Flow

data class ShelfName(val nameEn: String, val nameTa: String, val sizeLabel: String, val pricePaise: Long = 0, val id: Long = 0, val brand: String = "")

/** What a shop holds, so the owner can recognise a backup before using it. */
data class ShopCounts(val items: Int, val customers: Int, val customersOwePaise: Long, val suppliers: Int, val entries: Int) {
    val isEmpty get() = items == 0 && customers == 0 && suppliers == 0 && entries == 0
}

/** Read queries only this feature needs. */
@Dao
interface SetupDao {
    @Query("SELECT * FROM product WHERE archived = 0 AND photoPath IS NULL AND (category = '' OR picture = '')") suspend fun unsorted(): List<Product>
    @Query("SELECT nameEn, nameTa, sizeLabel, pricePaise, id, brand FROM product WHERE archived = 0") fun watchNames(): Flow<List<ShelfName>>
    @Query("SELECT nameEn, nameTa, sizeLabel, pricePaise, id, brand FROM product WHERE archived = 0") suspend fun names(): List<ShelfName>

    @Query("SELECT * FROM product WHERE archived = 0 AND pricePaise = 0 ORDER BY id") suspend fun unpriced(): List<Product>
    @Query("SELECT COUNT(*) FROM product WHERE archived = 0 AND pricePaise = 0") fun countUnpriced(): Flow<Int>

    @Query(
        """
        SELECT
          (SELECT COUNT(*) FROM product WHERE archived = 0) AS items,
          (SELECT COUNT(*) FROM party WHERE kind = 'CUSTOMER' AND archived = 0) AS customers,
          (SELECT COALESCE(SUM(balancePaise), 0) FROM party WHERE kind = 'CUSTOMER' AND archived = 0 AND balancePaise > 0) AS customersOwePaise,
          (SELECT COUNT(*) FROM party WHERE kind = 'SUPPLIER' AND archived = 0) AS suppliers,
          (SELECT COUNT(*) FROM party_entry) + (SELECT COUNT(*) FROM stock_move) + (SELECT COUNT(*) FROM money_entry) AS entries
        """
    )
    suspend fun counts(): ShopCounts
}
