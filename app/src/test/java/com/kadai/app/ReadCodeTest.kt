package com.kadai.app

import com.kadai.app.feature.scan.ScannedCode
import com.kadai.app.feature.scan.Seen
import com.kadai.app.feature.scan.readCode
import com.kadai.app.feature.scan.see
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReadCodeTest {
    private val gs = '\u001D'
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    @Test fun `plain barcodes stay as printed`() {
        assertEquals(ScannedCode("8901030865275"), readCode("8901030865275"))
        assertEquals(ScannedCode("AB-1234"), readCode(" AB-1234 "))
        assertNull(readCode(""))
    }

    @Test fun `every way of writing the same number is tried`() {
        assertEquals(listOf("8901030865275", "08901030865275"), readCode("8901030865275")!!.spellings)
        assertEquals(listOf("012345678905", "0012345678905", "00012345678905"), readCode("012345678905")!!.spellings)
        assertEquals(listOf("0012345678905", "012345678905", "00012345678905"), readCode("0012345678905")!!.spellings)
        assertEquals(listOf("AB-1234"), readCode("AB-1234")!!.spellings)
    }

    @Test fun `a gs1 code gives the item number without its zero, and the expiry`() {
        val want = ScannedCode("8901030865275", day(2027, 6, 11))
        assertEquals(want, readCode("010890103086527517270611"))
        assertEquals(want, readCode("${gs}01089010308652751727061110AB12"))
        assertEquals(want, readCode("]d2010890103086527510AB12${gs}17270611"))
        assertEquals(want, readCode("(01)08901030865275(17)270611(10)AB12"))
        assertEquals(want, readCode("17270611112611010108901030865275"))
        assertEquals(want, readCode("0108901030865275310300050017270611"))
    }

    @Test fun `a gs1 day of zero is the end of the month, and a bad date is dropped`() {
        assertEquals(ScannedCode("8901030865275", day(2027, 2, 28)), readCode("010890103086527517270200"))
        assertEquals(ScannedCode("8901030865275"), readCode("010890103086527517271340"))
        assertEquals(ScannedCode("8901030865275"), readCode("010890103086527510AB17270611"))
    }

    @Test fun `a box keeps its own fourteen digits`() {
        assertEquals("18901030865272", readCode("0118901030865272")!!.code)
        assertEquals(listOf("18901030865272"), readCode("18901030865272")!!.spellings)
        assertEquals("8901030865275", readCode("08901030865275")!!.code)
    }

    @Test fun `a wrong check digit means it is not gs1`() {
        assertEquals(ScannedCode("0108901030865271"), readCode("0108901030865271"))
    }

    @Test fun `links and payment codes are ignored`() {
        for (text in listOf("https://brand.in/p/8901030865275", "HTTP://X.IN", "www.brand.in", "upi://pay?pa=shop@upi", "WIFI:S:shop;;", "BEGIN:VCARD\nFN:Ram"))
            assertNull(text, readCode(text, square = true))
        assertEquals(ScannedCode("8901030865275"), readCode("8901030865275", square = true))
    }

    @Test fun `a code in view is not counted again until it has been away`() {
        val a = ScannedCode("a"); val b = ScannedCode("b")
        var list = emptyList<Seen>().see(a, null, 0)
        list = list.see(a, null, 1500).see(a, null, 3000).see(b, null, 3100)
        assertEquals(listOf("b" to 1, "a" to 1), list.map { it.code.code to it.times })
        list = list.see(a, null, 5100)
        assertEquals(listOf("b" to 1, "a" to 2), list.map { it.code.code to it.times })
    }
}
