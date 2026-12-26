package com.kadai.app.feature.bill

import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/** One printed word and where it is on the photo, in pixels. */
data class TextBox(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Why a line has to be asked about. */
enum class Doubt { NO_QTY, NO_AMOUNT, MATH, SCHEME, SMUDGED }

/** "Scheme 10+1": buy [buy], get [free]. An offer, not proof that the free ones came. */
data class Scheme(val buy: Int, val free: Int)

/** One line as printed. Anything that could not be read is null. */
data class ReadLine(
    val name: String,
    val qtyMilli: Long? = null,
    val unit: BillUnit? = null,
    val freeMilli: Long? = null,
    val freeUnit: BillUnit? = null,
    /** Printed "10+1", so the free ones are the same size as the paid ones. */
    val freeSame: Boolean = false,
    val ratePaise: Long? = null,
    val amountPaise: Long? = null,
    val mrpPaise: Long? = null,
    /** Hundredths of a percent: 500 is 5%. */
    val gst: Int? = null,
    /** "1 Case = 24 pcs". */
    val packOf: Int? = null,
    val scheme: Scheme? = null,
    val doubts: Set<Doubt> = emptySet(),
    val page: Int = 0,
    val area: Area? = null,
) { val sure get() = doubts.isEmpty() }

data class ReadBill(
    val supplier: String? = null,
    val billNo: String? = null,
    val day: Long? = null,
    val totalPaise: Long? = null,
    val taxPaise: Long? = null,
    val discountPaise: Long? = null,
    val lines: List<ReadLine> = emptyList(),
) {
    val sumPaise: Long get() = lines.sumOf { it.amountPaise ?: 0 }

    val check: SumCheck get() {
        val total = totalPaise ?: return SumCheck.UNKNOWN
        if (lines.isEmpty() || lines.any { it.amountPaise == null }) return SumCheck.UNKNOWN
        val sum = sumPaise
        val less = discountPaise ?: 0
        val lineTax = lines.sumOf { it.amountPaise!! * (it.gst ?: 0) / 10_000 }
        return when {
            closeTotals(sum, total) || closeTotals(sum - less, total) -> SumCheck.SAME
            taxPaise != null && closeTotals(sum + taxPaise - less, total) -> SumCheck.SAME_WITH_TAX
            lineTax > 0 && closeTotals(sum + lineTax - less, total) -> SumCheck.SAME_WITH_TAX
            else -> SumCheck.DIFFERENT
        }
    }
}

/** Reads a bill of one or more pages. [ownName] is the shop itself, which every bill also prints. */
fun readBill(pages: List<List<TextBox>>, ownName: String = ""): ReadBill {
    val parts = pages.mapIndexed { i, boxes -> PageReader(boxes, i, ownName).read() }
    if (parts.isEmpty()) return ReadBill()
    val lines = parts.flatMap { it.lines }
    val foot = parts.lastOrNull { it.totalPaise != null }
    return ReadBill(
        parts.firstNotNullOfOrNull { it.supplier }, parts.firstNotNullOfOrNull { it.billNo }, parts.firstNotNullOfOrNull { it.day },
        foot?.totalPaise, foot?.taxPaise, foot?.discountPaise, lines,
    )
}

private class Word(val text: String, val x0: Float, val x1: Float, val y: Float, val h: Float, val box: TextBox) {
    val mid get() = (x0 + x1) / 2
    val figure = figure(text)
    val letters = text.count { it.isLetter() }
}

private class Row(val words: List<Word>) {
    val y = words.map { it.y }.average().toFloat()
    val h = words.map { it.h }.average().toFloat()
    val text = words.joinToString(" ") { it.text }
}

private enum class Head { SNO, ITEM, HSN, MRP, QTY, UNIT, FREE, RATE, DISC, TAX, TAXABLE, AMOUNT, NET, NUMBER, OTHER }

private val headWords: Map<String, Head> = mapOf(
    Head.SNO to "sno sl slno srno sr", Head.NUMBER to "no code",
    Head.ITEM to "item items description particulars particular product products goods name commodity",
    Head.HSN to "hsn sac hsnsac hsncode", Head.MRP to "mrp", Head.QTY to "qty quantity qnty pcs case cases cs box nos",
    Head.UNIT to "unit uom per pack packing", Head.FREE to "free sch scheme fr", Head.RATE to "rate price prate ptr urate",
    Head.DISC to "disc discount dis dsc cd", Head.TAX to "gst cgst sgst igst tax vat cess",
    Head.TAXABLE to "taxable", Head.AMOUNT to "amount amt total value", Head.NET to "net gross", Head.OTHER to "batch exp expiry mfg",
).flatMap { (head, words) -> words.split(' ').map { it to head } }.toMap()

private fun headOf(text: String): Head? {
    val w = text.lowercase().filter { it.isLetter() }
    if (w.isEmpty()) return null
    headWords[w]?.let { return it }
    if (w.length < 5) return null
    return headWords.entries.firstOrNull { it.key.length >= 5 && editDistance(it.key, w, 1) <= 1 }?.value
}

/** Which meaning wins when several words share a heading, such as "Disc Amt" or "Sch Qty". */
private val strongest = listOf(
    Head.MRP, Head.TAX, Head.DISC, Head.FREE, Head.HSN, Head.TAXABLE, Head.RATE, Head.OTHER, Head.QTY, Head.AMOUNT, Head.NET, Head.ITEM, Head.UNIT, Head.SNO, Head.NUMBER,
)

private class Column(val heads: List<Head>, val words: List<Word>) {
    val x0 = words.minOf { it.x0 }
    val x1 = words.maxOf { it.x1 }
    val mid = (x0 + x1) / 2
    val kind: Head = strongest.first { it in heads }.let { if (it == Head.NET) Head.AMOUNT else if (it == Head.NUMBER) Head.OTHER else it }
    /** "Pcs" or "Case" used as the heading itself. */
    val unit: BillUnit? = if (kind == Head.QTY) words.firstNotNullOfOrNull { unitWord(it.text) } else null
}

private val footStart = Regex(
    """^\W*(sub\s*-?total|total|grand|net\s*(amt|amount|total|payable|value)|gross|taxable|[csi]gst|gst|output|add\b|less\b|round|r/?off|amount|amt\b|rupees|""" +
        """rs\.?\s+[a-z]|in words|bank|terms|e\s*&|e\.?\s*&?\s*o\.?e|hsn|tax\b|discount|cash disc|bill (amt|amount|total)|invoice (amount|total|value)|no\.? of|items\b|""" +
        """for\b|authori|goods once|thank|signature|carried|brought|page\b|c/f|b/f)""", RegexOption.IGNORE_CASE,
)
private val schemeForm = Regex("""\(?\s*(?:(?:scheme|schm|sch|offer|free)\b[\s:.\-]*)?(\d{1,4})\s*\+\s*(\d{1,3})\s*(?:free)?\s*\)?""", RegexOption.IGNORE_CASE)
private val packForm = Regex(
    """\(?\b(?:1\s*)?(?:case|cs|box|bx|ctn|carton|saram|strip|bundle|bdl|bag|tray|pkt|pack)s?\s*(?:=|of|x|-)\s*(\d{1,4})\s*(?:pcs|pc|nos|no|pkts?|sachets?|units?|btls?)?\b\.?\s*\)?""",
    RegexOption.IGNORE_CASE,
)
private val mrpForm = Regex("""\bm\.?r\.?p\.?\s*[:\-]?\s*(?:rs\.?|₹)?\s*(\d+(?:\.\d{1,2})?)(?:/-)?""", RegexOption.IGNORE_CASE)
private val strongTotal = Regex("""((net|grand|invoice|inv|bill)\.?\s*(amount|amt|total|value|payable|amt\s*payable))|(amount|amt)\s*payable|total\s*(amount|amt|payable)|\bpayable\b|\bnet\b""", RegexOption.IGNORE_CASE)
private val weakTotal = Regex("""(?<!sub )(?<!sub-)(?<!sub)\btotal\b""", RegexOption.IGNORE_CASE)
private val notTotal = Regex("""balance|outstanding|previous|\bold\b|in words|total\s*(qty|items|gst|tax|disc)|taxable""", RegexOption.IGNORE_CASE)
private val billNoForm = Regex("""\b(?:invoice|inv|bill|voucher)\b\s*\.?\s*(?:no|num|number|#)?\s*[.:#\-]*\s*([A-Z0-9][A-Z0-9/\-]*)""", RegexOption.IGNORE_CASE)
private val dateForm = Regex("""\b(\d{1,2})(?:\s?[-/.]\s?(\d{1,2})\s?[-/.]\s?|[\s\-/.,]{1,3}([A-Za-z]{3,9})[\s\-/.,]{1,3})(\d{4}|\d{2})\b""")
private val notSupplier = Regex(
    """invoice|\bbill\b|gst|estimate|original|duplicate|triplicate|quotation|delivery|challan|phone|\bph\b|cell|mobile|mob\b|email|@|www|fssai|\bpan\b|state|\bdate\b|\bcopy\b|\bpage\b|\bcash\b|\bcredit\b|customer care|\bno\b""",
    RegexOption.IGNORE_CASE,
)
private val buyerStart = Regex("""^\W*(to\b|bill(ed)?\s*to|ship|buyer|customer|party|m/s|consignee|sold to)""", RegexOption.IGNORE_CASE)
private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

private class Draw(val qty: Figure?, val rate: Figure?, val amount: Figure?, val proven: Boolean)

private class PageReader(boxes: List<TextBox>, private val page: Int, private val ownName: String) {
    private val rows: List<Row> = rowsOf(boxes)
    private val h: Float = rows.flatMap { it.words }.map { it.h }.sorted().let { if (it.isEmpty()) 1f else it[it.size / 2] }

    fun read(): ReadBill {
        if (rows.isEmpty()) return ReadBill()
        val table = findTable()
        val first = table?.second ?: 0
        val columns = table?.first ?: emptyList()
        val (lines, firstLineRow, footRow) = items(columns, first)
        val headEnd = if (table != null) first else firstLineRow ?: rows.size
        val top = rows.take(headEnd)
        val foot = rows.drop(footRow)
        val sum = lines.sumOf { it.amountPaise ?: 0 }
        val tax = taxes(foot)
        val less = foot.filterNot { gstWord.containsMatchIn(it.text) }.firstNotNullOfOrNull { labelled(it, Regex("""\b(less|discount|disc)\b""", RegexOption.IGNORE_CASE)) }
        return ReadBill(supplier(top), billNo(top), date(top) ?: date(foot), total(foot, sum, tax, less), tax, less, lines)
    }

    // ---- Heading and columns ----

    /** The columns and the first row under them. */
    private fun findTable(): Pair<List<Column>, Int>? {
        val best = rows.withIndex().filter { (_, r) -> r.words.count { it.figure != null } <= 1 }.map { (i, r) -> i to r.words.mapNotNull { headOf(it.text) }.toSet() }
            .filter { (_, heads) ->
                val money = heads.count { it in setOf(Head.QTY, Head.RATE, Head.AMOUNT, Head.MRP) }
                (Head.ITEM in heads && money >= 1 || money >= 2 && Head.QTY in heads) && heads.size >= 2
            }.maxByOrNull { (_, heads) -> heads.size } ?: return null
        var from = best.first
        var to = best.first
        fun isHeading(i: Int) = rows.getOrNull(i)?.let { r -> abs(r.y - rows[best.first].y) < 2.2f * h && r.words.all { it.figure == null && (headOf(it.text) != null || it.letters == 0) } } == true
        if (isHeading(from - 1)) from--
        if (isHeading(to + 1)) to++
        return columns(rows.subList(from, to + 1)) to to + 1
    }

    private fun columns(heading: List<Row>): List<Column> {
        val groups = mutableListOf<MutableList<Pair<Word, Head>>>()
        for (row in heading) for (word in row.words) {
            val head = headOf(word.text) ?: continue
            // A second heading row sits under the word it completes: "Net" over "Amount".
            val above = groups.firstOrNull { g -> g.all { it.first.y != word.y } && g.any { it.first !in row.words && min(it.first.x1, word.x1) - max(it.first.x0, word.x0) > 0 } }
            val before = groups.lastOrNull()?.takeIf { g ->
                val last = g.last()
                last.first in row.words && word.x0 - last.first.x1 < .7f * h && joins(last.second, head)
            }
            (above ?: before)?.add(word to head) ?: groups.add(mutableListOf(word to head))
        }
        var made = groups.map { g -> Column(g.map { it.second }, g.map { it.first }) }
        if (made.none { it.kind == Head.AMOUNT || it.kind == Head.TAXABLE }) {
            // "Disc Amount" printed tightly was two columns after all.
            made = made.flatMap { c -> if (c.heads.size > 1 && c.heads.last() == Head.AMOUNT) listOf(Column(c.heads.dropLast(1), c.words.dropLast(1)), Column(listOf(Head.AMOUNT), c.words.takeLast(1))) else listOf(c) }
        }
        return made.sortedBy { it.mid }
    }

    private fun joins(a: Head, b: Head): Boolean = when (a) {
        Head.TAX, Head.DISC, Head.TAXABLE -> b in setOf(Head.AMOUNT, Head.RATE)
        Head.NET -> b in setOf(Head.AMOUNT, Head.RATE)
        Head.AMOUNT -> b == Head.AMOUNT
        Head.FREE -> b == Head.QTY || b == Head.DISC
        Head.HSN -> b == Head.HSN || b == Head.NUMBER
        Head.SNO, Head.OTHER -> b == Head.NUMBER
        Head.ITEM -> b == Head.ITEM || b == Head.NUMBER
        Head.UNIT -> b == Head.RATE
        else -> false
    }

    // ---- Lines ----

    private class Item(val words: MutableList<Word>, val name: MutableList<String>, val cells: List<Pair<Word, Column?>>) { var lastY = 0f }

    private fun items(columns: List<Column>, from: Int): Triple<List<ReadLine>, Int?, Int> {
        val items = mutableListOf<Item>()
        var waiting: Row? = null
        var firstRow: Int? = null
        var foot = rows.size
        val serials = serialRows(from)
        for (i in from until rows.size) {
            val row = rows[i]
            val last = items.lastOrNull()
            val tableOfTax = row.words.mapNotNull { headOf(it.text) }.let { heads -> heads.count { it == Head.TAX || it == Head.TAXABLE } >= 2 && Head.ITEM !in heads }
            if ((items.isNotEmpty() || columns.isNotEmpty()) && (footStart.containsMatchIn(row.text) || tableOfTax)) {
                if (items.isNotEmpty()) { foot = i; break } else continue
            }
            if (isDetail(row)) {
                if (last != null) { last.name += row.text; last.words += row.words; last.lastY = row.y }
                continue
            }
            val (nameWords, cells) = split(row, columns, i in serials)
            val letters = nameWords.sumOf { it.letters }
            val figures = cells.count { it.first.figure != null }
            when {
                letters >= 2 && figures >= 1 && (columns.isNotEmpty() || looksLikeLine(cells)) -> {
                    val item = Item(row.words.toMutableList(), nameWords.map { it.text }.toMutableList(), cells)
                    waiting?.takeIf { items.isEmpty() && columns.isNotEmpty() && row.y - it.y < 2.4f * h }?.let { w -> item.name.addAll(0, w.words.map { it.text }); item.words += w.words }
                    waiting = null
                    item.lastY = row.y
                    items += item
                    if (firstRow == null) firstRow = i
                }
                letters < 2 && figures >= 2 && waiting != null && (columns.isNotEmpty() || looksLikeLine(cells)) -> {
                    val name = waiting!!
                    items += Item((name.words + row.words).toMutableList(), name.words.map { it.text }.toMutableList(), cells).also { it.lastY = row.y }
                    waiting = null
                    if (firstRow == null) firstRow = i
                }
                letters >= 2 && figures == 0 -> {
                    val next = rows.getOrNull(i + 1)
                    val nextIsBare = next != null && !footStart.containsMatchIn(next.text) && split(next, columns, false).let { (n, c) -> n.sumOf { it.letters } < 2 && c.size >= 2 }
                    if (last != null && !nextIsBare && row.y - last.lastY < 2.4f * h && row.words.first().x0 < last.words.maxOf { it.x1 } * .6f) {
                        last.name += nameWords.map { it.text }; last.words += row.words; last.lastY = row.y
                    } else waiting = row
                }
            }
        }
        var lines = items.mapNotNull { line(it, columns, false) }
        // Amounts with GST inside but no rate printed: believable when most lines show it, not when one does,
        // because a single misread digit can look exactly like 12% tax.
        val full = lines.filter { it.qtyMilli != null && it.ratePaise != null && it.amountPaise != null }
        if (full.count { Doubt.MATH in it.doubts } * 2 > full.size) {
            val taxed = items.mapNotNull { line(it, columns, true) }
            if (full.size > 1 && taxed.count { Doubt.MATH in it.doubts } * 2 < full.size) lines = taxed
        }
        return Triple(lines, firstRow, foot)
    }

    private fun isDetail(row: Row): Boolean {
        val rest = row.text.replace(packForm, " ").replace(schemeForm, " ")
        return rest != row.text && rest.count { it.isDigit() } == 0 && rest.count { it.isLetter() } <= 8
    }

    /** Rows starting 1, 2, 3...: that number is a serial, not part of the name. */
    private fun serialRows(from: Int): Set<Int> {
        val starts = (from until rows.size).mapNotNull { i -> rows[i].words.first().figure?.takeIf { it.whole && it.unit == null && it.plus == null && it.value < 200 }?.let { i to it.value.toInt() } }
        return starts.filterIndexed { k, (_, v) -> starts.getOrNull(k + 1)?.second == v + 1 || starts.getOrNull(k - 1)?.second == v - 1 }.map { it.first }.toSet()
    }

    /** The words of the name, and what is left with the column each belongs to. */
    private fun split(row: Row, columns: List<Column>, serial: Boolean): Pair<List<Word>, List<Pair<Word, Column?>>> {
        var words = row.words
        val item = columns.firstOrNull { it.kind == Head.ITEM }
        while (words.size > 1) {
            val w = words.first()
            val gap = words[1].x0 - w.x1
            val leftColumn = columns.any { c -> item != null && c.mid < item.x0 && distance(w, c) < 1.5f * h }
            val drop = w.figure != null && (serial && words === row.words || leftColumn && gap > .7f * h) || w.letters == 0 && w.figure == null
            if (!drop) break
            words = words.drop(1)
        }
        val limit = columns.firstOrNull { item != null && it.mid > item.mid }?.x0
        val name = mutableListOf<Word>()
        for ((k, w) in words.withIndex()) {
            val gap = if (name.isEmpty()) 0f else w.x0 - name.last().x1
            val inName = when {
                w.figure == null && unitWord(w.text) == null -> limit == null || w.mid < limit
                limit != null -> w.mid < limit && gap < 1.3f * h
                // No heading: a size stays with the name, and so does a number with more name after it.
                w.figure == null || w.figure.measure -> gap < .8f * h
                else -> gap < .8f * h && (words.getOrNull(k + 1)?.let { it.figure == null && unitWord(it.text) == null && it.letters > 1 } == true || w.figure.unit == BillUnit.KG || w.figure.unit == BillUnit.LITRE)
            }
            if (!inName) break
            name += w
        }
        val rest = words.drop(name.size).filter { it.figure != null || unitWord(it.text) != null }
        val right = columns.filter { item == null || it.mid > item.mid }
        return name to if (right.isEmpty()) rest.map { it to null } else align(rest, right)
    }

    private fun distance(w: Word, c: Column): Float {
        val overlap = min(w.x1, c.x1) - max(w.x0, c.x0)
        val near = if (overlap >= .5f * min(w.x1 - w.x0, c.x1 - c.x0)) 0f else min(abs(w.mid - c.mid), min(abs(w.x1 - c.x1), abs(w.x0 - c.x0)))
        return near + .1f * abs(w.mid - c.mid)
    }

    /** Best left-to-right fit of the row's words into the columns, one word a column. */
    private fun align(words: List<Word>, columns: List<Column>): List<Pair<Word, Column?>> {
        val skip = 7f * h
        fun cost(w: Word, c: Column): Float {
            val f = w.figure
            val wrong = when {
                f == null -> c.kind != Head.UNIT && c.kind != Head.QTY
                f.percent -> c.kind != Head.TAX && c.kind != Head.DISC
                f.unit != null || f.plus != null -> c.kind !in setOf(Head.QTY, Head.FREE, Head.UNIT)
                else -> c.kind == Head.UNIT
            }
            return distance(w, c) + if (wrong) 4 * h else 0f
        }
        val n = words.size
        val m = columns.size
        val best = Array(n + 1) { FloatArray(m + 1) }
        for (i in 1..n) best[i][0] = i * skip
        for (i in 1..n) for (j in 1..m) {
            best[i][j] = minOf(best[i - 1][j] + skip, best[i][j - 1], best[i - 1][j - 1] + cost(words[i - 1], columns[j - 1]))
        }
        val out = ArrayDeque<Pair<Word, Column?>>()
        var i = n
        var j = m
        while (i > 0) when {
            j > 0 && best[i][j] == best[i][j - 1] -> j--
            j > 0 && best[i][j] == best[i - 1][j - 1] + cost(words[i - 1], columns[j - 1]) -> { out.addFirst(words[i - 1] to columns[j - 1]); i--; j-- }
            else -> { out.addFirst(words[i - 1] to null); i-- }
        }
        return out
    }

    /** Without a heading only arithmetic, or three figures ending in money, tells goods from an address. */
    private fun looksLikeLine(cells: List<Pair<Word, Column?>>): Boolean {
        val f = cells.mapNotNull { it.first.figure }
        return prove(f) != null || f.size >= 3 && !f.last().whole && f.count { !it.whole } >= 2
    }

    private fun line(item: Item, columns: List<Column>, anyTax: Boolean): ReadLine? {
        var name = item.name.joinToString(" ")
        val pack = packForm.find(name)?.also { name = name.replace(it.value, " ") }?.groupValues?.get(1)?.toIntOrNull()
        val scheme = schemeForm.find(name)?.also { name = name.replace(it.value, " ") }?.let { Scheme(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }?.takeIf { it.buy > 0 && it.free > 0 }
        val nameMrp = mrpForm.find(name)?.also { name = name.replace(it.value, " ") }?.groupValues?.get(1)?.toDoubleOrNull()
        name = name.replace(Regex("""[|_*~`]+"""), " ").replace(Regex("""\s+"""), " ").trim(' ', '-', ',', '.', ':', ';', '(')
        if (name.count { it.isLetter() } < 2) return null

        val cells = item.cells
        fun of(kind: Head) = cells.filter { it.second?.kind == kind }
        fun figures(kind: Head) = of(kind).mapNotNull { it.first.figure }
        val discount = figures(Head.DISC).firstOrNull()?.value
        // CGST and SGST columns print half each.
        val taxes = figures(Head.TAX).filter { it.percent || it.value in gstRates || it.value * 2 in gstRates }.map { it.value }
        val gst = (if (taxes.size >= 2 && taxes[0] == taxes[1] && taxes[0] * 2 in gstRates) taxes[0] * 2 else taxes.firstOrNull { it in gstRates })?.takeIf { it > 0 }

        var draw: Draw
        if (columns.isEmpty()) {
            val f = cells.mapNotNull { it.first.figure }
            draw = prove(f) ?: Draw(null, null, f.lastOrNull { !it.whole }, false)
        } else {
            val amounts = figures(Head.AMOUNT)
            val taxable = figures(Head.TAXABLE).firstOrNull()
            val rate = figures(Head.RATE).lastOrNull()
            val amount = amounts.lastOrNull() ?: taxable
            val qtys = of(Head.QTY).filter { it.first.figure != null }.filter { it.first.figure!!.value > 0 }
            fun proves(q: Figure) = rate != null && ((amounts + listOfNotNull(taxable)).any { addsUp(q.value, rate.value, it.value, discount, gst, anyTax) })
            val qty = (qtys.firstOrNull { proves(it.first.figure!!) } ?: qtys.firstOrNull())?.let { (w, c) ->
                val f = w.figure!!
                if (f.unit == null && c?.unit != null) Figure(f.value, c.unit, plus = f.plus, repaired = f.repaired, whole = f.whole) else f
            }
            val proven = qty != null && qtys.size == 1 && proves(qty) || qty != null && qtys.size > 1 && proves(qty) && qtys.count { it.first.figure!!.value > 0 } == 1
            draw = Draw(qty, rate, amount, proven)
            // The columns were misjudged, but the figures still prove each other in exactly one way.
            if (!proven && qtys.size <= 1) prove(cells.filter { it.second?.kind != Head.HSN }.mapNotNull { it.first.figure })?.let { p -> if (amount == null || p.amount?.value == amount.value) draw = p }
        }
        val unitCell = cells.firstOrNull { it.first.figure == null && unitWord(it.first.text) != null }?.let { unitWord(it.first.text) }
        val free = figures(Head.FREE).firstOrNull { !it.percent }
        val doubts = buildSet {
            if (draw.qty == null) add(Doubt.NO_QTY)
            if (draw.amount == null && draw.rate == null) add(Doubt.NO_AMOUNT)
            if (draw.qty != null && draw.rate != null && draw.amount != null && !draw.proven) add(Doubt.MATH)
            if (!draw.proven && listOfNotNull(draw.qty, draw.rate, draw.amount).any { it.repaired }) add(Doubt.SMUDGED)
            if (!draw.proven && isEmpty() && (draw.rate == null || draw.amount == null)) add(Doubt.SMUDGED)
            if (scheme != null && free == null && draw.qty?.plus == null) add(Doubt.SCHEME)
        }
        val boxes = item.words.map { it.box }
        return ReadLine(
            name, draw.qty?.value?.milli(), draw.qty?.unit ?: unitCell,
            (draw.qty?.plus ?: free?.let { it.plus ?: it.value })?.takeIf { it > 0 }?.milli(), free?.unit, draw.qty?.plus != null, draw.rate?.value?.paise(), draw.amount?.value?.paise(),
            (figures(Head.MRP).firstOrNull()?.value ?: nameMrp)?.takeIf { it > 0 }?.paise(), gst?.let { (it * 100).toInt() },
            pack?.takeIf { it > 1 }, scheme, doubts, page, Area(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom }),
        )
    }

    /** The one way in which quantity x rate gives the amount among [f], or null when there is none or several. */
    private fun prove(f: List<Figure>): Draw? {
        fun search(fits: (Figure, Figure, Figure) -> Boolean): Draw? {
            for (k in f.indices.reversed()) {
                if (f[k].percent || f[k].unit != null || k < 2) continue
                val found = buildList {
                    for (q in 0 until k) for (r in 0 until k) if (q != r && !f[r].percent && !f[q].percent && f[r].unit == null && f[r].plus == null) {
                        val qty = f[q]
                        if ((qty.whole || qty.unit != null) && qty.value in .01..9999.0 && f[r].value > 0 && fits(qty, f[r], f[k])) add(q to r)
                    }
                }
                if (found.isEmpty()) continue
                val forward = found.filter { (q, r) -> q < r }.ifEmpty { found }
                if (forward.map { (q, r) -> f[q].value to f[r].value }.toSet().size > 1) return null
                val (q, r) = forward.first()
                return Draw(f[q], f[r], f[k], true)
            }
            return null
        }
        return search { q, r, a -> addsUp(q.value, r.value, a.value) }
    }

    // ---- Top and bottom ----

    private fun supplier(top: List<Row>): String? {
        val own = ownName.lowercase().filter { it.isLetter() }
        val buyer = top.indexOfFirst { buyerStart.containsMatchIn(it.text) }.let { if (it < 0) top.size else it }
        val open = top.take(buyer).mapNotNull { row ->
            // The left and right halves of the top are often separate things on one line.
            val part = row.words.fold(mutableListOf(mutableListOf<Word>())) { g, w -> if (g.last().isEmpty() || w.x0 - g.last().last().x1 < 2.5f * w.h) g.last() += w else g += mutableListOf(w); g }
                .firstOrNull { p -> val t = p.joinToString(" ") { it.text }; p.sumOf { it.letters } >= 4 && !notSupplier.containsMatchIn(t) && p.none { (it.figure?.value ?: 0.0) >= 1000 } }
            part?.let { p -> p.joinToString(" ") { it.text }.trim(' ', ',', '.', '|', '-', ':') to p.map { it.h }.average() }
        }.filter { (t, _) -> own.length < 4 || t.lowercase().filter { it.isLetter() } != own }
        val tallest = open.maxOfOrNull { it.second } ?: return null
        return open.first { it.second >= tallest * .88 }.first
    }

    private fun billNo(top: List<Row>): String? = top.firstNotNullOfOrNull { row ->
        billNoForm.findAll(row.text).map { it.groupValues[1].trim('-', '/') }.firstOrNull { v -> v.any { it.isDigit() } && !dateForm.matches(v) }
    }

    private fun date(part: List<Row>): Long? {
        val dates = part.filterNot { Regex("""\bdue\b|expiry|\bdl\b""", RegexOption.IGNORE_CASE).containsMatchIn(it.text) }.flatMap { row -> dateForm.findAll(row.text).mapNotNull { m -> day(m)?.let { row to it } } }
        return (dates.firstOrNull { (r, _) -> Regex("""date|\bdt\b|dated""", RegexOption.IGNORE_CASE).containsMatchIn(r.text) } ?: dates.firstOrNull())?.second
    }

    private fun day(m: MatchResult): Long? {
        val (d, number, word, y) = m.destructured
        val month = number.toIntOrNull() ?: (months.indexOf(word.lowercase().take(3)) + 1)
        return try { LocalDate.of(y.toInt().let { if (it < 100) 2000 + it else it }, month, d.toInt()).toEpochDay() } catch (_: DateTimeException) { null }
    }

    /** The last figure after [label] on the row, before other words start. */
    private fun labelled(row: Row, label: Regex): Long? {
        val m = label.find(row.text) ?: return null
        var at = 0
        var found: Figure? = null
        for (w in row.words) {
            val start = at
            at += w.text.length + 1
            if (start < m.range.last) continue
            val f = w.figure
            if (f != null && !f.percent && f.unit == null && f.plus == null) found = f
            else if (found != null && w.letters > 2) break
        }
        return found?.value?.paise()?.takeIf { it > 0 }
    }

    private val gstWord = Regex("""\b[csi]gst\b""", RegexOption.IGNORE_CASE)

    private fun taxes(foot: List<Row>): Long? {
        val heading = { r: Row -> r.words.mapNotNull { headOf(it.text) }.size >= 4 && r.words.none { it.figure != null } }
        val each = foot.filterNot(heading).flatMap { row ->
            gstWord.findAll(row.text).mapNotNull { m -> labelled(row, Regex("(?<=^.{${m.range.first}})" + Regex.escape(m.value)))?.let { m.value.lowercase() to it } }.toList()
        }.distinctBy { it.first }
        if (each.isNotEmpty()) return each.sumOf { it.second }
        return foot.firstNotNullOfOrNull { labelled(it, Regex("""^\W*(add\s*:?\s*)?(total\s*)?(gst|tax)\b""", RegexOption.IGNORE_CASE)) }
    }

    private fun total(foot: List<Row>, sum: Long, tax: Long?, less: Long?): Long? {
        fun fits(v: Long) = sum > 0 && (closeTotals(sum, v) || closeTotals(sum + (tax ?: 0) - (less ?: 0), v))
        val usable = foot.withIndex().filterNot { notTotal.containsMatchIn(it.value.text) }
        fun values(label: Regex) = usable.mapNotNull { (i, row) ->
            labelled(row, label) ?: if (!label.containsMatchIn(row.text)) null else foot.getOrNull(i + 1)?.takeIf { it.words.sumOf { w -> w.letters } <= 2 && it.words.size <= 2 }?.words?.lastOrNull()?.figure?.value?.paise()
        }
        val strong = values(strongTotal)
        if (strong.isNotEmpty()) return strong.lastOrNull(::fits) ?: strong.last()
        val weak = values(weakTotal)
        return weak.lastOrNull(::fits) ?: weak.maxOrNull()
    }
}

private fun Double.paise() = (this * 100).roundToLong()
private fun Double.milli() = (this * 1000).roundToLong()

// ---- Rows ----

/** Straightens the photo and puts words that stand on one line together, top to bottom. */
private fun rowsOf(boxes: List<TextBox>): List<Row> {
    val clean = boxes.flatMap(::cutBars).filter { it.text.any { c -> c.isLetterOrDigit() || c == '+' || c == '=' } && it.right > it.left && it.bottom > it.top }
    if (clean.isEmpty()) return emptyList()
    val angle = tilt(clean)
    val c = cos(angle)
    val s = sin(angle)
    val words = clean.map { b ->
        val x = (b.left + b.right) / 2.0
        val y = (b.top + b.bottom) / 2.0
        val w = (b.right - b.left).toDouble()
        val t = (b.bottom - b.top).toDouble()
        // A tilted word's upright box is taller than the word: undo that.
        val height = ((t * c - w * abs(s)) / (c * c - s * s)).coerceIn(t * .3, t)
        val width = (w * c - t * abs(s)).coerceAtLeast(w * .5) / (c * c - s * s)
        val cx = x * c + y * s
        Word(b.text.trim(), (cx - width / 2).toFloat(), (cx + width / 2).toFloat(), (y * c - x * s).toFloat(), height.toFloat(), b)
    }
    val open = mutableListOf<MutableList<Word>>()
    // Each word joins the line whose latest word is level with it, so a slightly curled page still works.
    for (w in words.sortedBy { it.x0 }) {
        val line = open.filter { r -> abs(r.last().y - w.y) < .5f * min(r.last().h, w.h).coerceAtLeast(.6f * max(r.last().h, w.h)) && r.last().x1 <= w.x0 + .4f * w.h }.minByOrNull { abs(it.last().y - w.y) }
        if (line != null) line += w else open += mutableListOf(w)
    }
    return open.map { Row(glue(it)) }.sortedBy { it.y }
}

/** "10|45.00" is two cells with the ruled line between them. */
private fun cutBars(b: TextBox): List<TextBox> {
    if ('|' !in b.text) return listOf(b)
    val each = (b.right - b.left).toFloat() / b.text.length
    return Regex("[^|]+").findAll(b.text).map { TextBox(it.value, (b.left + it.range.first * each).toInt(), b.top, (b.left + (it.range.last + 1) * each).toInt(), b.bottom) }.toList()
}

/** Joins "100" "G", "2" "BOX" and "10" "+" "1" when they are printed as one. */
private fun glue(words: List<Word>): List<Word> {
    val out = mutableListOf<Word>()
    for (w in words) {
        val before = out.lastOrNull()
        val close = before != null && w.x0 - before.x1 < .6f * w.h
        val together = if (before == null || !close) null else {
            val plainNumber = before.figure?.let { it.unit == null && !it.measure && !it.percent && it.plus == null } == true
            when {
                w.text == "%" && plainNumber -> before.text + "%"
                plainNumber && w.figure == null && figure("${before.text} ${w.text}")?.let { it.unit != null || it.measure } == true -> "${before.text} ${w.text}"
                w.text == "+" && plainNumber || before.text.endsWith("+") && w.figure?.whole == true -> before.text + w.text
                before.text.lowercase().trimEnd('.') == "rs" && w.figure != null && w.figure.unit == null -> w.text
                else -> null
            }
        }
        if (together == null) out += w else {
            out.removeAt(out.lastIndex)
            val b = before!!
            out += Word(together, b.x0, w.x1, (b.y + w.y) / 2, max(b.h, w.h), TextBox(together, min(b.box.left, w.box.left), min(b.box.top, w.box.top), max(b.box.right, w.box.right), max(b.box.bottom, w.box.bottom)))
        }
    }
    return out
}

/** The slope, in radians, at which the words fall into the sharpest lines. */
private fun tilt(boxes: List<TextBox>): Double {
    val bin = boxes.map { it.bottom - it.top }.sorted()[boxes.size / 2] / 3.0
    var best = 0.0
    var bestScore = -1.0
    for (step in 0..96) {
        val degrees = (if (step % 2 == 0) step / 2 else -(step + 1) / 2) * .25
        val a = Math.toRadians(degrees)
        val counts = HashMap<Long, Double>()
        for (b in boxes) {
            val at = ((b.top + b.bottom) / 2.0 * cos(a) - (b.left + b.right) / 2.0 * sin(a)) / bin
            // Shared between the two nearest bins, so a line on a border is not cut in half.
            val low = kotlin.math.floor(at)
            counts.merge(low.toLong(), 1 - (at - low), Double::plus)
            counts.merge(low.toLong() + 1, at - low, Double::plus)
        }
        val score = counts.values.sumOf { it * it }
        if (score > bestScore * 1.0001) { bestScore = score; best = a }
    }
    return best
}

/** Letters to change to turn [a] into [b], giving up above [limit]. */
fun editDistance(a: String, b: String, limit: Int = Int.MAX_VALUE): Int {
    if (abs(a.length - b.length) > limit) return limit + 1
    var last = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val row = IntArray(b.length + 1)
        row[0] = i
        for (j in 1..b.length) row[j] = minOf(last[j] + 1, row[j - 1] + 1, last[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        last = row
    }
    return last[b.length]
}
