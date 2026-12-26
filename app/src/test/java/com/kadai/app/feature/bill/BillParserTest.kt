package com.kadai.app.feature.bill

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Lays typed text out like print: 10 wide, 20 high, 30 between lines. */
fun printed(text: String): List<TextBox> = text.trimIndent().lines().flatMapIndexed { row, line ->
    Regex("\\S+").findAll(line).map { TextBox(it.value, 40 + it.range.first * 10, 40 + row * 30, 40 + (it.range.last + 1) * 10, 60 + row * 30) }.toList()
}

fun tilted(boxes: List<TextBox>, degrees: Double): List<TextBox> {
    val a = Math.toRadians(degrees)
    return boxes.map { b ->
        val x = (b.left + b.right) / 2.0
        val y = (b.top + b.bottom) / 2.0
        val w = (b.right - b.left).toDouble()
        val h = (b.bottom - b.top).toDouble()
        val cx = x * cos(a) - y * sin(a) + 300
        val cy = x * sin(a) + y * cos(a) + 300
        val bw = w * cos(a) + h * kotlin.math.abs(sin(a))
        val bh = w * kotlin.math.abs(sin(a)) + h * cos(a)
        TextBox(b.text, (cx - bw / 2).roundToInt(), (cy - bh / 2).roundToInt(), (cx + bw / 2).roundToInt(), (cy + bh / 2).roundToInt())
    }
}

val AGENCY = """
    SRI LAKSHMI AGENCIES
    12, Bazaar Street, Madurai - 625001
    GSTIN : 33ABCDE1234F1Z5   Cell : 9443012345
    To : Murugan Stores                          Invoice No : SLA/2041
    Theni                                        Date : 23-12-2026
    Sl  Description               HSN     Qty      Rate     Amount
    1   Clinic Plus Shampoo 6ml   3305    2 BOX    640.00   1280.00
    2   Hamam Soap 100 g          3401    24       38.50     924.00
    3   Aachi Chilli Powder       0904    10       42.00     420.00
        100 g pouch
    4   3 Roses Tea 250 g         0902    12       118.00   1416.00
                                          Sub Total        4,040.00
                                          CGST 2.5%          101.00
                                          SGST 2.5%          101.00
                                          Round off            0.00
    Rupees Four Thousand Two Hundred only
                                          Net Amount       4,242.00
    E & O E                               For Sri Lakshmi Agencies
"""

class BillParserTest {
    private fun read(text: String, own: String = "") = readBill(listOf(printed(text)), own)

    @Test fun `figures are read or refused`() {
        assertEquals(1250.0, figure("1,250.00")!!.value, 0.0)
        assertEquals(125000.0, figure("₹1,25,000/-")!!.value, 0.0)
        assertEquals(45.0, figure("Rs.45.00")!!.value, 0.0)
        assertEquals(BillUnit.BOX, figure("2BOX")!!.unit)
        assertEquals(1.0, figure("10+1")!!.plus!!, 0.0)
        figure("1O0.00")!!.let { assertEquals(100.0, it.value, 0.0); assertTrue(it.repaired) }
        assertTrue(figure("100g")!!.measure)
        for (no in listOf("SOAP", "23-12-2026", "33ABCDE1234F1Z5", "--", "B")) assertNull(no, figure(no))
    }

    @Test fun `arithmetic allows printed discount and tax only`() {
        assertTrue(addsUp(24.0, 38.5, 924.0))
        assertTrue(addsUp(10.0, 100.0, 1050.0, anyTax = true))
        assertFalse(addsUp(10.0, 100.0, 1050.0))
        assertTrue(addsUp(10.0, 100.0, 980.0, discount = 2.0))
        assertTrue(addsUp(10.0, 100.0, 1121.0, discount = 5.0, gst = 18.0))
        assertFalse("21 read for 24", addsUp(21.0, 38.5, 924.0))
        assertFalse(addsUp(10.0, 100.0, 1050.0, gst = 18.0))
    }

    @Test fun `an agency invoice with tax at the bottom and a wrapped name`() {
        val b = read(AGENCY, "Murugan Stores")
        assertEquals("SRI LAKSHMI AGENCIES", b.supplier)
        assertEquals("SLA/2041", b.billNo)
        assertEquals(LocalDate.of(2026, 12, 23).toEpochDay(), b.day)
        assertEquals(424_200L, b.totalPaise)
        assertEquals(20_200L, b.taxPaise)
        assertEquals(listOf("Clinic Plus Shampoo 6ml", "Hamam Soap 100 g", "Aachi Chilli Powder 100 g pouch", "3 Roses Tea 250 g"), b.lines.map { it.name })
        assertEquals(listOf(2_000L, 24_000L, 10_000L, 12_000L), b.lines.map { it.qtyMilli })
        assertEquals(BillUnit.BOX, b.lines[0].unit)
        assertEquals(listOf(128_000L, 92_400L, 42_000L, 141_600L), b.lines.map { it.amountPaise })
        assertTrue(b.lines.all { it.sure })
        assertEquals(SumCheck.SAME_WITH_TAX, b.check)
    }

    @Test fun `a tilted photo reads the same`() {
        val straight = read(AGENCY)
        for (d in listOf(-8.0, -3.0, 2.0, 7.0)) {
            val b = readBill(listOf(tilted(printed(AGENCY), d)))
            assertEquals("$d", straight.lines.map { listOf(it.name, it.qtyMilli, it.ratePaise, it.amountPaise) }, b.lines.map { listOf(it.name, it.qtyMilli, it.ratePaise, it.amountPaise) })
            assertEquals("$d", 424_200L, b.totalPaise)
        }
    }

    @Test fun `free column, MRP, discount, GST per line and a tax table below`() {
        val b = read(
            """
            TAX INVOICE
            KAVERI DISTRIBUTORS
            Bill No. 7781            Dt: 05/12/26
            S.No Item Name            HSN    MRP     Qty  Free  Rate    Disc%  GST%  Amount
            1    Good Day Biscuit     1905   10.00   48   2     8.20    2.00   5     405.01
            2    Vim Bar 200g         3402   22.00   24         18.00   0.00   18    509.76
            3    Surf Excel 1kg       3402   145.00  6    -     120.00  5.00   18    807.12
            Total                                    78                              1721.89
            HSN   Taxable  CGST%  CGST Amt  SGST%  SGST Amt
            1905  385.73   2.5    9.64      2.5    9.64
            3402  1116.00  9      100.44    9      100.44
            Net Payable Rs. 1,722.00
            """,
        )
        assertEquals("KAVERI DISTRIBUTORS", b.supplier)
        assertEquals("7781", b.billNo)
        assertEquals(3, b.lines.size)
        assertEquals(listOf(2_000L, null, null), b.lines.map { it.freeMilli })
        assertEquals(listOf(1000L, 2200L, 14500L), b.lines.map { it.mrpPaise })
        assertEquals(listOf(500, 1800, 1800), b.lines.map { it.gst })
        assertTrue(b.lines.toString(), b.lines.all { it.sure })
        assertEquals(172_200L, b.totalPaise)
        assertEquals(SumCheck.SAME, b.check)
    }

    @Test fun `a cash bill with no heading`() {
        val b = read(
            """
            MEENAKSHI STORES
            45, West Masi Street, Madurai 625001
            Ph 9876543210
            Ponni Rice 25 kg       2     1450.00   2900.00
            Toor Dal               10    132.50    1325.00
            7 Up 250 ml            24    16.00      384.00
            Total                                  4609.00
            """,
        )
        assertEquals("MEENAKSHI STORES", b.supplier)
        assertEquals(listOf("Ponni Rice 25 kg", "Toor Dal", "7 Up 250 ml"), b.lines.map { it.name })
        assertEquals(listOf(2_000L, 10_000L, 24_000L), b.lines.map { it.qtyMilli })
        assertEquals(460_900L, b.totalPaise)
        assertEquals(SumCheck.SAME, b.check)
        assertTrue(b.lines.all { it.sure })
    }

    @Test fun `schemes and case sizes are details, not goods`() {
        val b = read(
            """
            BALAJI TRADERS
            Inv.No: B-119      Date: 1 Dec 2026
            Particulars              Qty     Rate      Amount
            Sunsilk Shampoo 5.5ml    1 CASE  1500.00   1500.00
              1 Case = 24 pcs
            Colgate 100g             10+1    52.00     520.00
            Lux Soap                 20      30.00     600.00
              Scheme 10+1
            Rin Bar Scheme 12+1      12      9.00      108.00
            Grand Total                                2728.00
            """,
        )
        assertEquals(4, b.lines.size)
        assertEquals("B-119", b.billNo)
        assertEquals(LocalDate.of(2026, 12, 1).toEpochDay(), b.day)
        assertEquals(24, b.lines[0].packOf); assertEquals(BillUnit.BOX, b.lines[0].unit); assertTrue(b.lines[0].sure)
        assertEquals(1_000L, b.lines[1].freeMilli); assertTrue(b.lines[1].sure)
        assertEquals("Lux Soap", b.lines[2].name)
        assertEquals(Scheme(10, 1), b.lines[2].scheme); assertNull("never invented", b.lines[2].freeMilli)
        assertEquals(setOf(Doubt.SCHEME), b.lines[2].doubts)
        assertEquals("Rin Bar", b.lines[3].name)
    }

    @Test fun `smudged figures are doubted and missing ones stay empty`() {
        val b = read(
            """
            ANNAI AGENCY
            Item              Qty    Rate      Amount
            Lifebuoy 125g     21     38.50     924.00
            Horlicks 500g     x#     240.00    1440.00
            Boost 200g        1O     95.00     950.00
            Maggi 70g         24     12.00     ~~
            Total                              3602.00
            """,
        )
        assertEquals(setOf(Doubt.MATH), b.lines[0].doubts)
        assertNull(b.lines[1].qtyMilli); assertTrue(Doubt.NO_QTY in b.lines[1].doubts)
        assertEquals("proved by the arithmetic", emptySet<Doubt>(), b.lines[2].doubts)
        assertEquals(10_000L, b.lines[2].qtyMilli)
        assertNull(b.lines[3].amountPaise); assertFalse(b.lines[3].sure)
        assertEquals(SumCheck.UNKNOWN, b.check)
    }

    @Test fun `two-row heading with separate CGST and SGST and a net column`() {
        val b = read(
            """
            VAIGAI MARKETING             ORIGINAL
            Invoice Number VM2026/88     Invoice Date 20.12.2026
            Sr  Item            Case   Pcs   Rate     Taxable   CGST   SGST   Net
            No  Description                           Value     %      %      Amount
            1   Bru Coffee 50g  0      12    85.00    1020.00   2.5    2.5    1071.00
            2   Parle G 65g     2      0     360.00   720.00    2.5    2.5    756.00
            Taxable Value 1740.00   CGST 43.50   SGST 43.50
            Bill Amount 1827.00
            """,
        )
        assertEquals("VAIGAI MARKETING", b.supplier)
        assertEquals(listOf("Bru Coffee 50g", "Parle G 65g"), b.lines.map { it.name })
        assertEquals(listOf(12_000L to BillUnit.PIECE, 2_000L to BillUnit.BOX), b.lines.map { it.qtyMilli to it.unit })
        assertEquals(listOf(107_100L, 75_600L), b.lines.map { it.amountPaise })
        assertEquals(listOf(500, 500), b.lines.map { it.gst })
        assertTrue(b.lines.toString(), b.lines.all { it.sure })
        assertEquals(182_700L, b.totalPaise)
        assertEquals(SumCheck.SAME, b.check)
    }

    @Test fun `a second page continues and ruled lines do not matter`() {
        val one = """
            SELVAM OIL MILL
            Bill No 55   Date 22/12/2026
            |Item           |Qty    |Rate     |Amount   |
            |Gingelly Oil 1L|12     |310.00   |3720.00  |
            Carried forward                    3720.00
        """
        val two = """
            SELVAM OIL MILL
            |Item           |Qty    |Rate     |Amount   |
            |Coconut Oil 15 L|1 TIN  |2850.00  |2850.00  |
            Total                              6570.00
        """
        val b = readBill(listOf(printed(one), printed(two)))
        assertEquals(listOf("Gingelly Oil 1L", "Coconut Oil 15 L"), b.lines.map { it.name })
        assertEquals(BillUnit.TIN, b.lines[1].unit)
        assertEquals(657_000L, b.totalPaise)
        assertEquals(listOf(0, 1), b.lines.map { it.page })
    }

    @Test fun `a missing line shows in the total`() {
        val b = read(AGENCY.lines().filterNot { "3 Roses" in it }.joinToString("\n"))
        assertEquals(3, b.lines.size)
        assertEquals(SumCheck.DIFFERENT, b.check)
    }

    @Test fun `handwriting and noise give nothing`() {
        assertEquals(emptyList<ReadLine>(), read("~~ a\nqz ll 4 /\nvv").lines)
        assertEquals(ReadBill(), readBill(listOf(emptyList())))
        assertNull(read("hello world").totalPaise)
    }

    @Test fun `a shaky photo still reads`() {
        val good = read(AGENCY).lines.map { it.name to it.amountPaise }
        for (seed in 1..20) {
            val r = kotlin.random.Random(seed)
            val shaky = tilted(printed(AGENCY).map { val dy = r.nextInt(-3, 4); val dx = r.nextInt(-3, 4); it.copy(left = it.left + dx, right = it.right + dx, top = it.top + dy, bottom = it.bottom + dy) }, r.nextDouble(-6.0, 6.0))
            assertEquals("seed $seed", good, readBill(listOf(shaky.shuffled(r))).lines.map { it.name to it.amountPaise })
        }
    }

    @Test fun `one misread digit is never believed`() {
        val good = read(AGENCY).lines
        val boxes = printed(AGENCY)
        val table = boxes.indices.filter { i -> boxes[i].top in 220..370 && boxes[i].left > 480 && boxes[i].text.any { it.isDigit() } }
        for (i in table) for (at in boxes[i].text.indices) for (d in '0'..'9') {
            val old = boxes[i].text
            if (!old[at].isDigit() || old[at] == d) continue
            val new = old.replaceRange(at, at + 1, d.toString())
            val lines = readBill(listOf(boxes.toMutableList().also { it[i] = it[i].copy(text = new) })).lines
            for ((g, l) in good.zip(lines)) if (l.sure) {
                assertEquals("$old read as $new: $l", g.qtyMilli, l.qtyMilli)
                assertTrue("$old read as $new: $l", kotlin.math.abs(g.amountPaise!! - l.amountPaise!!) <= g.amountPaise!! / 100)
            }
        }
    }
}
