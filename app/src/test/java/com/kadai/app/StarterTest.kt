package com.kadai.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.feature.setup.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StarterTest {
    private val app: KadaiApp = ApplicationProvider.getApplicationContext()
    private val items = app.readStarter()
    private val tamil = Regex("[\\u0B80-\\u0BFF]")

    @Test fun `the ready list is large and covers every group`() {
        assertTrue("${items.size}", items.size >= 400)
        for (aisle in Aisle.entries) assertTrue(aisle.name, items.count { it.aisle == aisle } >= 10)
    }

    @Test fun `no item is listed twice, in either language`() {
        assertEquals(emptySet<Any>(), items.groupBy { it.nameEn.lowercase() to it.size }.filterValues { it.size > 1 }.keys)
        assertEquals(emptySet<Any>(), items.groupBy { it.nameTa to it.size }.filterValues { it.size > 1 }.keys)
    }

    @Test fun `every item has clean names in both languages`() {
        for (i in items) {
            assertTrue(i.nameEn, i.nameEn.isNotBlank() && !tamil.containsMatchIn(i.nameEn) && i.nameEn == i.nameEn.trim())
            assertTrue(i.nameEn, tamil.containsMatchIn(i.nameTa) && i.nameTa == i.nameTa.trim() && "  " !in i.nameTa)
        }
    }

    @Test fun `packs hold more than one unit and suit the item`() {
        for (i in items) {
            for ((kind, holds) in i.packs) assertTrue("${i.nameEn} $kind", holds > ONE && holds % ONE == 0L)
            assertEquals(i.nameEn, i.packs.size, i.packs.map { it.first }.toSet().size)
            if (i.shape == PackShape.SARAM) assertTrue(i.nameEn, i.packs.any { it.first == PackKind.SARAM })
            if (i.unit != SellUnit.PIECE) assertEquals("loose goods have no size: ${i.nameEn}", "", i.size)
            assertTrue(i.nameEn, i.lowMilli > 0)
        }
    }

    @Test fun `every group has a Tamil name`() {
        val ta: Context = app.inLanguage("ta")
        for (aisle in Aisle.entries) assertTrue(aisle.name, tamil.containsMatchIn(ta.getString(aisle.label)))
    }

    @Test fun `putting the whole list in is quick, and a second time adds nothing`() = runBlocking {
        app.shop.saveProduct(Product(nameEn = "toor dal ", sizeLabel = "500g"))
        val start = System.nanoTime()
        val ids = app.shop.addStarters(items)
        println("Added ${ids.size} items in ${(System.nanoTime() - start) / 1_000_000} ms")
        assertEquals("the one typed by hand is recognised", items.size - 1, ids.size)
        assertEquals(emptyList<Long>(), app.shop.addStarters(items))
        val shampoo = app.shop.find("shampoo sachet").first { it.nameEn == "Shampoo sachet" }
        assertEquals(listOf(PackKind.SARAM to 16_000L), app.db.products().packs(shampoo.id).map { it.kind to it.holdsMilli })
        app.shop.removeStarters(ids)
        assertEquals(1, app.db.setup().names().size)
    }

    @Test fun `search finds by Tamil, English and brand`() {
        fun find(text: String) = items.filter { it.matches(text) }.map { it.nameEn }
        assertTrue("Toor dal" in find("துவரம்"))
        assertTrue("Good Day" in find("britannia"))
        assertTrue("Sunflower oil" in find("sun 500"))
    }
}
