package com.kadai.app.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import com.kadai.app.R
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.Product
import com.kadai.app.data.SOON_DAYS
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.PackSize
import com.kadai.app.domain.breakDown
import com.kadai.app.domain.qty

/** Words for stock and dates, the same everywhere. The Resources versions work outside Compose. */

fun PackKind.label(): Int = when (this) {
    PackKind.PACKET -> R.string.pack_packet
    PackKind.SARAM -> R.string.pack_saram
    PackKind.BUNDLE -> R.string.pack_bundle
    PackKind.DOZEN -> R.string.pack_dozen
    PackKind.TRAY -> R.string.pack_tray
    PackKind.BOX -> R.string.pack_box
    PackKind.SACK -> R.string.pack_sack
    PackKind.TIN -> R.string.pack_tin
    PackKind.JAR -> R.string.pack_jar
}

fun SellUnit.label(): Int = when (this) {
    SellUnit.PIECE -> R.string.unit_piece
    SellUnit.KG -> R.string.unit_kg
    SellUnit.LITRE -> R.string.unit_litre
}

/** "14", "12.5 kg", or with packs "3 saram + 4". */
fun Resources.stock(stockMilli: Long, unit: SellUnit, packs: List<Pack> = emptyList()): String {
    val b = breakDown(stockMilli, packs.map { PackSize(it.kind, it.holdsMilli) })
    val suffix = if (unit == SellUnit.PIECE) "" else " " + getString(unit.label())
    val parts = b.packs.map { (kind, n) -> "$n ${getString(kind.label())}" }
    return if (parts.isEmpty()) b.looseMilli.qty() + suffix
    else (parts + listOfNotNull(b.looseMilli.takeIf { it > 0 }?.let { it.qty() + suffix })).joinToString(" + ")
}

/** "Expired", "Today", "26 days", "4 months". */
fun Resources.daysLeft(expiryDay: Long, today: Long): String {
    val left = (expiryDay - today).toInt()
    return when {
        left < 0 -> getString(R.string.expired)
        left == 0 -> getString(R.string.today)
        left <= 60 -> getQuantityString(R.plurals.days, left, left)
        else -> (left / 30).let { getQuantityString(R.plurals.months, it, it) }
    }
}

@Composable @ReadOnlyComposable
fun stockText(product: Product, packs: List<Pack> = emptyList()): String = LocalResources.current.stock(product.stockMilli, product.unit, packs)

@Composable @ReadOnlyComposable
fun daysLeftText(expiryDay: Long, today: Long): String = LocalResources.current.daysLeft(expiryDay, today)

/** Dot colour for an expiry date: red from three days, amber within a month, otherwise green. */
fun expiryColor(expiryDay: Long?, today: Long): Color = when {
    expiryDay == null -> Ink.line
    expiryDay - today <= 3 -> Ink.red
    expiryDay - today <= SOON_DAYS -> Ink.amber
    else -> Ink.green
}

/** The name in the app's language first. The second is the other language, or null when there is none. */
fun Product.names(language: String): Pair<String, String?> =
    if (language == "ta" && nameTa.isNotBlank()) nameTa to nameEn.ifBlank { null } else nameEn to nameTa.ifBlank { null }
