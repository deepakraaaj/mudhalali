package com.kadai.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.edit.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class EditSaveTest {
    private lateinit var db: AppDb
    private lateinit var shop: Shop
    private val clock = Clock.fixed(Instant.parse("2026-12-25T06:00:00Z"), ZoneId.of("Asia/Kolkata"))

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
        shop = Shop(db, clock)
    }

    @After fun close() = db.close()

    private val rows = listOf(PackRow(PackKind.SARAM, 16_000, price = "15"), PackRow(PackKind.BOX, 10_000, of = 0, barcode = "999"))
    private val shampoo = Draft(barcode = "111", nameTa = "ஷாம்பு", price = "1", packs = rows, qty = "2", qtyOf = 1, cost = "133", costOf = 1, expiryDay = 21_000)

    @Test fun `a new item goes in with its packs, stock, cost and expiry`() = runTest {
        val done = shop.saveDraft(shampoo) as SaveResult.Done
        val p = shop.product(done.id).first()!!
        assertEquals("ஷாம்பு", p.nameEn); assertEquals(320_000L, p.stockMilli); assertEquals(83L, p.costPaise); assertEquals(21_000L, p.nextExpiryDay)
        assertEquals(listOf(16_000L, 160_000L), shop.packs(done.id).first().map { it.holdsMilli })
        assertEquals(shop.batches(done.id).first().single().id, done.batchId)
    }

    @Test fun `a known barcode opens the item it belongs to`() = runTest {
        val id = (shop.saveDraft(shampoo) as SaveResult.Done).id
        assertEquals(SaveResult.AlreadyThere(id, null), shop.saveDraft(Draft(barcode = " 111 ", nameEn = "Other")))
        val boxId = shop.packs(id).first()[1].id
        assertEquals(SaveResult.AlreadyThere(id, boxId), shop.saveDraft(Draft(barcode = "999", nameEn = "Other")))
        assertEquals(1, db.products().count().first())
    }

    @Test fun `a box code in use elsewhere or twice is refused and nothing changes`() = runTest {
        shop.saveDraft(shampoo)
        val other = Draft(nameEn = "Tea", barcode = "222", packs = listOf(PackRow(PackKind.BOX, 12_000, barcode = "111")))
        assertEquals("ஷாம்பு", (shop.saveDraft(other) as SaveResult.CodeTaken).by!!.nameEn)
        assertEquals("ஷாம்பு", (shop.saveDraft(other.copy(packs = listOf(PackRow(PackKind.BOX, 12_000, barcode = "999")))) as SaveResult.CodeTaken).by!!.nameEn)
        assertEquals(SaveResult.CodeTaken("222", null), shop.saveDraft(other.copy(packs = listOf(PackRow(PackKind.BOX, 12_000, barcode = "222")))))
        assertEquals(1, db.products().count().first())
    }

    @Test fun `changing an item keeps its stock and its own codes`() = runTest {
        val id = (shop.saveDraft(shampoo) as SaveResult.Done).id
        val loaded = draftOf(shop.product(id).first()!!, shop.packs(id).first())
        assertEquals(rows, loaded.packs); assertEquals("only the Tamil name was given", "", loaded.nameEn)
        assertEquals(SaveResult.Done(id, null), shop.saveDraft(loaded.copy(price = "2")))
        val p = shop.product(id).first()!!
        assertEquals(200L, p.pricePaise); assertEquals(320_000L, p.stockMilli); assertEquals(83L, p.costPaise)
        val tea = (shop.saveDraft(Draft(nameEn = "Tea")) as SaveResult.Done).id
        assertTrue(shop.saveDraft(Draft(id = tea, nameEn = "Tea", barcode = "111")) is SaveResult.CodeTaken)
    }

    @Test fun `changing an item keeps its photo, group and brand`() = runTest {
        val id = (shop.saveDraft(shampoo.copy(picture = "toor_dal", category = "DAL", brand = "Tata")) as SaveResult.Done).id
        shop.saveDraft(draftOf(shop.product(id).first()!!, shop.packs(id).first()).copy(price = "2"))
        val p = shop.product(id).first()!!
        assertEquals(listOf("toor_dal", "DAL", "Tata"), listOf(p.picture, p.category, p.brand))
    }

    @Test fun `deleting can be undone`() = runTest {
        val id = (shop.saveDraft(shampoo) as SaveResult.Done).id
        val before = shop.product(id).first()!!
        val undo = shop.removeItem(id)
        assertNull(shop.findBarcode("111"))
        undo()
        assertEquals(before, shop.product(id).first())
        assertEquals(PackKind.BOX, shop.findBarcode("999")!!.pack!!.kind)
    }

    @Test fun `added stock and counts can be taken back`() = runTest {
        val id = (shop.saveDraft(shampoo) as SaveResult.Done).id
        val (_, undoAdd) = shop.addWithUndo(id, 16_000, 100, 21_500)
        assertEquals(336_000L, shop.product(id).first()!!.stockMilli); assertEquals(100L, shop.product(id).first()!!.costPaise)
        undoAdd()
        assertEquals(320_000L, shop.product(id).first()!!.stockMilli); assertEquals(83L, shop.product(id).first()!!.costPaise)
        assertNull(shop.saveCounts(mapOf(id to 320_000L)))
        val undoCount = shop.saveCounts(mapOf(id to 100_000L))!!
        assertEquals(100_000L, shop.product(id).first()!!.stockMilli)
        undoCount()
        assertEquals(320_000L, shop.product(id).first()!!.stockMilli); assertEquals(21_000L, shop.product(id).first()!!.nextExpiryDay)
    }

    @Test fun `the count picks expiring items first, then those not touched longest, never fresh ones`() = runTest {
        suspend fun at(daysAgo: Long, name: String, expiry: Long? = null, stock: Long = 5_000): Long {
            val s = Shop(db, Clock.offset(clock, Duration.ofDays(-daysAgo)))
            return s.saveProduct(Product(nameEn = name)).also { if (stock > 0) s.addStock(it, stock, expiryDay = expiry) }
        }
        at(20, "month old"); val sold = at(90, "sold lately"); at(60, "oldest"); at(15, "expiring", shop.today() + 4)
        at(0, "fresh", shop.today() + 2); at(50, "finished", stock = 0)
        Shop(db, Clock.offset(clock, Duration.ofDays(-1))).sell(sold, 1_000)
        assertEquals(listOf("expiring", "oldest", "month old", "sold lately"), shop.toCount().map { it.product.nameEn })
    }

    @Test fun `a lookup reply gives a name and size, or nothing`() {
        assertEquals(Suggestion("Bru Instant coffee", "50 g"), readSuggestion("""{"product":{"product_name":"Instant coffee","brands":"Bru, HUL","quantity":"50 g"}}"""))
        assertEquals(Suggestion("Bru Gold", ""), readSuggestion("""{"product":{"product_name":"Bru Gold","brands":"BRU"}}"""))
        for (bad in listOf("", "<html>", "{}", """{"product":null}""", """{"product":{"product_name":"","brands":"Bru"}}""", """{"product":{"product_name":null}}""")) {
            assertNull(bad, readSuggestion(bad))
        }
    }
}
