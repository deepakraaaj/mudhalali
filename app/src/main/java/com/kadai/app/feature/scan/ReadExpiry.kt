package com.kadai.app.feature.scan

import java.time.DateTimeException
import java.time.LocalDate

/** An expiry read from a pack. With [monthOnly], [day] is the last day of the printed month. */
data class PrintedDate(val day: Long, val monthOnly: Boolean)

/** A piece of text and where it was in the picture. */
data class TextBox(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Puts pieces that stand side by side on one line, so "EXP" meets the date printed beside it. */
fun rowsOf(pieces: List<TextBox>): String {
    val rows = mutableListOf<MutableList<TextBox>>()
    for (piece in pieces.sortedBy { it.top + it.bottom }) {
        val row = rows.lastOrNull()?.takeIf { (piece.top + piece.bottom) / 2 < it.last().bottom - (it.last().bottom - it.last().top) / 4 }
        if (row != null) row += piece else rows += mutableListOf(piece)
    }
    return rows.joinToString("\n") { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

private enum class Label { EXPIRY, PACKED, OTHER }

private class Mark(val label: Label, val start: Int, val end: Int)

/** [date] is null when it is written like a date but cannot be one. */
private class Printed(val date: PrintedDate?, val start: Int, val end: Int)

private val monthNames = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
private val monthPatterns = monthNames.map { it.replace("O", "[O0]").replace("L", "[LI1]").replace("S", "[S5]").replace("B", "[B8]") }
private val month = "(" + monthPatterns.joinToString("|") +
    ")(?:UARY|RUARY|CH|IL|E|Y|UST|T|TEMBER|OBER|EMBER)?"

private const val EDGE = "(?<![A-Z])"
private const val DATE_WORD = """[ .:]*(?:DATE|DT)?"""

private val labels = listOf(
    Label.OTHER to """(?:MFG|MFD|PKD|PKG|MANUFACTURED|PACKED|MARKETED|MKTD)[ .]*(?:&[ .]*\w+[ .]*)?(?:BY|LIC)\b""",
    Label.OTHER to """(?:BATCH|LOT|LIC|LICENCE|LICENSE|FSSAI|REG|B|L|CODE|SL)[ .]*(?:NO|NUMBER|#)(?![A-Z])|(?:BATCH|LOT|LIC|FSSAI|REG|CODE)(?![A-Z])""",
    Label.OTHER to """(?:M[ .]?R[ .]?P|RS|INR|USP|PRICE|PH|PHONE|TEL|MOB|CALL|CARE|PIN|NET|QTY|WT)(?![A-Z])|₹""",
    Label.EXPIRY to """(?:(?:BEST|USE|CONSUME|SELL)\s*(?:BEFORE|BY)(?:\s+END)?|EXP(?:IRY|IRES|IRE|D)?|B\.?B\.?[ED]?)""" + DATE_WORD + "(?![A-Z])",
    Label.PACKED to """(?:MANUFACTUR\w*|PACK(?:ED|ING|AGING)|PRODUCTION|M\.?F\.?[DG]|P\.?K\.?[DG]|DOM|DOP)""" + DATE_WORD + "(?![A-Z])",
).map { (label, pattern) -> label to Regex("$EDGE(?:$pattern)") }

private val touching = Regex("(EXP|MFD|MFG|PKD|BB)(?=(?:$month))")

private val words = mapOf(
    "ONE" to 1, "TWO" to 2, "THREE" to 3, "FOUR" to 4, "FIVE" to 5, "SIX" to 6, "SEVEN" to 7, "EIGHT" to 8, "NINE" to 9,
    "TEN" to 10, "TWELVE" to 12, "FIFTEEN" to 15, "EIGHTEEN" to 18, "TWENTY FOUR" to 24, "THIRTY SIX" to 36,
)
private val lasting = Regex(
    """(?:(?:BEST|USE|CONSUME)\s*(?:BEFORE|BY|WITHIN)|EXPIRY|EXP\.?|SHELF\s*LIFE)[ :.\-(]*(?:IS )?""" +
        """([0-9OILSB]{1,3}|${words.keys.joinToString("|") { it.replace(" ", "[ -]?") }})\s*(DAY|WEEK|MONTH|MTH|YEAR)S?(?![A-Z])""" +
        """(?:\s*(?:FROM|OF|AFTER)\s+(?:THE\s+)?(?:DATE\s+OF\s+)?([A-Z]+)(?:\s*/\s*(?:PKD|MFD|MFG|PACK\w*|MANUF\w*))?)?""",
)

private const val N = "[0-9OILSB]"
private const val SEP = """ ?[/.\-] ?"""

/** [order] names the groups in [body]: d day, m month number, n month name, y year. */
private class DateShape(val order: String, body: String) {
    val pattern = Regex("""(?<![A-Z0-9])(?<!\d[/.\-])$body(?![A-Z0-9])(?![/.\-]\d)""")
    fun part(found: MatchResult, name: Char): String? = order.indexOf(name).takeIf { it >= 0 }?.let { found.groupValues[it + 1] }
}

/** Written like this, it is a date anywhere on the pack. */
private val dates = listOf(
    "ymd" to """(20$N{2})$SEP($N{1,2})$SEP($N{1,2})""",
    "dmy" to """($N{1,2})$SEP($N{1,2})$SEP($N{4}|$N{2})""",
    "dmy" to """(?<!\d )($N{1,2}) ($N{1,2}) (2[0O]$N{2})""",
    "dny" to """($N{1,2})(?:ST|ND|RD|TH)?[ .\-/]*$month[ .,\-/']*($N{4}|$N{2})""",
    "ndy" to """$month[ .\-]*($N{1,2})(?:, ?| )($N{4})""",
    "ny" to """$month[ .,\-/']*($N{4}|$N{2})""",
    "my" to """($N{1,2}) ?[/\-] ?($N{4}|$N{2})""",
    "my" to """($N{1,2}) ?\. ?($N{4})""",
    "my" to """(?<!\d )($N{1,2}) (2[0O]$N{2})""",
).map { (order, body) -> DateShape(order, body) }

/** These also look like prices and batch numbers, so they count only straight after a date label. */
private val afterLabelOnly = listOf(
    "dmy" to """($N{1,2}) ($N{1,2}) ($N{2})""",
    "my" to """($N{1,2})(?: ?\. ?| )($N{2})""",
    "dmy" to """($N{2})($N{2})($N{4})""",
    "my" to """($N{2})(20$N{2})""",
    "dmy" to """($N{2})($N{2})($N{2})""",
).map { (order, body) -> DateShape(order, body) }

/**
 * Finds the expiry date in everything printed on a pack, or null when it is not certain. Days come before
 * months. A date labelled as expiry wins; then packing date plus "best before 6 months"; then the later date.
 */
fun readExpiry(text: String, today: Long): PrintedDate? {
    var left = text.uppercase()
    fun blank(range: IntRange) { left = left.replaceRange(range, left.substring(range).replace(Regex("[^\n]"), " ")) }

    var life: Pair<Long, String>? = null
    lasting.findAll(left).toList().forEach {
        val opening = it.groupValues[3].startsWith("OPEN")
        if (!opening) life = life ?: (count(it.groupValues[1])?.let { n -> n to it.groupValues[2] })
        blank(it.range)
    }

    val marks = mutableListOf<Mark>()
    fun mark(label: Label, range: IntRange) { marks += Mark(label, range.first, range.last + 1); blank(range) }
    touching.findAll(left).toList().forEach { mark(if (it.value == "EXP" || it.value == "BB") Label.EXPIRY else Label.PACKED, it.range) }
    for ((label, pattern) in labels) pattern.findAll(left).toList().forEach { mark(label, it.range) }
    marks.sortBy { it.start }

    /** The label right in front of a date, on the same line. */
    fun labelBefore(start: Int) = marks.lastOrNull { it.end <= start }
        ?.takeIf { Regex("""[ :.,;\-/()]*(?:ON )?[ :]*""").matches(left.substring(it.end, start)) }

    val printed = mutableListOf<Printed>()
    for (shape in dates + afterLabelOnly) for (found in shape.pattern.findAll(left).toList()) {
        val start = found.range.first
        val before = labelBefore(start)?.label
        if (shape in afterLabelOnly && (before == null || before == Label.OTHER)) continue
        if (!mostlyDigits(shape, found)) continue
        if (before != Label.OTHER) printed += Printed(dateOf(shape, found), start, found.range.last + 1)
        blank(found.range)
    }
    printed.sortBy { it.start }
    return choose(left, marks.filter { it.label != Label.OTHER }, printed, life, today)
}

private fun choose(text: String, marks: List<Mark>, printed: List<Printed>, life: Pair<Long, String>?, today: Long): PrintedDate? {
    val expiry = mutableListOf<PrintedDate?>()
    val packed = mutableListOf<PrintedDate>()
    val plain = mutableListOf<PrintedDate>()
    var unsure = false

    // Labels and dates come in runs: "MFD EXP" then "10/26 04/27". Match them up in order.
    var d = 0
    while (d < printed.size) {
        val from = printed.getOrNull(d - 1)?.end ?: 0
        val run = marks.filter { it.start >= from && it.end <= printed[d].start }
        var next = d + 1
        while (next < printed.size && marks.none { it.start >= printed[next - 1].end && it.end <= printed[next].start }) next++
        val group = printed.subList(d, next)
        val sameLine = run.isNotEmpty() && '\n' !in text.substring(run.last().end, group[0].start)
        var labels = run.map { it.label }
        if (labels.size > group.size) {
            if (labels.distinct().size > 1 && !sameLine) { unsure = true; labels = emptyList() } else labels = labels.takeLast(group.size)
        }
        group.forEachIndexed { i, p ->
            when (labels.getOrNull(i)) {
                Label.EXPIRY -> expiry += p.date
                Label.PACKED -> p.date?.let { packed += it }
                else -> p.date?.let { plain += it }
            }
        }
        d = next
    }

    val now = LocalDate.ofEpochDay(today)
    val range = now.minusYears(2).toEpochDay()..now.plusYears(10).toEpochDay()
    val packedOn = packed.maxByOrNull { it.day }
    val result = when {
        expiry.isNotEmpty() -> if (null in expiry) null else expiry.filterNotNull().minBy { it.day }
        unsure -> null
        life != null -> (packedOn ?: plain.singleOrNull())?.let { addLife(it, life) }
        else -> {
            val good = plain.filter { it.day in range }
            val last = good.maxByOrNull { it.day }
            // One lonely date is often the packing date. It is the expiry only when nothing could be packed on it yet.
            val endOfMonth = now.withDayOfMonth(now.lengthOfMonth()).toEpochDay()
            if (packedOn == null && good.size == 1 && last!!.day <= (if (last.monthOnly) endOfMonth else today)) null else last
        }
    }
    return result?.takeIf { it.day in range && (packedOn == null || it.day >= packedOn.day) }
}

private fun addLife(packed: PrintedDate, life: Pair<Long, String>): PrintedDate? {
    val day = LocalDate.ofEpochDay(packed.day)
    val (n, unit) = life
    val end = when (unit) {
        "DAY", "WEEK" -> if (packed.monthOnly) return null else day.plusDays(if (unit == "DAY") n else n * 7)
        "YEAR" -> day.plusYears(n)
        else -> day.plusMonths(n)
    }
    return PrintedDate((if (packed.monthOnly) end.withDayOfMonth(end.lengthOfMonth()) else end).toEpochDay(), packed.monthOnly)
}

private fun count(text: String): Long? =
    words[text.replace(Regex("[ -]+"), " ")]?.toLong() ?: if (text.any(Char::isDigit)) digits(text).toLong() else null

private fun digits(text: String) = text.replace('O', '0').replace(Regex("[IL]"), "1").replace('S', '5').replace('B', '8').toInt()

/** Letters are read as digits only when most of the date already is digits. */
private fun mostlyDigits(shape: DateShape, found: MatchResult): Boolean {
    val all = "dmy".mapNotNull { shape.part(found, it) }.joinToString("")
    return all.count(Char::isDigit) * 2 >= all.length
}

private fun dateOf(shape: DateShape, found: MatchResult): PrintedDate? {
    val name = shape.part(found, 'n')
    val month = if (name == null) digits(shape.part(found, 'm')!!) else monthPatterns.indexOfFirst { Regex(it).matches(name) } + 1
    val year = digits(shape.part(found, 'y')!!).let { if (it < 100) 2000 + it else it }
    val day = shape.part(found, 'd')?.let(::digits)
    return try {
        val first = LocalDate.of(year, month, 1)
        PrintedDate((if (day == null) first.withDayOfMonth(first.lengthOfMonth()) else first.withDayOfMonth(day)).toEpochDay(), day == null)
    } catch (_: DateTimeException) {
        null
    }
}
