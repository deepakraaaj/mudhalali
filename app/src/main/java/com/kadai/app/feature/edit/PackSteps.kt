package com.kadai.app.feature.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.map
import com.kadai.app.R
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.ONE
import com.kadai.app.domain.parseRupees
import com.kadai.app.domain.qty
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.label

/** How a bigger pack is drawn. */
fun PackKind.shape(): PackShape = when (this) {
    PackKind.SARAM -> PackShape.SARAM
    PackKind.TRAY -> PackShape.TRAY
    PackKind.SACK -> PackShape.SACK
    PackKind.TIN -> PackShape.TIN
    PackKind.JAR -> PackShape.JAR
    PackKind.PACKET -> PackShape.BAG
    PackKind.BUNDLE, PackKind.DOZEN, PackKind.BOX -> PackShape.BOX
}

/** "160 sachets", "25 kg": an amount in the smallest unit. */
@Composable
internal fun amountText(milli: Long, d: Draft): String = when {
    d.unit != SellUnit.PIECE -> "${milli.qty()} ${stringResource(d.unit.label())}"
    d.shape == PackShape.SARAM || d.packs.any { it.kind == PackKind.SARAM } || d.editRow?.kind == PackKind.SARAM -> stringResource(R.string.edit_sachets, milli.qty())
    else -> stringResource(R.string.edit_pieces, milli.qty())
}

/** "1 box = 10 saram = 160 sachets". */
@Composable
internal fun chainText(d: Draft, rows: List<PackRow>, i: Int): String = chain(rows, i).map { (kind, milli) ->
    if (kind == null) amountText(milli, d) else "${milli.qty()} ${stringResource(kind.label())}"
}.joinToString(" = ")

@Composable
internal fun ColumnScope.PacksStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    Body {
        if (d.packs.isNotEmpty()) Column(Modifier.clip(Card).background(Ink.line), Arrangement.spacedBy(1.dp)) {
            d.packs.forEachIndexed { i, row ->
                PaperRow(onClick = { on.editPack(i) }) {
                    PackSign(row.kind.shape(), Modifier.size(48.dp))
                    Column(Modifier.weight(1f)) {
                        Text(chainText(d, d.packs, i), style = MaterialTheme.typography.titleMedium)
                        val price = if (row.price.isEmpty()) "" else "₹" + row.price
                        if (price.isNotEmpty() || row.barcode.isNotEmpty()) Text(listOf(price, row.barcode).filter { it.isNotEmpty() }.joinToString("   "), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
                    }
                    IconButton({ on.set(d.withoutPack(i)) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.delete), tint = Ink.soft) }
                }
            }
        }
        Text(stringResource(if (d.packs.isEmpty()) R.string.edit_pack_first else R.string.edit_pack_another), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Ink.soft)
        Column(Modifier.clip(Card).background(Ink.paper).padding(6.dp)) {
            for (row in listOf(PackKind.SARAM, PackKind.BOX, PackKind.PACKET, PackKind.BUNDLE, PackKind.DOZEN, PackKind.TRAY, PackKind.SACK, PackKind.TIN, PackKind.JAR).chunked(3)) Row {
                for (kind in row) Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { on.newPack(kind) }.padding(vertical = 10.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                ) {
                    PackSign(kind.shape(), Modifier.size(44.dp))
                    Text(stringResource(kind.label()), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
    Bottom { BigButton(stringResource(R.string.edit_ok), on::next) }
}

private enum class PackPart { INSIDE, PRICE, CODE }

/** One bigger pack. The three tiles say what the number keys are for. */
@Composable
internal fun ColumnScope.PackStep(ui: EditUi, showMoney: Boolean, on: EditActions) {
    val d = ui.draft
    val row = d.editRow ?: return
    val rows = d.packsWithEdit()
    var part by rememberSaveable { mutableStateOf(PackPart.INSIDE) }
    fun set(new: PackRow) = on.set(d.copy(editRow = new))
    val kind = stringResource(row.kind.label())
    val whole = holds(rows, d.editIndex)
    // Changing a saram also changes the boxes made of it, so all of them are checked.
    val problem = packProblem(rows, d.editIndex) ?: rows.indices.firstNotNullOfOrNull { i -> packProblem(rows, i).takeIf { it == PackProblem.TOO_BIG || it == PackProblem.SAME_SIZE } }

    Typing({
        Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(Ink.paper, Card).padding(14.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            PackSign(row.kind.shape(), Modifier.size(64.dp))
            Text(if (row.countMilli == 0L) "1 $kind = ?" else chainText(d, rows, d.editIndex), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
    }) {
        if (whole > 0) WarningLine(priceWarning(parseRupees(row.price) ?: 0, d.mrpPaise, d.costPaise.takeIf { showMoney }, whole))
        when (problem) {
            PackProblem.NOT_BIGGER -> Notice(stringResource(R.string.edit_not_bigger), Ink.redText)
            PackProblem.NOT_WHOLE -> Unit
            PackProblem.SAME_SIZE -> Notice(stringResource(R.string.edit_same_size), Ink.redText)
            PackProblem.TOO_BIG -> Notice(stringResource(R.string.edit_too_big), Ink.redText)
            PackProblem.EMPTY, null -> Unit
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PartTile(stringResource(R.string.edit_inside), if (row.countMilli == 0L) "–" else row.countMilli.qty(), part == PackPart.INSIDE, Modifier.weight(1f)) { part = PackPart.INSIDE }
            PartTile(stringResource(R.string.edit_pack_price), if (row.price.isEmpty()) "–" else "₹${row.price}", part == PackPart.PRICE, Modifier.weight(1f)) { part = PackPart.PRICE }
            PartTile(stringResource(R.string.edit_code), if (row.barcode.isEmpty()) "–" else "…" + row.barcode.takeLast(4), part == PackPart.CODE, Modifier.weight(1f)) { part = PackPart.CODE }
        }
        when (part) {
            PackPart.INSIDE -> {
                if (d.editIndex > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in (0 until minOf(d.editIndex, d.packs.size)).reversed()) Choice(stringResource(d.packs[i].kind.label()), row.of == i, { set(row.copy(of = i)) }, Modifier.height(48.dp))
                    Choice(stringResource(if (d.unit == SellUnit.PIECE) R.string.edit_piece else d.unit.label()), row.of == null, { set(row.copy(of = null)) }, Modifier.height(48.dp))
                }
                KeyPad(if (row.countMilli == 0L) "" else (row.countMilli / ONE).toString(), { set(row.copy(countMilli = (it.toLongOrNull() ?: 0) * ONE)) }, decimals = 0, maxDigits = 4)
            }
            PackPart.PRICE -> KeyPad(row.price, { set(row.copy(price = it)) })
            PackPart.CODE -> {
                CodeText(row.barcode) { set(row.copy(barcode = "")) }
                LineButton(stringResource(R.string.edit_code_photo), on::camera, Modifier.fillMaxWidth(), Icons.Rounded.PhotoCamera)
                KeyPad(row.barcode, { set(row.copy(barcode = it)) }, decimals = 0, maxDigits = 14, keepZeros = true)
            }
        }
    }
    // A sack of 12.5 kg read from a bill stays as it is. The keys here only type whole numbers.
    Bottom { BigButton(stringResource(R.string.edit_ok), on::acceptPack, enabled = problem == null || problem == PackProblem.NOT_WHOLE) }
}

@Composable
private fun PartTile(title: String, value: String, picked: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(12.dp)).background(if (picked) Ink.brand else Ink.paper).selectable(picked, role = Role.Tab, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(title, style = MaterialTheme.typography.labelSmall, color = if (picked) Color.White else Ink.soft, maxLines = 1)
    Text(value, style = MaterialTheme.typography.titleLarge, color = if (picked) Color.White else Ink.dark, maxLines = 1)
}
