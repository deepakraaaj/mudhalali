package com.kadai.app

import com.kadai.app.feature.scan.PrintedDate
import com.kadai.app.feature.scan.TextBox
import com.kadai.app.feature.scan.readExpiry
import com.kadai.app.feature.scan.rowsOf
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadExpiryTest {
    private val today = LocalDate.of(2026, 12, 25)

    private fun day(text: String, y: Int, m: Int, d: Int) =
        assertEquals(text, PrintedDate(LocalDate.of(y, m, d).toEpochDay(), false), readExpiry(text, today.toEpochDay()))

    private fun month(text: String, y: Int, m: Int) =
        assertEquals(text, PrintedDate(LocalDate.of(y, m, 1).plusMonths(1).minusDays(1).toEpochDay(), true), readExpiry(text, today.toEpochDay()))

    private fun none(text: String) = assertEquals(text, null, readExpiry(text, today.toEpochDay()))

    @Test fun `month and year mean the last day of the month`() {
        month("EXP 12/26", 2026, 12)
        month("EXP 02/28", 2028, 2)
        month("BB 03 2027", 2027, 3)
        month("Exp.Dt: JAN-27", 2027, 1)
        month("EXPIRY DATE : MARCH 2027", 2027, 3)
        month("USE BEFORE SEPT.2027", 2027, 9)
        month("EXP:06-2027", 2027, 6)
        month("EXP. 12.27", 2027, 12)
        month("Best before end: 03/2027", 2027, 3)
        month("EXP 062027", 2027, 6)
        month("EXP JAN'27", 2027, 1)
    }

    @Test fun `full dates are day first`() {
        day("USE BY 05.03.2027", 2027, 3, 5)
        day("EXP 05/03/27", 2027, 3, 5)
        day("EXP DATE 5-3-2027", 2027, 3, 5)
        day("EXP 05 03 2027", 2027, 3, 5)
        day("EXP 05 03 27", 2027, 3, 5)
        day("EXP 2027-03-05", 2027, 3, 5)
        day("EXP 5th March, 2027", 2027, 3, 5)
        day("EXP MAR 05, 2027", 2027, 3, 5)
        day("EXP 050327", 2027, 3, 5)
        day("EXP 05032027", 2027, 3, 5)
        day("B.B.D. 05/03/2027 10:45", 2027, 3, 5)
    }

    @Test fun `label may touch the date`() {
        day("MFG12DEC26EXP11JUN27", 2027, 6, 11)
        month("EXP12/27", 2027, 12)
        month("EXPJAN27", 2027, 1)
    }

    @Test fun `the labelled expiry wins`() {
        day("MFG 12DEC26 EXP 11JUN27", 2027, 6, 11)
        day("EXP 11JUN27 MFG 12DEC26", 2027, 6, 11)
        month("PKD: 10/26\nB.NO: A12\nEXP: 04/27\nMRP Rs. 45.00", 2027, 4)
        month("MFD 10/2026 USE BY 04/2027 28/12/2027", 2027, 4)
        // A dot matrix block: headings on top, values below.
        month("BATCH NO. MFD EXP MRP\nK123 10/26 04/27 45.00", 2027, 4)
        month("MFD\nEXP\n10/26\n04/27", 2027, 4)
    }

    @Test fun `without a label the later of two dates`() {
        month("10/26 04/27", 2027, 4)
        day("11JUN27\n12DEC26", 2027, 6, 11)
        month("MFD 10/26\n04/27", 2027, 4)
    }

    @Test fun `one date without a label counts only when it cannot be the packing date`() {
        month("04/27", 2027, 4)
        day("28/12/26", 2026, 12, 28)
        none("12/26")
        none("10/11/26")
    }

    @Test fun `packing date alone is not an expiry`() {
        none("MFD 10/2026")
        none("PKD. DATE 12/11/26")
        none("PACKED ON 12 NOV 26")
        none("MFD EXP\n10/26")
        none("DATE OF MFG 10/26 BEST BEFORE SEE BOTTOM")
        none("PKD 04/27\n10/26")
    }

    @Test fun `best before some months from packing`() {
        month("BEST BEFORE 6 MONTHS FROM MFD\nMFD 10/2026", 2027, 4)
        month("BEST BEFORE 6 MONTHS FROM PKD. PKD 10/2026", 2027, 4)
        month("BEST BEFORE 6 MONTHS FROM MFD/PKD 10/2026", 2027, 4)
        month("MFD: 10/2026 Best before six months from the date of manufacture", 2027, 4)
        month("PKD OCT 26\nBest before I2 months from packaging", 2027, 10)
        month("PKD OCT 26\nBest before twenty four months from date of packing", 2028, 10)
        day("PKD 20/12/26 USE BY 5 DAYS FROM PACKING", 2026, 12, 25)
        day("PKD 31/08/26 BEST BEFORE 6 MONTHS", 2027, 2, 28)
        month("PACKED 10/26 SHELF LIFE 1 YEAR", 2027, 10)
        month("BEST BEFORE 6 MONTHS FROM MFD\nMFD 10/2026 EXP 03/2027", 2027, 3)
        none("BEST BEFORE 6 MONTHS FROM MFD")
        none("BEST BEFORE 45 DAYS FROM PKD\nPKD 10/2026")
        none("MFD 10/26 CONSUME WITHIN 3 DAYS OF OPENING")
    }

    @Test fun `mixed up letters and digits are repaired inside dates`() {
        month("EXP O3/2O27", 2027, 3)
        day("EXP I5/O3/27", 2027, 3, 15)
        day("EXP 1B.O3.2027", 2027, 3, 18)
        month("EXP 0CT 27", 2027, 10)
        day("EXP O5 N0V 27", 2027, 11, 5)
        month("EXP 5EP-27", 2027, 9)
        day("EXP 2S/O8/2027", 2027, 8, 25)
        none("EXP SO/IB")
        none("SOIL BOIL IS MAY BOIL")
    }

    @Test fun `impossible and absurd dates are refused`() {
        none("EXP 31/02/2027")
        none("EXP 13/2027")
        none("EXP 12/25/2026")
        none("EXP 00/27")
        none("EXP 05/2037")
        none("EXP 11/2024")
        none("EXP 1/1/1999")
        month("EXP 11/2036", 2036, 11)
        month("EXP 01/2025", 2025, 1)
        // The expiry was misread, so the other date must not take its place.
        none("EXP 31/02/27\n04/27")
        // It cannot expire before it was packed.
        none("MFD 10/2026 EXP 04/2026")
    }

    @Test fun `prices, batch, phone and licence numbers are not dates`() {
        none("MRP Rs. 12.27")
        none("MRP ₹10.27 (INCL. OF ALL TAXES)")
        none("BATCH NO 04/27")
        none("B.NO. 04/27")
        none("LOT: 11JUN27")
        none("LIC NO 12/27/4567/TN")
        none("Lic. No. 10012042000123")
        none("CUSTOMER CARE 1800-102-1727")
        none("PH 98400 12 2027")
        none("PIN 600 012")
        none("NET WT 1/2 kg USP Rs 0.27/g")
        none("")
        month("B.NO 05/28 MRP 10.27 EXP 04/27", 2027, 4)
        month("MFG. LIC. NO: 03/27\nMFD BY ABC FOODS\nEXP 04/27", 2027, 4)
    }

    @Test fun `real packs`() {
        month("Best Before\nNov 2027", 2027, 11)
        month("USE BEFORE: 12 MONTHS FROM MFG.\nMFG.DT: 10/26\nMRP: 10/-", 2027, 10)
        month("EXP DT.04/27 M.R.P. 5/-", 2027, 4)
        month("PKD ON: 10/26 EXP ON: 04/27", 2027, 4)
        day("MFG. DATE: 01/12/26 EXPIRY DATE: 30/05/27 BATCH: 12/27", 2027, 5, 30)
        month("USE BY DATE\n04/27", 2027, 4)
        month("MFD.10/26\nEXP.04/27\nMRP.10.00", 2027, 4)
        day("Mfg Date 12 Dec 2026\nExpiry Date 11 Jun 2027\nMRP 60.00", 2027, 6, 11)
        month("USE BEFORE 04/27, FSSAI LIC 10012042000123 NET 500G", 2027, 4)
        day("USE BY DATE: 28.02.27 12:45 A1", 2027, 2, 28)
        month("MFG DT / EXP DT: 10/26 / 04/27", 2027, 4)
        month("BEST BEFORE 9 MONTHS FROM MANUFACTURE\nBATCH NO: 12/27\nMFD: NOV-26", 2027, 8)
        day("EXP 05 MAR 27", 2027, 3, 5)
        none("MFD 12/26 EXP")
        none("EXPORT QUALITY 04/2026")
    }

    @Test fun `rows are put together from pieces of text`() {
        val pieces = listOf(
            TextBox("MFD", 10, 100, 60, 130), TextBox("EXP", 10, 150, 60, 180),
            TextBox("10/26", 200, 104, 300, 134), TextBox("04/27", 200, 146, 300, 178),
        )
        assertEquals("MFD 10/26\nEXP 04/27", rowsOf(pieces))
        assertEquals("", rowsOf(emptyList()))
    }
}
