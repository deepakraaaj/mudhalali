package com.kadai.app.domain

import kotlin.math.abs

/** Money is always whole paise in a Long. Quantity is always thousandths in a Long (1 kg, 1 piece = 1000). */
const val ONE = 1000L

/** ₹1,23,456 or ₹12.50. Paise only appear when they are not zero. */
fun Long.rupees(): String {
    val sign = if (this < 0) "-" else ""
    val whole = abs(this) / 100
    val paise = abs(this) % 100
    val digits = whole.toString()
    val grouped = if (digits.length <= 3) digits else {
        val head = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        head + "," + digits.takeLast(3)
    }
    return "$sign₹$grouped" + if (paise == 0L) "" else ".%02d".format(java.util.Locale.ROOT, paise)
}

/** Reads what a person typed ("28", "28.5", "1,250.00", "₹40") as paise. Null when it is not a sensible amount. */
fun parseRupees(text: String): Long? {
    val clean = text.trim().removePrefix("₹").replace(",", "").trim()
    if (!Regex("""\d{1,9}(\.\d{0,2})?|\.\d{1,2}""").matches(clean)) return null
    val whole = clean.substringBefore('.').ifEmpty { "0" }.toLong()
    val paise = clean.substringAfter('.', "").padEnd(2, '0').toLong()
    return whole * 100 + paise
}

/** Price of [qtyMilli] when one full unit costs [unitPaise], rounded to the nearest paisa. */
fun amountFor(unitPaise: Long, qtyMilli: Long): Long = Math.floorDiv(unitPaise * qtyMilli + ONE / 2, ONE)

/** "14", "2.5", "0.25": thousandths without trailing zeros. */
fun Long.qty(): String {
    val sign = if (this < 0) "-" else ""
    val whole = abs(this) / ONE
    val part = (abs(this) % ONE).toString().padStart(3, '0').trimEnd('0')
    return sign + whole + if (part.isEmpty()) "" else ".$part"
}

/** Reads "2", "2.5", "0.250" as thousandths. */
/** "10rs", "Rs. 10" and "10 ரூபாய்" as "₹10", the way a packet sold by its price is named. */
fun rupeeSize(text: String) = text.replace(Regex("""(?<!\S)(?:rs\.?|₹)\s*(\d+)(?!\S)|(?<!\S)(\d+)\s*(?:rs\.?|rupees?|ரூபாய்|ரூ\.?)(?!\S)""", RegexOption.IGNORE_CASE)) { "₹" + it.groupValues[1] + it.groupValues[2] }

fun parseQty(text: String): Long? {
    val clean = text.trim().replace(",", "")
    if (!Regex("""\d{1,6}(\.\d{0,3})?|\.\d{1,3}""").matches(clean)) return null
    val whole = clean.substringBefore('.').ifEmpty { "0" }.toLong()
    return whole * ONE + clean.substringAfter('.', "").padEnd(3, '0').toLong()
}
