package com.kadai.app

import com.kadai.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class MoneyAndStockTest {
    @Test fun `rupees use Indian grouping`() {
        assertEquals("₹0", 0L.rupees())
        assertEquals("₹999", 99_900L.rupees())
        assertEquals("₹1,000", 1_00_000L.rupees())
        assertEquals("₹1,23,456", 1_23_456_00L.rupees())
        assertEquals("₹1,23,45,678.05", 1_23_45_678_05L.rupees())
        assertEquals("-₹12.50", (-1250L).rupees())
    }

    @Test fun `typed amounts are read or refused, never guessed`() {
        assertEquals(2850L, parseRupees("28.5"))
        assertEquals(125000L, parseRupees("₹1,250.00"))
        assertEquals(50L, parseRupees(".5"))
        for (bad in listOf("", ".", "abc", "-5", "1.234", "1.2.3")) assertNull(bad, parseRupees(bad))
    }

    @Test fun `quantities`() {
        assertEquals("14", 14_000L.qty()); assertEquals("2.5", 2_500L.qty()); assertEquals("0.25", 250L.qty())
        assertEquals(250L, parseQty("0.250")); assertEquals(12_000L, parseQty("12")); assertNull(parseQty("1.2345"))
        assertEquals(1300L, amountFor(5200, 250))
        assertEquals(385L, qtyForAmount(2000, 5200))
    }

    @Test fun `stock reads as saram and loose`() {
        val sizes = listOf(PackSize("saram", 16_000), PackSize("box", 160_000))
        val b = breakDown(212_000, sizes)
        assertEquals(listOf("box" to 1L, "saram" to 3L), b.packs); assertEquals(4_000L, b.looseMilli)
        assertEquals(Breakdown(emptyList<Pair<String, Long>>(), 5_000L), breakDown(5_000, sizes))
        assertEquals(83L, unitCost(13_300, 160_000))
    }

    @Test fun `earliest expiry leaves first and unknown expiry last`() {
        val taken = takeFrom(listOf(BatchQty(1, 5000, null, 1), BatchQty(2, 5000, 90, 3), BatchQty(3, 2000, 40, 9)), 8000)
        assertEquals(listOf(Taken(3, 2000), Taken(2, 5000), Taken(1, 1000)), taken)
        assertEquals(taken, decodeTaken(encodeTaken(taken)))
        assertEquals(listOf(Taken(1, 5000)), takeFrom(listOf(BatchQty(1, 5000, null, 1)), 9000))
    }

    @Test fun `a sale leaves expired stock for last`() {
        val batches = listOf(BatchQty(1, 3000, 99, 1), BatchQty(2, 3000, 100, 1))
        assertEquals(listOf(Taken(2, 3000), Taken(1, 1000)), takeFrom(batches, 4000, saleDay = 100))
        assertEquals(listOf(Taken(1, 3000), Taken(2, 1000)), takeFrom(batches, 4000))
    }

    @Test fun `closing the day finds sales without billing`() {
        val t = DayTotals(tappedCash = 500, creditGiven = 300, creditReceivedCash = 200, creditReceivedUpi = 100, supplierPaidCash = 1000, expenseCash = 50, ownerTookCash = 400)
        val open = dayResult(t, 1000, null)
        assertFalse(open.isClosed); assertEquals(250L, open.expectedCash); assertEquals(800L, open.total)
        val closed = dayResult(t, 1000, DayCount(1000, 5000, 900))
        assertEquals(5250L, closed.cashSales); assertEquals(800L, closed.upiSales); assertEquals(6350L, closed.total)
        assertTrue(dayResult(t, 1000, DayCount(9000, 0, 0)).looksWrong)
    }
}
