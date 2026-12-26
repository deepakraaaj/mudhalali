package com.kadai.app.feature.money

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kadai.app.SMALL_PHONE
import com.kadai.app.data.*
import com.kadai.app.domain.DayCount
import com.kadai.app.domain.DayTotals
import com.kadai.app.domain.dayResult
import com.kadai.app.shot
import com.kadai.app.show
import com.kadai.app.ui.Ink
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE", application = android.app.Application::class)
class MoneyShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026, 12, 25).toEpochDay()
    private val dayOf = { at: Long -> at }

    private fun picture(name: String, content: @Composable () -> Unit) { phone.show(content); phone.shot(name) }

    private fun buyer(id: Long, name: String, rupees: Long, age: Long, limit: Long? = null, type: EntryType = EntryType.CREDIT) = customer(
        Party(id, PartyKind.CUSTOMER, name, "9876543210", balancePaise = rupees * 100, limitPaise = limit?.times(100)),
        if (rupees > 0) listOf(PartyEntry(id, id, type, rupees * 100, at = today - age)) else emptyList(), today, dayOf,
    )

    private val people = listOf(
        buyer(1, "ரவி", 3_450, 42), buyer(2, "முத்துலட்சுமி அக்கா (கோவில் தெரு 3-வது வீடு)", 1_28_760, 3, 1_00_000), buyer(3, "Selvam auto", 860, 21),
        buyer(4, "கவிதா டீச்சர்", 1_240, 6), buyer(5, "அருண்", 500, 12, type = EntryType.OPENING), buyer(6, "மாலா", -300, 0), buyer(7, "பாண்டியன்", 0, 0),
    ).sortedWith(worstFirst)
    private val credit = CreditState(people, 1_34_810_00, 3_450_00)

    private fun creditPage(search: String = "", state: CreditState = credit) = @Composable { CreditList(state, search, {}, {}, {}, {}, {}, {}) }
    @Test fun credit() = picture("credit_ta", creditPage())
    @Test @Config(qualifiers = SMALL_PHONE) fun creditEn() = picture("credit_en", creditPage())
    @Test fun creditEmpty() = picture("credit_empty", creditPage(state = CreditState(emptyList(), 0, 0)))
    @Test fun creditNobody() = picture("credit_nobody", creditPage("சுந்தரம்"))

    private fun pad(kind: PartyKind, writing: Writing, details: Boolean, limit: Long? = null) = @Composable {
        Box(Modifier.background(Ink.paper)) { EntryPad("முத்துலட்சுமி அக்கா", kind, 3_450_00, limit, writing, details) {} }
    }
    @Test fun padQuick() = picture("pad_quick", pad(PartyKind.CUSTOMER, Writing.BOTH, false, 3_000_00))
    @Test fun padGoods() = picture("pad_goods", pad(PartyKind.CUSTOMER, Writing.GOODS, true))
    @Test fun padMoney() = picture("pad_money", pad(PartyKind.CUSTOMER, Writing.MONEY, true))
    @Test fun padBill() = picture("pad_bill", pad(PartyKind.SUPPLIER, Writing.GOODS, true))
    @Test fun padExpense() = picture("pad_expense") { Box(Modifier.background(Ink.paper)) { MoneyPad(MoneyType.EXPENSE, "இன்று") {} } }

    private fun partyOf(p: Party, lines: List<PartyEntry>, bills: List<Bill> = emptyList()): PartyState {
        val left = unpaid(lines).associate { it.entry.id to it.leftPaise }
        val book = passbook(lines)
        return PartyState(today, customer(p.copy(balancePaise = book.firstOrNull()?.balancePaise ?: 0), lines, today, dayOf), book, dayOf, emptySet(),
            lines.filter { it.type == EntryType.BILL }.map { e -> OpenBill(e, left[e.id] ?: 0, bills.firstOrNull { it.id == e.billId }) }.reversed())
    }
    private fun e(id: Long, type: EntryType, rupees: Long, ago: Long, mode: PayMode? = null, note: String = "", due: Long? = null, bill: Long? = null) =
        PartyEntry(id, 1, type, rupees * 100, mode, note, due, bill, today - ago)

    private val ravi = partyOf(Party(1, PartyKind.CUSTOMER, "ரவி", "9876543210"), listOf(
        e(1, EntryType.OPENING, 2_000, 42), e(2, EntryType.CREDIT, 640, 30, note = "பொன்னி அரிசி 10 கிலோ"), e(3, EntryType.PAYMENT, 1_000, 21, PayMode.UPI),
        e(4, EntryType.CREDIT, 1_23_456, 12), e(5, EntryType.PAYMENT, 1_22_000, 6, PayMode.CASH), e(6, EntryType.CREDIT, 185, 1, note = "Shampoo"), e(7, EntryType.CREDIT, 90, 0),
    ))
    private val agency = partyOf(
        Party(1, PartyKind.SUPPLIER, "ஸ்ரீ முருகன் ஏஜென்சீஸ் (HUL)", "9876543210", visitDays = 0b0010010, takesReturns = true, returnDaysBefore = 15),
        listOf(e(1, EntryType.BILL, 8_400, 20, due = today - 4, bill = 1), e(2, EntryType.PAID, 5_000, 10, PayMode.CASH), e(3, EntryType.BILL, 12_650, 3, due = today + 2, bill = 2), e(4, EntryType.RETURN, 320, 1, note = "Bread")),
        listOf(Bill(1, 1, "INV-2291", today - 20, 8_400_00, null, 0), Bill(2, 1, "INV-2387", today - 3, 12_650_00, null, 0)),
    )
    private fun book(s: PartyState) = @Composable { PartyBook(s, {}, {}, {}, {}, {}, {}, {}) }
    @Test fun party() = picture("party_ta", book(ravi))
    @Test @Config(qualifiers = SMALL_PHONE) fun partyEn() = picture("party_en", book(ravi))
    @Test fun partyAdvance() = picture("party_advance", book(partyOf(Party(1, PartyKind.CUSTOMER, "மாலா"), listOf(e(1, EntryType.CREDIT, 200, 3), e(2, EntryType.PAYMENT, 500, 0, PayMode.CASH)))))
    @Test fun partyNew() = picture("party_new", book(partyOf(Party(1, PartyKind.CUSTOMER, "புது ஆள்"), emptyList())))
    @Test fun partySupplier() = picture("party_supplier", book(agency))

    private fun seller(id: Long, name: String, rupees: Long, due: Long?, visits: Int = 0) = supplier(
        Party(id, PartyKind.SUPPLIER, name, balancePaise = rupees * 100, visitDays = visits), if (rupees > 0) listOf(PartyEntry(id, id, EntryType.BILL, rupees * 100, dueDay = due, at = today - 9)) else emptyList(), today)
    @Test fun suppliers() = picture("suppliers_ta") {
        SupplierList(SuppliersState(today, listOf(seller(1, "ஸ்ரீ முருகன் ஏஜென்சீஸ் (HUL)", 15_730, today - 4, 1 shl 4), seller(2, "Aavin பால்", 0, null, 127), seller(3, "Britannia", 4_200, today + 2), seller(4, "அரிசி மண்டி", 42_000, today + 12)), 61_930_00), {}, {}, {})
    }

    private fun edit(kind: PartyKind, form: PartyForm) = @Composable { PartyEdit(EditState(Party(kind = kind, name = ""), false, listOf(Party(3, kind, "ரவி"))), form, false, {}, {}, {}, {}, {}) }
    @Test fun editCustomer() = picture("edit_customer", edit(PartyKind.CUSTOMER, PartyForm("ரவி", "98765")))
    @Test fun editSupplier() = picture("edit_supplier", edit(PartyKind.SUPPLIER, PartyForm("Aavin", visitDays = 0b0010001, takesReturns = true, returnDays = 15)))

    private val totals = DayTotals(2_340_00, 1_120_00, 860_00, 500_00, 300_00, 5_000_00, 0, 230_00, 0, 1_000_00, 0)
    private val spent = listOf(MoneyEntry(1, MoneyType.EXPENSE, 180_00, category = "transport", at = 1), MoneyEntry(2, MoneyType.EXPENSE, 50_00, category = "tea", at = 1), MoneyEntry(3, MoneyType.OWNER_TOOK, 1_000_00, at = 1))
    private fun history(range: LongRange) = range.map { d ->
        val n = (d % 7 + 3) * 1_900_00 + d % 3 * 700_00
        DaySales(d, when {
            d > today -> dayResult(DayTotals(), 0, null)
            d == today || d % 9 == 4L -> dayResult(DayTotals(tappedCash = 4_320_00), 0, null)
            d % 11 == 3L -> dayResult(DayTotals(), 0, DayCount(5_000, 100, 0))
            else -> dayResult(DayTotals(), 0, DayCount(0, n, 0))
        })
    }
    private fun day(count: DayCount?, before: DayClose?, month: Boolean = false, t: DayTotals = totals, entries: List<MoneyEntry> = spent, day: Long = today) = MoneyState(
        DayView(today, day, DaySummary(t, before?.countedCash ?: 0, count, dayResult(t, before?.countedCash ?: 0, count)), entries, Profit(412_00, 14, 23), before, false),
        ChartView(month, history(if (month) monthOf(day) else weekOf(day, today))), 1_34_810_00, 61_930_00,
    )
    private fun money(s: MoneyState) = @Composable { MoneyDay(s, {}, {}, {}, {}, {}, {}, {}) }
    private val lastNight = DayClose(today - 1, 0, 8_000_00, 0, 0)
    @Test @Config(qualifiers = "ta-w360dp-h1500dp-xhdpi") fun moneyOpen() = picture("money_open", money(day(null, lastNight)))
    @Test fun moneyPhone() = picture("money_phone", money(day(null, lastNight)))
    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi") fun moneyClosedEn() = picture("money_closed_en", money(day(DayCount(8_000_00, 12_450_00, 6_300_00), lastNight, month = true)))
    @Test @Config(qualifiers = "ta-w360dp-h1500dp-xhdpi") fun moneyMonth() = picture("money_month", money(day(DayCount(8_000_00, 12_450_00, 6_300_00), lastNight, month = true, day = today - 1)))
    @Test fun moneyFirstDay() = picture("money_first", money(day(null, null, t = DayTotals(), entries = emptyList())))
    @Test fun moneyWrong() = picture("money_wrong", money(day(DayCount(8_000_00, 1_00, 0), lastNight)))

    private fun close(step: CloseStep, opening: String = "8000", cash: String = "12450", notes: Map<Int, String> = emptyMap(), byNotes: Boolean = false, upi: String = "6300", take: String = "", ask: Boolean = false, last: DayClose? = lastNight) = @Composable {
        CloseDay(CloseState(today, today, CloseForm(step, opening, cash, notes, byNotes, upi, take), totals, Usual(15_200_00, 7), last, ask, false), {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})
    }
    @Test fun closeOpening() = picture("close_0", close(CloseStep.OPENING, opening = "", cash = "", ask = true, last = DayClose(today - 3, 0, 4_500_00, 0, 0)))
    @Test fun closeCash() = picture("close_1", close(CloseStep.CASH, cash = ""))
    @Test fun closeNotes() = picture("close_notes", close(CloseStep.CASH, notes = mapOf(500 to "18", 200 to "7", 100 to "14", 50 to "9", 1 to "236"), byNotes = true))
    @Test fun closeUpi() = picture("close_2", close(CloseStep.UPI))
    @Test fun closeResult() = picture("close_3", close(CloseStep.RESULT))
    @Test @Config(qualifiers = SMALL_PHONE) fun closeResultEn() = picture("close_3_en", close(CloseStep.RESULT))
    @Test fun closeTake() = picture("close_take", close(CloseStep.RESULT, take = "5000"))
    @Test fun closeWrong() = picture("close_wrong", close(CloseStep.RESULT, cash = "500"))
}
