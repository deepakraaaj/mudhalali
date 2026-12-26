package com.kadai.app.feature.money

import androidx.room.withTransaction
import com.kadai.app.data.DayClose
import com.kadai.app.data.EntryType
import com.kadai.app.data.MoneyType
import com.kadai.app.data.Party
import com.kadai.app.data.PartyEntry
import com.kadai.app.data.Shop
import com.kadai.app.domain.DayCount
import com.kadai.app.domain.DayResult
import com.kadai.app.domain.DayTotals
import com.kadai.app.domain.dayResult
import com.kadai.app.domain.rupees
import java.net.URLEncoder
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

// ---- Who owes what, and since when ----

/** Customer credit older than this is overdue, unless the line has its own due day. */
const val LATE_DAYS = 30L
/** Older than this deserves a look. */
const val SLOW_DAYS = 15L

data class Unpaid(val entry: PartyEntry, val leftPaise: Long)

/**
 * What is still unpaid, oldest first. Money paid for one bill clears that bill. All other money clears the
 * oldest line first, and money paid in advance clears later ones. The old notebook's balance is older than any line.
 */
fun unpaid(entries: List<PartyEntry>): List<Unpaid> {
    val (debts, paid) = entries.sortedWith(compareBy({ it.type != EntryType.OPENING }, { it.at }, { it.id })).partition { it.type.sign > 0 }
    val left = LongArray(debts.size) { debts[it].amountPaise }
    var free = 0L
    for (p in paid) {
        val bill = if (p.billId == null) -1 else debts.indexOfFirst { it.billId == p.billId }
        val direct = if (bill < 0) 0 else minOf(left[bill], p.amountPaise)
        if (bill >= 0) left[bill] -= direct
        free += p.amountPaise - direct
    }
    return debts.mapIndexedNotNull { i, debt ->
        val used = minOf(free, left[i])
        free -= used
        if (left[i] > used) Unpaid(debt, left[i] - used) else null
    }
}

enum class Standing { LATE, SLOW, FINE, CLEAR }

/** A customer as the credit list shows them. */
data class Customer(
    val party: Party,
    /** Age of the oldest unpaid part. Null when nothing is owed. */
    val days: Long?,
    /** The oldest part is a balance from the old notebook, so it is older than [days]. */
    val atLeast: Boolean,
    val latePaise: Long,
    /** Rupees times days waited: long and large both count. */
    val weight: Long,
) {
    val overLimit get() = party.limitPaise != null && party.balancePaise > party.limitPaise
    val standing get() = when {
        party.balancePaise <= 0 -> Standing.CLEAR
        overLimit || latePaise > 0 -> Standing.LATE
        (days ?: 0) > SLOW_DAYS -> Standing.SLOW
        else -> Standing.FINE
    }
}

fun customer(party: Party, entries: List<PartyEntry>, today: Long, dayOf: (Long) -> Long): Customer {
    val open = unpaid(entries)
    fun age(u: Unpaid) = (today - dayOf(u.entry.at)).coerceAtLeast(0)
    return Customer(
        party, open.firstOrNull()?.let(::age), open.firstOrNull()?.entry?.type == EntryType.OPENING,
        latePaise = open.filter { u -> u.entry.dueDay?.let { it < today } ?: (age(u) > LATE_DAYS) }.sumOf { it.leftPaise },
        weight = open.sumOf { it.leftPaise * (age(it) + 1) },
    )
}

val worstFirst: Comparator<Customer> = compareBy<Customer> { it.standing }.thenByDescending { it.weight }
    .thenByDescending { it.party.lastEntryAt ?: 0 }.thenBy { it.party.name.lowercase() }

/** A supplier as the pay list shows them. */
data class Supplier(val party: Party, val dueDay: Long?, val latePaise: Long, val visitIn: Int?)

fun supplier(party: Party, entries: List<PartyEntry>, today: Long): Supplier {
    val open = unpaid(entries)
    return Supplier(
        party, open.mapNotNull { it.entry.dueDay }.minOrNull(),
        open.filter { (it.entry.dueDay ?: Long.MAX_VALUE) < today }.sumOf { it.leftPaise }, nextVisitIn(party.visitDays, today),
    )
}

/** Days until the next visit, 0 for today. [visitDays] has Monday in bit 0. */
fun nextVisitIn(visitDays: Int, today: Long): Int? =
    (0..6).firstOrNull { visitDays shr (LocalDate.ofEpochDay(today + it).dayOfWeek.value - 1) and 1 == 1 }

data class BookLine(val entry: PartyEntry, val balancePaise: Long)

/** Lines with the balance after each, newest first. */
fun passbook(entries: List<PartyEntry>): List<BookLine> {
    var balance = 0L
    return entries.sortedWith(compareBy({ it.at }, { it.id })).map { balance += it.type.sign * it.amountPaise; BookLine(it, balance) }.asReversed()
}

/** The letter a person is known by in lists: "மு" for முத்து. A leading Sri says nothing, so it is passed over. */
fun initial(name: String): String {
    val from = name.trim().replace(Regex("^(ஸ்ரீ|sri|shri|sree)\\.?\\s+", RegexOption.IGNORE_CASE), "").dropWhile { !it.isLetterOrDigit() }
    // A Tamil vowel sign belongs to the letter before it.
    val signs = from.drop(1).takeWhile { it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK }
    return from.take(1).uppercase() + signs
}

fun matches(party: Party, search: String): Boolean =
    search.lowercase().split(' ').filter { it.isNotBlank() }.all { it in party.name.lowercase() || it in party.phone }

/** The first version the phone heard that fits a known name, else its best guess. */
fun bestHeard(heard: List<String>, names: List<String>): String =
    heard.firstOrNull { h -> h.isNotBlank() && names.any { it.contains(h.trim(), ignoreCase = true) } } ?: heard.first()

// ---- Phone ----

/** The ten digits of an Indian mobile number, or null when it is not one. */
fun indianMobile(text: String): String? {
    if (text.any { it !in "0123456789+-() " }) return null
    val digits = text.filter { it in '0'..'9' }
    val ten = when {
        digits.length == 10 -> digits
        digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
        digits.length == 12 && digits.startsWith("91") -> digits.drop(2)
        digits.length == 14 && digits.startsWith("0091") -> digits.drop(4)
        else -> return null
    }
    return ten.takeIf { it[0] in '6'..'9' }
}

fun whatsAppLink(tenDigits: String, text: String): String =
    "https://wa.me/91$tenDigits?text=" + URLEncoder.encode(text, "UTF-8").replace("+", "%20")

// ---- Counting and typing ----

/** Notes in use, then 1 for loose coins, typed as rupees. */
val NOTES = listOf(500, 200, 100, 50, 20, 10, 1)

fun countNotes(typed: Map<Int, String>): Long = typed.entries.sumOf { (note, n) -> note * 100L * (n.toLongOrNull() ?: 0) }

/** What is on the key pad so far, as money: "1250." reads "₹1,250.". */
fun typedRupees(text: String): String {
    val whole = (text.substringBefore('.').toLongOrNull() ?: 0) * 100
    return whole.rupees() + if ('.' in text) "." + text.substringAfter('.') else ""
}

// ---- Days ----

/** All money that came in and went out in a day. Goods given on credit bring no money, so they are not here. */
data class Moved(val cashIn: Long, val upiIn: Long, val cashOut: Long, val upiOut: Long)

/** Opening cash + [Moved.cashIn] - [Moved.cashOut] is what the box holds, on open and closed days alike. */
fun moved(t: DayTotals, r: DayResult) = Moved(
    r.cashSales + t.creditReceivedCash + t.ownerAddedCash, r.upiSales + t.creditReceivedUpi,
    t.supplierPaidCash + t.expenseCash + t.ownerTookCash, t.supplierPaidUpi + t.expenseUpi,
)

data class DaySales(val day: Long, val result: DayResult)

fun salesByDay(from: Long, to: Long, rows: List<DayRow>, closes: List<DayClose>): List<DaySales> {
    val totals = rows.associate { it.day to it.totals }
    val closed = closes.associateBy { it.day }
    return (from..to).map { day ->
        val count = closed[day]?.let { DayCount(it.openingCash, it.countedCash, it.upiReceived) }
        DaySales(day, dayResult(totals[day] ?: DayTotals(), count?.openingCash ?: 0, count))
    }
}

/** Average total of [days] closed days. */
data class Usual(val paise: Long, val days: Int)

/** Leaves out open days and days whose count looks wrong: both would pull the average off. */
fun usualSales(days: List<DaySales>, last: Int = 7): Usual? {
    val good = days.filter { it.result.isClosed && !it.result.looksWrong }.sortedBy { it.day }.takeLast(last)
    return if (good.isEmpty()) null else Usual(good.sumOf { it.result.total } / good.size, good.size)
}

/** Until this hour a day can still be closed the night after. */
const val LATE_CLOSE_HOURS = 5

/** A shop that closes after midnight means the day before, until early morning. */
fun dayToClose(today: Long, hour: Int, dayBeforeClosed: Boolean): Long = if (hour < LATE_CLOSE_HOURS && !dayBeforeClosed) today - 1 else today

/** Seven days holding [day], counted back from today so the window does not slide on every tap. */
fun weekOf(day: Long, today: Long): LongRange = (today - (today - day) / 7 * 7).let { it - 6..it }

fun monthOf(day: Long): LongRange = LocalDate.ofEpochDay(day).let {
    it.withDayOfMonth(1).toEpochDay()..it.with(TemporalAdjusters.lastDayOfMonth()).toEpochDay()
}

// ---- On top of Shop ----

/** Today, moving on by itself when midnight passes while a screen is open. */
fun Shop.todayFlow(): Flow<Long> = flow { while (true) { emit(today()); delay(30_000) } }.distinctUntilChanged()

fun Shop.salesBetween(from: Long, to: Long): Flow<List<DaySales>> = combine(
    db.book().days(startOf(from), startOf(to + 1), from * 86_400_000 - startOf(from)), db.money().watchCloses(from, to),
) { rows, closes -> salesByDay(from, to, rows, closes) }

/** When to date something that belongs to [day]: now, or the last moment of a past day. */
fun Shop.momentIn(day: Long): Long = if (day == today()) now() else startOf(day + 1) - 1

/**
 * Closes [day] and returns how to take that back. [takePaise] is taken home after counting, so it is written
 * as taken and does not wait in the box tomorrow. When the day after is already closed and started with the
 * old count, it is given the new one. Closing after midnight counts the cash in the box now, so money written
 * since midnight belongs to [day] too.
 */
suspend fun Shop.finishDay(day: Long, count: DayCount, takePaise: Long): suspend () -> Unit {
    require(takePaise in 0..count.countedCash) { "Cannot take more than the box holds" }
    val old = db.money().watchClose(day).first()
    val next = db.money().watchClose(day + 1).first()?.takeIf { old != null && it.openingCash == old.countedCash }
    val left = count.countedCash - takePaise
    suspend fun put(c: DayClose, opening: Long = c.openingCash) = closeDay(c.day, DayCount(opening, c.countedCash, c.upiReceived), c.closedAt)
    val late = old == null && day == today() - 1 && now() < startOf(today()) + LATE_CLOSE_HOURS * 3_600_000L
    var putBack: suspend () -> Unit = {}
    val taken = db.withTransaction {
        if (late) putBack = pullInto(day)
        val id = if (takePaise > 0) addMoney(MoneyType.OWNER_TOOK, takePaise, at = momentIn(day)) else null
        closeDay(day, count.copy(countedCash = left))
        if (next != null) put(next, left)
        id
    }
    return {
        db.withTransaction {
            taken?.let { deleteMoney(it) }
            putBack()
            if (old != null) put(old) else reopenDay(day)
            if (next != null) put(next)
        }
    }
}
