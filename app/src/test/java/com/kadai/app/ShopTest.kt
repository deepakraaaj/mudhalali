package com.kadai.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.finished
import com.kadai.app.data.notCounted
import com.kadai.app.data.*
import com.kadai.app.domain.DayCount
import com.kadai.app.feature.money.finishDay
import com.kadai.app.feature.money.unpaid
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
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ShopTest {
    private lateinit var db: AppDb
    private lateinit var shop: Shop
    private var time = Instant.parse("2026-12-25T06:00:00Z")
    private var tick = 0L
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Asia/Kolkata")
        override fun withZone(zone: ZoneId?) = this
        override fun instant() = time.also { time = time.plusMillis(tick) }
    }
    private fun later(minutes: Long) { time = time.plusSeconds(minutes * 60) }

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
        shop = Shop(db, clock)
    }

    @After fun close() = db.close()

    private suspend fun shampoo() = shop.saveProduct(
        Product(nameEn = "Shampoo", nameTa = "ஷாம்பு", shape = PackShape.SARAM, pricePaise = 100, barcode = "111"),
        listOf(Pack(0, 0, PackKind.SARAM, 16_000, 1500), Pack(0, 0, PackKind.BOX, 160_000, null, "999")),
    )

    @Test fun `scanning finds the item or its box`() = runTest {
        val id = shampoo()
        assertEquals(Found(shop.product(id).first()!!, null), shop.findBarcode("111"))
        assertEquals(PackKind.BOX, shop.findBarcode("999")!!.pack!!.kind)
        assertNull(shop.findBarcode("000"))
        assertEquals(listOf(id), shop.find("ஷாம்").map { it.id })
        assertEquals(emptyList<Product>(), shop.find("100%"))
    }

    @Test fun `undoing the first delivery works on a phone slow enough for the clock to move`() = runTest {
        tick = 1
        val id = shampoo(); shop.addStock(id, 10_000)
        shop.undoMove(db.products().watchMoves(id, 5).first().single().id)
        assertEquals(0L, shop.product(id).first()!!.stockMilli)
    }

    @Test fun `an item only listed so far is not finished`() = runTest {
        val id = shampoo()
        assertEquals(0, db.products().countFinished().first()); assertEquals(true, shop.product(id).first()!!.notCounted)
        val batch = shop.addStock(id, 10_000)
        shop.waste(batch, 10_000)
        assertEquals(1, db.products().countFinished().first()); assertEquals(true, shop.product(id).first()!!.finished)
    }

    @Test fun `selling a saram takes sixteen, expiring first, and undo restores everything`() = runTest {
        val id = shampoo()
        shop.addStock(id, 160_000, 83, shop.today() + 200)
        shop.addStock(id, 10_000, 80, shop.today() + 5)
        assertEquals(shop.today() + 5, shop.product(id).first()!!.nextExpiryDay)
        val sale = shop.sell(id, 16_000, totalPaise = 1500)
        assertEquals(154_000L, shop.product(id).first()!!.stockMilli)
        assertEquals(shop.today() + 200, shop.product(id).first()!!.nextExpiryDay)
        assertEquals(10 * 80L + 6 * 83L, db.products().move(sale)!!.costPaise)
        assertEquals(1500L, shop.day(shop.today()).first().result.total)
        shop.undoSale(sale)
        assertEquals(170_000L, shop.product(id).first()!!.stockMilli)
        assertEquals(0L, shop.day(shop.today()).first().result.total)
    }

    @Test fun `selling more than known stops at zero`() = runTest {
        val id = shampoo(); shop.addStock(id, 2_000)
        shop.sell(id, 5_000)
        assertEquals(0L, shop.product(id).first()!!.stockMilli)
        assertEquals(500L, shop.day(shop.today()).first().result.total)
    }

    @Test fun `credit sale reaches the credit book and deleting the line restores stock`() = runTest {
        val id = shampoo(); shop.addStock(id, 20_000)
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = " Ravi "), openingPaise = 50_000)
        shop.sell(id, 16_000, PayMode.CREDIT, ravi, 1500)
        assertEquals(51_500L, shop.party(ravi).first()!!.balancePaise)
        val day = shop.day(shop.today()).first().result
        assertEquals("the old balance is not a sale", 1500L, day.total)
        shop.addEntry(ravi, EntryType.PAYMENT, 20_000, PayMode.UPI)
        assertEquals(31_500L, shop.totalOwed(PartyKind.CUSTOMER).first())
        val line = shop.entries(ravi).first().first { it.type == EntryType.CREDIT }
        shop.deleteEntry(line.id)
        assertEquals(30_000L, shop.party(ravi).first()!!.balancePaise)
        assertEquals(20_000L, shop.product(id).first()!!.stockMilli)
    }

    @Test fun `a bill adds stock and debt, a return takes both down and counts as saved`() = runTest {
        val id = shampoo()
        val agency = shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency"))
        shop.saveBill(agency, listOf(BillLine(id, 160_000, 83, shop.today() + 20)), 13_300, "A1")
        assertEquals(13_300L, shop.party(agency).first()!!.balancePaise)
        val batch = shop.batches(id).first().single()
        shop.returnToSupplier(batch.id, 16_000, agency, 1_330)
        assertEquals(11_970L, shop.party(agency).first()!!.balancePaise)
        assertEquals(144_000L, shop.product(id).first()!!.stockMilli)
        assertEquals(1_330L, shop.savedBetween(shop.today(), shop.today()).first())
    }

    @Test fun `counting fixes stock both ways without inventing sales`() = runTest {
        val id = shampoo(); shop.addStock(id, 20_000)
        shop.setCount(id, 12_000); assertEquals(12_000L, shop.product(id).first()!!.stockMilli)
        shop.setCount(id, 15_000); assertEquals(15_000L, shop.product(id).first()!!.stockMilli)
        assertEquals(0L, shop.day(shop.today()).first().result.total)
    }

    @Test fun `counts, waste, returns and arrivals can all be taken back`() = runTest {
        val id = shampoo(); val batch = shop.addStock(id, 20_000, 80)
        suspend fun stock() = shop.product(id).first()!!.stockMilli
        shop.undoMove(shop.setCount(id, 12_000)!!); assertEquals(20_000L, stock())
        shop.undoMove(shop.setCount(id, 25_000)!!); assertEquals(20_000L, stock())
        assertNull(shop.setCount(id, 20_000))
        shop.undoMove(shop.waste(batch, 5_000)); assertEquals(20_000L, stock())
        val agency = shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency"), openingPaise = 9_000)
        shop.undoMove(shop.returnToSupplier(batch, 5_000, agency, 400))
        assertEquals(20_000L, stock()); assertEquals(9_000L, shop.party(agency).first()!!.balancePaise)
        assertEquals(0L, shop.savedBetween(shop.today(), shop.today()).first())
        shop.sell(id, 5_000)
        shop.undoMove(db.products().watchMoves(id, 50).first().single { it.type == MoveType.IN }.id); assertEquals(0L, stock())
    }

    @Test fun `a whole bill can be taken back, except what was already sold`() = runTest {
        val id = shampoo(); shop.addStock(id, 10_000, 70)
        val agency = shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency"))
        val lines = listOf(BillLine(id, 16_000, 83, 30_000), BillLine(id, 4_000, 90, null))
        val bill = shop.saveBill(agency, lines, 1_700, "7", paid = PayMode.CASH)
        shop.undoBill(bill)
        assertEquals(10_000L, shop.product(id).first()!!.stockMilli); assertEquals(70L, shop.product(id).first()!!.costPaise)
        assertEquals(emptyList<PartyEntry>(), shop.entries(agency).first())
        shop.saveBill(agency, lines, 1_700, "7"); shop.sell(id, 12_000)
        shop.deleteEntry(shop.entries(agency).first().single().id)
        assertEquals(0L, shop.party(agency).first()!!.balancePaise)
        assertEquals("12 of the bill's 20 were sold", 10_000L, shop.product(id).first()!!.stockMilli)
        assertEquals(emptyList<Bill>(), db.extra().watchBills(agency).first())
    }

    @Test fun `closing after midnight keeps the night's money in the day that was counted`() = runTest {
        val day = shop.today()
        shop.closeDay(day - 1, DayCount(0, 100_000, 0))
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"), openingPaise = 50_000)
        time = Instant.parse("2026-12-25T18:40:00Z") // 12:10 am
        val line = shop.addEntry(ravi, EntryType.PAYMENT, 50_000, PayMode.CASH)
        val undo = shop.finishDay(day, DayCount(100_000, 550_000, 0), 0)
        assertEquals(400_000L, shop.day(day).first().result.cashSales)
        assertEquals(0L, shop.day(day + 1).first().totals.creditReceivedCash)
        undo()
        assertEquals(clock.millis(), db.parties().entry(line)!!.at)
        time = Instant.parse("2026-12-26T06:00:00Z") // closing yesterday at noon: today's money stays today's
        shop.finishDay(day, DayCount(100_000, 550_000, 0), 0)
        assertEquals(50_000L, shop.day(day + 1).first().totals.creditReceivedCash)
    }

    @Test fun `correcting yesterday leaves today's warning on`() = runTest {
        val day = shop.today()
        shop.finishDay(day - 1, DayCount(0, 1_000, 0), 0); shop.finishDay(day, DayCount(1_000, 5_000, 0), 0)
        val closedAt = db.money().watchClose(day).first()!!.closedAt
        later(10); shop.finishDay(day - 1, DayCount(0, 2_000, 0), 0)
        assertEquals(DayClose(day, 2_000, 5_000, 0, closedAt), db.money().watchClose(day).first())
    }

    @Test fun `a count is the truth, whatever is taken back later`() = runTest {
        val id = shampoo(); shop.addStock(id, 10_000)
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"))
        later(1); shop.sell(id, 2_000, PayMode.CREDIT, ravi)
        later(1); shop.setCount(id, 10_000)
        shop.deleteEntry(shop.entries(ravi).first().single().id)
        assertEquals(10_000L, shop.product(id).first()!!.stockMilli)
        assertEquals(0L, shop.party(ravi).first()!!.balancePaise)
    }

    @Test fun `taking back a count or the first stock forgets it was counted`() = runTest {
        val id = shampoo(); val start = clock.millis(); shop.addStock(id, 10_000)
        later(5); shop.undoMove(shop.setCount(id, 4_000)!!)
        assertEquals(start, shop.product(id).first()!!.countedAt); assertEquals(10_000L, shop.product(id).first()!!.stockMilli)
        shop.undoMove(db.products().watchMoves(id, 5).first().single().id)
        assertNull(shop.product(id).first()!!.countedAt); assertEquals(0L, shop.product(id).first()!!.stockMilli)
    }

    @Test fun `only what was about to expire counts as saved`() = runTest {
        val id = shampoo(); shop.addStock(id, 5_000, 50, shop.today() + 10); shop.addStock(id, 100_000, 50, shop.today() + 365)
        shop.startOffer(id, 80, shop.today() + 10)
        shop.sell(id, 50_000, totalPaise = 4_000)
        assertEquals(400L, shop.savedBetween(shop.today(), shop.today()).first())
        shop.sell(id, 10_000, totalPaise = 800)
        assertEquals(400L, shop.savedBetween(shop.today(), shop.today()).first())
    }

    @Test fun `the old notebook's balance is the oldest debt`() {
        val lines = listOf(PartyEntry(1, 1, EntryType.CREDIT, 100, at = 10), PartyEntry(2, 1, EntryType.OPENING, 5_000, at = 60), PartyEntry(3, 1, EntryType.PAYMENT, 100, at = 61))
        assertEquals(listOf(2L to 4_900L, 1L to 100L), unpaid(lines).map { it.entry.id to it.leftPaise })
    }

    @Test fun `editing keeps a pack that did not change`() = runTest {
        val id = shampoo(); val before = shop.packs(id).first()
        shop.saveProduct(shop.product(id).first()!!, listOf(before[1].copy(id = 0, pricePaise = 9_000)))
        assertEquals(listOf(before[1].copy(pricePaise = 9_000)), shop.packs(id).first())
    }

    @Test fun `next day opens with last night's cash`() = runTest {
        shop.closeDay(shop.today() - 1, DayCount(0, 45_000, 0))
        assertEquals(45_000L, shop.day(shop.today()).first().openingCash)
        shop.addMoney(MoneyType.EXPENSE, 5_000, category = "tea")
        assertEquals(40_000L, shop.day(shop.today()).first().result.expectedCash)
    }

    @Test fun `an offer sale on expiring stock counts as saved until undone`() = runTest {
        val id = shampoo(); shop.addStock(id, 20_000, 83, shop.today() + 6)
        shop.startOffer(id, 80, shop.today() + 6)
        val sale = shop.sell(id, 2_000, totalPaise = 160)
        assertEquals(160L, shop.savedBetween(shop.today(), shop.today()).first())
        shop.undoSale(sale)
        assertEquals(0L, shop.savedBetween(shop.today(), shop.today()).first())
    }

    @Test fun `asking twice counts twice`() = runTest {
        shop.addAsk("Bru coffee"); shop.addAsk("Bru coffee"); shop.addAsk("  ")
        assertEquals(listOf(2), shop.asks().first().map { it.count })
    }
}
