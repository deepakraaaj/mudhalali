package com.kadai.app.feature.bill

import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import org.junit.Assert.assertEquals
import org.junit.Test

class JarOnBillTest {
    private val candy = Product(1, nameEn = "Orange candy", category = "SWEET", shape = PackShape.JAR)
    private val line = DraftLine(0, ReadLine("Orange candy"), productId = 1, qtyMilli = 2_000)

    @Test fun `every kind of pack can be chosen on a bill`() {
        for (kind in PackKind.entries) assertEquals(kind, line.unitIs(UnitChoice(kind, 5_000)).unit?.pack)
    }

    @Test fun `two jars of candy are two full jars, and two jars of honey are two`() {
        val jars = line.copy(unit = BillUnit.JAR)
        assertEquals(200_000L, jars.units(Stocked(candy, listOf(Pack(1, 1, PackKind.JAR, 100_000)))))
        assertEquals("asked how many one holds", null, jars.units(Stocked(candy)))
        assertEquals(2_000L, jars.units(Stocked(Product(2, nameEn = "Honey", category = "SUGAR", shape = PackShape.JAR))))
        assertEquals(BillUnit.JAR, unitWord("jars"))
    }
}
