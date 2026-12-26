package com.kadai.app.feature.money

import com.kadai.app.data.DayClose
import com.kadai.app.data.EntryType
import com.kadai.app.data.EntryType.*
import com.kadai.app.data.Party
import com.kadai.app.data.PartyEntry
import com.kadai.app.data.PartyKind
import com.kadai.app.domain.DayCount
import com.kadai.app.domain.DayTotals
import com.kadai.app.domain.dayResult
import org.junit.Assert.*
import org.junit.Test

class BookTest {
    /** In these tests one day is 1000 long, so `at = 5000` is day 5. */
    private fun line(id: Long, type: EntryType, paise: Long, day: Long, bill: Long? = null, due: Long? = null, party: Long = 1) =
        PartyEntry(id, party, type, paise, billId = bill, dueDay = due, at = day * 1000)
    private val dayOf = { at: Long -> at / 1000 }
    private fun left(vararg lines: PartyEntry) = unpaid(lines.toList()).map { it.entry.id to it.leftPaise }

    @Test fun `payments clear the oldest credit first`() {
        val a = line(1, CREDIT, 500, 1); val b = line(2, CREDIT, 300, 5)
        assertEquals(listOf(1L to 500L, 2L to 300L), left(a, b))
        assertEquals(listOf(1L to 100L, 2L to 300L), left(a, b, line(3, PAYMENT, 400, 6)))
        assertEquals(listOf(2L to 200L), left(a, b, line(3, PAYMENT, 600, 6)))
        assertEquals(emptyList<Pair<Long, Long>>(), left(a, b, line(3, PAYMENT, 800, 6)))
    }

    @Test fun `order given does not matter, only the dates`() =
        assertEquals(listOf(2L to 200L), left(line(3, PAYMENT, 600, 6), line(2, CREDIT, 300, 5), line(1, CREDIT, 500, 1)))

    @Test fun `an advance pays for goods taken later`() {
        val advance = line(1, PAYMENT, 1000, 1)
        assertEquals(emptyList<Pair<Long, Long>>(), left(advance))
        assertEquals(emptyList<Pair<Long, Long>>(), left(advance, line(2, CREDIT, 700, 3)))
        assertEquals(listOf(3L to 400L), left(advance, line(2, CREDIT, 700, 3), line(3, CREDIT, 700, 4)))
    }

    @Test fun `a removed payment brings the oldest debt back`() {
        val a = line(1, CREDIT, 500, 1); val pay = line(2, PAYMENT, 500, 2); val b = line(3, CREDIT, 200, 9)
        assertEquals(listOf(3L to 200L), left(a, pay, b))
        assertEquals(listOf(1L to 500L, 3L to 200L), left(a, b))
    }

    @Test fun `the old notebook balance is the oldest debt`() =
        assertEquals(listOf(1L to 200L, 2L to 100L), left(line(1, OPENING, 500, 1), line(2, CREDIT, 100, 1), line(3, PAYMENT, 300, 2)))

    @Test fun `a bill paid on delivery stays paid and the old bill stays open`() {
        val old = line(1, BILL, 5000, 1, bill = 10); val new = line(2, BILL, 800, 5, bill = 11)
        assertEquals(listOf(1L to 5000L), left(old, new, line(3, PAID, 800, 5, bill = 11)))
        assertEquals("a return comes off the oldest", listOf(1L to 4500L, 2L to 800L), left(old, new, line(3, RETURN, 500, 6)))
        assertEquals("its bill line was removed", listOf(1L to 4200L), left(old, line(3, PAID, 800, 5, bill = 11)))
    }

    private fun person(name: String, balance: Long, limit: Long? = null, id: Long = 1) =
        Party(id, PartyKind.CUSTOMER, name, balancePaise = balance, limitPaise = limit)

    @Test fun `age is that of the oldest unpaid part`() {
        val p = customer(person("A", 300), listOf(line(1, CREDIT, 500, 10), line(2, CREDIT, 300, 50), line(3, PAYMENT, 500, 51)), 60, dayOf)
        assertEquals(10L, p.days); assertEquals(0L, p.latePaise); assertEquals(Standing.FINE, p.standing)
    }

    @Test fun `only the part older than thirty days is overdue`() {
        val lines = listOf(line(1, CREDIT, 500, 10), line(2, CREDIT, 300, 35), line(3, PAYMENT, 100, 36))
        customer(person("A", 700), lines, 40, dayOf).let { assertEquals("exactly 30 days is not over 30", 0L, it.latePaise); assertEquals(Standing.SLOW, it.standing) }
        customer(person("A", 700), lines, 41, dayOf).let { assertEquals(400L, it.latePaise); assertEquals(Standing.LATE, it.standing) }
    }

    @Test fun `an old balance is at least that old, an advance has no age`() {
        assertTrue(customer(person("A", 500), listOf(line(1, OPENING, 500, 10)), 12, dayOf).atLeast)
        val ahead = customer(person("A", -200), listOf(line(1, PAYMENT, 200, 1)), 90, dayOf)
        assertNull(ahead.days); assertEquals(Standing.CLEAR, ahead.standing)
    }

    @Test fun `over the limit is late even when new, at the limit is not`() {
        val lines = listOf(line(1, CREDIT, 500, 10))
        assertEquals(Standing.LATE, customer(person("A", 500, 400), lines, 10, dayOf).standing)
        assertEquals(Standing.FINE, customer(person("A", 500, 500), lines, 10, dayOf).standing)
    }

    @Test fun `longest unpaid and largest first, settled people last`() {
        fun one(id: Long, name: String, paise: Long, day: Long) = customer(person(name, paise, id = id), listOf(line(id, CREDIT, paise, day)), 100, dayOf)
        val people = listOf(one(1, "new small", 100, 99), one(2, "old small", 100, 10), one(3, "new big", 90_000, 99), one(4, "old big", 5_000, 10),
            customer(person("clear", 0, id = 5), emptyList(), 100, dayOf))
        assertEquals(listOf("old big", "old small", "new big", "new small", "clear"), people.sortedWith(worstFirst).map { it.party.name })
    }

    @Test fun `supplier due date comes from the bills still unpaid`() {
        val s = Party(1, PartyKind.SUPPLIER, "Agency", balancePaise = 800, visitDays = 0b0010001)
        val d = supplier(s, listOf(line(1, BILL, 500, 1, due = 8), line(2, BILL, 800, 5, due = 12), line(3, PAID, 500, 6)), 10)
        assertEquals(12L, d.dueDay); assertEquals(0L, d.latePaise)
        assertEquals(800L, supplier(s, listOf(line(2, BILL, 800, 5, due = 12)), 13).latePaise)
        assertEquals("due today is not late", 0L, supplier(s, listOf(line(2, BILL, 800, 5, due = 12)), 12).latePaise)
    }

    @Test fun `visit days`() {
        val friday = java.time.LocalDate.of(2026, 12, 25).toEpochDay()
        assertEquals(0, nextVisitIn(1 shl 4, friday))
        assertEquals("monday", 3, nextVisitIn(1, friday))
        assertEquals("thursday", 6, nextVisitIn(1 shl 3, friday))
        assertNull(nextVisitIn(0, friday))
    }

    @Test fun `passbook runs from the first line and shows the newest on top`() {
        val book = passbook(listOf(line(3, PAYMENT, 900, 3), line(2, CREDIT, 200, 2), line(1, OPENING, 500, 1)))
        assertEquals(listOf(3L to -200L, 2L to 700L, 1L to 500L), book.map { it.entry.id to it.balancePaise })
    }

    @Test fun `only real Indian mobile numbers go to WhatsApp`() {
        for (good in listOf("9876543210", "+91 98765 43210", "09876543210", "919876543210", "0091-98765-43210")) assertEquals(good, "9876543210", indianMobile(good))
        for (bad in listOf("", "12345", "1234567890", "04522345678", "+1 415 555 2671", "98765432101", "98765 4321x")) assertNull(bad, indianMobile(bad))
        assertEquals("https://wa.me/919876543210?text=%E2%82%B9500%20%26%20more", whatsAppLink("9876543210", "₹500 & more"))
    }

    @Test fun `counting notes`() {
        assertEquals(0L, countNotes(emptyMap()))
        assertEquals(1_70_7_00L, countNotes(mapOf(500 to "2", 200 to "3", 100 to "1", 50 to "", 1 to "7")))
        assertEquals(9999L * 50_000, countNotes(mapOf(500 to "9999")))
    }

    @Test fun `typed money reads like money`() {
        assertEquals("₹0", typedRupees("")); assertEquals("₹1,250", typedRupees("1250")); assertEquals("₹12.", typedRupees("12.")); assertEquals("₹1,250.5", typedRupees("1250.5"))
    }

    @Test fun `usual sales use closed days that make sense`() {
        val closes = listOf(DayClose(1, 0, 1000, 0, 0), DayClose(3, 1000, 4000, 0, 0), DayClose(4, 4000, 100, 0, 0))
        val rows = listOf(DayRow(1, DayTotals()), DayRow(2, DayTotals(tappedCash = 90)), DayRow(3, DayTotals(tappedCash = 10)))
        val days = salesByDay(1, 5, rows, closes)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), days.map { it.day })
        assertEquals(listOf(true, false, true, true, false), days.map { it.result.isClosed })
        assertEquals(90L, days[1].result.total); assertTrue(days[3].result.looksWrong)
        assertEquals(Usual(2000, 2), usualSales(days))
        assertNull(usualSales(days.filter { !it.result.isClosed }))
        assertEquals("only the last few", Usual(3000, 1), usualSales(days, last = 1))
    }

    @Test fun `after midnight the day to close is still the day before`() {
        assertEquals(99L, dayToClose(100, hour = 0, dayBeforeClosed = false))
        assertEquals(100L, dayToClose(100, hour = 0, dayBeforeClosed = true))
        assertEquals(100L, dayToClose(100, hour = 5, dayBeforeClosed = false))
    }

    @Test fun `chart windows hold the chosen day`() {
        assertEquals(94L..100L, weekOf(100, today = 100)); assertEquals(94L..100L, weekOf(94, 100)); assertEquals(87L..93L, weekOf(93, 100))
        val feb = java.time.LocalDate.of(2028, 2, 10).toEpochDay()
        assertEquals(29, monthOf(feb).count())
    }

    @Test fun `voice picks the version that matches someone`() {
        assertEquals("ravi", bestHeard(listOf("rabbi", "ravi"), listOf("Ravi Kumar"))); assertEquals("rabbi", bestHeard(listOf("rabbi", "x"), listOf("Ravi")))
    }

    @Test fun `a person is known by a first letter with its vowel sign`() {
        assertEquals("மு", initial("முத்து")); assertEquals("S", initial(" selvam auto")); assertEquals("மு", initial("ஸ்ரீ முருகன் ஏஜென்சீஸ்"))
        assertEquals("M", initial("Sri. Murugan")); assertEquals("ஸ்", initial("ஸ்ரீதர்")); assertEquals("", initial("()"))
    }

    @Test fun `opening cash and what moved make up the box, open or closed`() {
        val t = DayTotals(2_340, 1_120, 860, 500, 300, 5_000, 70, 230, 30, 1_000, 40)
        val open = dayResult(t, 8_000, null)
        assertEquals(Moved(2_880, 1_420, 6_230, 100), moved(t, open))
        assertEquals(open.expectedCash, moved(t, open).let { 8_000 + it.cashIn - it.cashOut })
        val closed = moved(t, dayResult(t, 8_000, DayCount(8_000, 12_450, 6_300)))
        assertEquals(12_450, 8_000 + closed.cashIn - closed.cashOut); assertEquals(6_300, closed.upiIn)
    }
}
