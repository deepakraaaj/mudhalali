package com.kadai.app.feature.bill

import com.kadai.app.data.PackKind
import kotlin.math.abs

/** What a quantity on a bill is counted in. [pack] is the matching bigger pack, when there is one. */
enum class BillUnit(val pack: PackKind?) {
    PIECE(null), KG(null), LITRE(null),
    PACKET(PackKind.PACKET), SARAM(PackKind.SARAM), BUNDLE(PackKind.BUNDLE), DOZEN(PackKind.DOZEN),
    TRAY(PackKind.TRAY), BOX(PackKind.BOX), SACK(PackKind.SACK), TIN(PackKind.TIN), JAR(PackKind.JAR),
}

private val unitWords: Map<String, BillUnit> = mapOf(
    BillUnit.PIECE to "pc pcs pcs. pce piece pieces no nos each ea unit units sachet sachets btl btls bottle",
    BillUnit.KG to "kg kgs kilo", BillUnit.LITRE to "l lt ltr ltrs lit litre litres",
    BillUnit.PACKET to "pkt pkts packet packets pack packs pac pch pouch",
    BillUnit.SARAM to "saram sar strip strips str hanger hgr ladi", BillUnit.BUNDLE to "bdl bdls bundle bundles bndl",
    BillUnit.DOZEN to "doz dz dzn dozen", BillUnit.TRAY to "tray trays",
    BillUnit.BOX to "box boxes bx bxs case cases cs cse ctn ctns carton cartons crt cfc",
    BillUnit.SACK to "bag bags sack sacks mootai moottai", BillUnit.TIN to "tin tins", BillUnit.JAR to "jar jars",
).flatMap { (unit, words) -> words.split(' ').map { it to unit } }.toMap()

fun unitWord(text: String): BillUnit? = unitWords[text.lowercase().trim('.', '(', ')', ':', ',')]

/** Words that measure what is inside one packet, never how many packets. */
private val smallMeasures = setOf("g", "gm", "gms", "gr", "grm", "grams", "ml", "mg")

/**
 * A number as printed. [plus] is the free part of "10+1". [repaired] means a letter was read as a digit
 * or a comma as a point, so it needs a second proof before it is believed.
 */
class Figure(
    val value: Double, val unit: BillUnit? = null, val percent: Boolean = false, val plus: Double? = null,
    val measure: Boolean = false, val repaired: Boolean = false, val whole: Boolean = false,
)

private const val DIGITS = """[0-9.][0-9OoIlSB.,\-]*"""
private val plusForm = Regex("""(\d{1,5})\s*\+\s*(\d{1,4})""")
private val withWord = Regex("""([0-9][0-9.,]*)\s*([A-Za-z]{1,8}\.?)""")
private val plainForm = Regex(DIGITS)
private val currency = Regex("""^(₹|rs\.?|inr)\s*""", RegexOption.IGNORE_CASE)

/** Reads one printed word as a number, or null. */
fun figure(raw: String): Figure? {
    val t = raw.trim(' ', '|', '[', ']', '(', ')', '{', '}', '*', ':', ';', '\'', '"', '`', '~', '_', '=', '!')
        .replace(currency, "").removeSuffix("/-").removeSuffix("-").trim()
    if (t.none { it.isDigit() }) return null
    plusForm.matchEntire(t)?.let { return Figure(it.groupValues[1].toDouble(), plus = it.groupValues[2].toDouble(), whole = true) }
    if (t.endsWith("%")) return number(t.dropLast(1).trim())?.let { (v, fixed) -> Figure(v, percent = true, repaired = fixed) }
    withWord.matchEntire(t)?.let {
        val word = it.groupValues[2]
        val (v, fixed) = number(it.groupValues[1]) ?: return null
        if (word.lowercase().trimEnd('.') in smallMeasures) return Figure(v, measure = true)
        unitWord(word)?.let { unit -> return Figure(v, unit, repaired = fixed, whole = v % 1.0 == 0.0) }
    }
    if (!plainForm.matches(t)) return null
    val (v, fixed) = number(t) ?: return null
    return Figure(v, repaired = fixed, whole = '.' !in t && ',' !in t)
}

private fun number(text: String): Pair<Double, Boolean>? {
    val digits = text.count { it.isDigit() }
    if (digits == 0 || digits * 2 < text.length - text.count { it == '.' || it == ',' }) return null
    val fixed = text.map { when (it) { 'O', 'o' -> '0'; 'I', 'l' -> '1'; 'S' -> '5'; 'B' -> '8'; else -> it } }.joinToString("").trimEnd('.', ',')
    val changed = fixed != text.trimEnd('.', ',')
    fun ok(s: String, repaired: Boolean) = s.toDoubleOrNull()?.takeIf { it < 100_000_000 }?.let { it to (repaired || changed) }
    return when {
        Regex("""\d+(\.\d{1,4})?|\.\d{1,3}""").matches(fixed) -> ok(fixed, false)
        Regex("""\d{1,3}(,\d{2,3})*,\d{3}(\.\d{1,2})?""").matches(fixed) -> ok(fixed.replace(",", ""), false)
        Regex("""\d+,\d{2}""").matches(fixed) -> ok(fixed.replace(',', '.'), true)
        Regex("""\d+-\d{2}""").matches(fixed) -> ok(fixed.replace('-', '.'), true)
        Regex("""\d{1,3}([.,]\d{2,3})+[.,]\d{2}""").matches(fixed) ->
            ok(fixed.dropLast(3).filter { it.isDigit() } + "." + fixed.takeLast(2), true)
        else -> null
    }
}

val gstRates = listOf(0.0, 3.0, 5.0, 12.0, 18.0, 28.0, 40.0)

/** Rounding on a printed line: half a rupee, or a little more on long lines. */
private fun near(a: Double, b: Double, qty: Double = 0.0) = abs(a - b) <= maxOf(.51, .004 * abs(b), .006 * qty)

/**
 * Whether [amount] follows from [qty] x [rate], straight or after the printed discount and GST. [discount]
 * may be a percentage or rupees. With [anyTax] a GST rate that is not printed on the line is accepted.
 */
fun addsUp(qty: Double, rate: Double, amount: Double, discount: Double? = null, gst: Double? = null, anyTax: Boolean = false): Boolean {
    val base = qty * rate
    if (base <= 0 || amount <= 0) return false
    val nets = listOfNotNull(base, discount?.takeIf { it in 0.0..99.0 }?.let { base * (1 - it / 100) }, discount?.takeIf { it < base }?.let { base - it })
    if (nets.any { near(amount, it, qty) }) return true
    // An unprinted tax must fit tightly. 3% is for gold.
    val rates = if (gst != null) listOf(gst) else if (anyTax) gstRates.filter { it > 3 } else emptyList()
    return nets.any { net -> rates.any { r -> (net * (1 + r / 100)).let { abs(amount - it) <= maxOf(.51, .001 * it, .006 * qty) } } }
}

/** How the lines compare with the total at the bottom. */
enum class SumCheck { SAME, SAME_WITH_TAX, DIFFERENT, UNKNOWN }

fun closeTotals(a: Long, b: Long): Boolean = abs(a - b) <= maxOf(200L, b / 200)
