package com.kadai.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kadai.app.feature.brain.BrainDao
import com.kadai.app.feature.edit.EditDao
import com.kadai.app.feature.money.BookDao
import com.kadai.app.feature.scan.ScanDao
import com.kadai.app.feature.setup.SetupDao
import com.kadai.app.feature.shelf.ShelfDao

@Database(
    entities = [
        Product::class, Pack::class, Batch::class, StockMove::class, Party::class, PartyEntry::class,
        MoneyEntry::class, DayClose::class, Bill::class, MissedAsk::class, Saving::class, Offer::class,
        Dismissed::class,
    ],
    version = 3,
)
abstract class AppDb : RoomDatabase() {
    abstract fun products(): ProductDao
    abstract fun parties(): PartyDao
    abstract fun money(): MoneyDao
    abstract fun extra(): ExtraDao

    abstract fun shelf(): ShelfDao
    abstract fun edit(): EditDao
    abstract fun scan(): ScanDao
    abstract fun book(): BookDao
    abstract fun brain(): BrainDao
    abstract fun setup(): SetupDao

    companion object {
        const val FILE = "kadai.db"

        /** The one way to open a shop file, so a backup is checked with the same migrations the app starts with. */
        fun open(context: Context, name: String) = Room.databaseBuilder(context, AppDb::class.java, name).addMigrations(GROUPS, PRICE_DAY)

        private val PRICE_DAY = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE product ADD COLUMN priceDay INTEGER")
        }

        private val GROUPS = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (c in listOf("category", "brand", "picture")) db.execSQL("ALTER TABLE product ADD COLUMN $c TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_product_archived_category ON product(archived, category)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_move_partyEntryId ON stock_move(partyEntryId)")
            }
        }
    }
}
