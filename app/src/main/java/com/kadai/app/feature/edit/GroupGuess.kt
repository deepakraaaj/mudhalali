package com.kadai.app.feature.edit

import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.setup.StarterItem
import com.kadai.app.feature.setup.quotes

private fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length > 1 && !it[0].isDigit() }

/** Guesses an item's group from its name, going by the ready list. Null when that is not clear. [branded] also holds the brands: "Kurkure" alone is a snack. */
class GroupGuess(items: List<StarterItem>, branded: List<StarterItem> = emptyList()) {
    private val list = items.distinctBy { it.aisle to it.nameEn }
    private val names = list.flatMap { i -> listOf(i.nameEn, i.nameTa).map { words(it).toSet() to i.aisle } }.filter { it.first.isNotEmpty() }
    /** For each word, how many items of each group have it. */
    private val seen: Map<String, Map<Aisle, Int>> = list.flatMap { i -> words("${i.nameEn} ${i.nameTa} ${i.brand}").distinct().map { it to i.aisle } }
        .groupBy({ it.first }, { it.second }).mapValues { (_, aisles) -> aisles.groupingBy { it }.eachCount() }

    private val makers = branded.filter { it.brand.isNotEmpty() }.groupBy { words(it.brand).toSet() }.mapValues { (_, all) -> all.map { it.aisle }.distinct().singleOrNull() }

    operator fun invoke(name: String): Aisle? = byItem(name) ?: words(name.replace(quotes, "")).let { said ->
        makers.entries.filter { it.key.isNotEmpty() && said.containsAll(it.key) }.map { it.value }.distinct().singleOrNull()
    }

    private fun byItem(name: String): Aisle? {
        val known = words(name).filter { it in seen }
        // What a thing is comes last, in Tamil and in English: "rice bran oil" is oil.
        val last = known.lastOrNull() ?: return null
        val inside = names.filter { (name, _) -> last in name && known.containsAll(name) }
        val longest = inside.maxOfOrNull { it.first.size }
        inside.filter { it.first.size == longest }.map { it.second }.distinct().singleOrNull()?.let { return it }

        val score = HashMap<Aisle, Double>()
        for (word in known) {
            val total = seen.getValue(word).values.sum()
            // One item alone proves little.
            if (total > 1) for ((aisle, n) in seen.getValue(word)) score.merge(aisle, (if (word == last) 2.0 else 1.0) * n / total, Double::plus)
        }
        val best = score.maxByOrNull { it.value } ?: return null
        return best.key.takeIf { best.value >= .6 * (known.size + 1) }
    }
}

/** [typed] the way it is already written on the shelf, so "tata" and "Tata" do not become two brands. */
fun knownBrand(typed: String, brands: List<String>): String = cleanText(typed, 40).let { clean -> brands.firstOrNull { it.equals(clean, ignoreCase = true) } ?: clean }
