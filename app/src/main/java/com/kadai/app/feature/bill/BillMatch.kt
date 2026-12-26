package com.kadai.app.feature.bill

/** What matching needs to know about something on the shelf. */
data class Known(val id: Long, val name: String, val mrpPaise: Long? = null)

data class Match(val id: Long, val score: Double)

/** At or above this it is the same item. Between the two it is asked. Below [ASK] it is a new item. */
const val SURE = .80
const val ASK = .55

private val noise = setOf(
    "rs", "mrp", "pcs", "pc", "nos", "no", "pkt", "pkts", "pack", "packet", "pouch", "box", "case", "new", "offer", "free", "scheme", "of", "the", "and", "with",
    "saram", "strip", "jar", "bottle", "btl", "rupees", "price",
)
private val sizeForm = Regex("""(\d+(?:\.\d+)?)\s*(kgs?|kilo|gms?|grams?|grms?|g|ml|ltrs?|litres?|liters?|lit|lt|l)\b""")
private val priceForm = Regex("""(?:₹|\brs\.?)\s*(\d+)|\b(\d+)\s*(?:/-|rs\b)""")

/** The words of a name in one spelling, with its size (always g or ml) and its price point apart. */
class Wording(text: String) {
    val size: String?
    val price: String?
    val words: List<String>

    init {
        var t = text.lowercase()
        price = priceForm.find(t)?.let { m -> t = t.replace(m.value, " "); m.groupValues[1].ifEmpty { m.groupValues[2] } }
        size = sizeForm.findAll(t).lastOrNull()?.let { m ->
            t = t.replace(m.value, " ")
            val n = m.groupValues[1].toDouble()
            val big = m.groupValues[2].let { it.startsWith("k") || it.startsWith("l") }
            val solid = m.groupValues[2].let { it.startsWith("k") || it.startsWith("g") }
            "${Math.round((if (big) n * 1000 else n) * 100)}${if (solid) "g" else "ml"}"
        }
        words = t.split(Regex("[^\\p{L}\\p{M}\\p{Nd}]+")).filter { it.isNotEmpty() && it !in noise }.distinct()
    }

    /** One spelling for remembering what the owner said. */
    val key get() = (words.sorted() + listOfNotNull(size, price?.let { "rs$it" })).joinToString(" ")
}

/** How alike a billed word and a shelf word are, 0 to 1. Bills shorten: "SHMP", "CHOC", "DTRGNT". */
internal fun alike(bill: String, shelf: String): Double {
    if (bill == shelf) return 1.0
    val short = minOf(bill.length, shelf.length)
    if (short < 2 || bill.any { it.isDigit() } || shelf.any { it.isDigit() }) return 0.0
    if (short >= 3 && (shelf.startsWith(bill) || bill.startsWith(shelf))) return .9
    val long = maxOf(bill.length, shelf.length)
    val misses = editDistance(bill, shelf, long / 3)
    if (long >= 4 && misses <= maxOf(1, long / 4)) return 1.0 - misses.toDouble() / long
    if (bill.length >= 3 && bill[0] == shelf[0] && bill.length * 2 >= shelf.length - 1 && inside(bill, shelf)) return .8
    return 0.0
}

/** Whether the letters of [a] appear in [b] in order. */
private fun inside(a: String, b: String): Boolean {
    var i = 0
    for (c in b) if (i < a.length && a[i] == c) i++
    return i == a.length
}

/** Finds billed names among everything on the shelf. Built once for a bill. */
class ShelfWords(shelf: List<Known>) {
    private val all = shelf.map { it to Wording(it.name) }
    private val byWord: Map<String, List<Int>> = buildMap<String, MutableList<Int>> {
        all.forEachIndexed { i, (_, w) -> for (word in w.words) getOrPut(word) { mutableListOf() } += i }
    }

    /** Up to [limit] likely items, best first. Everything returned is at least worth asking about. */
    fun find(name: String, mrpPaise: Long? = null, limit: Int = 3): List<Match> {
        val bill = Wording(name)
        if (bill.words.isEmpty()) return emptyList()
        val hits = HashMap<Int, HashMap<String, Double>>()
        for (word in bill.words) for ((shelfWord, items) in byWord) {
            val a = alike(word, shelfWord)
            if (a > 0) for (i in items) hits.getOrPut(i) { HashMap() }.merge(word, a, ::maxOf)
        }
        val billWeight = bill.words.sumOf(::weight)
        return hits.map { (i, found) ->
            val (known, shelf) = all[i]
            val billPart = bill.words.sumOf { weight(it) * (found[it] ?: 0.0) } / billWeight
            val shelfPart = shelf.words.sumOf { s -> weight(s) * bill.words.maxOf { alike(it, s) } } / shelf.words.sumOf(::weight)
            var score = (billPart + shelfPart) / 2
            val other = bill.size != null && shelf.size != null && bill.size != shelf.size || bill.price != null && shelf.price != null && bill.price != shelf.price
            // The same brand in another size is another item. Leave it below the line.
            if (other) score *= .6
            else if ((bill.size == null) != (shelf.size == null)) score = minOf(score * .95, SURE - .01)
            // A whole word on one side only, such as "Kashmiri", may be another variety.
            if (minOf(billPart, shelfPart) < .8) score = minOf(score, SURE - .05)
            if (mrpPaise != null && known.mrpPaise == mrpPaise && !other) score = minOf(1.0, score + .04)
            Match(known.id, score)
        }.filter { it.score >= ASK }.sortedByDescending { it.score }.take(limit)
    }

    /** Long words say more than short ones. */
    private fun weight(word: String) = minOf(word.length, 6).toDouble()
}

/** The item when there is no reasonable doubt: a strong match, and nothing else nearly as good. */
fun List<Match>.certain(): Long? = firstOrNull()?.takeIf { it.score >= SURE && (size < 2 || it.score - this[1].score >= .06) }?.id

private val firmWords = setOf(
    "agency", "agencies", "traders", "trader", "trading", "enterprises", "enterprise", "distributors", "distributor", "marketing", "stores", "store", "co", "company",
    "and", "sons", "pvt", "ltd", "private", "limited", "sri", "shri", "sree", "shree", "m", "s",
)

/** Whether two spellings name the same supplier. "Sri" and "Agencies" alone prove nothing. */
fun sameSupplier(a: String, b: String): Boolean {
    fun core(t: String) = t.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{Nd}]+")).filter { it.isNotEmpty() }.let { w -> w.filter { it !in firmWords }.ifEmpty { w } }
    val x = core(a)
    val y = core(b)
    if (x.isEmpty() || y.isEmpty()) return false
    val (few, many) = if (x.size <= y.size) x to y else y to x
    return few.all { w -> many.any { it == w || w.length >= 4 && editDistance(w, it, 1) <= 1 } } && (few.size == many.size || few.sumOf { it.length } >= 5)
}
