package com.kadai.app

import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.SellUnit
import com.kadai.app.feature.edit.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EditRulesTest {
    private val saram = PackRow(PackKind.SARAM, 16_000, price = "15")
    private val box = PackRow(PackKind.BOX, 10_000, of = 0, barcode = "999")
    private val rows = listOf(saram, box)

    @Test fun `a box of ten saram holds 160 sachets`() {
        assertEquals(16_000L, holds(rows, 0)); assertEquals(160_000L, holds(rows, 1))
        assertEquals(listOf(PackKind.BOX to 1_000L, PackKind.SARAM to 10_000L, null to 160_000L), chain(rows, 1))
        assertEquals(listOf(PackKind.SARAM to 1_000L, null to 16_000L), chain(rows, 0))
    }

    @Test fun `packs are stored in the smallest unit and read back the same way`() {
        val packs = toPacks(rows)
        assertEquals(listOf(Pack(0, 0, PackKind.SARAM, 16_000, 1500), Pack(0, 0, PackKind.BOX, 160_000, null, "999")), packs)
        assertEquals(rows, toRows(packs.reversed()))
        // 100 is not a whole number of 16s, so it can only be said in pieces. Half kilos survive too.
        assertEquals(null, toRows(listOf(Pack(0, 0, PackKind.SARAM, 16_000), Pack(0, 0, PackKind.BOX, 100_000)))[1].of)
        assertEquals(12_500L, toPacks(toRows(listOf(Pack(0, 0, PackKind.SACK, 12_500))))[0].holdsMilli)
    }

    @Test fun `a pack must be whole and bigger than what is inside`() {
        fun problem(row: PackRow) = packProblem(listOf(saram, row), 1)
        assertNull(packProblem(rows, 0)); assertNull(packProblem(rows, 1))
        assertEquals(PackProblem.EMPTY, problem(box.copy(countMilli = 0)))
        assertEquals(PackProblem.NOT_BIGGER, problem(box.copy(countMilli = 1_000)))
        assertEquals(PackProblem.NOT_WHOLE, problem(box.copy(countMilli = 2_500)))
        assertEquals(PackProblem.SAME_SIZE, problem(PackRow(PackKind.BOX, 16_000)))
        assertEquals(PackProblem.TOO_BIG, problem(box.copy(countMilli = 9_999_000)))
        assertNull("a smaller loose pack beside a saram is fine", problem(PackRow(PackKind.PACKET, 4_000)))
    }

    @Test fun `removing the saram keeps the box the same size`() {
        assertEquals(listOf(PackRow(PackKind.BOX, 160_000, null, barcode = "999")), removeRow(rows, 0))
        assertEquals(listOf(saram), removeRow(rows, 1))
        val three = rows + PackRow(PackKind.SACK, 4_000, of = 1)
        assertEquals(640_000L, holds(removeRow(three, 0), 1))
    }

    @Test fun `quantity and cost can be given in any pack`() {
        val d = Draft(packs = rows, qty = "2", qtyOf = 1, cost = "133", costOf = 1)
        assertEquals(320_000L, d.qtyMilli); assertEquals(83L, d.costPaise)
        assertEquals(2_000L, d.copy(qtyOf = null).qtyMilli); assertEquals(13_300L, d.copy(costOf = null).costPaise)
        assertEquals(0L, Draft().qtyMilli); assertNull(Draft().costPaise)
        assertEquals(2_500L, Draft(unit = SellUnit.KG, qty = "2.5").qtyMilli)
    }

    @Test fun `removing a pack never turns a box count or cost into pieces`() {
        val d = Draft(packs = rows, qty = "2", qtyOf = 1, cost = "133", costOf = 0)
        val noSaram = d.withoutPack(0)
        assertEquals(320_000L, noSaram.qtyMilli); assertNull(noSaram.costPaise)
        assertEquals(0L, d.withoutPack(1).qtyMilli)
    }

    @Test fun `one name is enough`() {
        assertEquals("ஷாம்பு" to "ஷாம்பு", productNames("ஷாம்பு", " ")) // Tamil, English
        assertEquals("" to "Shampoo", productNames("", "Shampoo"))
        assertEquals("" to "Colgate", productNames("Colgate", ""))
        assertEquals("ஷாம்பு" to "ஷாம்பு", productNames("", "ஷாம்பு"))
        assertEquals("ஷாம்பு" to "Shampoo", productNames(" ஷாம்பு ", "Shampoo "))
    }

    @Test fun `price warnings`() {
        assertEquals(PriceWarning.ABOVE_MRP, priceWarning(2_900, 2_800, 3_000))
        assertEquals(PriceWarning.BELOW_COST, priceWarning(2_500, 2_800, 2_600))
        assertNull(priceWarning(2_800, 2_800, 2_600)); assertNull(priceWarning(0, 2_800, 2_600)); assertNull(priceWarning(500, null, null))
        assertEquals("16 sachets at MRP 1 cannot be 17", PriceWarning.ABOVE_MRP, priceWarning(1_700, 100, null, 16_000))
    }

    @Test fun `month and year means the last day of that month`() {
        assertEquals(LocalDate.of(2028, 2, 29).toEpochDay(), expiryOf(2028, 2, null))
        assertEquals(LocalDate.of(2027, 3, 5).toEpochDay(), expiryOf(2027, 3, 5))
        assertEquals("day 31 is kept inside a short month", LocalDate.of(2027, 2, 28).toEpochDay(), expiryOf(2027, 2, 31))
    }

    @Test fun `text from the internet is made harmless`() {
        assertEquals("Bru Coffee", cleanText("  Bru\n\u0000 Coffee\u202E ", 60))
        assertEquals(60, cleanText("x".repeat(5000), 60).length)
    }

    @Test fun `amounts are shown again the way they are typed`() {
        assertEquals("28", typed(2_800)); assertEquals("0.83", typed(83)); assertEquals("", typed(0)); assertEquals("", typed(null)); assertEquals("1.05", typed(105))
    }

    @Test fun `quick answers sit around the known count`() {
        assertEquals(listOf(12L, 13L, 15L, 16L), quickCounts(14_000))
        assertEquals(listOf(2L, 3L), quickCounts(1_000))
    }
}
