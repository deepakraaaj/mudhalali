package com.kadai.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SellUnit { PIECE, KG, LITRE }

/**
 * How the drawn pack looks when there is no photo. SARAM is a hanging strip of joined sachets, SACK is
 * an open sack of loose goods, TIN is a large oil tin, TRAY is an egg tray.
 */
enum class PackShape { BAG, BOX, JAR, BOTTLE, SARAM, SACK, TIN, TRAY }

/** Bigger packs an item comes in. */
enum class PackKind { PACKET, SARAM, BUNDLE, DOZEN, TRAY, BOX, SACK, TIN, JAR }

enum class PayMode { CASH, UPI, CREDIT }

@Entity(
    tableName = "product",
    indices = [Index("barcode", unique = true), Index("nextExpiryDay"), Index("stockMilli"), Index("supplierId"), Index("archived", "nameEn", "id"), Index("archived", "category")],
)
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barcode: String? = null,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val nameEn: String,
    val nameTa: String = "",
    /** "500 g", "1 litre", or "₹10" for a packet asked for by its price. Empty for loose goods. */
    val sizeLabel: String = "",
    val unit: SellUnit = SellUnit.PIECE,
    val shape: PackShape = PackShape.BAG,
    /** Pack colour, 0xRRGGBB. */
    val color: Int = 0x59636E,
    /** Absolute path of a small photo inside the app's files folder. */
    val photoPath: String? = null,
    /** Selling price of one piece, kg or litre. 0 means not set yet. */
    val pricePaise: Long = 0,
    val mrpPaise: Long? = null,
    /** Latest buying cost of one piece, kg or litre. */
    val costPaise: Long? = null,
    val supplierId: Long? = null,
    /** Ask for an expiry date when stock comes in. */
    val trackExpiry: Boolean = true,
    /** Kept equal to the sum of this product's batches by [Shop]. Never write it elsewhere. */
    val stockMilli: Long = 0,
    /** Kept equal to the earliest expiry among batches with stock by [Shop]. */
    val nextExpiryDay: Long? = null,
    /** At or below this counts as low. */
    val lowMilli: Long = 3000,
    /** When stock was last known to be right: counted, or first added. */
    val countedAt: Long? = null,
    val archived: Boolean = false,
    val createdAt: Long = 0,
    /** Lower-case names, size and barcode, for search. Filled by [Shop]. */
    val searchKey: String = "",
    /** The group it stands in: an Aisle name, or empty when nobody chose one. */
    @ColumnInfo(defaultValue = "") val category: String = "",
    @ColumnInfo(defaultValue = "") val brand: String = "",
    /** Name of a photo that ships with the app. The owner's own photo in [photoPath] comes first. */
    @ColumnInfo(defaultValue = "") val picture: String = "",
    /** The day the selling price was last set. Null for prices from before the app kept this. */
    val priceDay: Long? = null,
)

/** Nothing left, and the shop knows it. An item only listed so far is not finished: nobody has said how much there is. */
val Product.finished get() = stockMilli <= 0 && countedAt != null
val Product.notCounted get() = stockMilli <= 0 && countedAt == null

/**
 * A bigger pack of the same item: a saram of 16 sachets, a box of 10 saram, a 25 kg sack. Stock is
 * always kept in the smallest unit; packs only say how to buy, sell and show it.
 */
@Entity(tableName = "pack", indices = [Index("productId"), Index("barcode", unique = true)])
data class Pack(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val kind: PackKind,
    /** How much of the smallest unit is inside: a saram of 16 = 16000, a box of 10 such saram = 160000. */
    val holdsMilli: Long,
    /** Price when sold whole. Null means the shop does not sell it whole. */
    val pricePaise: Long? = null,
    /** A box often carries its own barcode, different from the packet inside. */
    val barcode: String? = null,
)

@Entity(tableName = "batch", indices = [Index("productId"), Index("expiryDay")])
data class Batch(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val qtyMilli: Long,
    val expiryDay: Long? = null,
    val costPaise: Long? = null,
    val supplierId: Long? = null,
    val billId: Long? = null,
    val receivedDay: Long,
)

enum class MoveType { IN, SOLD, COUNT_DOWN, COUNT_UP, RETURNED, WASTED }

@Entity(tableName = "stock_move", indices = [Index("productId", "at"), Index("at"), Index("partyEntryId")])
data class StockMove(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val type: MoveType,
    /** Always positive. */
    val qtyMilli: Long,
    /** For SOLD: what the customer paid or owes in total. */
    val totalPaise: Long? = null,
    /** For SOLD, RETURNED, WASTED: buying cost in total, when known for all of it. */
    val costPaise: Long? = null,
    val payMode: PayMode? = null,
    /** For a credit sale or a return: the line in the customer's or supplier's book. */
    val partyEntryId: Long? = null,
    /** Which batches it came from, for undo. See encodeTaken. */
    val taken: String = "",
    val at: Long,
)

enum class PartyKind { CUSTOMER, SUPPLIER }

@Entity(tableName = "party", indices = [Index("kind", "name")])
data class Party(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: PartyKind,
    val name: String,
    val phone: String = "",
    val note: String = "",
    /** Customer: they owe the shop. Supplier: the shop owes them. Recomputed by [Shop] from entries. */
    val balancePaise: Long = 0,
    /** Customer: warn above this. */
    val limitPaise: Long? = null,
    /** Supplier: days they visit. Bit 0 is Monday, bit 6 is Sunday. */
    val visitDays: Int = 0,
    /** Supplier: null means nobody has asked them yet. */
    val takesReturns: Boolean? = null,
    /** Supplier: takes things back only when at least this many days are left. */
    val returnDaysBefore: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long = 0,
    val lastEntryAt: Long? = null,
)

/**
 * OPENING: balance copied from the old notebook. Not a sale.
 * CREDIT, PAYMENT: customer took goods, customer paid.
 * BILL, PAID, RETURN: supplier delivered, shop paid them, supplier took goods back.
 */
enum class EntryType(val sign: Int) { OPENING(1), CREDIT(1), PAYMENT(-1), BILL(1), PAID(-1), RETURN(-1) }

@Entity(tableName = "party_entry", indices = [Index("partyId", "at"), Index("at")])
data class PartyEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val partyId: Long,
    val type: EntryType,
    /** Always positive. The type says which way it goes. */
    val amountPaise: Long,
    /** For PAYMENT and PAID. */
    val mode: PayMode? = null,
    val note: String = "",
    /** For CREDIT and BILL: when it should be paid. */
    val dueDay: Long? = null,
    val billId: Long? = null,
    val at: Long,
)

enum class MoneyType { EXPENSE, OWNER_TOOK, OWNER_ADDED }

/** Money that is not a sale and not tied to a customer or supplier. */
@Entity(tableName = "money_entry", indices = [Index("at")])
data class MoneyEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MoneyType,
    val amountPaise: Long,
    /** CASH or UPI. */
    val mode: PayMode = PayMode.CASH,
    /** "rent", "power", "wages", "transport", "other"... */
    val category: String = "",
    val note: String = "",
    val at: Long,
)

@Entity(tableName = "day_close")
data class DayClose(
    @PrimaryKey val day: Long,
    val openingCash: Long,
    val countedCash: Long,
    val upiReceived: Long,
    val closedAt: Long,
)

@Entity(tableName = "bill", indices = [Index("supplierId")])
data class Bill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long?,
    val billNo: String = "",
    val billDay: Long,
    val totalPaise: Long,
    val photoPath: String? = null,
    val createdAt: Long,
)

/** Something customers asked for that the shop did not have. */
@Entity(tableName = "missed_ask", indices = [Index("text", unique = true)])
data class MissedAsk(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val count: Int = 1,
    val lastAt: Long,
)

enum class SavingKind { RETURNED, SOLD_BEFORE_EXPIRY }

/** Money the app really saved: only what the owner confirmed. */
@Entity(tableName = "saving", indices = [Index("at")])
data class Saving(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: SavingKind,
    val productId: Long,
    val amountPaise: Long,
    /** The sale or return it came from, so undoing that removes it. */
    val moveId: Long,
    val at: Long,
)

/** An offer running on a batch, so its sales can be counted as saved. */
@Entity(tableName = "offer", indices = [Index("productId")])
data class Offer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val offerPaise: Long,
    val normalPaise: Long,
    val untilDay: Long,
    val active: Boolean = true,
    val createdAt: Long,
)

/** Advice the owner waved away, so it does not nag. */
@Entity(tableName = "dismissed")
data class Dismissed(@PrimaryKey val key: String, val untilDay: Long)
