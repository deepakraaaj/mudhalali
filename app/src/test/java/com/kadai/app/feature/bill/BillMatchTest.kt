package com.kadai.app.feature.bill

import org.junit.Assert.*
import org.junit.Test

class BillMatchTest {
    private val shelf = ShelfWords(
        listOf(
            Known(1, "Clinic Plus Shampoo 6 ml"), Known(2, "Clinic Plus Shampoo 175 ml"), Known(3, "Hamam Soap 100 g"),
            Known(4, "Aachi Chilli Powder 100 g"), Known(5, "Aachi Chicken Masala 50 g"), Known(6, "3 Roses Tea 250 g"),
            Known(7, "Surf Excel Detergent Powder 1 kg"), Known(8, "Toor dal"), Known(9, "Gingelly Oil 1 litre"), Known(10, "Good Day Biscuit", 1000),
            Known(11, "ஷாம்பு"), Known(12, "Aachi Chilli Powder 500 g"),
        ),
    )

    @Test fun `spelling, short forms and pack sizes`() {
        assertEquals(1L, shelf.find("CLINIC PLUS SHAMPOO 6ML").certain())
        assertEquals(1L, shelf.find("Clinic Plus Shmp 6 ml").certain())
        assertEquals(4L, shelf.find("AACHI CHILLI PWD 100GM").certain())
        assertEquals(12L, shelf.find("Aachi Chili Powder 0.5 KG").certain())
        assertEquals(7L, shelf.find("SURF EXCEL DETERGENT PWDR 1000G").certain())
        assertEquals(9L, shelf.find("Gingelly Oil 1L").certain())
        assertEquals(8L, shelf.find("TOOR DAL").certain())
        assertEquals(6L, shelf.find("3 Roses Tea 250g").certain())
        assertEquals(10L, shelf.find("GOOD DAY BISCUIT", 1000).certain())
    }

    @Test fun `unclear ones are asked and strangers are new`() {
        assertNull("no size on the bill, two on the shelf", shelf.find("Clinic Plus Shampoo").certain())
        assertEquals(setOf(1L, 2L), shelf.find("Clinic Plus Shampoo").map { it.id }.toSet())
        assertNull("another size is another item", shelf.find("Hamam Soap 150 g").certain())
        assertEquals(emptyList<Match>(), shelf.find("Colgate Strong Teeth 100g"))
        assertNull("one common word is never enough", shelf.find("Soap").certain())
        assertEquals(emptyList<Match>(), shelf.find("123"))
        assertNull("another variety", shelf.find("Aachi Kashmiri Chilli Powder 100 g").certain())
        assertNull(shelf.find("Aachi Mutton Masala 50 g").certain())
    }

    @Test fun `suppliers`() {
        assertTrue(sameSupplier("SRI LAKSHMI AGENCIES", "Lakshmi Agency"))
        assertTrue(sameSupplier("KAVERI DISTRIBUT0RS", "Kaveri Distributors") || sameSupplier("KAVERl DISTRIBUTORS", "Kaveri Distributors"))
        assertFalse(sameSupplier("Sri Murugan Agencies", "Sri Lakshmi Agencies"))
        assertFalse(sameSupplier("", "Kaveri"))
    }

    @Test fun `a whole wholesale list is quick`() {
        val brands = listOf("Aachi", "Sakthi", "Britannia", "Parle", "Hamam", "Lux", "Colgate", "Bru", "Horlicks", "Maggi")
        val big = ShelfWords((1L..20_000L).map { Known(it, "${brands[(it % 10).toInt()]} thing${it / 10} ${it % 7}00 g") })
        val start = System.nanoTime()
        repeat(40) { big.find("AACHI THING1500 500G") }
        assertTrue("${(System.nanoTime() - start) / 1_000_000} ms", System.nanoTime() - start < 8_000_000_000)
    }
}
