package com.kadai.app.feature.brain

import com.kadai.app.R
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** [leadDays] before the day is when buying should start. [photos] show the first of the [items], in the same order. */
enum class Festival(val title: Int, val items: Int, val leadDays: Long, vararg val photos: String) {
    NEW_YEAR(R.string.brain_fest_new_year, R.string.brain_fest_new_year_items, 7),
    PONGAL(R.string.brain_fest_pongal, R.string.brain_fest_pongal_items, 21, "raw_rice", "jaggery", "moong_dal"),
    THAI_POOSAM(R.string.brain_fest_poosam, R.string.brain_fest_poosam_items, 7, "jaggery"),
    RAMZAN(R.string.brain_fest_ramzan, R.string.brain_fest_ramzan_items, 35, "basmati", "sugar"),
    TAMIL_NEW_YEAR(R.string.brain_fest_tamil_new_year, R.string.brain_fest_tamil_new_year_items, 7, "jaggery", "toor_dal"),
    BAKRID(R.string.brain_fest_bakrid, R.string.brain_fest_bakrid_items, 10, "basmati", "gold_winner"),
    SCHOOL(R.string.brain_fest_school, R.string.brain_fest_school_items, 21, "group_biscuit"),
    AADI(R.string.brain_fest_aadi, R.string.brain_fest_aadi_items, 10, "jaggery"),
    AADI_PERUKKU(R.string.brain_fest_perukku, R.string.brain_fest_perukku_items, 7, "raw_rice", "jaggery", "roasted_groundnut"),
    VINAYAGAR(R.string.brain_fest_vinayagar, R.string.brain_fest_vinayagar_items, 10, "jaggery", "chickpea_black"),
    AYUDHA(R.string.brain_fest_ayudha, R.string.brain_fest_ayudha_items, 14, "roasted_gram", "jaggery", "chickpea_black"),
    DEEPAVALI(R.string.brain_fest_deepavali, R.string.brain_fest_deepavali_items, 30, "sugar", "gold_winner"),
    KARTHIGAI(R.string.brain_fest_karthigai, R.string.brain_fest_karthigai_items, 14, "jaggery"),
    CHRISTMAS(R.string.brain_fest_christmas, R.string.brain_fest_christmas_items, 14, "sugar", "basmati"),
}

/** [exact]: [from] is the day. Otherwise it falls somewhere from [from] to [to]. */
data class Coming(val festival: Festival, val from: Long, val to: Long, val exact: Boolean) {
    val startDay get() = from - festival.leadDays
}

/** From the Tamil Nadu government's holiday list for the year. Add a year only when its list is out. */
private val announced: Map<Int, Map<Festival, LocalDate>> = mapOf(
    2027 to mapOf(
        Festival.PONGAL to LocalDate.of(2027, 1, 15), Festival.THAI_POOSAM to LocalDate.of(2027, 1, 22),
        Festival.RAMZAN to LocalDate.of(2027, 3, 10), Festival.BAKRID to LocalDate.of(2027, 5, 17),
        Festival.VINAYAGAR to LocalDate.of(2027, 9, 4), Festival.AYUDHA to LocalDate.of(2027, 10, 8),
        Festival.DEEPAVALI to LocalDate.of(2027, 10, 28),
    ),
)

/** The next [count] festivals from [today], soonest first. */
fun festivalsAhead(today: Long, count: Int): List<Coming> {
    val year = LocalDate.ofEpochDay(today).year
    return Festival.entries.mapNotNull { f -> (year..year + 1).flatMap { datesIn(f, it) }.filter { it.to >= today }.minByOrNull { it.from } }
        .sortedBy { it.from }.take(count)
}

private fun datesIn(f: Festival, year: Int): List<Coming> {
    fun day(month: Int, day: Int) = LocalDate.of(year, month, day).toEpochDay()
    fun between(m1: Int, d1: Int, m2: Int, d2: Int) = listOf(Coming(f, day(m1, d1), day(m2, d2), false))
    fun on(month: Int, d: Int) = listOf(Coming(f, day(month, d), day(month, d), true))
    announced[year]?.get(f)?.let {
        // The two that wait for the moon can still move by a day.
        val moon = if (f == Festival.RAMZAN || f == Festival.BAKRID) 1L else 0L
        return listOf(Coming(f, it.toEpochDay() - moon, it.toEpochDay() + moon, moon == 0L))
    }
    return when (f) {
        Festival.NEW_YEAR -> on(1, 1)
        Festival.TAMIL_NEW_YEAR -> on(4, 14)
        Festival.CHRISTMAS -> on(12, 25)
        Festival.PONGAL -> between(1, 14, 1, 15)
        Festival.THAI_POOSAM -> between(1, 14, 2, 13)
        Festival.RAMZAN -> islamic(f, year, 10, 1)
        Festival.BAKRID -> islamic(f, year, 12, 10)
        Festival.SCHOOL -> between(6, 1, 6, 12)
        Festival.AADI -> between(7, 16, 7, 18)
        Festival.AADI_PERUKKU -> between(8, 2, 8, 4)
        Festival.VINAYAGAR -> between(8, 20, 9, 20)
        Festival.AYUDHA -> between(9, 20, 10, 24)
        Festival.DEEPAVALI -> between(10, 16, 11, 15)
        // Full moon in the month of Karthigai. Not on the government list, so never shown as exact.
        Festival.KARTHIGAI -> between(11, 17, 12, 15)
    }
}

/** The calendar gives the day within a day or two; the moon decides. */
private fun islamic(f: Festival, year: Int, month: Int, dayOfMonth: Int): List<Coming> {
    val first = HijrahDate.from(LocalDate.of(year, 1, 1)).get(ChronoField.YEAR)
    return (first..first + 1).map { HijrahDate.of(it, month, dayOfMonth).toEpochDay() }
        .filter { LocalDate.ofEpochDay(it).year == year }.map { Coming(f, it - 1, it + 1, false) }
}
