package com.kadai.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.scan.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ScanModelTest {
    private lateinit var db: AppDb
    private lateinit var shop: Shop
    private var at = 0L
    private var saved = androidx.lifecycle.SavedStateHandle()
    private val clock = Clock.fixed(Instant.parse("2026-12-25T06:00:00Z"), ZoneId.of("Asia/Kolkata"))
    private val soap = "8901030865275"

    @Before fun open() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
        shop = Shop(db, clock)
        runBlocking { shop.saveProduct(Product(nameEn = "Soap", barcode = soap), listOf(Pack(0, 0, PackKind.BOX, 72_000, null, "18901030865272"))) }
    }

    @After fun close() { db.close(); Dispatchers.resetMain() }

    private fun run(block: suspend (ScanModel) -> Unit) = runBlocking { withTimeout(10_000) { block(ScanModel(shop, saved) { at }) } }
    private fun ean(code: String) = Glimpse(code, false, false)
    private suspend fun ScanModel.opened() = events.first { it is ScanEvent.Open } as ScanEvent.Open

    @Test fun `a known code opens the item, with the box when it was a box code`() {
        run { it.saw(listOf(ean(soap))); assertNull(it.opened().found.pack) }
        run { it.saw(listOf(Glimpse("011890103086527217270611", true, false))); val e = it.opened(); assertEquals(PackKind.BOX, e.found.pack?.kind); assertNotNull(e.expiryDay) }
    }

    @Test fun `a known code wins over an unknown one beside it`() = run {
        it.saw(listOf(ean("4006381333931"), ean(soap)))
        assertEquals("Soap", it.opened().found.product.nameEn)
    }

    @Test fun `an unknown code asks, and scanning again does not ask at once for the same pack`() = run { m ->
        m.saw(listOf(ean("4006381333931")))
        assertEquals("4006381333931", m.state.first { it.step == ScanStep.UNKNOWN }.unknown?.code)
        m.show(ScanStep.CAMERA)
        m.saw(listOf(ean("4006381333931"))); Thread.sleep(200)
        assertEquals(ScanStep.CAMERA, m.state.value.step)
        at = 2500
        m.saw(listOf(ean("4006381333931")))
        m.state.first { it.step == ScanStep.UNKNOWN }
    }

    @Test fun `shaky codes need two frames`() = run { m ->
        m.saw(listOf(Glimpse("ABC123", false, true))); Thread.sleep(100)
        assertEquals(ScanStep.CAMERA, m.state.value.step)
        m.saw(listOf(Glimpse("ABC123", false, true)))
        m.state.first { it.step == ScanStep.UNKNOWN }
    }

    @Test fun `many keeps a list and finds new items after they are added`() = run { m ->
        m.setMany(true)
        m.saw(listOf(ean(soap), ean("4006381333931")))
        val seen = m.state.first { it.seen.size == 2 }.seen
        assertEquals(listOf(null, "Soap"), seen.map { it.found?.product?.nameEn })
        shop.saveProduct(Product(nameEn = "Pen", barcode = "4006381333931"))
        m.refresh()
        m.state.first { s -> s.seen.all { it.found != null } }
    }

    @Test fun `the list comes back when Android closed the app`() {
        run { m ->
            m.setMany(true); m.saw(listOf(ean(soap), ean("4006381333931"))); m.state.first { it.seen.size == 2 }
            at = 9000
            // A camera keeps sending frames; one that comes while the last is still being saved is skipped.
            while (m.state.value.seen.none { it.times == 2 }) { m.saw(listOf(ean(soap))); kotlinx.coroutines.delay(10) }
        }
        saved = androidx.lifecycle.SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })
        run { m ->
            val s = m.state.first { it.seen.isNotEmpty() }
            assertEquals(ScanStep.LIST, s.step); assertTrue(s.many)
            assertEquals(listOf(null to 1, "Soap" to 2), s.seen.map { it.found?.product?.nameEn to it.times })
        }
    }

    @Test fun `a mistyped number is caught, a right one opens`() = run { m ->
        m.show(ScanStep.TYPE); m.type("8901030865276"); m.findTyped()
        m.state.first { it.typedWrong }
        m.type(soap); m.findTyped()
        assertEquals("Soap", m.opened().found.product.nameEn)
    }

    @Test fun `an expiry needs two frames that agree, and is saved on the batch`() = runBlocking {
        val id = shop.find("Soap").single().id
        shop.addStock(id, 10_000, 500, null)
        val batch = db.products().batches(id).single().id
        val m = ExpiryModel(shop, batch)
        m.state.first { it.product != null }
        m.saw("EXP 03/27"); assertNull(m.state.value.read)
        m.saw("EXP 08/27"); assertNull(m.state.value.read)
        m.saw("EXP 08/27")
        val day = LocalDate.of(2027, 8, 31).toEpochDay()
        assertEquals(PrintedDate(day, true), m.state.value.read)
        m.save(day)
        assertEquals(null, (m.events.first { it is ExpiryEvent.Saved } as ExpiryEvent.Saved).before)
        assertEquals(day, shop.product(id).first()!!.nextExpiryDay)
    }
}
