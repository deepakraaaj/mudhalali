package com.kadai.app.feature.voice

import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.amountFor
import com.kadai.app.domain.qtyForAmount

/**
 * Who or what a name meant. [sure] only when one match stands clear of the rest; otherwise [options] are close
 * matches to ask about, best first, and [words] is what was said.
 */
data class Guess<T>(val sure: T?, val options: List<T>, val words: String)

/** What a spoken sentence means. A null part was not said or not clear, and must be asked. */
sealed interface Heard {
    data class Sale(
        val item: Guess<Product>, val person: Guess<Party>?, val mode: PayMode,
        val count: Spoken?, val weight: Spoken?, val paise: Long?,
    ) : Heard

    /**
     * Money or credit with a person and no item. [back] true: a customer paid, or the shop paid a supplier. False: more
     * is owed. Null: not clear which way the money went.
     */
    data class PersonMoney(val person: Guess<Party>?, val kind: PartyKind, val paise: Long?, val back: Boolean?, val mode: PayMode, val note: String = "") : Heard
    data class StockIn(val item: Guess<Product>, val count: Spoken?, val weight: Spoken?, val costPaise: Long?) : Heard
    data class Expense(val paise: Long?, val note: String, val mode: PayMode) : Heard
    data class Asked(val text: String) : Heard
    data class PriceOf(val item: Guess<Product>) : Heard
    data class StockOf(val item: Guess<Product>) : Heard
    data class OwedBy(val person: Guess<Party>) : Heard
    data object Today : Heard
    /** More than one item in a sentence: saving only one of them would lose the other. */
    data object OneAtATime : Heard
    data object NotUnderstood : Heard
}

/** Same thing in Tamil, English and Tamil in English letters, for items that carry only one of the names. */
private val sameThing: Map<String, Set<String>> = buildMap<String, MutableSet<String>> {
    val rows = listOf(
        "milk பால் paal மில்க்", "sugar சர்க்கரை சக்கரை சீனி sakkarai sarkarai seeni சுகர்", "rice அரிசி arisi ரைஸ்", "salt உப்பு uppu",
        "toor thoor துவரம் thuvaram", "dal dhal பருப்பு paruppu", "oil எண்ணெய் எண்ணை ennai ஆயில்", "egg eggs முட்டை muttai", "soap சோப்பு soppu சோப்",
        "shampoo ஷாம்பு shampu ஷாம்பூ", "tea டீ தேயிலை", "coffee காபி காப்பி kaapi", "biscuit biscuits பிஸ்கட் பிஸ்கெட்", "bread பிரட் ரொட்டி", "curd தயிர் thayir",
        "butter வெண்ணெய்", "ghee நெய் nei", "onion வெங்காயம் vengayam", "potato உருளைக்கிழங்கு", "tomato தக்காளி thakkali", "chilli மிளகாய் milagai",
        "turmeric மஞ்சள் manjal", "water தண்ணீர் thanni தண்ணி", "jaggery வெல்லம் vellam", "flour மாவு maavu", "wheat கோதுமை godhumai", "matchbox matches தீப்பெட்டி theepetti",
        "tamarind புளி puli", "pepper மிளகு milagu", "garlic பூண்டு poondu", "coconut தேங்காய் thengai", "urad உளுந்து உளுத்தம் ulundhu", "rava ரவை ravai",
        "banana வாழைப்பழம்", "groundnut கடலை", "candle மெழுகுவர்த்தி", "curry கறி", "powder பவுடர் தூள் thool podi பொடி", "bun பன்", "camphor கற்பூரம்",
    )
    for (row in rows) row.split(' ').let { all -> for (w in all) getOrPut(soundOf(w)) { mutableSetOf() } += all }
}

private val expenseKinds = listOf(
    "rent" to "rent வாடகை vadagai", "power" to "current electricity eb கரண்ட் கரெண்ட் மின்சாரம்", "wages" to "wages salary சம்பளம் கூலி sambalam coolie",
    "transport" to "transport auto petrol diesel ஆட்டோ பெட்ரோல் டீசல் வண்டி",
).flatMap { (kind, words) -> words.split(' ').map { soundOf(it) to kind } }.toMap()

/** What the money book files an expense under, from its words. */
fun expenseCategory(note: String): String = tokens(note).firstNotNullOfOrNull { expenseKinds[it.sound] } ?: "other"

private const val SURE = .9
private const val CLOSE = .7
private const val ITEM_CLOSE = .8

private fun Word.like(sound: String): Double = sounds.maxOf { alike(it, sound) }

private fun Word.likeItem(product: ItemName): Double {
    val best = product.sounds.maxOfOrNull { like(it) } ?: 0.0
    if (best == 1.0) return best
    val other = sounds.any { s -> sameThing[s].orEmpty().any { soundOf(it) in product.sounds } }
    return if (other) maxOf(best, .98) else best
}

private class ItemName(val product: Product) {
    private fun parts(name: String) = tokens(name).filter { it.digits == null }.map { it.sound }.filter { it.isNotEmpty() }
    val en = parts(product.nameEn)
    val ta = parts(product.nameTa)
    val sounds = (en + ta).toSet()
    val figures = tokens(product.nameEn).mapNotNull { it.digits }.toSet()
}

/** Name words of all alternatives, to look products up with before [understand]. Not those that can only be someone in [people]. */
fun nameWords(heard: List<String>, people: List<Party> = emptyList()): List<String> = heard.flatMap { Reader(it, emptyList(), people).itemWords() }.map { it.bare }.filter { it.length > 1 }.distinct()

/** Whether [product] is worth passing to [understand] for a spoken [word]. */
fun mightBe(word: String, product: Product): Boolean =
    Word(0, Token(word, null, soundOf(word))).likeItem(ItemName(product)) >= ITEM_CLOSE

/**
 * Texts to search the shop's items with for a spoken [word], in rounds: go to the next round only when the one before
 * found nothing. The last round tries English spellings of a Tamil-script brand: "ப்ரூ" finds "Bru".
 */
fun searchRounds(word: String): List<List<String>> {
    val low = word.lowercase()
    val sound = soundOf(low)
    val exact = listOf(low) + sameThing[sound].orEmpty()
    if (!isTamil(low)) return listOf(exact, listOf(low.take(4)), listOf(low.take(3))).map { it.distinct() }
    val letters = mapOf(
        'p' to listOf("p", "b", "f"), 'k' to listOf("k", "g", "c"), 't' to listOf("t", "d"), 's' to listOf("s", "ch", "j"), 'v' to listOf("v", "w"),
        'i' to listOf("i", "ee"), 'u' to listOf("u", "oo"), 'a' to listOf("a", "u"), 'e' to listOf("e", "a"),
    )
    val spelled = sound.take(3).fold(listOf("")) { heads, c -> heads.flatMap { h -> (letters[c] ?: listOf(c.toString())).map { h + it } } }
    return listOf(exact.distinct(), spelled.take(24))
}

/** The best meaning among the recogniser's alternatives. [goods] are items found with [nameWords]; [people] is everyone in the book. */
fun understand(heard: List<String>, goods: List<Product>, people: List<Party>): Heard {
    val names = goods.map(::ItemName)
    val all = heard.map { Reader(it, names, people).read() }
    val best = all.maxByOrNull { it.second } ?: return Heard.NotUnderstood
    // The phone was torn between two people: ask, do not trust the order it listed them in.
    val rivals = all.filter { it.second >= best.second - 1 }.mapNotNull { it.first.sureCustomer() }.distinctBy { it.id }
    val meaning = best.first
    if (rivals.size < 2) return meaning
    fun ask(g: Guess<Party>) = Guess(null, rivals, g.words)
    return when (meaning) {
        is Heard.Sale -> meaning.copy(person = meaning.person?.let(::ask))
        is Heard.PersonMoney -> meaning.copy(person = meaning.person?.let(::ask))
        is Heard.OwedBy -> meaning.copy(person = ask(meaning.person))
        else -> meaning
    }
}

private fun Heard.sureCustomer(): Party? = when (this) {
    is Heard.Sale -> person?.sure
    is Heard.PersonMoney -> person?.sure
    is Heard.OwedBy -> person.sure
    else -> null
}

/** Reads one alternative. The number returned is how much of the sentence made sense. */
private class Reader(text: String, private val goods: List<ItemName>, private val people: List<Party>) {
    private val original = text
    private val s = readSentence(text, people.flatMap { p -> tokens(p.name).map { it.text } }.toSet())
    private var personAt: List<Word> = emptyList()
    private var exactPerson = false
    private var itemUsed: Set<Word> = emptySet()
    private var counts = s.counts
    private var twoItems = false

    /**
     * The words that may name an item. An exact name of one person stays that person whatever the shop sells, because
     * [findPerson] gives a word to an item only when it fits the item better.
     */
    fun itemWords(): List<Word> = if (findPerson(true)?.sure != null && exactPerson) s.words - personAt.toSet() else s.words

    fun read(): Pair<Heard, Double> {
        val personal = s.has(Sign.CREDIT, Sign.GAVE, Sign.PAID, Sign.I_GAVE, Sign.THEY_GAVE, Sign.GOT, Sign.OWE) || s.words.any { it.ending != Ending.NONE }
        val person = findPerson(personal)
        val item = findItem(s.words - personAt.toSet())
        val meaning = decide(person, item)
        val left = (s.words - personAt.toSet() - itemUsed).size
        return meaning to when (meaning) {
            Heard.NotUnderstood -> -100.0
            Heard.OneAtATime -> 1.0
            is Heard.Asked, Heard.Today, is Heard.Expense -> 6.0
            else -> 4.0 + points(person) + points(item) - left * 2
        }
    }

    private fun points(g: Guess<*>?) = if (g == null) 0.0 else if (g.sure != null) 3.0 else if (g.options.isNotEmpty()) 2.0 else -1.0

    private fun decide(person: Guess<Party>?, item: Guess<Product>?): Heard {
        val question = s.has(Sign.PRICE, Sign.HOW_MUCH, Sign.IS_THERE, Sign.HOW)
        val paise = s.paise.firstOrNull()
        val firstCount = counts.firstOrNull()?.spoken
        val bareMoney = paise ?: counts.firstOrNull { it.spoken.pack == null }?.let { it.spoken.milli / 10 }
        val hasAmount = counts.isNotEmpty() || s.weight != null || paise != null
        val iAct = s.has(Sign.I_GAVE) || personAt.any { it.ending == Ending.TO } && s.has(Sign.GAVE, Sign.THEY_GAVE, Sign.PAID) || beforeName(Sign.GAVE) || beforeName(Sign.PAID)

        if (s.has(Sign.ASKED) && !s.has(Sign.CREDIT)) return askedText()?.let { Heard.Asked(it) } ?: Heard.NotUnderstood
        if (item == null && (question || s.has(Sign.OWE)) && !(hasAmount && !question)) {
            if (person != null) return Heard.OwedBy(person)
            if (s.has(Sign.CREDIT, Sign.OWE)) return unknownName<Party>(s.words)?.let { Heard.OwedBy(it) } ?: Heard.NotUnderstood
        }
        if (item == null && person == null && !hasAmount && s.words.isEmpty() && (s.has(Sign.TODAY) || s.has(Sign.SALES))) return Heard.Today
        if (s.has(Sign.TODAY) && question && item == null && !hasAmount) return Heard.Today
        if (question || s.has(Sign.STOCK) && !hasAmount) {
            val thing = item ?: unknownName<Product>(s.words) ?: return Heard.NotUnderstood
            return if (s.has(Sign.IS_THERE, Sign.STOCK)) Heard.StockOf(thing) else Heard.PriceOf(thing)
        }

        if (s.has(Sign.EXPENSE) || s.words.any { w -> w.sounds.any(expenseKinds::containsKey) } && person == null && item?.sure == null) {
            val note = s.words.joinToString(" ") { originalOf(it) }
            return if (bareMoney == null && note.isEmpty()) Heard.NotUnderstood else Heard.Expense(bareMoney, note, s.mode)
        }

        val someone = person?.sure ?: person?.options?.firstOrNull()
        val supplier = someone?.kind == PartyKind.SUPPLIER
        val arrived = s.has(Sign.CAME, Sign.I_BOUGHT, Sign.STOCK) || s.has(Sign.BOUGHT) && person == null
        val newWords = s.words - personAt.toSet()

        if (arrived && (person == null || item != null) || supplier && item != null) {
            val thing = item ?: unknownName(newWords) ?: return Heard.NotUnderstood
            if (twoItems && counts.size + (if (s.weight != null) 1 else 0) > 1) return Heard.OneAtATime
            // "10 kilo sugar came 450": the figure left over is the cost.
            val spare = if (s.weight != null) counts.firstOrNull { it.spoken.pack == null } else counts.getOrNull(1)
            val cost = paise ?: spare?.spoken?.takeIf { it.pack == null }?.let { it.milli / 10 }
            val count = if (paise == null && spare != null) (counts - spare).firstOrNull()?.spoken else firstCount
            return Heard.StockIn(thing, count, s.weight, cost)
        }

        if (item != null) {
            if (twoItems && counts.size + (if (s.weight != null) 1 else 0) > 1) return Heard.OneAtATime
            val who = person ?: if (s.has(Sign.CREDIT) || newWords.any { it.ending == Ending.TO && it !in itemUsed }) nameBefore(newWords - itemUsed) else null
            val paidNow = s.has(Sign.PAID, Sign.CASH, Sign.UPI) && !s.has(Sign.CREDIT)
            val mode = if ((who != null || s.has(Sign.CREDIT)) && !paidNow) PayMode.CREDIT else s.mode
            // "2 milk 60": the second bare figure is the money.
            val total = paise ?: counts.getOrNull(1)?.takeIf { it.at > itemUsed.minOf { w -> w.at } && it.spoken.pack == null }?.let { it.spoken.milli / 10 }
            return Heard.Sale(item, who, mode, firstCount, s.weight, total)
        }

        val moneyTalk = s.has(Sign.CREDIT, Sign.GAVE, Sign.PAID, Sign.I_GAVE, Sign.THEY_GAVE, Sign.GOT) || s.has(Sign.OWE) || person != null
        val said = person ?: if (moneyTalk) nameBefore(newWords) else null
        // Words after the number that match nothing are an item this shop does not have yet: "Ravi 2 lassi credit".
        val unknownItem = (newWords - said.wordsOf(newWords)).filter { it.ending == Ending.NONE }
        val countsGoods = s.weight != null || counts.any { it.spoken.pack != null }
        if (unknownItem.isNotEmpty() && (hasAmount || s.has(Sign.SOLD, Sign.CREDIT)) && (paise == null || countsGoods || !moneyTalk)) {
            val mode = if (said != null || s.has(Sign.CREDIT)) PayMode.CREDIT else s.mode
            return Heard.Sale(unknownName(unknownItem)!!, said, mode, firstCount, s.weight, paise)
        }
        if (!moneyTalk || bareMoney == null && said == null) return Heard.NotUnderstood
        val kind = someone?.kind ?: if (iAct && !s.has(Sign.CREDIT) && s.has(Sign.PAID)) PartyKind.SUPPLIER else PartyKind.CUSTOMER
        return Heard.PersonMoney(said, kind, bareMoney, direction(kind, iAct), s.mode, unknownItem.joinToString(" ") { originalOf(it) })
    }

    private fun direction(kind: PartyKind, iAct: Boolean): Boolean? {
        val gave = s.has(Sign.GAVE, Sign.PAID, Sign.THEY_GAVE, Sign.I_GAVE)
        val received = s.has(Sign.GOT, Sign.CAME) || s.has(Sign.I_BOUGHT) && personAt.any { it.ending == Ending.FROM }
        return if (kind == PartyKind.SUPPLIER) when {
            iAct || s.has(Sign.PAID) -> true
            s.has(Sign.CREDIT, Sign.OWE) && !gave -> false
            else -> null
        } else when {
            iAct -> false
            // "gave" with the name nowhere before it could be either way.
            gave && (personAt.isNotEmpty() || s.words.isNotEmpty()) || received -> true
            s.has(Sign.CREDIT, Sign.OWE) -> false
            else -> null
        }
    }

    /** "gave Ravi 500", "paid agency 2000": the shop gave. "Ravi gave 500": Ravi did. */
    private fun beforeName(sign: Sign): Boolean {
        val verb = s.at(sign) ?: return false
        val name = (personAt.ifEmpty { s.words }).minOfOrNull { it.at } ?: return false
        return verb < name && !s.has(Sign.FROM, Sign.BY) && !isTamil(tokens(original)[verb].text)
    }

    // ---- People ----

    private fun findPerson(personal: Boolean): Guess<Party>? {
        class Hit(val party: Party, val words: List<Word>, val score: Double) { val each = score / words.size }
        val hits = people.mapNotNull { p ->
            val parts = tokens(p.name).map { it.sound }
            val joined = parts.joinToString("")
            val runs = (1..3).flatMap { n -> s.words.windowed(n) }.filter { r -> r.last().at - r.first().at == r.size - 1 }
            runs.map { run ->
                val single = if (run.size > parts.size) 0.0 else run.map { w -> parts.maxOf { w.like(it) } }.average()
                val spoken = run.dropLast(1).joinToString("") { it.token.sound } + run.last().sounds.last()
                val whole = maxOf(alike(spoken, joined), if (spoken.length >= 4 && joined.startsWith(spoken)) .8 else 0.0)
                Hit(p, run, maxOf(single, whole) * run.size)
            }.maxByOrNull { it.score - it.words.size * .7 }?.takeIf { it.each >= CLOSE }
        }.filter { hit ->
            // A word that fits an item better is the item: "rava", not Ravi.
            hit.words.none { w -> goods.any { w.likeItem(it) > hit.each } }
        }
        val best = hits.maxByOrNull { it.score } ?: return null
        if (best.each < SURE && !personal) return null
        val near = hits.filter { it.words.any(best.words::contains) && it.score >= best.score - .12 }.sortedWith(compareByDescending<Hit> { it.score }.thenBy { it.party.name.length })
        personAt = best.words
        exactPerson = best.each == 1.0
        val said = nameOf(best.words)
        return if (near.size == 1 && best.each >= SURE) Guess(best.party, listOf(best.party), said) else Guess(null, near.map { it.party }.take(6), said)
    }

    private fun nameOf(words: List<Word>) = words.joinToString(" ") { originalOf(it, bare = true) }
    private fun <T> unknownName(words: List<Word>): Guess<T>? = if (words.isEmpty()) null else Guess(null, emptyList(), nameOf(words))

    /** An unknown person's name: the word with "to" or "from" on it, or else the words before the first number. */
    private fun nameBefore(words: List<Word>): Guess<Party>? {
        val marked = words.firstOrNull { it.ending != Ending.NONE }
        val stop = minOf(s.counts.minOfOrNull { it.at } ?: Int.MAX_VALUE, itemUsed.minOfOrNull { it.at } ?: Int.MAX_VALUE)
        val before = words.takeWhile { it.at < stop }
        val found = if (marked != null) words.takeWhile { it.at <= marked.at } else before.ifEmpty { if (itemUsed.isEmpty() && s.counts.size <= 1 && s.weight == null) words else emptyList() }
        return unknownName(found.take(3))
    }

    private fun Guess<Party>?.wordsOf(from: List<Word>): Set<Word> =
        if (this == null || sure != null || options.isNotEmpty()) emptySet() else (1..from.size).map { from.take(it) }.lastOrNull { nameOf(it) == words }.orEmpty().toSet()

    // ---- Items ----

    private fun findItem(words: List<Word>): Guess<Product>? {
        class Hit(val item: ItemName, val used: Map<Word, Double>) { val score = used.values.sum() }
        val hits = goods.mapNotNull { g -> Hit(g, words.associateWith { it.likeItem(g) }.filterValues { it >= ITEM_CLOSE }).takeIf { it.used.isNotEmpty() } }
        val best = hits.maxByOrNull { it.score } ?: return null
        twoItems = hits.any { h -> h.used.none { it.key in best.used } && h.used.values.any { it >= SURE } }
        var near = hits.filter { it.score >= best.score - .1 && it.used.keys == best.used.keys || it.score >= best.score - .02 }
        itemUsed = best.used.keys

        fun full(h: Hit) = listOf(h.item.en, h.item.ta).any { name -> name.isNotEmpty() && name.all { part -> h.used.keys.any { w -> w.like(part) >= SURE || w.sounds.any { part in sameThing[it].orEmpty().map(::soundOf) } } } }
        // Said the whole name of one item: "sugar" is Sugar, not Sugar candy.
        near.filter(::full).let { if (it.isNotEmpty()) near = it }
        s.weight?.let { w ->
            val sizes = near.filter { it.item.product.unit == SellUnit.PIECE && sizeOf(it.item.product.sizeLabel) == w }
            val loose = near.filter { it.item.product.unit != SellUnit.PIECE }
            if (sizes.isNotEmpty()) near = sizes else if (loose.isNotEmpty()) near = loose
        }
        s.paise.firstOrNull()?.let { p -> near.filter { it.item.product.unit == SellUnit.PIECE && it.item.product.pricePaise == p }.let { if (it.isNotEmpty()) near = it } }
        // A figure that belongs to the name or the size: "5 star", "horlicks 500".
        val figures = near.first().item.figures + listOfNotNull(sizeOf(near.first().item.product.sizeLabel)?.let { it.milli * 1000 })
        counts.firstOrNull { it.spoken.pack == null && it.spoken.milli in figures && (it.spoken.milli in near.first().item.figures || counts.size > 1) }?.let { counts = counts - it }

        val ordered = near.sortedWith(compareByDescending<Hit> { it.score }.thenByDescending { it.item.product.stockMilli > 0 }.thenBy { it.item.product.nameEn.length }).map { it.item.product }
        val clear = near.size == 1 && near[0].used.values.average() >= SURE && (words - itemUsed).none { leftover(it) }
        return Guess(ordered.first().takeIf { clear }, ordered.take(8), nameOf(words.filter { it in itemUsed }))
    }

    /** A word beside the item that nothing explains, such as "bread" in "milk bread" when the shop only has milk. */
    private fun leftover(w: Word) = w.ending == Ending.NONE && !(s.has(Sign.CREDIT) && personAt.isEmpty() && w.at < itemUsed.minOf { it.at })

    // ---- Text ----

    private fun originalOf(w: Word, bare: Boolean = false): String {
        val plain = if (bare) w.bare else w.token.text
        val start = original.indexOf(plain, ignoreCase = true)
        val shown = if (start >= 0) original.substring(start, start + plain.length) else plain
        return if (isTamil(shown)) shown else shown.replaceFirstChar { it.uppercase() }
    }

    private fun askedText(): String? {
        val kept = (s.words - personAt.toSet()).joinToString(" ") { it.token.text }.ifEmpty { return null }
        return kept.replaceFirstChar { it.uppercase() }
    }
}

/** "500 g", "1 litre" as thousandths of a kg or litre. */
fun sizeOf(label: String): Spoken? = if (label.isBlank()) null else readSentence(label).weight

/** A quantity of one product: [countMilli] of [pack], or of the smallest unit when [pack] is null. */
data class Amount(val countMilli: Long, val pack: Pack? = null) {
    val qtyMilli get() = if (pack == null) countMilli else countMilli * pack.holdsMilli / ONE
}

/**
 * What the customer pays for [amount]: a whole pack may cost less than its pieces, and a part of a
 * kilo goes to the nearest rupee, the same as on the item's own screen. Null when no price is set.
 */
fun priceFor(product: Product, amount: Amount): Long? {
    val each = amount.pack?.pricePaise
    val exact = if (each != null) amountFor(each, amount.countMilli) else amountFor(product.pricePaise, amount.qtyMilli)
    if (exact <= 0) return null
    return if (amount.countMilli % ONE == 0L) exact else ((exact + 50) / 100 * 100).coerceAtLeast(100)
}

/**
 * Turns what was said into a quantity of [product]. Null when it does not fit: "one saram" of something without a
 * saram, or "250 gram" of a 1 kg packet. [selling] lets a bare name mean one and money mean "that much worth".
 */
fun amountOf(product: Product, packs: List<Pack>, count: Spoken?, weight: Spoken?, paise: Long?, selling: Boolean): Amount? {
    fun packOf(kind: PackKind?) = packs.firstOrNull { it.kind == kind }
    val loose = product.unit != SellUnit.PIECE
    if (count?.pack != null) {
        val pack = packOf(count.pack)
        val result = when {
            pack != null -> Amount(count.milli, pack)
            loose && weight != null -> Amount(count.milli * weight.milli / ONE)
            loose -> null
            count.pack == PackKind.PACKET -> Amount(count.milli)
            count.pack == PackKind.DOZEN -> Amount(count.milli * 12)
            else -> null
        }
        return result?.takeIf { it.qtyMilli > 0 && (loose || it.qtyMilli % ONE == 0L) }
    }
    if (loose) return when {
        weight != null -> Amount(weight.milli * (count?.milli ?: ONE) / ONE)
        count != null -> Amount(count.milli)
        selling && paise != null -> Amount(qtyForAmount(paise, product.pricePaise))
        else -> null
    }?.takeIf { it.qtyMilli > 0 }
    if (weight != null) {
        val size = sizeOf(product.sizeLabel)?.takeIf { it.weight == weight.weight && it.milli > 0 && weight.milli % it.milli == 0L } ?: return null
        return Amount((weight.milli / size.milli) * (count?.milli ?: ONE))
    }
    if (count != null) return Amount(count.milli).takeIf { it.countMilli > 0 && it.countMilli % ONE == 0L }
    if (!selling) return null
    if (paise != null && product.pricePaise > 0 && paise > product.pricePaise) return if (paise % product.pricePaise == 0L) Amount(paise / product.pricePaise * ONE) else null
    return Amount(ONE)
}

/** The money for the whole sale when it was said, or null to use the shelf price. "10 rupee biscuit 2" says the price of one. */
fun saidTotal(product: Product, amount: Amount?, paise: Long?): Long? =
    paise?.takeUnless { product.unit == SellUnit.PIECE && it == product.pricePaise && amount != null && amount.qtyMilli > ONE }
