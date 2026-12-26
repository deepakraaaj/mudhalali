package com.kadai.app.feature.bill

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.domain.ONE
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BillDeskTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val folder = File(context.filesDir, "bill-test-${System.nanoTime()}")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var shop: Shop
    private var page = printed(AGENCY)

    @Before fun open() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).allowMainThreadQueries().build()
        shop = Shop(db, Clock.fixed(Instant.parse("2026-12-25T06:00:00Z"), ZoneId.of("Asia/Kolkata")))
    }

    @After fun close() { scope.cancel(); shop.db.close() }

    private fun desk() = BillDesk(shop, folder, context.getSharedPreferences("w", 0), scope, { "Murugan Stores" }) { page }

    private suspend fun BillDesk.ready(id: Long): Draft = withTimeout(20_000) { drafts.first { all -> all?.any { it.id == id && it.state != DraftState.READING } == true }!!.first { it.id == id } }
    private suspend fun BillDesk.steps(id: Long) = draft(id)!!.let { d -> d.lines.map { d.nextStep(it, it.productId?.let { p -> stocked(p) }) } }
    private fun BillDesk.line(id: Long, key: Int, how: DraftLine.() -> DraftLine) = change(id) { d -> d.copy(lines = d.lines.map { if (it.key == key) it.how() else it }) }

    private suspend fun shampoo() = shop.saveProduct(
        Product(nameEn = "Clinic Plus Shampoo", sizeLabel = "6 ml", shape = PackShape.SARAM, pricePaise = 200, costPaise = 180),
        listOf(Pack(0, 0, PackKind.SARAM, 16_000), Pack(0, 0, PackKind.BOX, 320_000)),
    )

    @Test fun `a delivery goes in with packs, tax share, debt and memory`() = runBlocking {
        val shampoo = shampoo()
        val soap = shop.saveProduct(Product(nameEn = "Hamam Soap", sizeLabel = "100 g", pricePaise = 4500, costPaise = 3700))
        val masala = shop.saveProduct(Product(nameEn = "Aachi Kashmiri Chilli Powder", sizeLabel = "100 g", pricePaise = 5000, trackExpiry = false))
        val desk = desk()
        val id = desk.start(listOf(File("p1")))
        val d = desk.ready(id)
        assertEquals("SRI LAKSHMI AGENCIES", d.supplierName); assertNull(d.supplierId)
        assertEquals(shampoo, d.lines[0].productId); assertEquals(soap, d.lines[1].productId)
        // The shampoo and the soap are clear, the masala is nearly a match, the tea is new.
        assertEquals(listOf(Step.RECEIVED, Step.PRICE, Step.ITEM, Step.NEW), desk.steps(id))
        assertEquals(134_400L, d.landed(d.lines[0]))
        assertEquals(210L, d.costOf(d.lines[0], desk.stocked(shampoo)))
        val rise = d.priceRise(d.lines[1], desk.stocked(soap))!!
        assertEquals(PriceRise(3700, 4043, 4500, 5000), rise)

        desk.line(id, 0) { receivedIs(320_000, runBlocking { desk.stocked(shampoo) }) }
        desk.line(id, 1) { priceIs(4900) }
        desk.line(id, 2) { itemIs(masala) }
        desk.line(id, 3) { newIs(fresh!!.copy(pricePaise = 14_500)) }
        assertEquals("one box came short, so the shampoo price is still asked", listOf(Step.PRICE, null, null, Step.RECEIVED), desk.steps(id))
        assertEquals(320 * 210L, desk.draft(id)!!.shortPaise(mapOf(shampoo to desk.stocked(shampoo)!!)))
        desk.line(id, 0) { priceIs(null) }
        desk.line(id, 3) { receivedIs(12_000, null) }
        assertEquals(listOf(null, null, null, null), desk.steps(id))

        // What is on disk is the same bill.
        assertEquals(desk.draft(id), draftOf(desk.draft(id)!!.toJson()))

        val settle = Settle(null, "Sri Lakshmi Agencies", 424_200, shop.today() + 15, null)
        val both = listOf(async(Dispatchers.Default) { desk.save(id, settle) }, async(Dispatchers.Default) { desk.save(id, settle) }).awaitAll()
        assertEquals("a double tap saves once", 1, both.count { it != null })
        val need = both.first { it != null }!!
        assertEquals("the masala does not track expiry", 3, need.size)

        assertEquals(320_000L, shop.product(shampoo).first()!!.stockMilli)
        assertEquals(24_000L, shop.product(soap).first()!!.stockMilli); assertEquals(4900L, shop.product(soap).first()!!.pricePaise)
        val tea = shop.find("roses").single()
        assertEquals("3 Roses Tea", tea.nameEn); assertEquals("250 g", tea.sizeLabel); assertEquals(12_000L, tea.stockMilli); assertEquals(14_500L, tea.pricePaise)
        val supplier = shop.people(PartyKind.SUPPLIER).first().single()
        assertEquals(424_200L, supplier.balancePaise)
        assertEquals(shop.today() + 15, shop.entries(supplier.id).first().single().dueDay)
        assertTrue(desk.alreadySaved(supplier.id, "sla 2041")); assertFalse(desk.alreadySaved(supplier.id, ""))
        assertEquals(emptyList<Draft>(), desk.drafts.value)

        // Next time the masala is known without asking.
        val again = desk.start(listOf(File("p1")))
        val second = desk.ready(again)
        assertEquals(supplier.id, second.supplierId)
        assertEquals(listOf(shampoo, soap, masala, tea.id), second.lines.map { it.productId })
    }

    @Test fun `an unfinished bill waits on disk, a discarded one is gone`() = runBlocking {
        val first = desk()
        val id = first.start(listOf(File("p1")))
        val before = first.ready(id)
        withTimeout(10_000) { while (File(folder, "$id.json").let { !it.exists() || DraftState.READY.name !in it.readText() }) delay(20) }
        val later = desk()
        assertEquals(before, later.ready(id))
        later.discard(id)
        assertEquals(emptyList<Draft>(), later.drafts.value)
        withTimeout(10_000) { while (File(folder, "$id.json").exists()) delay(20) }
    }

    @Test fun `handwriting is said to be unreadable`() = runBlocking {
        page = printed("zz ~ q\n4")
        val desk = desk()
        assertEquals(DraftState.UNREADABLE, desk.ready(desk.start(listOf(File("p1")))).state)
    }

    @Test fun `typing a bill by hand uses the same questions`() = runBlocking {
        val shampoo = shampoo()
        val desk = desk()
        val id = desk.start(emptyList())
        assertEquals(listOf(Step.ITEM), desk.steps(id))
        desk.line(id, 0) { itemIs(shampoo) }
        assertEquals(listOf(Step.QTY), desk.steps(id))
        desk.line(id, 0) { qtyIs(3_000) }
        assertEquals("3 what?", listOf(Step.UNIT), desk.steps(id))
        val choices = desk.draft(id)!!.lines[0].unitChoices(desk.stocked(shampoo))
        assertEquals(listOf(PackKind.BOX, PackKind.SARAM, null), choices.map { it.kind })
        desk.line(id, 0) { unitIs(choices[1]) }
        assertEquals(listOf(Step.AMOUNT), desk.steps(id))
        desk.line(id, 0) { amountIs(8_640) }
        assertEquals(listOf(null), desk.steps(id))
        desk.save(id, Settle(null, "Ravi", 8_640, null, PayMode.CASH))
        assertEquals(48_000L, shop.product(shampoo).first()!!.stockMilli)
        assertEquals(180L, shop.product(shampoo).first()!!.costPaise)
        assertEquals(0L, shop.people(PartyKind.SUPPLIER).first().single().balancePaise)
        assertEquals(8_640L, shop.day(shop.today()).first().totals.supplierPaidCash)
    }

    // ---- Packs and questions, without a bill ----

    private val two = ReadLine("x", 2_000, ratePaise = 64_000, amountPaise = 128_000)
    private val sachets = Stocked(Product(id = 1, nameEn = "x", pricePaise = 200, costPaise = 200), listOf(Pack(1, 1, PackKind.SARAM, 16_000), Pack(2, 1, PackKind.BOX, 320_000)))
    private val bill = Draft(1, DraftState.READY)

    @Test fun `units are used when clear and asked when not`() {
        val plain = Stocked(Product(id = 1, nameEn = "x"))
        val line = DraftLine(1, two, productId = 1)
        assertEquals(ONE, line.holds(plain))
        assertNull("sold in packs, so 2 of what", line.holds(sachets))
        assertEquals(Step.UNIT, bill.nextStep(line, sachets))
        assertEquals("the box fits the last cost best", PackKind.BOX, line.unitChoices(sachets).first().kind)
        val box = DraftLine(1, two.copy(unit = BillUnit.BOX), productId = 1)
        assertEquals(640_000L, box.billedUnits(sachets))
        assertEquals("a box of unknown size", Step.HOLDS, bill.nextStep(box, plain))
        assertEquals(24_000L, box.copy(read = box.read.copy(packOf = 24)).holds(plain))
        assertNull("24 of what: the box here holds 320", box.copy(read = box.read.copy(packOf = 24)).holds(sachets))
        assertNull("₹640 for a ₹2 item is not one piece", line.holds(Stocked(Product(id = 1, nameEn = "x", pricePaise = 200))))
        assertEquals(24_000L, DraftLine(1, two.copy(unit = BillUnit.DOZEN), productId = 1).billedUnits(plain))
        val rice = Stocked(Product(id = 1, nameEn = "Rice", unit = SellUnit.KG))
        assertEquals(ONE, DraftLine(1, two.copy(unit = BillUnit.KG), productId = 1).holds(rice))
        assertNull(line.holds(rice))
    }

    @Test fun `free goods lower the cost and a short delivery does not raise it`() {
        val read = ReadLine("x", 10_000, BillUnit.BOX, freeMilli = 1_000, freeSame = true, ratePaise = 1_100, amountPaise = 11_000)
        val item = Stocked(sachets.product, listOf(Pack(1, 1, PackKind.BOX, 10_000)))
        val line = DraftLine(1, read, productId = 1)
        assertEquals(110_000L, line.units(item)); assertEquals(100L, bill.copy(lines = listOf(line)).costOf(line, item))
        val short = line.receivedIs(100_000, item)
        assertEquals(100_000L, short.units(item)); assertEquals(100L, bill.copy(lines = listOf(short)).costOf(short, item))
        val column = line.copy(read = read.copy(freeSame = false))
        assertEquals("1 free what?", Step.FREE, bill.nextStep(column, item))
        assertEquals(101_000L, column.freeIs(ONE).units(item))
    }

    @Test fun `doubtful figures offer what the others say`() {
        val line = DraftLine(1, ReadLine("x", 21_000, ratePaise = 3_850, amountPaise = 92_400, doubts = setOf(Doubt.MATH)), productId = 1)
        val item = Stocked(Product(id = 1, nameEn = "x"))
        assertEquals(Step.QTY, bill.nextStep(line, item)); assertEquals(listOf(21_000L, 24_000L), line.qtyChoices())
        assertNull(bill.nextStep(line.qtyIs(24_000), item))
        val stays = line.qtyIs(21_000)
        assertEquals(Step.AMOUNT, bill.nextStep(stays, item)); assertEquals(listOf(92_400L, 80_850L), stays.amountChoices())
        assertNull(bill.nextStep(stays.amountIs(80_850), item))
        val offer = DraftLine(1, ReadLine("x", 20_000, ratePaise = 100, amountPaise = 2_000, scheme = Scheme(10, 1), doubts = setOf(Doubt.SCHEME)), productId = 1)
        assertEquals(Step.RECEIVED, bill.nextStep(offer, item)); assertEquals(listOf(22_000L, 20_000L), offer.receivedChoices(item))
    }

    @Test fun `new items are guessed sensibly`() {
        assertEquals(NewItem("Clinic Plus Shampoo", "", "6 ml", SellUnit.PIECE, PackShape.SARAM), guessNew("CLINIC PLUS SHAMPOO 6ML", two))
        assertEquals(NewItem("Ponni Rice", "", "25 kg", SellUnit.PIECE, PackShape.SACK), guessNew("PONNI RICE 25KG", two))
        assertEquals(SellUnit.KG, guessNew("Toor Dal", two.copy(unit = BillUnit.KG)).unit)
        assertEquals("துவரம் பருப்பு", guessNew("துவரம் பருப்பு", ReadLine("")).nameTa)
    }
}
