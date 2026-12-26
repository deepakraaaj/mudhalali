package com.kadai.app.feature.money

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import com.kadai.app.data.PartyEntry
import com.kadai.app.data.PartyKind
import com.kadai.app.domain.DayTotals
import kotlinx.coroutines.flow.Flow

data class DayRow(val day: Long, @Embedded val totals: DayTotals)

/** What tapped sales earned, from the [known] of all [tapped] sales that have a price and a buying cost. */
data class Profit(val paise: Long, val known: Int, val tapped: Int)

/** Read queries only this feature needs. */
@Dao
interface BookDao {
    /** Every line of the people (or suppliers) whose balance is above zero. */
    @Query(
        """SELECT e.* FROM party_entry e JOIN party p ON p.id = e.partyId
        WHERE p.kind = :kind AND p.archived = 0 AND p.balancePaise > 0 ORDER BY e.at, e.id""",
    )
    fun openEntries(kind: PartyKind): Flow<List<PartyEntry>>

    /** Lines that came from tapping Sold on credit: removing one puts goods back. */
    @Query("SELECT m.partyEntryId FROM stock_move m JOIN party_entry e ON e.id = m.partyEntryId WHERE e.partyId = :partyId")
    fun linesFromSales(partyId: Long): Flow<List<Long>>

    /** The same sums as MoneyDao.watchTotals, for many days at once. [shift] is how far local time is ahead of UTC. */
    @Query(
        """
        SELECT day,
          SUM(CASE WHEN what = 'SOLD CASH' THEN amount ELSE 0 END) AS tappedCash,
          SUM(CASE WHEN what = 'SOLD UPI' THEN amount ELSE 0 END) AS tappedUpi,
          SUM(CASE WHEN what LIKE 'CREDIT %' THEN amount ELSE 0 END) AS creditGiven,
          SUM(CASE WHEN what = 'PAYMENT CASH' THEN amount ELSE 0 END) AS creditReceivedCash,
          SUM(CASE WHEN what = 'PAYMENT UPI' THEN amount ELSE 0 END) AS creditReceivedUpi,
          SUM(CASE WHEN what = 'PAID CASH' THEN amount ELSE 0 END) AS supplierPaidCash,
          SUM(CASE WHEN what = 'PAID UPI' THEN amount ELSE 0 END) AS supplierPaidUpi,
          SUM(CASE WHEN what = 'EXPENSE CASH' THEN amount ELSE 0 END) AS expenseCash,
          SUM(CASE WHEN what = 'EXPENSE UPI' THEN amount ELSE 0 END) AS expenseUpi,
          SUM(CASE WHEN what = 'OWNER_TOOK CASH' THEN amount ELSE 0 END) AS ownerTookCash,
          SUM(CASE WHEN what = 'OWNER_ADDED CASH' THEN amount ELSE 0 END) AS ownerAddedCash
        FROM (
          SELECT (at + :shift) / 86400000 AS day, type || ' ' || payMode AS what, COALESCE(totalPaise, 0) AS amount
            FROM stock_move WHERE type = 'SOLD' AND at >= :from AND at < :to
          UNION ALL SELECT (at + :shift) / 86400000, type || ' ' || COALESCE(mode, ''), amountPaise
            FROM party_entry WHERE at >= :from AND at < :to
          UNION ALL SELECT (at + :shift) / 86400000, type || ' ' || mode, amountPaise
            FROM money_entry WHERE at >= :from AND at < :to
        ) GROUP BY day
        """,
    )
    fun days(from: Long, to: Long, shift: Long): Flow<List<DayRow>>

    /** A sale with no price would look like a loss, so it is left out like one with no cost. */
    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN costPaise IS NOT NULL AND totalPaise > 0 THEN totalPaise - costPaise END), 0) AS paise,
          COALESCE(SUM(costPaise IS NOT NULL AND totalPaise > 0), 0) AS known, COUNT(*) AS tapped
        FROM stock_move WHERE type = 'SOLD' AND at >= :from AND at < :to
        """,
    )
    fun profit(from: Long, to: Long): Flow<Profit>

    /** Whether cash or UPI moved on [day] after it was counted, which makes the closed figures wrong. */
    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM day_close c WHERE c.day = :day AND (
          EXISTS(SELECT 1 FROM stock_move WHERE type = 'SOLD' AND payMode != 'CREDIT' AND at > c.closedAt AND at < :dayEnd)
          OR EXISTS(SELECT 1 FROM party_entry WHERE mode IN ('CASH', 'UPI') AND at > c.closedAt AND at < :dayEnd)
          OR EXISTS(SELECT 1 FROM money_entry WHERE at > c.closedAt AND at < :dayEnd)))
        """,
    )
    fun changedAfterClose(day: Long, dayEnd: Long): Flow<Boolean>
}
