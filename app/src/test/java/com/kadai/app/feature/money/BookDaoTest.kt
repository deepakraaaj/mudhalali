package com.kadai.app.feature.money

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.domain.DayCount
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
class BookDaoTest {
    private lateinit var db: AppDb
    private lateinit var shop: Shop
    private var time = Instant.parse("2026-12-25T06:00:00Z")
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Asia/Kolkata")
        override fun withZone(zone: ZoneId) = this
        override fun instant() = time
    }

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
        shop = Shop(db, clock)
    }

    @After fun close() = db.close()

    private suspend fun days(from: Long, to: Long) = shop.salesBetween(from, to).first()

    @Test fun `each day in the list equals that day on its own, right up to midnight`() = runTest {
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"), openingPaise = 9_000)
        val agency = shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency"))
        val soap = shop.saveProduct(Product(nameEn = "Soap", pricePaise = 1_000))
        // 23:59:59.999 and 00:00 in India, on both sides of the same midnight.
        for (at in listOf("2026-12-24T18:29:59.999Z", "2026-12-24T18:30:00Z", "2026-12-25T06:00:00Z")) {
            time = Instant.parse(at)
            shop.sell(soap, 1_000); shop.sell(soap, 2_000, PayMode.UPI); shop.sell(soap, 3_000, PayMode.CREDIT, ravi)
            shop.addEntry(ravi, EntryType.CREDIT, 11); shop.addEntry(ravi, EntryType.PAYMENT, 12, PayMode.CASH); shop.addEntry(ravi, EntryType.PAYMENT, 13, PayMode.UPI)
            shop.addEntry(agency, EntryType.PAID, 14, PayMode.CASH); shop.addEntry(agency, EntryType.PAID, 15, PayMode.UPI); shop.addEntry(agency, EntryType.BILL, 16)
            shop.addMoney(MoneyType.EXPENSE, 17); shop.addMoney(MoneyType.EXPENSE, 18, PayMode.UPI)
            shop.addMoney(MoneyType.OWNER_TOOK, 19); shop.addMoney(MoneyType.OWNER_ADDED, 20)
        }
        val today = shop.today()
        shop.closeDay(today - 1, DayCount(100, 5_000, 4_000))
        val list = days(today - 2, today)
        assertEquals(3, list.size)
        for (d in list) assertEquals(shop.day(d.day).first().result.copy(expectedCash = 0), d.result.copy(expectedCash = 0))
        assertEquals("yesterday has one round, today two", listOf(false, true, true), list.map { it.result.total != 0L })
        assertEquals(2 * (1_000L + 2_000 + 3_000 + 11), list[2].result.total)
    }

    @Test fun `open lines skip settled people and suppliers`() = runTest {
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"), 500)
        val mala = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Mala"), 500)
        shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency"), 500)
        shop.addEntry(mala, EntryType.PAYMENT, 700, PayMode.CASH)
        assertEquals(listOf(ravi), db.book().openEntries(PartyKind.CUSTOMER).first().map { it.partyId })
        assertEquals("an advance does not shrink what others owe", 500L, shop.totalOwed(PartyKind.CUSTOMER).first())
    }

    @Test fun `profit counts only tapped sales with a price and a known cost`() = runTest {
        val known = shop.saveProduct(Product(nameEn = "Soap", pricePaise = 1_000)); shop.addStock(known, 10_000, 800)
        val noCost = shop.saveProduct(Product(nameEn = "Eggs", pricePaise = 600)); shop.addStock(noCost, 10_000)
        val noPrice = shop.saveProduct(Product(nameEn = "Tea")); shop.addStock(noPrice, 10_000, 900)
        shop.sell(known, 2_000); shop.sell(noCost, 1_000); shop.sell(noPrice, 1_000)
        val d = shop.today()
        assertEquals(Profit(400, 1, 3), db.book().profit(shop.startOf(d), shop.startOf(d + 1)).first())
        assertEquals(Profit(0, 0, 0), db.book().profit(shop.startOf(d - 1), shop.startOf(d)).first())
    }

    @Test fun `lines that came from a sale are known`() = runTest {
        val soap = shop.saveProduct(Product(nameEn = "Soap", pricePaise = 1_000)); shop.addStock(soap, 5_000)
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"))
        shop.addEntry(ravi, EntryType.CREDIT, 100); shop.sell(soap, 1_000, PayMode.CREDIT, ravi)
        val fromSale = db.book().linesFromSales(ravi).first()
        assertEquals(listOf(1_000L), shop.entries(ravi).first().filter { it.id in fromSale }.map { it.amountPaise })
    }

    @Test fun `taking cash home at closing keeps the sales right, and undo puts everything back`() = runTest {
        val d = shop.today()
        val undo = shop.finishDay(d, DayCount(1_000, 9_000, 500), takePaise = 6_000)
        shop.day(d).first().let { assertEquals(8_500L, it.result.total); assertEquals(3_000L, it.count!!.countedCash) }
        assertEquals("tomorrow starts with what stayed", 3_000L, shop.day(d + 1).first().openingCash)
        undo()
        shop.day(d).first().let { assertNull(it.count); assertEquals(0L, it.totals.ownerTookCash) }
    }

    @Test fun `correcting yesterday corrects how today started`() = runTest {
        val d = shop.today()
        shop.finishDay(d - 1, DayCount(0, 5_000, 0), 0)
        shop.finishDay(d, DayCount(5_000, 8_000, 0), 0)
        val undo = shop.finishDay(d - 1, DayCount(0, 6_000, 0), 0)
        assertEquals(2_000L, shop.day(d).first().result.total)
        undo()
        assertEquals(3_000L, shop.day(d).first().result.total); assertEquals(5_000L, shop.day(d - 1).first().result.total)
    }

    @Test fun `a forgotten expense can be put on yesterday`() = runTest {
        val d = shop.today()
        shop.addMoney(MoneyType.EXPENSE, 700, at = shop.momentIn(d - 1))
        assertEquals(700L, shop.day(d - 1).first().totals.expenseCash); assertEquals(0L, shop.day(d).first().totals.expenseCash)
        assertEquals(shop.now(), shop.momentIn(d))
    }

    @Test fun `cash moved after closing asks for a new count`() = runTest {
        val d = shop.today(); val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"), 5_000)
        shop.addEntry(ravi, EntryType.PAYMENT, 100, PayMode.CASH)
        shop.finishDay(d, DayCount(0, 900, 0), 100)
        val changed = db.book().changedAfterClose(d, shop.startOf(d + 1))
        assertFalse(changed.first())
        time += Duration.ofMinutes(5)
        shop.addEntry(ravi, EntryType.CREDIT, 100)
        assertFalse("credit does not touch the box", changed.first())
        shop.addEntry(ravi, EntryType.PAYMENT, 100, PayMode.CASH)
        assertTrue(changed.first())
        shop.finishDay(d, DayCount(0, 900, 0), 0)
        assertFalse(changed.first())
    }
}
