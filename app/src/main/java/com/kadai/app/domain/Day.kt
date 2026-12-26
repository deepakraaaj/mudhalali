package com.kadai.app.domain

/** Everything recorded for one day. Amounts in paise. */
data class DayTotals(
    val tappedCash: Long = 0,
    val tappedUpi: Long = 0,
    /** Goods given on credit today, tapped or typed in the credit book. */
    val creditGiven: Long = 0,
    val creditReceivedCash: Long = 0,
    val creditReceivedUpi: Long = 0,
    val supplierPaidCash: Long = 0,
    val supplierPaidUpi: Long = 0,
    val expenseCash: Long = 0,
    val expenseUpi: Long = 0,
    val ownerTookCash: Long = 0,
    val ownerAddedCash: Long = 0,
)

/** What the owner counted when closing. */
data class DayCount(val openingCash: Long, val countedCash: Long, val upiReceived: Long)

data class DayResult(
    val cashSales: Long,
    val upiSales: Long,
    val creditSales: Long,
    /** False means only tapped sales are known, so the total is "at least". */
    val isClosed: Boolean,
    /** Cash the box should hold from what was recorded. Before closing only. */
    val expectedCash: Long,
) {
    val total get() = cashSales + upiSales + creditSales
    /** A negative figure means something was not written down, or the count is wrong. */
    val looksWrong get() = cashSales < 0 || upiSales < 0
}

fun dayResult(t: DayTotals, openingCash: Long, count: DayCount?): DayResult {
    val otherIn = t.creditReceivedCash + t.ownerAddedCash
    val out = t.supplierPaidCash + t.expenseCash + t.ownerTookCash
    val expected = openingCash + t.tappedCash + otherIn - out
    return if (count == null) {
        DayResult(t.tappedCash, t.tappedUpi, t.creditGiven, false, expected)
    } else {
        DayResult(
            cashSales = count.countedCash - count.openingCash - otherIn + out,
            upiSales = count.upiReceived - t.creditReceivedUpi,
            creditSales = t.creditGiven,
            isClosed = true,
            expectedCash = expected,
        )
    }
}
