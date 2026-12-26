package com.kadai.app

import com.kadai.app.feature.edit.GroupGuess
import com.kadai.app.feature.edit.knownBrand
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.setup.parseBrands
import com.kadai.app.feature.setup.parseStarter
import com.kadai.app.feature.setup.withBrands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GroupGuessTest {
    private val list = File("src/main/assets/starter.tsv").bufferedReader().useLines { parseStarter(it) }
    private val guess = GroupGuess(list)

    @Test fun `obvious names find their group`() {
        for ((name, aisle) in listOf(
            "Bru coffee" to Aisle.TEA, "Ponni rice" to Aisle.RICE, "rice flour" to Aisle.FLOUR, "Rice bran oil 1 litre" to Aisle.OIL, "Milk biscuit" to Aisle.BISCUIT,
            "பொன்னி அரிசி" to Aisle.RICE, "துவரம் பருப்பு 500 g" to Aisle.DAL, "கோபுரம் மஞ்சள் தூள்" to Aisle.MASALA, "புரூ காபி" to Aisle.TEA, "Boost 200" to Aisle.TEA,
        )) assertEquals(name, aisle, guess(name))
    }

    @Test fun `a brand alone is enough when it makes one kind of thing`() {
        val charts = File("src/main/assets/brands.tsv").bufferedReader().useLines { parseBrands(it) }
        val both = GroupGuess(list, withBrands(list, charts).all)
        for (name in listOf("Kurkure", "Lay's", "Too Yumm chilli")) assertEquals(name, Aisle.SNACK, both(name))
        for (name in listOf("", "Umbrella", "Murugan special")) assertNull(name, both(name))
    }

    @Test fun `nothing is guessed when it is not clear`() {
        for (name in listOf("", "Umbrella", "500 g", "Hamam soap", "Murugan special")) assertNull(name, guess(name))
    }

    @Test fun `the ready list itself is guessed right nearly always`() {
        val named = list.filter { it.size.isEmpty() || it.brand.isNotEmpty() }
        val wrong = named.count { guess(it.nameEn).let { g -> g != null && g != it.aisle } }
        assertTrue("$wrong of ${named.size}", wrong * 50 < named.size)
    }

    @Test fun `a brand is written the way it already is`() {
        assertEquals("Tata Sampann", knownBrand(" tata  sampann", listOf("Udhaiyam", "Tata Sampann")))
        assertEquals("Sakthi", knownBrand("Sakthi ", listOf("Aachi")))
    }
}
