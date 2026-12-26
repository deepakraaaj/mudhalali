package com.kadai.app.feature.voice

import java.text.Normalizer

/*
 * Tamil script writes one letter for p/b, t/d, k/g and s/j/ch, so "ரவி" and "Ravi", "ப்ரூ" and "Bru" are compared
 * by a rough spelling of how they sound.
 */

private val consonants = mapOf(
    'க' to "k", 'ங' to "n", 'ச' to "s", 'ஜ' to "s", 'ஞ' to "n", 'ட' to "t", 'ண' to "n", 'த' to "t", 'ந' to "n", 'ப' to "p",
    'ம' to "m", 'ய' to "y", 'ர' to "r", 'ல' to "l", 'வ' to "v", 'ழ' to "l", 'ள' to "l", 'ற' to "r", 'ன' to "n", 'ஷ' to "s",
    'ஸ' to "s", 'ஶ' to "s", 'ஹ' to "h",
)
private val vowelSigns = mapOf(
    'ா' to "a", 'ி' to "i", 'ீ' to "i", 'ு' to "u", 'ூ' to "u", 'ெ' to "e", 'ே' to "e", 'ை' to "ai", 'ொ' to "o", 'ோ' to "o", 'ௌ' to "au", '்' to "",
)
private val vowels = mapOf(
    'அ' to "a", 'ஆ' to "a", 'இ' to "i", 'ஈ' to "i", 'உ' to "u", 'ஊ' to "u", 'எ' to "e", 'ஏ' to "e", 'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "o", 'ஔ' to "au", 'ஃ' to "",
)
/** Longer spellings first: they are replaced in this order. */
private val latin = listOf(
    "agenc" to "asens", "tch" to "s", "ch" to "s", "sh" to "s", "ck" to "k", "ph" to "p", "th" to "t", "dh" to "t", "kh" to "k", "gh" to "k", "bh" to "p",
    "zh" to "l", "ee" to "i", "ea" to "i", "oo" to "u", "ou" to "u", "x" to "ks", "ce" to "se", "ci" to "si", "cy" to "si",
    "c" to "k", "q" to "k", "g" to "k", "b" to "p", "d" to "t", "j" to "s", "z" to "s", "f" to "p", "w" to "v",
)

fun isTamil(text: String) = text.any { it in '\u0B80'..'\u0BFF' }

fun soundOf(word: String): String {
    val w = Normalizer.normalize(word.lowercase(), Normalizer.Form.NFC)
    val out = if (isTamil(w)) tamilSound(w.replace("ற்ற", "த்த")) else {
        val e = if (w.length > 3 && w.endsWith("e") && w[w.length - 2] !in "aeiou") w.dropLast(1) else w
        latin.fold(e) { s, (from, to) -> s.replace(from, to) }
            .let { if (it.length > 2 && it.endsWith("y") && it[it.length - 2] !in VOWELS) it.dropLast(1) + "i" else it }
    }
    return out.filterIndexed { i, c -> i == 0 || out[i - 1] != c }
}

private fun tamilSound(w: String) = buildString {
    for ((i, c) in w.withIndex()) {
        val hard = consonants[c]
        if (hard != null) { append(hard); if (w.getOrNull(i + 1) !in vowelSigns) append('a') }
        else append(vowels[c] ?: vowelSigns[c] ?: c.toString())
    }
}

private const val VOWELS = "aeiou"

/**
 * 1 for the same sound, lower as they differ. A helping vowel inside a word ("கிருஷ்ணன்", "Krishnan") costs little; the last
 * vowel costs a full letter because it is what tells Raja from Raju and Selvi from Selva.
 */
fun alike(a: String, b: String): Double {
    if (a == b) return 1.0
    if (a.isEmpty() || b.isEmpty()) return 0.0
    fun soft(s: String, i: Int) = s[i] in VOWELS && i < s.length - 1
    var above = DoubleArray(b.length + 1)
    for (j in b.indices) above[j + 1] = above[j] + if (soft(b, j)) .25 else 1.0
    for (i in a.indices) {
        val row = DoubleArray(b.length + 1)
        val drop = if (soft(a, i)) .25 else 1.0
        row[0] = above[0] + drop
        for (j in b.indices) {
            val swap = if (a[i] == b[j]) 0.0 else if (soft(a, i) && soft(b, j)) .5 else 1.0
            row[j + 1] = minOf(above[j] + swap, above[j + 1] + drop, row[j] + if (soft(b, j)) .25 else 1.0)
        }
        above = row
    }
    return 1 - above[b.length] / maxOf(a.length, b.length)
}

enum class Ending { NONE, TO, FROM }

private val tamilEndings = listOf(
    Triple("கிட்டேருந்து", "", Ending.FROM), Triple("கிட்டருந்து", "", Ending.FROM), Triple("கிட்டே", "", Ending.FROM), Triple("கிட்ட", "", Ending.FROM),
    Triple("யிடம்", "", Ending.FROM), Triple("விடம்", "", Ending.FROM), Triple("ிடம்", "்", Ending.FROM),
    Triple("வுக்கு", "", Ending.TO), Triple("ுக்கு", "்", Ending.TO), Triple("க்கு", "", Ending.TO),
    Triple("யோட", "", Ending.NONE), Triple("வோட", "", Ending.NONE), Triple("ோட", "்", Ending.NONE),
)
private val latinEndings = listOf(
    Triple("kitta", "", Ending.FROM), Triple("kitte", "", Ending.FROM), Triple("kita", "", Ending.FROM),
    Triple("vukku", "", Ending.TO), Triple("ukku", "", Ending.TO), Triple("kku", "", Ending.TO),
)

/** "ரவிக்கு" is ரவி and TO, "குமார்கிட்ட" is குமார் and FROM. Unchanged when there is no such ending. */
fun withoutEnding(word: String): Pair<String, Ending> {
    val low = word.lowercase()
    for ((end, put, kind) in if (isTamil(low)) tamilEndings else latinEndings) {
        if (low.endsWith(end) && word.length - end.length >= 2) return (word.dropLast(end.length) + put) to kind
    }
    return word to Ending.NONE
}
