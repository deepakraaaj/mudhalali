package com.kadai.app.feature.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.kadai
import com.kadai.app.ui.Ink
import com.kadai.app.ui.Page
import com.kadai.app.ui.Photo
import com.kadai.app.ui.daysLeftText
import com.kadai.app.ui.priceStyle
import java.time.LocalDate

@Composable
fun FestivalsScreen(nav: NavController) {
    val today = kadai().shop.today()
    Festivals(today, festivalsAhead(today, Festival.entries.size)) { nav.popBackStack() }
}

/** "Friday, 15 January" when sure, "around 10 March" or "October or November" when not. */
@Composable
internal fun festivalDate(c: Coming): String {
    val locale = appLocale
    val from = LocalDate.ofEpochDay(c.from)
    val to = LocalDate.ofEpochDay(c.to)
    return when {
        c.exact -> dateWords(c.from, locale, "EEEE, d MMMM")
        c.to - c.from <= 4 -> stringResource(R.string.brain_fest_around, dateWords((c.from + c.to) / 2, locale))
        from.month == to.month -> dateWords(c.from, locale, "LLLL")
        else -> stringResource(R.string.brain_fest_or, dateWords(c.from, locale, "LLLL"), dateWords(c.to, locale, "LLLL"))
    }
}

@Composable
fun Festivals(today: Long, list: List<Coming>, onBack: () -> Unit = {}) = Page(stringResource(R.string.brain_festivals), onBack, Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp)) {
        itemsIndexed(list, { _, c -> c.festival.name }) { i, c ->
            if (i > 0) RowLine()
            Column(Modifier.slab(i == 0, i == list.lastIndex).fillMaxWidth().background(Ink.paper).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CalendarLeaf(c)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(c.festival.title), style = MaterialTheme.typography.titleLarge)
                        Text(if (c.exact) dateWords(c.from, appLocale, "EEEE") else festivalDate(c), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
                        if (!c.exact && c.to - c.from > 4) Text(stringResource(R.string.brain_fest_not_sure), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
                    }
                    if (c.exact) Text(daysLeftText(c.from, today), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
                }
                Goods(c.festival)
                if (today < c.from) BuyFrom(c, today) // on the day itself it is too late to buy for it
            }
        }
    }
}

@Composable
private fun BuyFrom(c: Coming, today: Long) {
    val started = today >= c.startDay
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ShoppingCart, null, Modifier.size(20.dp), if (started) Ink.amberText else Ink.soft)
        Text(
            if (started) stringResource(R.string.brain_fest_now) else stringResource(R.string.brain_fest_start, dateWords(c.startDay, appLocale)),
            style = if (started) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, color = if (started) Ink.amberText else Ink.soft,
        )
    }
}

/** What sells for it: the ones we have photos of as pictures, the rest in words. */
@Composable
internal fun Goods(f: Festival) {
    val names = stringResource(f.items).split(", ").mapIndexed { i, name -> if (i <= f.photos.size) name.replaceFirstChar { it.uppercase() } else name }
    val rest: @Composable (Modifier) -> Unit = { Text(names.drop(f.photos.size).joinToString(", "), it, style = MaterialTheme.typography.bodyMedium, color = Ink.soft) }
    if (f.photos.size == 1) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        GoodsPhoto(f.photos[0], names[0]); rest(Modifier.weight(1f))
    } else {
        if (f.photos.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { f.photos.forEachIndexed { i, photo -> GoodsPhoto(photo, names[i]) } }
        rest(Modifier)
    }
}

@Composable
private fun GoodsPhoto(photo: String, name: String) = Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Photo(photo, Modifier.size(68.dp))
    Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
}

/** Like a leaf of the wall calendar in every shop. The day number is left out when it is not known. */
@Composable
internal fun CalendarLeaf(c: Coming) = Column(Modifier.width(60.dp).clip(RoundedCornerShape(12.dp)).background(Ink.brandSoft), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
        dateWords(c.from, appLocale, "LLL"), Modifier.fillMaxWidth().background(Ink.brand).padding(vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall, color = Color.White, textAlign = TextAlign.Center, maxLines = 1,
    )
    Box(Modifier.height(42.dp), Alignment.Center) {
        val day = LocalDate.ofEpochDay((c.from + c.to) / 2).dayOfMonth
        Text(if (c.exact) day.toString() else if (c.to - c.from <= 4) "~$day" else "?", style = priceStyle(if (c.exact) 30.sp else 26.sp, Ink.brand))
    }
}
