package com.kadai.app

import com.kadai.app.data.*
import com.kadai.app.domain.Taken
import com.kadai.app.feature.brain.*
import org.junit.Assert.*
import org.junit.Test

/** The advice rules. Day 20812 is Friday 25 December 2026. */
class BrainTest {
    private val today = 20812L
    private val friday = 1 shl 4

    private fun batch(id: Long, qty: Long, expiryIn: Long?, cost: Long? = 2000, age: Long = 20, supplier: Long? = 1) =
        Batch(id, 1, qty * 1000, expiryIn?.let { today + it }, cost, supplier, null, today - age)

    /** Batch 99 is one that is sold out by now. */
    private fun move(ago: Long, type: MoveType, qty: Long, batch: Long = 99) = Move(today - ago, type, qty, listOf(Taken(batch, qty)))

    private fun item(
        batches: List<Batch>, sold: Long = 0, soldDaysAgo: Long = 5, age: Long = 20, price: Long = 2800, cost: Long? = 2000,
        packs: List<Pack> = emptyList(), low: Long = 3, countedAgo: Long? = 1, lastOut: Long? = null, id: Long = 1,
        unit: SellUnit = SellUnit.PIECE, offerOn: Boolean = false, moves: List<Move>? = null, supplier: Long? = 1,
    ): Item {
        val stock = batches.sumOf { it.qtyMilli }
        val log = moves ?: (batches.map { move(age, MoveType.IN, it.qtyMilli, it.id) } +
            if (sold > 0) listOf(move(age, MoveType.IN, sold * 1000), move(soldDaysAgo, MoveType.SOLD, sold * 1000)) else emptyList())
        return Item(
            Product(id, nameEn = "Item $id", pricePaise = price, costPaise = cost, supplierId = supplier, stockMilli = stock, lowMilli = low * 1000, unit = unit),
            batches, packs, log, lastOut ?: if (sold > 0) today - soldDaysAgo else null, countedAgo?.let { today - it }, offerOn,
        )
    }

    private fun raja(takes: Boolean? = true, before: Int = 0, visits: Int = 0) =
        Party(1, PartyKind.SUPPLIER, "Raja Agency", takesReturns = takes, returnDaysBefore = before, visitDays = visits)

    private fun advice(item: Item, supplier: Party? = raja(false)) = expiryAdvice(item, { supplier }, today)

    // ---- Speed ----

    @Test fun `speed divides by the days it was on the shelf, not by thirty`() {
        // Came in 9 days ago, so on the shelf for 10 days counting today.
        assertEquals(2000.0, sellingSpeed(item(listOf(batch(1, 5, null)), sold = 20, age = 9), today)!!, .01)
    }

    @Test fun `days with nothing on the shelf do not make an item look slow`() {
        val moves = listOf(
            move(25, MoveType.IN, 10_000), move(16, MoveType.SOLD, 10_000), move(0, MoveType.IN, 5_000, 1),
        )
        // Ten days until it finished, plus today.
        assertEquals(10_000 / 11.0, sellingSpeed(item(listOf(batch(1, 5, null)), moves = moves), today)!!, .01)
    }

    @Test fun `speed is unknown for new items and items with no sales`() {
        assertNull(sellingSpeed(item(listOf(batch(1, 5, null)), sold = 20, age = 5), today))
        assertNull(sellingSpeed(item(listOf(batch(1, 5, null)), sold = 0, age = 29), today))
    }

    @Test fun `a count correction downwards counts as sold, and old sales do not count`() {
        val moves = listOf(move(40, MoveType.SOLD, 90_000, 1), move(3, MoveType.COUNT_DOWN, 30_000, 1))
        assertEquals(1000.0, sellingSpeed(item(listOf(batch(1, 5, null)), moves = moves), today)!!, .01)
    }

    @Test fun `days with only expired stock do not count, and expired stock is never slow stock`() {
        // Ten days ago the last of it expired, unsold.
        val i = item(listOf(batch(1, 5, -11, age = 60)), moves = listOf(move(20, MoveType.IN, 9_000), move(12, MoveType.SOLD, 9_000)))
        assertEquals(9_000 / 19.0, sellingSpeed(i, today)!!, .01) // fit to sell from day 29 to day 11 before today
        assertNull(slow(i, today))
    }

    // ---- Expiry ----

    @Test fun `later batches only get the days left after earlier ones are sold`() {
        // Sells 1 a day (21 in 21 days). First 10 take 10 days, the second has 10 days left for 20 pieces.
        val a = advice(item(listOf(batch(2, 20, 20), batch(1, 10, 15)), sold = 21))
        assertEquals(listOf(2L), a.map { it.batch.id })
        assertEquals(10_000L, a[0].riskMilli)
        assertEquals(20_000L, a[0].riskPaise)
        assertEquals(Kind.OFFER, a[0].kind)
    }

    @Test fun `stock that will easily sell in time gets no advice`() =
        assertEquals(emptyList<ExpiryAdvice>(), advice(item(listOf(batch(1, 5, 20)), sold = 21), raja()))

    @Test fun `return comes before front and offer when enough days are left`() {
        val i = item(listOf(batch(1, 40, 20)), sold = 21)
        assertEquals(Kind.RETURN, advice(i, raja(true, 15))[0].kind)
        assertEquals(20_000L, advice(i, raja(true, 15))[0].riskMilli)
        assertEquals(Kind.OFFER, advice(i, raja(true, 21))[0].kind)
        assertEquals(Kind.ASK_RETURN, advice(i, raja(null))[0].kind)
        assertEquals(Kind.OFFER, advice(i, raja(false))[0].kind)
        assertEquals(Kind.OFFER, advice(i, null)[0].kind)
    }

    @Test fun `a supplier wanting sixty days notice is reminded in time`() =
        assertEquals(Kind.RETURN, advice(item(listOf(batch(1, 200, 70)), sold = 21), raja(true, 60))[0].kind)

    @Test fun `just about selling means move to front`() =
        assertEquals(Kind.FRONT, advice(item(listOf(batch(1, 18, 20)), sold = 21))[0].kind)

    @Test fun `unknown speed is said to be unknown and unknown cost has no rupees`() {
        val far = advice(item(listOf(batch(1, 5, 25, cost = null)), cost = null))[0]
        assertEquals(Kind.FRONT, far.kind); assertFalse(far.speedKnown); assertNull(far.riskPaise)
        assertEquals(Kind.OFFER, advice(item(listOf(batch(1, 5, 6))))[0].kind)
    }

    @Test fun `expired stock comes off the shelf whatever the supplier says`() {
        val a = advice(item(listOf(batch(1, 4, -1), batch(2, 1, 0))), raja())
        assertEquals(Kind.EXPIRED, a[0].kind); assertEquals(8_000L, a[0].riskPaise)
        assertNotEquals(Kind.EXPIRED, a[1].kind)
    }

    @Test fun `a running offer is not suggested again`() =
        assertEquals(emptyList<ExpiryAdvice>(), advice(item(listOf(batch(1, 40, 20)), sold = 21, offerOn = true)))

    // ---- Offer price ----

    @Test fun `offer price is whole rupees, falls as expiry nears, and respects cost and MRP`() {
        for (price in listOf(100L, 200, 300, 500, 700, 1000, 1250, 2800, 9900, 14_500, 62_000)) for (mrp in listOf(null, price, price * 9 / 10)) {
            var last = Double.MAX_VALUE
            for (left in 30L downTo 0) {
                val cost = price * 85 / 100
                val o = suggestOffer(price, mrp, cost, left, 10_000) ?: continue
                val top = minOf(price, mrp ?: price)
                assertEquals(0L, o.totalPaise % 100)
                assertTrue("$price $left $o", o.unitPaise * o.count == o.totalPaise && o.unitPaise < top)
                if (left > 7) assertTrue("$price $left $o", o.unitPaise >= cost)
                assertTrue("$price $left $o after $last", o.unitPaise <= last)
                last = o.unitPaise.toDouble()
                if (top >= 1000) assertEquals(1, o.count)
            }
            assertTrue(last < Double.MAX_VALUE)
        }
    }

    @Test fun `small items get a bundle`() {
        assertEquals(OfferIdea(2, 900, 4500), suggestOffer(500, 500, 400, 20, 10_000))
        assertEquals(OfferIdea(4, 700, 1750), suggestOffer(200, 200, 160, 20, 10_000))
        assertEquals(2, bundleOf(450)); assertEquals(1, bundleOf(2500)); assertEquals(4, bundleOf(175))
    }

    @Test fun `no offer without a price, or without room above cost while there is time`() {
        assertNull(suggestOffer(0, null, null, 5, 1000))
        assertNull(suggestOffer(2800, 2800, 2790, 20, 1000))
        assertNotNull(suggestOffer(2800, 2800, 2790, 5, 1000))
    }

    // ---- Reorder ----

    @Test fun `next visits follow the days the supplier comes`() {
        assertEquals(today + 7, visitAfter(today, friday))
        assertEquals(today + 3, visitAfter(today, 1))
        assertEquals(today + 7, visitAfter(today, 0))
    }

    @Test fun `buys whole packs to last until the visit after next`() {
        val packs = listOf(Pack(1, 1, PackKind.SARAM, 16_000), Pack(2, 1, PackKind.BOX, 160_000))
        // 10 a day, 50 left, supplier comes Monday (3 days) and the Monday after (10 days). 50 is short by 50.
        val r = reorder(item(listOf(batch(1, 40, null)), sold = 210, packs = packs), raja(visits = 1), today)!!
        assertEquals(PackKind.SARAM, r.order!!.pack!!.kind)
        assertEquals(4L, r.order!!.count) // 60 needed, 4 saram = 64
        val big = reorder(item(listOf(batch(1, 1, null)), sold = 21 * 30, packs = packs), raja(visits = 1), today)!!
        assertEquals(PackKind.BOX, big.order!!.pack!!.kind); assertEquals(2L, big.order!!.count)
    }

    @Test fun `enough stock is not reordered, low stock with unknown speed has a blank quantity`() {
        assertNull(reorder(item(listOf(batch(1, 40, null)), sold = 21), raja(), today))
        val low = reorder(item(listOf(batch(1, 2, null))), raja(), today)!!
        assertNull(low.order); assertNull(low.missedPaise)
    }

    @Test fun `expired stock is not counted as stock`() =
        assertNotNull(reorder(item(listOf(batch(1, 90, -2)), sold = 21), raja(), today))

    @Test fun `an item that was never in the shop is not reordered`() =
        assertNull(reorder(item(emptyList(), countedAgo = null, moves = emptyList()), raja(), today))

    @Test fun `on the day of the visit it must last until the next one`() =
        assertNotNull(reorder(item(listOf(batch(1, 6, null)), sold = 21), raja(visits = friday), today))

    // ---- Slow, best ----

    @Test fun `slow needs forty five days without movement`() {
        fun old(age: Long, lastOut: Long? = null, counted: Long = 3) =
            slow(item(listOf(batch(1, 10, null, age = age)), moves = emptyList(), lastOut = lastOut, countedAgo = counted), today)
        assertNull(old(44)); assertNull(old(5)); assertNull(old(90, lastOut = today - 10))
        assertEquals(Slow(50, 20_000, true), old(50))
        assertEquals(Slow(60, 20_000, false), old(90, lastOut = today - 60, counted = 80))
    }

    @Test fun `best sellers need cost and speed`() {
        // 1 a day, 10 on the shelf: profit 8 x 30 = 240 on 200 tied up = 120 per 100.
        assertEquals(12_000L, earnsPer100(item(listOf(batch(1, 10, null)), sold = 21), today))
        assertNull(earnsPer100(item(listOf(batch(1, 10, null, cost = null)), sold = 21, cost = null), today))
        assertNull(earnsPer100(item(listOf(batch(1, 10, null))), today))
    }

    // ---- Money ----

    private fun entry(id: Long, type: EntryType, amount: Long, daysAgo: Long, due: Long? = null, bill: Long? = null) =
        Line(PartyEntry(id, 5, type, amount, dueDay = due, billId = bill, at = 0), today - daysAgo)

    @Test fun `payments clear the oldest credit first`() {
        val lines = listOf(entry(1, EntryType.CREDIT, 500, 60), entry(2, EntryType.CREDIT, 300, 40), entry(3, EntryType.PAYMENT, 600, 10), entry(4, EntryType.CREDIT, 100, 2))
        assertEquals(listOf(2L to 200L, 4L to 100L), unpaid(lines).map { it.line.entry.id to it.leftPaise })
        assertEquals(Due(200, 40), oldCredit(lines, today))
        assertNull(oldCredit(listOf(entry(1, EntryType.CREDIT, 500, 10)), today))
        assertEquals(Due(500, 10), oldCredit(listOf(entry(1, EntryType.CREDIT, 500, 10, due = today - 1)), today))
    }

    @Test fun `an old notebook balance written later is still the oldest debt`() {
        val lines = listOf(entry(1, EntryType.CREDIT, 100, 60), entry(2, EntryType.OPENING, 5000, 0), entry(3, EntryType.PAYMENT, 100, 0))
        assertEquals(listOf(2L to 4900L, 1L to 100L), unpaid(lines).map { it.line.entry.id to it.leftPaise })
    }

    @Test fun `a bill paid on delivery stays paid, others are due by date`() {
        val lines = listOf(
            entry(1, EntryType.BILL, 1000, 20, due = today + 2, bill = 1),
            entry(2, EntryType.BILL, 700, 5, bill = 2), entry(3, EntryType.PAID, 700, 5, bill = 2),
        )
        assertEquals(Due(1000, 2), billDue(lines, today))
        assertNull(billDue(lines, today - 5))
    }

    // ---- The day ----

    @Test fun `at most three cards, expired first, one of a kind before repeats, dismissed hidden`() {
        val snap = Snapshot(
            today, listOf(
                item(listOf(batch(1, 4, -1)), id = 1), item(listOf(batch(2, 4, -1)), id = 2),
                item(listOf(batch(3, 90, 20)), id = 3, sold = 21), item(listOf(batch(4, 1, null)), id = 4, sold = 21),
            ),
            listOf(raja(true)), emptyList(), emptyMap(), yesterdayOpen = true, noData = false,
        )
        val all = think(snap)
        val cards = topCards(all.actions, emptySet())
        assertEquals(3, cards.size)
        assertEquals(Kind.EXPIRED, cards[0].kind)
        assertEquals(3, cards.map { it.kind }.toSet().size)
        assertFalse(topCards(all.actions, setOf(cards[0].key)).any { it.key == cards[0].key })
    }

    @Test fun `returns and orders of one supplier are one card`() {
        val snap = Snapshot(
            today, listOf(item(listOf(batch(1, 90, 20)), id = 1, sold = 21), item(listOf(batch(2, 80, 20, cost = null)), id = 2, sold = 21, cost = null)),
            listOf(raja(true)), emptyList(), emptyMap(), false, false,
        )
        val card = topCards(think(snap).actions, emptySet()).single()
        assertEquals(2, card.count); assertTrue(card.atLeast); assertEquals(140_000L, card.amountPaise)
    }

    /** Counts how often the moves are gone through. */
    private class Walked(private val list: List<Move>) : List<Move> by list {
        var times = 0
        override fun iterator() = list.iterator().also { times++ }
    }

    @Test fun `thousands of items are each measured once, for today and for a supplier's list`() {
        val moves = mutableListOf<Walked>()
        val items = (1L..5000L).map { n ->
            val i = item(listOf(batch(n, 90, 20)), id = n, sold = 21)
            i.copy(moves = Walked(i.moves).also { moves += it })
        }
        val snap = Snapshot(today, items, listOf(raja(true)), emptyList(), emptyMap(), false, false)
        val thoughts = think(snap)
        assertEquals(5000, thoughts.actions.count { it.kind == Kind.RETURN && it.qtyMilli == 70_000L }); assertEquals(5, thoughts.best.size)
        assertEquals(setOf(1), moves.map { it.times }.toSet())
        val list = salesList(snap, 1, emptyList())
        assertEquals(5000, list.giveBack.size); assertEquals(5000, list.others.size)
        assertEquals(setOf(2), moves.map { it.times }.toSet())
    }

    @Test fun `a shop with nothing gets no advice`() =
        assertEquals(emptyList<Action>(), think(Snapshot(today, emptyList(), emptyList(), emptyList(), emptyMap(), false, true)).actions)

    @Test fun `slow stock is not also reordered`() {
        val i = item(listOf(batch(1, 2, null, age = 60)), moves = emptyList(), countedAgo = 1)
        val kinds = think(Snapshot(today, listOf(i), listOf(raja()), emptyList(), emptyMap(), false, false)).actions.map { it.kind }
        assertEquals(listOf(Kind.SLOW), kinds)
    }

    // ---- Festivals ----

    @Test fun `known dates are exact and guesses never are`() {
        val list = festivalsAhead(today, 14)
        val pongal = list.first { it.festival == Festival.PONGAL }
        assertEquals(java.time.LocalDate.of(2027, 1, 15).toEpochDay(), pongal.from); assertTrue(pongal.exact)
        assertEquals(Festival.CHRISTMAS, list.first().festival)
        for (f in listOf(Festival.KARTHIGAI, Festival.RAMZAN, Festival.BAKRID)) assertFalse(list.first { it.festival == f }.exact)
        assertEquals(list.map { it.from }.sorted(), list.map { it.from })
        val later = festivalsAhead(java.time.LocalDate.of(2028, 1, 1).toEpochDay(), 14)
        val movable = setOf(Festival.DEEPAVALI, Festival.RAMZAN, Festival.BAKRID, Festival.VINAYAGAR, Festival.AYUDHA, Festival.THAI_POOSAM, Festival.PONGAL)
        assertTrue(later.filter { it.festival in movable }.none { it.exact })
        assertEquals(Festival.entries.toSet(), later.map { it.festival }.toSet())
    }
}
