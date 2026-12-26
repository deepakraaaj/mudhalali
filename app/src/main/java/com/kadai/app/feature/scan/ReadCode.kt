package com.kadai.app.feature.scan

import com.kadai.app.data.Found
import java.io.Serializable
import java.time.DateTimeException
import java.time.LocalDate

/** A barcode as the shop keeps it, and the expiry when the code carries one. */
data class ScannedCode(val code: String, val expiryDay: Long? = null) : Serializable {
    /** The same number with and without the zeros some codes put in front. */
    val spellings: List<String>
        get() {
            if (code.length !in 12..14 || !code.all { it in '0'..'9' }) return listOf(code)
            val bare = code.trimStart('0')
            return (listOf(code) + (12..14).filter { it >= bare.length }.map { bare.padStart(it, '0') }).distinct()
        }
}

private const val SEPARATOR = '\u001D'

/** Reads what the scanner saw. Null for web links, payment codes and the like. [square] is a QR or DataMatrix. */
fun readCode(raw: String, square: Boolean = false): ScannedCode? {
    val text = raw.trim { it.isWhitespace() && it != SEPARATOR }
    if (text.isEmpty()) return null
    readGs1(text)?.let { return it }
    if (square && (':' in text || '\n' in text || text.startsWith("www.", true) || text.length > 40)) return null
    val clean = text.replace(SEPARATOR.toString(), "")
    return ScannedCode(if (clean.length == 14 && checkDigitRight(clean)) withoutZero(clean) else clean)
}

/** GS1 fields: 01 is the item number, 17 the expiry. Needs an item number that checks out. */
private fun readGs1(raw: String): ScannedCode? {
    val text = if (raw.startsWith("]")) raw.drop(3) else raw
    val fields = if (text.startsWith("(")) {
        Regex("""\((\d{2,4})\)([^(]*)""").findAll(text).associate { it.groupValues[1] to it.groupValues[2].trim() }
    } else splitGs1(text)
    val item = fields["01"]?.takeIf { it.length == 14 && checkDigitRight(it) } ?: return null
    return ScannedCode(withoutZero(item), fields["17"]?.let(::gs1Day))
}

private fun splitGs1(text: String): Map<String, String> {
    val fields = mutableMapOf<String, String>()
    var at = 0
    while (at < text.length) {
        if (text[at] == SEPARATOR) { at++; continue }
        val id = text.substring(at, minOf(at + 2, text.length))
        // Id and value together. Every other field runs to the next separator.
        val fixed = when (id) {
            "00" -> 20
            "01", "02", "03" -> 16
            "04" -> 18
            "11", "12", "13", "14", "15", "16", "17", "18", "19" -> 8
            "20" -> 4
            "31", "32", "33", "34", "35", "36" -> 10
            "41" -> 16
            else -> 0
        }
        val end = if (fixed > 0) at + fixed else text.indexOf(SEPARATOR, at).let { if (it < 0) text.length else it }
        if (end > text.length) break
        fields.putIfAbsent(id, text.substring(minOf(at + 2, end), end))
        at = end
    }
    return fields
}

/** YYMMDD, where day 00 is the end of the month. */
private fun gs1Day(text: String): Long? {
    if (!Regex("""\d{6}""").matches(text)) return null
    return try {
        val month = LocalDate.of(2000 + text.take(2).toInt(), text.substring(2, 4).toInt(), 1)
        val day = text.takeLast(2).toInt()
        (if (day == 0) month.withDayOfMonth(month.lengthOfMonth()) else month.withDayOfMonth(day)).toEpochDay()
    } catch (_: DateTimeException) {
        null
    }
}

/** 14 digits with a zero in front is an ordinary 13 digit barcode. */
private fun withoutZero(item: String) = when {
    item.startsWith("000000") -> item.drop(6)
    item.startsWith("0") -> item.drop(1)
    else -> item
}

fun checkDigitRight(digits: String): Boolean {
    if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return false
    return digits.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum() % 10 == 0
}

/** One line of the "many" list. */
data class Seen(val code: ScannedCode, val found: Found?, val times: Int, val lastAt: Long)

/** A pack held in front of the camera is one pack: it counts again only after being away this long. */
private const val AWAY_MS = 2000L

/** Newest first. The same item, or the same unknown code, stays one line. */
fun List<Seen>.see(code: ScannedCode, found: Found?, at: Long): List<Seen> {
    val i = indexOfFirst { if (found != null) it.found?.product?.id == found.product.id && it.found.pack?.id == found.pack?.id else it.found == null && it.code.code == code.code }
    if (i < 0) return listOf(Seen(code, found, 1, at)) + this
    val old = this[i]
    return toMutableList().also { it[i] = old.copy(times = old.times + if (at - old.lastAt > AWAY_MS) 1 else 0, lastAt = at) }
}
