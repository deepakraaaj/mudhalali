package com.kadai.app

import com.kadai.app.data.Batch
import com.kadai.app.data.MoveType
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.SellUnit
import com.kadai.app.data.StockMove
import com.kadai.app.feature.shelf.Pick
import com.kadai.app.feature.shelf.Sale
import com.kadai.app.feature.shelf.bundle
import com.kadai.app.feature.shelf.countTotal
import com.kadai.app.feature.shelf.expiredMilli
import com.kadai.app.feature.shelf.lately
import com.kadai.app.feature.shelf.picks
import com.kadai.app.feature.shelf.saleFor
import com.kadai.app.feature.shelf.unitPrice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SaleTest {
    private val saram = Pack(1, 9, PackKind.SARAM, 16_000, 1500)
    private val box = Pack(2, 9, PackKind.BOX, 160_000, null)
    private val sack = Pack(3, 9, PackKind.SACK, 25_000, 1_200_00)
    private val packs = listOf(saram, box)

    @Test fun `one sachet, one saram and several saram`() {
        assertEquals(Sale(1_000, 100), saleFor(Pick.Amount(1_000), 100, packs))
        assertEquals(Sale(16_000, 1500), saleFor(Pick.Whole(1), 100, packs))
        assertEquals(Sale(48_000, 4500), saleFor(Pick.Whole(1), 100, packs)!! * 3)
    }

    @Test fun `packs not sold whole are not offered`() {
        assertEquals(listOf(Pick.Amount(1_000), Pick.Whole(1)), picks(SellUnit.PIECE, packs, null))
    }

    @Test fun `a scanned box is offered even without its own price, at the price of what is inside`() {
        assertEquals(listOf(Pick.Amount(1_000), Pick.Whole(1), Pick.Whole(2)), picks(SellUnit.PIECE, packs, Pick.Whole(2)))
        assertEquals(Sale(160_000, 160_00), saleFor(Pick.Whole(2), 100, packs))
    }

    @Test fun `a pack that was removed cannot be sold`() = assertNull(saleFor(Pick.Whole(77), 100, packs))

    @Test fun `loose goods sell by weight`() {
        assertEquals(listOf(50L, 100L, 250L, 500L, 1_000L).map { Pick.Amount(it) } + Pick.Whole(3), picks(SellUnit.KG, listOf(sack), null))
        assertEquals(Sale(250, 1300), saleFor(Pick.Amount(250), 5200, listOf(sack)))
        assertEquals(Sale(25_000, 1_200_00), saleFor(Pick.Whole(3), 5200, listOf(sack)))
    }

    @Test fun `part of a kilo is charged in whole rupees`() {
        assertEquals(800L, saleFor(Pick.Amount(50), 165_00, emptyList())!!.totalPaise)
        assertEquals(4100L, saleFor(Pick.Amount(250), 165_00, emptyList())!!.totalPaise)
        assertEquals(100L, saleFor(Pick.Amount(50), 400, emptyList())!!.totalPaise)
        assertEquals(2750L, saleFor(Pick.Amount(1_000), 2750, emptyList())!!.totalPaise)
    }

    @Test fun `by money the customer pays exactly what they asked for`() {
        assertEquals(Sale(385, 2000), saleFor(Pick.Money(2000), 5200, emptyList()))
        assertEquals(Sale(770, 4000), saleFor(Pick.Money(2000), 5200, emptyList())!! * 2)
    }

    @Test fun `an offer lowers the unit price but not the saram price`() {
        val unit = unitPrice(300, 200)
        assertEquals(200L, unit)
        assertEquals(Sale(2_000, 400), saleFor(Pick.Amount(1_000), unit, packs)!! * 2)
        assertEquals(1500L, saleFor(Pick.Whole(1), unit, packs)!!.totalPaise)
        assertEquals(Sale(500, 2000), saleFor(Pick.Money(2000), unitPrice(5200, 4000), emptyList()))
    }

    @Test fun `four for seven rupees leaves one at its normal price`() {
        val four = bundle(200, 175)
        assertEquals(Sale(4_000, 700), four)
        assertEquals(200L, unitPrice(200, 175))
        assertEquals(listOf(Pick.Amount(1_000), Pick.Amount(4_000)), picks(SellUnit.PIECE, emptyList(), null, four))
        assertEquals(Sale(4_000, 700), saleFor(Pick.Amount(4_000), 200, emptyList(), four))
        assertEquals(Sale(1_000, 200), saleFor(Pick.Amount(1_000), 200, emptyList(), four))
        // The till charges what the poster says, however the four were reached.
        assertEquals(Sale(4_000, 700), saleFor(Pick.Amount(1_000), 200, emptyList(), four, 4))
        assertEquals(Sale(3_000, 600), saleFor(Pick.Amount(1_000), 200, emptyList(), four, 3))
        assertEquals(Sale(9_000, 1600), saleFor(Pick.Amount(1_000), 200, emptyList(), four, 9))
        assertEquals(Sale(8_000, 1400), saleFor(Pick.Amount(4_000), 200, emptyList(), four, 2))
        assertEquals("a saram keeps its own price", Sale(32_000, 3000), saleFor(Pick.Whole(1), 200, packs, four, 2))
        assertEquals("a box without one is charged as its pieces", Sale(160_000, 280_00), saleFor(Pick.Whole(2), 200, packs, four))
        assertNull(bundle(300, 200)); assertNull(bundle(150, 175))
    }

    @Test fun `today's moves are listed, and at least the last three`() {
        fun move(id: Long, at: Long) = StockMove(id, 9, MoveType.SOLD, 1_000, at = at)
        val moves = listOf(9L, 8, 7, 6, 2, 1).map { move(it, it * 10) }
        assertEquals(listOf(9L, 8, 7, 6), lately(moves, 60).map { it.id })
        assertEquals(listOf(9L, 8, 7), lately(moves, 85).map { it.id })
    }

    @Test fun `an offer never raises the price`() {
        assertEquals(70L, unitPrice(70, 80)); assertEquals(100L, unitPrice(100, null)); assertEquals(100L, unitPrice(100, 0))
    }

    @Test fun `without a price only a pack with its own price can be sold`() {
        assertFalse(saleFor(Pick.Amount(1_000), 0, packs)!!.ready)
        assertFalse(saleFor(Pick.Money(2000), 0, packs)!!.ready)
        assertFalse(saleFor(Pick.Whole(2), 0, packs)!!.ready)
        assertEquals(true, saleFor(Pick.Whole(1), 0, packs)!!.ready)
    }

    @Test fun `stock is expired from the day after its date`() {
        val batches = listOf(Batch(1, 9, 5_000, 99, receivedDay = 1), Batch(2, 9, 7_000, 100, receivedDay = 1), Batch(3, 9, 2_000, null, receivedDay = 1))
        assertEquals(5_000L, expiredMilli(batches, 100))
        assertEquals(0L, expiredMilli(batches, 99))
    }

    @Test fun `counting in saram and loose`() {
        assertEquals(52_000L, countTotal(listOf(16_000L to 3_000L, 1_000L to 4_000L)))
        assertEquals(25_500L, countTotal(listOf(25_000L to 1_000L, 1_000L to 500L)))
    }
}
