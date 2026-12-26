package com.kadai.app.feature.voice

import com.kadai.app.data.PackKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.SellUnit
import java.text.Normalizer

/** One spoken word, or a figure when [digits] (thousandths) is set. */
internal class Token(val text: String, val digits: Long?, val sound: String)

/** How much was said. "250 gram" is 250 with [weight] KG, "2 saram" is 2000 with [pack] SARAM, a bare "2" is 2000. */
data class Spoken(val milli: Long, val weight: SellUnit? = null, val pack: PackKind? = null)

internal enum class Sign {
    CREDIT, GAVE, PAID, I_GAVE, THEY_GAVE, GOT, CAME, I_BOUGHT, BOUGHT, SOLD, PRICE, HOW_MUCH, IS_THERE, STOCK, OWE, TODAY, HOW, SALES,
    EXPENSE, ASKED, CASH, UPI, TO, FROM, BY,
}

/** Written in many ways because the phone's recogniser answers in either script. Compared by sound. */
private val signs: Map<String, Set<Sign>> = buildMap<String, MutableSet<Sign>> {
    fun add(sign: Sign, words: String) { for (w in words.split(' ')) getOrPut(soundOf(w)) { mutableSetOf() } += sign }
    add(Sign.CREDIT, "credit கிரெடிட் க்ரெடிட் கடன் கடனா கடனாக கடனுக்கு கடன்ல கடனில் kadanukku கணக்கு கணக்குல கணக்கில் account பற்று")
    add(Sign.GAVE, "gave கொடுத்தாச்சு குடுத்தாச்சு கொடுத்தது குடுத்தது கட்டியாச்சு")
    add(Sign.PAID, "paid pay payment பேமெண்ட்")
    add(Sign.I_GAVE, "கொடுத்தேன் குடுத்தேன் கொடுத்துட்டேன் குடுத்துட்டேன் கொடுத்திருக்கேன் தந்தேன் கட்டினேன் கட்டிட்டேன் கொடுத்தோம் குடுத்தோம்")
    add(
        Sign.THEY_GAVE,
        "கொடுத்தார் குடுத்தார் கொடுத்தாரு குடுத்தாரு கொடுத்தாங்க குடுத்தாங்க கொடுத்தார்கள் கொடுத்தான் குடுத்தான் கொடுத்தாள் கொடுத்தா குடுத்தா " +
            "கொடுத்துட்டார் குடுத்துட்டார் கொடுத்துட்டாரு குடுத்துட்டாரு கொடுத்துட்டாங்க குடுத்துட்டாங்க குடுத்துட்டான் தந்தார் தந்தாரு தந்தாங்க " +
            "கட்டினார் கட்டினாரு கட்டினாங்க கட்டிட்டார் கட்டிட்டாங்க",
    )
    add(Sign.GOT, "got received receive வரவு வாங்கியாச்சு கிடைச்சது")
    add(Sign.CAME, "came come arrived வந்தது வந்துச்சு வந்துச்சி வந்தாச்சு வந்திருக்கு வந்துருக்கு வந்துடுச்சு வந்துருச்சு இறக்கியாச்சு purchase purchased")
    add(Sign.I_BOUGHT, "வாங்கினேன் வாங்கிட்டேன் வாங்கியிருக்கேன் வாங்கினோம்")
    add(Sign.BOUGHT, "bought took வாங்கினார் வாங்கினாரு வாங்கினாங்க வாங்கினான் வாங்கிட்டார் வாங்கிட்டாங்க எடுத்தார் எடுத்தாங்க")
    add(Sign.SOLD, "sold sell வித்தாச்சு வித்துச்சு வித்தது விற்றது விற்றாச்சு வித்தேன் விற்றேன் வித்துட்டேன் வித்துடுச்சு வித்துருச்சு போச்சு")
    add(Sign.PRICE, "price rate cost விலை ரேட் ரேட்டு பிரைஸ்")
    add(Sign.HOW_MUCH, "much many எவ்வளவு எவ்ளோ எவளோ evvalavu evlo evalo எத்தனை")
    add(Sign.IS_THERE, "there have left available இருக்கா இருக்கு இருக்குதா இருக்கிறதா இருக்காங்க irukka iruka irukku iruku மிச்சம் மீதி")
    add(Sign.STOCK, "stock ஸ்டாக்")
    add(Sign.OWE, "owe owes owed owing balance due பாக்கி பேலன்ஸ் baaki")
    add(Sign.TODAY, "today இன்று இன்னைக்கு இன்னிக்கு இன்றைக்கு innaikku innikku innaiku inniku")
    add(Sign.HOW, "how what என்ன எப்படி yenna")
    add(Sign.SALES, "sales sale total business வியாபாரம் யாவாரம் விற்பனை சேல்ஸ் மொத்தம்")
    add(Sign.EXPENSE, "expense expenses spent spend செலவு செலவாச்சு செலவானது selavu")
    add(Sign.ASKED, "asked asking ask கேட்டாங்க கேட்டார் கேட்டாரு கேட்டார்கள் கேட்டான் கேட்டா கேட்கிறாங்க கேக்குறாங்க")
    add(Sign.CASH, "cash ரொக்கம் காசு கேஷ்")
    add(Sign.UPI, "upi gpay phonepe paytm ஜிபே யுபிஐ")
    add(Sign.TO, "to")
    add(Sign.FROM, "from இருந்து")
    add(Sign.BY, "by")
}

/** "ravi kitta" written apart. Compared by letters: it sounds like the name Geetha. */
private val fromWords = setOf("kitta", "kitte", "கிட்ட", "கிட்டே")

private val rupee = "rupee rupees rs rupai roobai ரூபாய் ரூபா ரூ ரூபாய்க்கு ரூபாக்கு ரூவா rubaikku ரூபீஸ் ருபாய்".split(' ').map(::soundOf).toSet() + "₹"
private val filler = (
    "a an the of for is are was were please me my worth some customer customers you do does did i we in it on at and now sir anna akka " +
        "கொஞ்சம் அண்ணா அண்ணன் அக்கா சார் பா ப்பா ங்க ல் லே எழுது எழுதிக்கோ போடு வை சொல்லு ஆச்சு ku kku க்கு கூட மட்டும் ஒருத்தர் வேணும் வேண்டும் நம்ம பணம் money"
    ).split(' ').map(::soundOf).toSet()

private class UnitWord(val perOne: Long, val weight: SellUnit?, val pack: PackKind?)

private val units: Map<String, UnitWord> = buildMap {
    fun add(perOne: Long, weight: SellUnit?, pack: PackKind?, words: String) { for (w in words.split(' ')) put(soundOf(w), UnitWord(perOne, weight, pack)) }
    add(1000, SellUnit.KG, null, "kilo kilos kg kgs kilogram கிலோ கேஜி கிலோவுக்கு")
    add(1, SellUnit.KG, null, "gram grams gm gms கிராம் கிராமு")
    add(1000, SellUnit.LITRE, null, "litre litres liter liters ltr l லிட்டர் லிட்டரு")
    add(1, SellUnit.LITRE, null, "ml மில்லி எம்எல் milli")
    add(1000, null, null, "piece pieces pcs பீஸ் பீசு bottle bottles பாட்டில் sachet sachets துண்டு")
    add(1000, null, PackKind.SARAM, "saram sarams saaram சரம் strip strips சரமா")
    add(1000, null, PackKind.PACKET, "packet packets pack packs பாக்கெட் பாக்கெட்டு பாக்கட் பேக்கெட் கவர் cover pocket")
    add(1000, null, PackKind.BOX, "box boxes பெட்டி பாக்ஸ் carton case கேஸ்")
    add(1000, null, PackKind.DOZEN, "dozen dozens டஜன் டசன்")
    add(1000, null, PackKind.BUNDLE, "bundle bundles கட்டு பண்டல்")
    add(1000, null, PackKind.TRAY, "tray trays அட்டை ட்ரே டிரே")
    add(1000, null, PackKind.SACK, "sack sacks bag bags மூட்டை moottai mootai moota சாக்கு சிப்பம்")
    add(1000, null, PackKind.TIN, "tin tins டின்")
    add(1000, null, PackKind.JAR, "jar jars dabba dappa ஜார் டப்பா டப்பாக்கள்")
}
private val egg = soundOf("முட்டை")

/** "g" sounds like "kg", and a sack (மூட்டை) like an egg (முட்டை); only the letters tell them apart. */
private fun unitOf(t: Token): UnitWord? = if (t.text == "g") units["kram"] else units[t.sound]?.takeIf { t.digits == null && (t.sound != egg || t.text.startsWith("மூ") || t.text.startsWith("moo")) }

private val tokenShape = Regex("""\d+(?:\.\d+)?|₹|[\p{L}\p{M}]+""")

internal fun tokens(text: String): List<Token> {
    var t = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase().replace(Regex("[\u200B-\u200D\u2060]"), "")
    t = t.map { if (it in '௦'..'௯') '0' + (it - '௦') else it }.joinToString("")
    t = t.replace("three quarter", "threequarter").replace(Regex("""(?<!\d)1/2|½"""), " half ").replace(Regex("""(?<!\d)1/4|¼"""), " quarter ")
        .replace(Regex("""(?<!\d)3/4|¾"""), " threequarter ").replace(Regex("""(?<=\d),(?=\d)"""), "").replace(Regex("['’]s\\b"), " ").replace("'", "")
    return tokenShape.findAll(t).map { m ->
        val w = m.value
        if (w[0].isDigit()) Token(w, (w.substringBefore('.').take(9).toLong() * 1000 + w.substringAfter('.', "").padEnd(3, '0').take(3).toLong()), w)
        else Token(w, null, soundOf(w))
    }.toList()
}

/** A name word that is neither number, unit nor helper: part of an item's or a person's name. */
internal class Word(val at: Int, val token: Token) {
    val bare: String
    val ending: Ending
    init { val (b, e) = withoutEnding(token.text); bare = b; ending = e }
    val sounds = listOf(token.sound, soundOf(bare)).distinct()
}

internal class Count(val at: Int, val spoken: Spoken, val used: Int)

internal class Sentence(
    val words: List<Word>, val counts: List<Count>, val weight: Spoken?, val paise: List<Long>, private val said: Map<Sign, Int>,
) {
    fun has(vararg s: Sign) = s.any { it in said }
    fun at(s: Sign) = said[s]
    val mode get() = if (has(Sign.UPI)) PayMode.UPI else PayMode.CASH
}

/** Sorts the words of one sentence. A word that is exactly someone's name in [names] stays a name, even when it also means something else. */
internal fun readSentence(text: String, names: Set<String> = emptySet()): Sentence {
    val all = tokens(text)
    val words = mutableListOf<Word>()
    val counts = mutableListOf<Count>()
    val paise = mutableListOf<Long>()
    val said = mutableMapOf<Sign, Int>()
    var weight: Spoken? = null
    var rupeeWaiting = false
    val figures = all.count { it.digits != null || numberWord(it.sound) != null }
    var i = 0
    while (i < all.size) {
        val t = all[i]
        // "Anju" is five and a name. With another number in the sentence it is the name.
        val isName = t.text in names && (figures > 1 || numberWord(t.sound) == null)
        val number = if (isName) null else readNumber(all, i) ?: joinedWithUnit(t)
        if (number != null) {
            val (milli, used) = number
            var next = i + used
            while (all.getOrNull(next)?.text in setOf("a", "of")) next++
            val after = all.getOrNull(next)
            val unit = if (used == 0) joinedUnit(t) else after?.let(::unitOf)
            when {
                unit != null -> {
                    val s = Spoken(milli * unit.perOne / 1000, unit.weight, unit.pack)
                    if (s.weight != null && weight == null) weight = s else counts += Count(i, s, next + 1 - i)
                    i = if (used == 0) i + 1 else next + 1
                }
                after != null && after.sound in rupee -> { paise += milli / 10; i = next + 1 }
                rupeeWaiting -> { paise += milli / 10; rupeeWaiting = false; i += used }
                else -> { counts += Count(i, Spoken(milli), used); i += used }
            }
            continue
        }
        val signs = signs[t.sound]
        val unit = unitOf(t)
        when {
            isName -> words += Word(i, t)
            t.sound in rupee -> rupeeWaiting = true
            t.text in fromWords -> said.putIfAbsent(Sign.FROM, i)
            signs != null -> for (s in signs) said.putIfAbsent(s, i)
            // "saram shampoo": one saram. "sugar kilo price": nothing to count.
            unit != null -> if (unit.pack != null) counts += Count(i, Spoken(1000, null, unit.pack), 1) else if (unit.weight != null && unit.perOne == 1000L) weight = weight ?: Spoken(1000, unit.weight)
            t.sound in filler -> Unit
            else -> words += Word(i, t)
        }
        i++
    }
    return Sentence(words, counts, weight, paise, said)
}

/** "அரைக்கிலோ", "arakilo": a number and its unit written as one word. */
private fun joinedWithUnit(t: Token): Pair<Long, Int>? = splitUnit(t)?.let { it.first to 0 }
private fun joinedUnit(t: Token): UnitWord? = splitUnit(t)?.second

private fun splitUnit(t: Token): Pair<Long, UnitWord>? {
    if (t.digits != null) return null
    for (name in listOf("kilo", "kiram", "litar", "saram", "tasan")) if (t.sound.endsWith(name) && t.sound.length > name.length) {
        val head = t.sound.removeSuffix(name)
        val n = numberWord(head) ?: numberWord(head.removeSuffix("k")) ?: continue
        val milli = when (n) { is Num.Whole -> n.n * 1000; is Num.Part -> n.milli; is Num.Done -> n.milli; is Num.Times -> n.n * 1000 }
        return milli to (units[name] ?: continue)
    }
    return null
}
