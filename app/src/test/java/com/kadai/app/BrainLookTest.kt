package com.kadai.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.brain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The engine on a real database, over a month of days. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BrainLookTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
    private val start = Clock.fixed(Instant.parse("2026-12-01T06:00:00Z"), ZoneId.of("Asia/Kolkata"))
    private fun on(day: Long) = Shop(db, Clock.offset(start, Duration.ofDays(day)))

    @After fun close() = db.close()

    @Test fun `a month in a shop`() = runTest {
        val first = on(0)
        val agency = first.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency", takesReturns = true, returnDaysBefore = 5))
        val biscuit = first.saveProduct(Product(nameEn = "Biscuit", pricePaise = 1000, supplierId = agency))
        val batch = first.addStock(biscuit, 100_000, 800, first.today() + 35, agency)
        assertEquals(emptyList<Action>(), think(first.look()).actions.filter { it.kind == Kind.SLOW || it.kind == Kind.REORDER })

        for (d in 1L..20L) on(d).sell(biscuit, 1_000)
        val now = on(20)
        val advice = think(now.look()).actions.single { it.kind == Kind.RETURN }
        // 20 sold in 21 days, 80 left, 15 days to go: about 14 more will sell.
        assertEquals(66_000L, advice.qtyMilli); assertEquals(52_800L, advice.amountPaise)

        val move = now.returnToSupplier(batch, advice.qtyMilli, agency, 50_000)
        assertTrue(think(now.look()).actions.none { it.kind == Kind.RETURN })
        now.undoMove(move)
        assertEquals(66_000L, think(now.look()).actions.single { it.kind == Kind.RETURN }.qtyMilli)

        now.addStock(biscuit, 10_000, 850, now.today() + 90, agency)
        now.setCount(biscuit, 95_000) // makes a batch or takes one down; neither is a purchase
        val list = salesList(now.look(), agency, db.brain().bought(agency))
        assertEquals(listOf(Rise(now.product(biscuit).first()!!, 800, 850)), list.rises)
        assertEquals(1, list.giveBack.size)

        // Yesterday had sales and was not closed.
        assertTrue(now.look().yesterdayOpen)
        now.closeDay(now.today() - 1, com.kadai.app.domain.DayCount(0, 0, 0))
        assertFalse(now.look().yesterdayOpen)
        assertFalse(on(40).look().yesterdayOpen)
    }

    @Test fun `the ready list alone gives no advice`() = runTest {
        on(0).saveProduct(Product(nameEn = "Salt", pricePaise = 2000))
        val look = on(60).look()
        assertFalse(look.noData); assertEquals(emptyList<Item>(), look.items); assertEquals(emptyList<Action>(), think(look).actions)
    }
}
