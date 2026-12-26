package com.kadai.app.feature.brain

import com.kadai.app.data.Batch
import com.kadai.app.data.EntryType
import com.kadai.app.data.MoveType
import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.PartyEntry
import com.kadai.app.data.Product
import com.kadai.app.data.SOON_DAYS
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.Taken
import com.kadai.app.domain.amountFor
import java.time.LocalDate
import kotlin.math.ceil

/*
 * Turns stock and money into advice. Plain functions of plain data. Null always means "not known",
 * and is never shown as zero.
 */

const val WINDOW_DAYS = 30
private const val MIN_SHELF_DAYS = 7
private const val SLOW_DAYS = 45L
private const val OLD_CREDIT_DAYS = 30L
private const val BILL_DAYS = 3L
private const val OLD_COUNT_DAYS = 30L
private const val SPARE_DAYS = 2L
private const val WEEK = 7L

/** [taken] is what really left or joined each batch; a sale can be larger than that. */
data class Move(val day: Long, val type: MoveType, val qtyMilli: Long, val taken: List<Taken>)

data class Item(
    val product: Product,
    /** Only batches with stock. */
    val batches: List<Batch>,
    val packs: List<Pack>,
    /** The last [WINDOW_DAYS] days at least. */
    val moves: List<Move>,
    /** Last day anything was sold or counted down, however long ago. */
    val lastOutDay: Long?,
    val countedDay: Long?,
    val offerOn: Boolean,
) {
    /** Expired stock is still on the shelf but must not be sold, so no forecast counts it. */
    fun sellable(today: Long) = batches.filter { it.expiryDay == null || it.expiryDay >= today }
}

data class Line(val entry: PartyEntry, val day: Long)

data class Snapshot(
    val today: Long, val items: List<Item>, val suppliers: List<Party>, val customers: List<Party>,
    val lines: Map<Long, List<Line>>, val yesterdayOpen: Boolean, val noData: Boolean,
)

// ---- How fast it sells ----

/** Thousandths sold per day on the shelf, or null when there is too little to go on. */
fun sellingSpeed(item: Item, today: Long): Double? {
    val byDay = item.moves.groupBy { it.day }
    val expiry = item.batches.associate { it.id to it.expiryDay }
    val stock = item.batches.associateTo(HashMap()) { it.id to it.qtyMilli }
    fun hasGood(day: Long) = stock.any { (id, left) -> left > 0 && expiry[id].let { it == null || it >= day } }
    var days = 0
    var sold = 0L
    // Walks back from today's stock to know which days there was something fit to sell.
    for (day in today downTo today - WINDOW_DAYS + 1) {
        val moves = byDay[day].orEmpty()
        val soldToday = moves.filter { it.type == MoveType.SOLD || it.type == MoveType.COUNT_DOWN }.sumOf { it.qtyMilli }
        val atNight = hasGood(day)
        // What left goes back first, then what came is taken away, so the order within a day does not matter.
        val (came, went) = moves.partition { it.type == MoveType.IN || it.type == MoveType.COUNT_UP }
        for (t in went.flatMap { it.taken }) stock[t.batchId] = (stock[t.batchId] ?: 0) + t.qtyMilli
        for (t in came.flatMap { it.taken }) stock[t.batchId] = ((stock[t.batchId] ?: 0) - t.qtyMilli).coerceAtLeast(0)
        if (atNight || soldToday > 0 || hasGood(day)) days++
        sold += soldToday
    }
    return if (days < MIN_SHELF_DAYS || sold <= 0) null else sold.toDouble() / days
}

// ---- Expiry ----

enum class Kind { EXPIRED, RETURN, ASK_RETURN, FRONT, OFFER, REORDER, SLOW, COLLECT, PAY, CLOSE, COUNT }

/** [riskMilli] will probably not sell in time. When the speed is unknown it is the whole batch. */
data class ExpiryAdvice(val batch: Batch, val daysLeft: Long, val kind: Kind, val riskMilli: Long, val riskPaise: Long?, val speedKnown: Boolean)

fun expiryAdvice(item: Item, supplierOf: (Long?) -> Party?, today: Long, speed: Double? = sellingSpeed(item, today)): List<ExpiryAdvice> {
    val product = item.product
    var busyDays = 0.0 // days spent selling the batches that expire earlier
    val out = mutableListOf<ExpiryAdvice>()
    for (b in item.batches.filter { it.expiryDay != null }.sortedWith(compareBy({ it.expiryDay }, { it.receivedDay }, { it.id }))) {
        val left = b.expiryDay!! - today
        val cost = b.costPaise ?: product.costPaise
        fun add(kind: Kind, risk: Long) { out += ExpiryAdvice(b, left, kind, risk, cost?.let { amountFor(it, risk) }, speed != null) }
        if (left < 0) { add(Kind.EXPIRED, b.qtyMilli); continue }

        val canSell = speed?.let { (left - busyDays).coerceAtLeast(0.0) * it }
        if (speed != null) busyDays = minOf(busyDays + b.qtyMilli / speed, left.toDouble())
        if (canSell != null && canSell >= b.qtyMilli * 1.3) continue
        val spare = b.qtyMilli - (canSell ?: 0.0)
        val whole = if (product.unit == SellUnit.PIECE) ceil(spare / ONE - 1e-9).toLong() * ONE else spare.toLong()
        val risk = whole.coerceIn(0, b.qtyMilli)

        val supplier = supplierOf(b.supplierId ?: product.supplierId)
        val notice = supplier?.returnDaysBefore?.toLong() ?: 0
        when {
            risk > 0 && supplier?.takesReturns == true && left >= notice && left <= maxOf(SOON_DAYS, notice + 14) -> add(Kind.RETURN, risk)
            risk > 0 && supplier != null && supplier.takesReturns == null && left <= SOON_DAYS + 15 -> add(Kind.ASK_RETURN, risk)
            left > SOON_DAYS || item.offerOn -> Unit
            (if (canSell == null) left > 14 else canSell >= b.qtyMilli * .8) -> add(Kind.FRONT, risk)
            suggestOffer(product.pricePaise, product.mrpPaise, cost, left, risk) == null -> add(Kind.FRONT, risk)
            else -> add(Kind.OFFER, risk)
        }
    }
    return out
}

// ---- Offer price ----

/** "[count] for [totalPaise]". [recoversPaise] is what comes in if everything at risk sells at this price. */
data class OfferIdea(val count: Int, val totalPaise: Long, val recoversPaise: Long) {
    val unitPaise get() = totalPaise / count
}

/** Bundle sizes that divide any whole rupee price without losing a paisa per piece. */
private val bundles = listOf(2, 4, 5, 10)

/** How many go together for a price per piece saved in an offer. */
fun bundleOf(unitPaise: Long): Int = (listOf(1) + bundles).firstOrNull { unitPaise * it % 100 == 0L } ?: 1

/** Null when there is no price, or no whole-rupee price between cost and the normal price. */
fun suggestOffer(pricePaise: Long, mrpPaise: Long?, costPaise: Long?, daysLeft: Long, qtyMilli: Long): OfferIdea? {
    val top = minOf(pricePaise, mrpPaise?.takeIf { it > 0 } ?: pricePaise)
    if (top <= 0) return null
    val percent = when { daysLeft > 14 -> 90; daysLeft > 7 -> 85; daysLeft > 3 -> 75; daysLeft > 0 -> 60; else -> 50 }
    val floor = if (daysLeft > 7) costPaise ?: 0 else 0

    fun priceFor(count: Int): Long? {
        val target = top * count * percent / 100
        val step = if (target >= 10_000) 500L else 100L
        var total = target / step * step
        if (total < floor * count) total = (floor * count + 99) / 100 * 100
        return total.takeIf { it > 0 && it < top * count }
    }
    if (top >= 1000) return priceFor(1)?.let { OfferIdea(1, it, amountFor(it, qtyMilli)) }
    for (count in bundles) {
        val total = priceFor(count) ?: continue
        if (total * 100 >= top * count * percent * 8 / 10) return OfferIdea(count, total, amountFor(total / count, qtyMilli))
    }
    return null
}

// ---- Buying ----

/** The first day after [day] the supplier comes. A week later when nobody has said which days. */
fun visitAfter(day: Long, visitDays: Int): Long =
    if (visitDays == 0) day + WEEK else (day + 1..day + WEEK).first { comesOn(it, visitDays) }

fun comesOn(day: Long, visitDays: Int): Boolean = visitDays shr (LocalDate.ofEpochDay(day).dayOfWeek.value - 1) and 1 == 1

/** [pack] null means single pieces, kilos or litres. */
data class Order(val pack: Pack?, val count: Long) { val milli get() = count * (pack?.holdsMilli ?: ONE) }

/** [order] is null when the selling speed is not known: the owner decides. */
data class Reorder(val item: Item, val usableMilli: Long, val order: Order?, val missedPaise: Long?)

fun reorder(item: Item, supplier: Party?, today: Long, speed: Double? = sellingSpeed(item, today)): Reorder? {
    val product = item.product
    if (item.countedDay == null && item.lastOutDay == null) return null // picked from the ready list, never stocked
    val usable = item.sellable(today).sumOf { it.qtyMilli }
    val visitDays = supplier?.visitDays ?: 0
    val comesToday = visitDays != 0 && comesOn(today, visitDays)
    val next = visitAfter(today, visitDays)
    val mustLast = next + SPARE_DAYS - today
    val shortBy = speed?.let { it * mustLast - usable }
    if (usable > product.lowMilli && (shortBy == null || shortBy <= 0)) return null

    val cover = maxOf(if (comesToday) next else visitAfter(next, visitDays), today + mustLast) - today
    val need = speed?.let { it * cover - usable }?.takeIf { it > 0 }
    return Reorder(
        item, usable, need?.let { wholePacks(it, item.packs) },
        shortBy?.takeIf { it > 0 && product.pricePaise > 0 }?.let { amountFor(product.pricePaise, it.toLong()) },
    )
}

/** The biggest pack that does not leave much more than needed, else the smallest one it comes in. */
private fun wholePacks(needMilli: Double, packs: List<Pack>): Order {
    fun of(pack: Pack?) = Order(pack, ceil(needMilli / (pack?.holdsMilli ?: ONE) - 1e-9).toLong())
    val sizes = packs.filter { it.holdsMilli > 0 }.sortedByDescending { it.holdsMilli }
    return sizes.map { of(it) }.firstOrNull { it.milli <= needMilli * 1.25 } ?: of(sizes.lastOrNull())
}

/** [stuckPaise] is what the stock cost. [sure] is false when the shelf was not counted lately, so sales may just be unwritten. */
data class Slow(val days: Long, val stuckPaise: Long?, val sure: Boolean)

fun slow(item: Item, today: Long): Slow? {
    val batches = item.sellable(today)
    val since = batches.minOfOrNull { it.receivedDay } ?: return null
    val days = today - maxOf(since, item.lastOutDay ?: Long.MIN_VALUE)
    if (days < SLOW_DAYS) return null
    val costs = batches.map { b -> (b.costPaise ?: item.product.costPaise)?.let { amountFor(it, b.qtyMilli) } }
    return Slow(days, if (costs.any { it == null }) null else costs.sumOf { it!! }, item.countedDay != null && item.countedDay >= today - OLD_COUNT_DAYS)
}

/**
 * Profit in paise in 30 days for every ₹100 kept in this item. An estimate. At least a week's sales
 * counts as money tied up, so an item that is nearly finished does not look like a gold mine.
 */
fun earnsPer100(item: Item, today: Long, speed: Double? = sellingSpeed(item, today)): Long? {
    val cost = item.product.costPaise?.takeIf { it > 0 } ?: return null
    if (speed == null || item.product.pricePaise <= 0) return null
    val kept = maxOf(item.sellable(today).sumOf { it.qtyMilli }.toDouble(), speed * WEEK)
    return ((item.product.pricePaise - cost) * speed * 30 / (cost * kept) * 10_000).toLong()
}

// ---- Money ----

data class Unpaid(val line: Line, val leftPaise: Long)

/** What is still unpaid, oldest first. The balance from the old notebook is older than anything written here. A payment for a bill clears that bill; any other clears the oldest. */
fun unpaid(lines: List<Line>): List<Unpaid> {
    val debts = lines.filter { it.entry.type.sign > 0 }.sortedWith(compareBy({ it.entry.type != EntryType.OPENING }, { it.day }, { it.entry.id }))
    val left = debts.map { it.entry.amountPaise }.toLongArray()
    var pool = 0L
    for (p in lines.filter { it.entry.type.sign < 0 }.map { it.entry }) {
        var amount = p.amountPaise
        val i = if (p.billId == null) -1 else debts.indexOfFirst { it.entry.type == EntryType.BILL && it.entry.billId == p.billId }
        if (i >= 0) { val used = minOf(left[i], amount); left[i] -= used; amount -= used }
        pool += amount
    }
    for (i in left.indices) { val used = minOf(left[i], pool); left[i] -= used; pool -= used }
    return debts.indices.filter { left[it] > 0 }.map { Unpaid(debts[it], left[it]) }
}

/** For credit, [days] is how old it is. For a bill, how many days are left, below zero when late. */
data class Due(val paise: Long, val days: Long)

fun oldCredit(lines: List<Line>, today: Long): Due? =
    unpaid(lines).filter { today - it.line.day >= OLD_CREDIT_DAYS || it.line.entry.dueDay.let { due -> due != null && due <= today } }
        .ifEmpty { null }?.let { old -> Due(old.sumOf { it.leftPaise }, today - old.minOf { it.line.day }) }

fun billDue(lines: List<Line>, today: Long): Due? =
    unpaid(lines).filter { it.line.entry.dueDay.let { due -> due != null && due <= today + BILL_DAYS } }
        .ifEmpty { null }?.let { due -> Due(due.sumOf { it.leftPaise }, due.minOf { it.line.entry.dueDay!! } - today) }

// ---- The day's advice ----

/** One thing worth doing. After grouping, [count] things for one [party]. */
data class Action(
    val kind: Kind,
    val key: String,
    val amountPaise: Long? = null,
    /** Some of the things in the group have no known amount. */
    val atLeast: Boolean = false,
    val product: Product? = null,
    val party: Party? = null,
    val batch: Batch? = null,
    val qtyMilli: Long = 0,
    val days: Long? = null,
    val count: Int = 1,
    /** Selling speed known, or for SLOW: counted lately. */
    val sure: Boolean = true,
    val weight: Double = 1.0,
) {
    /** Buying costs and what the shop owes stay behind the owner's PIN. */
    val secret get() = kind !in setOf(Kind.REORDER, Kind.COLLECT)
    val estimate get() = kind in setOf(Kind.RETURN, Kind.ASK_RETURN, Kind.FRONT, Kind.OFFER, Kind.REORDER)
}

data class Best(val product: Product, val per100Paise: Long)
data class Visit(val party: Party, val toBuy: Int, val toReturn: Int)
data class Thoughts(val actions: List<Action>, val best: List<Best>, val visits: List<Visit>)

fun think(s: Snapshot): Thoughts {
    val suppliers = s.suppliers.associateBy { it.id }
    val actions = mutableListOf<Action>()
    val best = mutableListOf<Best>()
    for (item in s.items) {
        val p = item.product
        val speed = sellingSpeed(item, s.today)
        for (a in expiryAdvice(item, suppliers::get, s.today, speed)) actions += Action(
            a.kind, "${a.kind}:${a.batch.id}", a.riskPaise, false, p,
            if (a.kind == Kind.RETURN || a.kind == Kind.ASK_RETURN) suppliers[a.batch.supplierId ?: p.supplierId] else null,
            a.batch, a.riskMilli, a.daysLeft, sure = a.speedKnown, weight = if (a.daysLeft <= 3) 3.0 else if (a.daysLeft <= 7) 2.0 else 1.0,
        )
        val slow = slow(item, s.today)
        if (slow != null) {
            actions += Action(Kind.SLOW, "SLOW:${p.id}", slow.stuckPaise, product = p, days = slow.days, sure = slow.sure, weight = if (slow.sure) .4 else .1)
        } else {
            val supplier = suppliers[p.supplierId]
            reorder(item, supplier, s.today, speed)?.let {
                val comes = supplier != null && comesOn(s.today, supplier.visitDays)
                actions += Action(
                    Kind.REORDER, "REORDER:${p.id}", it.missedPaise, product = p, party = supplier,
                    qtyMilli = it.usableMilli, weight = if (comes) 4.0 else if (it.usableMilli <= 0) 2.0 else 1.0,
                )
            }
        }
        earnsPer100(item, s.today, speed)?.takeIf { it > 0 }?.let { best += Best(p, it) }
        // Items that never sell do not need a fresh count to be trusted, only a look, which SLOW asks for.
        if (slow == null && item.batches.isNotEmpty() && item.countedDay != null && s.today - item.countedDay >= OLD_COUNT_DAYS) {
            actions += Action(Kind.COUNT, "COUNT:${p.id}", product = p, days = s.today - item.countedDay, weight = .5)
        }
    }
    for (c in s.customers) oldCredit(s.lines[c.id].orEmpty(), s.today)?.let {
        actions += Action(Kind.COLLECT, "COLLECT:${c.id}", it.paise, party = c, days = it.days)
    }
    for (c in s.suppliers) billDue(s.lines[c.id].orEmpty(), s.today)?.let {
        actions += Action(Kind.PAY, "PAY:${c.id}", it.paise, party = c, days = it.days, weight = if (it.days <= 0) 3.0 else 2.0)
    }
    if (s.yesterdayOpen) actions += Action(Kind.CLOSE, "CLOSE:${s.today - 1}", weight = 5.0)

    val visits = s.suppliers.filter { comesOn(s.today, it.visitDays) }.map { v ->
        Visit(v, actions.count { it.kind == Kind.REORDER && it.party?.id == v.id }, actions.count { it.kind == Kind.RETURN && it.party?.id == v.id })
    }
    return Thoughts(actions.sortedWith(rank), best.sortedByDescending { it.per100Paise }.take(5), visits)
}

/** Expired goods first because they must not be sold. Then money times urgency; unknown money ranks like ₹100. */
private val rank: Comparator<Action> = compareBy<Action> { it.kind != Kind.EXPIRED }
    .thenByDescending { (it.amountPaise ?: 10_000L).coerceAtLeast(10_000L) * it.weight }.thenBy { it.key }

/** Things done in one go share a key: one supplier's list, one round of counting. */
fun groupKey(a: Action): String = when (a.kind) {
    Kind.RETURN, Kind.REORDER, Kind.ASK_RETURN -> "${a.kind}:of:${a.party?.id ?: 0}"
    Kind.COUNT -> "COUNT"
    else -> a.key
}

/** Groups what is done in one go, drops what the owner waved away, and keeps the best three, mixed if possible. */
fun topCards(actions: List<Action>, dismissed: Set<String>): List<Action> {
    val cards = actions.groupBy(::groupKey).map { (key, group) ->
        val first = group.first()
        val known = group.mapNotNull { it.amountPaise }
        if (group.size == 1) first.copy(key = key) else first.copy(
            key = key, count = group.size, amountPaise = if (known.isEmpty()) null else known.sum(),
            atLeast = known.isNotEmpty() && known.size < group.size, days = group.mapNotNull { it.days }.let { if (first.kind == Kind.COUNT) it.maxOrNull() else it.minOrNull() },
            weight = group.maxOf { it.weight },
        )
    }.filter { it.key !in dismissed }.sortedWith(rank)
    val mixed = cards.distinctBy { it.kind }
    return (mixed + (cards - mixed.toSet())).take(3).sortedWith(rank)
}
