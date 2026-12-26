package com.kadai.app.feature.voice

/* Spoken numbers in Tamil, English and Tamil typed in English letters. Values are thousandths, like all quantities. */

private fun table(vararg rows: Pair<Long, String>) = buildMap { for ((n, words) in rows) for (w in words.split(' ')) put(soundOf(w), n) }

private val ones = table(
    0L to "பூஜ்யம் பூஜ்ஜியம் சைபர் zero", 1L to "ஒன்று ஒன்னு ஒண்ணு ஒரு ஒன்றே ஒன்னே ஒண்ணே one",
    2L to "இரண்டு ரெண்டு ரண்டு இரண்டே ரெண்டே two", 3L to "மூன்று மூணு மூனு மூன்றே மூணே three",
    4L to "நான்கு நாலு நான்கே நாலே four", 5L to "ஐந்து அஞ்சு ஐந்தே அஞ்சே five", 6L to "ஆறு ஆறே six",
    7L to "ஏழு ஏழே seven", 8L to "எட்டு எட்டே eight", 9L to "ஒன்பது ஒம்பது ஒன்பதே nine",
)
private val teens = table(
    10L to "பத்து ten", 11L to "பதினொன்று பதினொன்னு பதினொண்ணு eleven", 12L to "பன்னிரண்டு பன்னிரெண்டு பன்னெண்டு twelve",
    13L to "பதின்மூன்று பதிமூன்று பதிமூணு thirteen", 14L to "பதினான்கு பதினாலு fourteen", 15L to "பதினைந்து பதினஞ்சு fifteen",
    16L to "பதினாறு sixteen", 17L to "பதினேழு seventeen", 18L to "பதினெட்டு eighteen", 19L to "பத்தொன்பது பத்தொம்பது nineteen",
)
private val tens = table(
    20L to "இருபது இருபத்தி twenty", 30L to "முப்பது முப்பத்தி thirty", 40L to "நாற்பது நாப்பது நாற்பத்தி நாப்பத்தி forty",
    50L to "ஐம்பது அம்பது ஐம்பத்தி அம்பத்தி fifty", 60L to "அறுபது அறுபத்தி sixty", 70L to "எழுபது எழுபத்தி seventy",
    80L to "எண்பது எம்பது எண்பத்தி எம்பத்தி eighty", 90L to "தொண்ணூறு தொன்னூறு தொண்ணூற்றி தொண்ணூத்தி ninety",
)
private val hundreds = table(
    100L to "நூறு நூற்றி நூத்தி நூற்று", 200L to "இருநூறு இருநூற்றி இருநூத்தி", 300L to "முந்நூறு முன்னூறு முன்னூத்தி", 400L to "நானூறு நானூத்தி",
    500L to "ஐநூறு ஐந்நூறு அஞ்சூறு ஐநூத்தி", 600L to "அறுநூறு அறுநூத்தி", 700L to "எழுநூறு எழுநூத்தி", 800L to "எண்ணூறு எண்ணூத்தி",
    900L to "தொள்ளாயிரம் தொள்ளாயிரத்தி", 1000L to "ஆயிரம் ஆயிரத்து ஆயிரத்தி", 2000L to "இரண்டாயிரம் ரெண்டாயிரம் ரெண்டாயிரத்தி", 3000L to "மூவாயிரம் மூணாயிரம்",
    4000L to "நாலாயிரம் நான்காயிரம்", 5000L to "ஐயாயிரம் அஞ்சாயிரம்", 10000L to "பத்தாயிரம்",
)
private val whole = ones + teens + tens + hundreds
private val fractions = buildMap {
    for (w in listOf("அரை", "ara", "half")) put(soundOf(w), 500L)
    for (w in listOf("கால்", "quarter")) put(soundOf(w), 250L)
    for (w in listOf("முக்கால்", "threequarter")) put(soundOf(w), 750L)
}
private val oneAsArticle = setOf(soundOf("ஒரு"), soundOf("one"))
/** First part of joined words: "இருபத்தஞ்சு", "நூற்றைம்பது". */
private val stems = listOf(
    "irupat" to 20L, "mupat" to 30L, "narpat" to 40L, "napat" to 40L, "aimpat" to 50L, "ampat" to 50L, "arupat" to 60L, "elupat" to 70L,
    "enpat" to 80L, "empat" to 80L, "tonut" to 90L, "irunut" to 200L, "nut" to 100L,
)

internal sealed interface Num {
    data class Whole(val n: Long) : Num
    data class Part(val milli: Long) : Num
    /** "ஒன்றரை": already complete. */
    data class Done(val milli: Long) : Num
    /** English "hundred", "thousand": multiplies what came before. */
    data class Times(val n: Long) : Num
}

internal fun numberWord(sound: String): Num? {
    if (sound == soundOf("hundred")) return Num.Times(100)
    if (sound == soundOf("thousand")) return Num.Times(1000)
    fractions[sound]?.let { return Num.Part(it) }
    whole[sound]?.let { return Num.Whole(it) }
    for (part in listOf("mukal", "arai", "kal")) if (sound.endsWith(part)) {
        val head = sound.removeSuffix(part)
        (ones[head] ?: ones[head + "u"])?.let { return Num.Done(it * 1000 + fractions.getValue(part)) }
    }
    for ((stem, n) in stems) if (sound.startsWith(stem)) {
        val rest = sound.removePrefix(stem)
        val add = listOf(rest, rest.drop(1)).firstNotNullOfOrNull { if (n < 100) ones[it] else whole[it]?.takeIf { v -> v < 100 } }
        if (add != null && add > 0) return Num.Whole(n + add)
    }
    return null
}

/** Reads the number starting at [from]. Returns its value in thousandths and how many words it used. */
internal fun readNumber(words: List<Token>, from: Int): Pair<Long, Int>? {
    var i = from
    val first = words[i]
    if (first.digits != null) {
        val next = words.getOrNull(i + 1)?.let { if (it.digits == null) numberWord(it.sound) else null }
        return when (next) {
            is Num.Part -> first.digits + next.milli to 2
            is Num.Times -> first.digits * next.n to 2
            else -> first.digits to 1
        }
    }
    when (val n = numberWord(first.sound)) {
        is Num.Done -> return n.milli to 1
        is Num.Part -> return n.milli to 1
        is Num.Times -> return n.n * 1000 to 1
        null -> return null
        is Num.Whole -> Unit
    }
    var sum = 0L
    var group = 0L
    while (i < words.size && words[i].digits == null) {
        val joined = words[i].text == "and"
        val at = if (!joined) i else if (words.getOrNull(i + 1)?.text == "a") i + 2 else i + 1
        val n = words.getOrNull(at)?.takeIf { it.digits == null && i > from || !joined }?.let { numberWord(it.sound) } ?: break
        when (n) {
            is Num.Whole -> {
                val fits = group == 0L || (group % 100 == 0L && n.n < 100) || (group >= 20 && group % 10 == 0L && n.n in 1..9) || (group % 1000 == 0L && n.n < 1000)
                if (i > from && !fits) break
                group += n.n
            }
            is Num.Times -> if (n.n == 1000L) { sum += maxOf(group, 1) * 1000; group = 0 } else group = maxOf(group, 1) * n.n
            is Num.Part -> {
                // "ஒரு அரை கிலோ" and "one half" mean half, "one and a half" does not.
                val article = !joined && at == from + 1 && first.sound in oneAsArticle
                return (if (article) 0 else (sum + group) * 1000) + n.milli to at + 1 - from
            }
            is Num.Done -> break
        }
        i = at + 1
    }
    return (sum + group) * 1000 to i - from
}
