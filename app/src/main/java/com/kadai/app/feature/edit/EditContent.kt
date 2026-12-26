package com.kadai.app.feature.edit

import com.kadai.app.ui.names
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.map
import com.kadai.app.R
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.rupees
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.shelf.HoldsAsk
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.daysLeftText
import com.kadai.app.ui.label
import com.kadai.app.ui.priceStyle
import com.kadai.app.ui.stock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun EditContent(ui: EditUi, showMoney: Boolean, on: EditActions) = Page(
    stringResource(
        when (ui.step) {
            Step.PICTURE -> if (ui.draft.hasPhoto) R.string.edit_photo else R.string.edit_picture_q
            Step.NAME -> R.string.edit_name_q
            Step.PRICE -> R.string.edit_price_q
            Step.QTY -> if (ui.adding) R.string.edit_came_q else R.string.edit_qty_q
            Step.ALL -> if (ui.isNew) R.string.edit_all_new else R.string.edit_all
            Step.PACKS, Step.PACK -> R.string.edit_packs_q
            Step.MRP -> R.string.edit_mrp_q
            Step.COST -> R.string.edit_cost_q
            Step.EXPIRY -> R.string.edit_expiry_q
            Step.CODE -> R.string.edit_code
            Step.GROUP -> R.string.edit_group_q
            Step.BRAND -> R.string.edit_brand_q
            Step.FIND -> R.string.edit_find
        },
    ),
    on::back, Modifier.fillMaxSize(),
) {
    if (ui.isNew && Step.ALL !in ui.trail) Progress(NEW_STEPS.indexOf(ui.step))
    when (ui.step) {
        Step.PICTURE -> PictureStep(ui, on)
        Step.NAME -> NameStep(ui, on)
        Step.PRICE -> PriceStep(ui, showMoney, on)
        Step.QTY -> QtyStep(ui, showMoney, on)
        Step.ALL -> AllStep(ui, showMoney, on)
        Step.PACKS -> PacksStep(ui, on)
        Step.PACK -> PackStep(ui, showMoney, on)
        Step.MRP -> MrpStep(ui, on)
        Step.COST -> CostStep(ui, on)
        Step.EXPIRY -> ExpiryStep(ui, on)
        Step.CODE -> CodeStep(ui, on)
        Step.GROUP -> GroupStep(ui, on)
        Step.BRAND -> BrandStep(ui, on)
        // A whole screen of its own, opened by EditRoute.
        Step.FIND -> Unit
    }
}

/** How far along a new item is. Nothing for the optional questions. */
@Composable
private fun Progress(at: Int) {
    if (at < 0) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
        repeat(4) { Box(Modifier.weight(1f).height(4.dp).background(if (it <= at) Ink.brand else Ink.line, RoundedCornerShape(2.dp))) }
    }
}

/** What is being typed on top, filling whatever the keys below leave free. Scrolls when the phone is short. */
@Composable
internal fun ColumnScope.Typing(top: @Composable () -> Unit, keys: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.weight(1f)) {
    val room = constraints.maxHeight
    Layout(
        listOf(top, { Column(Modifier.padding(horizontal = 14.dp).padding(top = 12.dp), Arrangement.spacedBy(10.dp), content = keys) }), Modifier.verticalScroll(rememberScrollState()),
    ) { (above, below), given ->
        val under = below.single().measure(given.copy(minHeight = 0))
        val over = above.single().measure(given.copy(minHeight = (room - under.height).coerceAtLeast(0)))
        layout(given.maxWidth, over.height + under.height) { over.place(0, 0); under.place(0, over.height) }
    }
}

internal val Card = RoundedCornerShape(16.dp)

/** The item, with its photo if there is one, and what is being typed about it. */
@Composable
internal fun Stand(product: Product, value: @Composable ColumnScope.() -> Unit) = Row(
    Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(Ink.paper, Card).heightIn(min = 112.dp).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    if (product.photoPath != null || product.picture.isNotEmpty()) PackArt(product, Modifier.size(112.dp))
    Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        val name = listOf(product.names(LocalConfiguration.current.locales[0].language).first, product.sizeLabel).filter { it.isNotBlank() }.joinToString("  ")
        if (name.isNotEmpty()) Text(name, style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        value()
    }
}

/** Scrolls when the phone is short. The main button always stays in reach. */
@Composable
internal fun ColumnScope.Body(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), content = content)

@Composable
internal fun Bottom(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) { content() }

/** "Next" while adding a new item, "OK" when one line was opened from the list. */
@Composable
private fun EditUi.nextLabel(empty: Boolean = false) = stringResource(if (Step.ALL in trail || step !in NEW_STEPS) R.string.edit_ok else if (empty) R.string.edit_later else R.string.edit_next)

/** A picture over a word. */
@Composable
fun IconTile(icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = Column(
    modifier.clip(RoundedCornerShape(14.dp)).background(Ink.brandSoft).clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(horizontal = 4.dp, vertical = 8.dp),
    Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(25.dp), Ink.brand)
    Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Ink.brand, textAlign = TextAlign.Center, maxLines = 2)
}

/** The three ways to get a photo, side by side. */
@Composable
fun PhotoWays(onFind: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
    val each = Modifier.weight(1f).fillMaxHeight()
    IconTile(Icons.Rounded.ImageSearch, stringResource(R.string.edit_find), onFind, each)
    IconTile(Icons.Rounded.PhotoCamera, stringResource(R.string.edit_camera), onCamera, each)
    IconTile(Icons.Rounded.PhotoLibrary, stringResource(R.string.edit_gallery), onGallery, each)
}

@Composable
private fun ColumnScope.PictureStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    val find = { on.go(Step.FIND) }
    if (d.hasPhoto) {
        Box(Modifier.weight(1f).padding(horizontal = 14.dp).fillMaxWidth().background(Ink.paper, Card)) {
            // Each new photo settles into its place.
            key(d.photoPath, d.picture) {
                val size = remember { Animatable(.88f) }
                LaunchedEffect(Unit) { size.animateTo(1f, tween(260)) }
                PackArt(d.product(), Modifier.align(Alignment.Center).padding(16.dp).widthIn(max = 300.dp).aspectRatio(1f).graphicsLayer { scaleX = size.value; scaleY = size.value })
            }
            IconButton({ on.set(d.withoutPhoto()) }, Modifier.align(Alignment.TopEnd).size(52.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.edit_photo_remove), tint = Ink.soft) }
        }
        Shapes(ui, on, Modifier.padding(horizontal = 14.dp).padding(top = 10.dp))
        PhotoWays(find, on::camera, on::gallery, Modifier.padding(horizontal = 14.dp).padding(top = 10.dp))
        Bottom { BigButton(ui.nextLabel(), on::next) }
    } else {
        Typing({
            Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(Ink.paper, Card).padding(16.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Box(Modifier.padding(bottom = 10.dp).size(104.dp).background(Ink.brandSoft, CircleShape), Alignment.Center) { Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(50.dp), Ink.brand) }
                BigButton(stringResource(R.string.edit_find), find, icon = Icons.Rounded.ImageSearch)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    IconTile(Icons.Rounded.PhotoCamera, stringResource(R.string.edit_camera), on::camera, Modifier.weight(1f).fillMaxHeight())
                    IconTile(Icons.Rounded.PhotoLibrary, stringResource(R.string.edit_gallery), on::gallery, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }) {
            Shapes(ui, on)
        }
        Bottom { LineButton(if (Step.ALL in ui.trail) stringResource(R.string.edit_ok) else stringResource(R.string.edit_photo_later), on::next, Modifier.fillMaxWidth().heightIn(min = 60.dp)) }
    }
}

/** Asked with a photo too: a jar or a strip is counted and filled in its own way. */
@Composable
private fun Shapes(ui: EditUi, on: EditActions, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    val d = ui.draft
    Text(stringResource(R.string.edit_look), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { for (shape in PackShape.entries) ShapeChoice(shape, d.shape == shape) {
        // An open sack is nearly always sold by weight.
        val unit = if (shape == PackShape.SACK && ui.isNew) SellUnit.KG else if (d.shape == PackShape.SACK && ui.isNew) SellUnit.PIECE else d.unit
        on.set(d.copy(shape = shape, unit = unit))
    } }
}

/** How it is packed. A small sign of it stands in for the photo. */
@Composable
private fun ShapeChoice(shape: PackShape, picked: Boolean, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(12.dp)).background(if (picked) Ink.brand else Ink.paper).selectable(picked, role = Role.RadioButton, onClick = onClick).width(66.dp).padding(vertical = 7.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
) {
    PackSign(shape, Modifier.size(36.dp))
    val word = when (shape) {
        PackShape.BAG -> R.string.pack_packet
        PackShape.BOX -> R.string.pack_box
        PackShape.JAR -> R.string.edit_jar
        PackShape.BOTTLE -> R.string.edit_bottle
        PackShape.SARAM -> R.string.pack_saram
        PackShape.SACK -> R.string.pack_sack
        PackShape.TIN -> R.string.pack_tin
        PackShape.TRAY -> R.string.pack_tray
    }
    Text(stringResource(word), style = MaterialTheme.typography.labelSmall, color = if (picked) Color.White else Ink.dark, maxLines = 1)
}

@Composable
private fun ColumnScope.NameStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    val tamilFirst = LocalConfiguration.current.locales[0].language == "ta"
    // Opened from the list there is time for all of it. While adding, one name is enough.
    var all by rememberSaveable { mutableStateOf(Step.ALL in ui.trail) }
    val focus = LocalFocusManager.current
    Body {
        ui.suggestion?.let { SuggestionCard(it, on::takeSuggestion) }
        val tamil = @Composable { Field(d.nameTa, { on.set(d.copy(nameTa = it)) }, stringResource(R.string.edit_name_ta)) { focus.clearFocus() } }
        val english = @Composable { Field(d.nameEn, { on.set(d.copy(nameEn = it)) }, stringResource(R.string.edit_name_en)) { focus.clearFocus() } }
        if (tamilFirst) tamil() else english()
        LineButton(stringResource(R.string.edit_say), on::listen, Modifier.fillMaxWidth(), Icons.Rounded.Mic)
        if (ui.heard.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (name in ui.heard) Choice(name, name == d.nameTa || name == d.nameEn, { on.useName(name) }, Modifier.heightIn(min = 48.dp))
        }
        // The other name shows by itself when a suggestion or the voice filled it in.
        val other = all || (if (tamilFirst) d.nameEn else d.nameTa).isNotEmpty()
        if (other) { if (tamilFirst) english() else tamil() }
        Field(d.size, { on.set(d.copy(size = it)) }, stringResource(R.string.edit_size), max = 20) { focus.clearFocus() }
        if (Step.ALL !in ui.trail && (d.hasName || d.category.isNotEmpty())) Column(Modifier.clip(Card).background(Ink.line), Arrangement.spacedBy(1.dp)) { GroupLines(d, on) }
        if (!other) MoreLink(stringResource(if (tamilFirst) R.string.edit_more_names_ta else R.string.edit_more_names_en), Icons.Rounded.Add) { all = true }
    }
    Bottom { BigButton(ui.nextLabel(), on::next, enabled = d.hasName) }
}

@Composable
private fun SuggestionCard(s: Suggestion, onTake: () -> Unit) = Column(Modifier.fillMaxWidth().background(Ink.paper, Card).padding(14.dp), Arrangement.spacedBy(10.dp)) {
    Column {
        Text(s.name, style = MaterialTheme.typography.titleLarge)
        if (s.size.isNotEmpty()) Text(s.size, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
    }
    LineButton(stringResource(R.string.edit_this_one), onTake, Modifier.fillMaxWidth(), Icons.Rounded.Check)
    Text("Open Food Facts", style = MaterialTheme.typography.labelSmall, color = Ink.soft)
}

/** A white line to write on, with its name above it. */
@Composable
internal fun Field(text: String, onText: (String) -> Unit, label: String, max: Int = 60, onDone: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val writing by touch.collectIsFocusedAsState()
    BasicTextField(
        text, { onText(it.take(max)) }, Modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.titleLarge, cursorBrush = SolidColor(Ink.brand), interactionSource = touch,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onDone() },
    ) { line ->
        Column(Modifier.background(Ink.paper, Card).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = if (writing) Ink.brand else Ink.soft)
            line()
        }
    }
}

/** A quiet way to something optional. */
@Composable
private fun MoreLink(text: String, icon: ImageVector, onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).height(48.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) { Icon(icon, null, Modifier.size(22.dp), Ink.soft); Text(text, style = MaterialTheme.typography.titleSmall, color = Ink.soft) }

@Composable
internal fun WarningLine(warning: PriceWarning?) {
    if (warning != null) Notice(stringResource(if (warning == PriceWarning.ABOVE_MRP) R.string.edit_above_mrp else R.string.edit_below_cost), if (warning == PriceWarning.ABOVE_MRP) Ink.redText else Ink.amberText)
}

@Composable
internal fun Notice(text: String, color: Color) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Rounded.Warning, null, Modifier.size(22.dp), color)
    Text(text, style = MaterialTheme.typography.titleSmall, color = color)
}

@Composable
private fun BigAmount(text: String) = Text(if (text.isEmpty()) "₹ –" else "₹$text", style = priceStyle(if (text.length > 6) 38.sp else 60.sp, if (text.isEmpty()) Ink.soft else Ink.dark), maxLines = 1)

@Composable
private fun oneOf(unit: SellUnit) = stringResource(R.string.edit_one, stringResource(if (unit == SellUnit.PIECE) R.string.edit_piece else unit.label()))

@Composable
private fun ColumnScope.PriceStep(ui: EditUi, showMoney: Boolean, on: EditActions) {
    val d = ui.draft
    Typing({ Stand(d.product()) { BigAmount(d.price) } }) {
        WarningLine(priceWarning(d.pricePaise, d.mrpPaise, d.costPaise.takeIf { showMoney }))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (unit in SellUnit.entries) Choice(oneOf(unit), d.unit == unit, { if (unit != d.unit) on.set(d.copy(unit = unit, qty = "")) }, Modifier.weight(1f).height(48.dp))
        }
        KeyPad(d.price, { on.set(d.copy(price = it)) })
    }
    Bottom { BigButton(ui.nextLabel(d.price.isEmpty()), on::next) }
}

/** The smallest unit and every pack, to say what a number or a price is about. */
@Composable
private fun PackChoices(d: Draft, picked: Int?, onPick: (Int?) -> Unit) {
    if (d.packs.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(if (d.unit == SellUnit.PIECE) R.string.edit_piece else d.unit.label()), picked == null, { onPick(null) }, Modifier.height(48.dp))
        d.packs.forEachIndexed { i, row -> Choice(stringResource(row.kind.label()), picked == i, { onPick(i) }, Modifier.height(48.dp)) }
    }
}

@Composable
private fun ColumnScope.QtyStep(ui: EditUi, showMoney: Boolean, on: EditActions) {
    val d = ui.draft
    val name = stringResource(d.qtyOf?.let { d.packs[it].kind.label() } ?: d.unit.label())
    val tooMany = d.qtyMilli > MOST_QTY
    ui.asksHolds?.let { holder -> return Typing({ Stand(d.product()) {} }) { HoldsAsk(holder, { on.holdsIs(null) }) { on.holdsIs(it) } } }
    Typing({
        Stand(d.product()) {
            Text(d.qty.ifEmpty { "–" }, style = priceStyle(60.sp, if (d.qty.isEmpty()) Ink.soft else Ink.dark), maxLines = 1)
            if (d.qtyOf != null || d.unit != SellUnit.PIECE) Text(if (d.qtyOf == null || d.qtyMilli == 0L) name else "${d.qty} $name = ${amountText(d.qtyMilli, d)}", style = MaterialTheme.typography.titleSmall, color = Ink.soft, textAlign = TextAlign.Center, maxLines = 2)
        }
    }) {
        if (tooMany) Notice(stringResource(R.string.edit_too_big), Ink.redText)
        if (ui.adding && showMoney) Choice(if (d.cost.isEmpty()) stringResource(R.string.edit_cost) else stringResource(R.string.edit_cost) + " ₹" + d.cost + packOf(d, d.costOf), false, { on.go(Step.COST) }, Modifier.height(48.dp), icon = Icons.Rounded.CurrencyRupee)
        if (!ui.adding && Step.ALL !in ui.trail) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            val each = Modifier.weight(1f).fillMaxHeight()
            IconTile(Icons.Rounded.CalendarMonth, d.expiryDay?.let { dateText(it) } ?: stringResource(R.string.edit_expiry), { on.go(Step.EXPIRY) }, each)
            if (d.packs.isEmpty()) IconTile(Icons.Rounded.Inventory2, stringResource(R.string.edit_packs), { on.go(Step.PACKS) }, each)
            IconTile(Icons.Rounded.MoreHoriz, stringResource(R.string.edit_more), { on.go(Step.ALL) }, each)
        }
        PackChoices(d, d.qtyOf) { on.set(d.copy(qtyOf = it, qty = if (it == null) d.qty else d.qty.substringBefore('.'))) }
        KeyPad(d.qty, { on.set(d.copy(qty = it)) }, decimals = if (d.unit == SellUnit.PIECE || d.qtyOf != null) 0 else 3, maxDigits = 5)
    }
    Bottom {
        when {
            ui.adding && ui.asksExpiry -> BigButton(stringResource(R.string.edit_next), { on.go(Step.EXPIRY) }, enabled = d.qtyMilli > 0 && !tooMany)
            ui.adding -> BigButton(stringResource(R.string.edit_add), { on.save() }, enabled = d.qtyMilli > 0 && !tooMany && !ui.busy)
            Step.ALL in ui.trail -> BigButton(stringResource(R.string.edit_ok), on::next, enabled = !tooMany)
            else -> BigButton(stringResource(R.string.edit_put), { on.save() }, enabled = !tooMany && !ui.busy)
        }
    }
}

@Composable
private fun packOf(d: Draft, pack: Int?) = if (pack == null) "" else " / " + stringResource(d.packs[pack].kind.label())

@Composable
private fun ColumnScope.AllStep(ui: EditUi, showMoney: Boolean, on: EditActions) {
    val d = ui.draft
    val res = LocalResources.current
    val (ta, en) = productNames(d.nameTa, d.nameEn)
    val names = if (LocalConfiguration.current.locales[0].language == "ta" && ta.isNotEmpty()) ta to en.takeIf { it != ta } else en to ta.takeIf { it != en && it.isNotEmpty() }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 2.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().clip(Card).background(Ink.paper).padding(14.dp), Arrangement.spacedBy(12.dp)) {
            val stock = if (ui.isNew) "" else stringResource(R.string.shelf_in_stock) + " " + res.stock(ui.stockMilli, d.unit, toPacks(d.packs))
            if (d.hasPhoto) Row(Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.edit_photo)) { on.go(Step.PICTURE) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                PackArt(d.product(), Modifier.size(104.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    PriceTag(d.pricePaise, size = 40.sp)
                    if (stock.isNotEmpty()) Text(stock, style = MaterialTheme.typography.titleMedium, color = Ink.soft, maxLines = 2)
                }
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(24.dp), Ink.soft)
            } else {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    PriceTag(d.pricePaise, size = 40.sp)
                    Text(stock, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Ink.soft, textAlign = TextAlign.End, maxLines = 2)
                }
                PhotoWays({ on.go(Step.FIND) }, on::camera, on::gallery)
            }
        }
        Column(Modifier.clip(Card).background(Ink.line), Arrangement.spacedBy(1.dp)) {
            Line(Icons.Rounded.TextFields, stringResource(R.string.edit_name), names.first, listOfNotNull(names.second, d.size.ifBlank { null }).joinToString("  ")) { on.go(Step.NAME) }
            Line(Icons.Rounded.Sell, stringResource(R.string.edit_price), if (d.pricePaise > 0) d.pricePaise.rupees() else "", oneOf(d.unit)) { on.go(Step.PRICE) }
            WarningRow(priceWarning(d.pricePaise, d.mrpPaise, d.costPaise.takeIf { showMoney }))
            if (ui.isNew) {
                Line(Icons.Rounded.Add, stringResource(R.string.edit_qty), if (d.qtyMilli > 0) res.stock(d.qtyMilli, d.unit, toPacks(d.packs)) else "") { on.go(Step.QTY) }
                Line(Icons.Rounded.CalendarMonth, stringResource(R.string.edit_expiry), d.expiryDay?.let { dateText(it) }.orEmpty()) { on.go(Step.EXPIRY) }
            }
            GroupLines(d, on)
            Line(Icons.Rounded.Inventory2, stringResource(R.string.edit_packs), "", d.packs.indices.map { chainText(d, d.packs, it) }.joinToString("\n")) { on.go(Step.PACKS) }
            Line(Icons.Rounded.LocalOffer, "MRP", d.mrpPaise?.rupees().orEmpty()) { on.go(Step.MRP) }
            if (showMoney) Line(Icons.Rounded.CurrencyRupee, stringResource(R.string.edit_cost), d.costPaise?.rupees().orEmpty(), if (d.costPaise != null) oneOf(d.unit) else "") { on.go(Step.COST) }
            Line(Icons.Rounded.QrCode, stringResource(R.string.edit_code), "", d.barcode) { on.go(Step.CODE) }
        }
        if (!ui.isNew) PaperRow(Modifier.clip(Card), on::delete) {
            Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(26.dp), Ink.redText)
            Text(stringResource(R.string.edit_delete), style = MaterialTheme.typography.titleMedium, color = Ink.redText)
        }
    }
    Bottom {
        when {
            ui.isNew -> BigButton(stringResource(R.string.edit_put), { on.save() }, enabled = d.hasName && !ui.busy)
            ui.changed -> BigButton(stringResource(R.string.save), { on.save() }, enabled = d.hasName && !ui.busy)
            else -> BigButton(stringResource(R.string.edit_add_stock), on::startAdding, icon = Icons.Rounded.Add)
        }
    }
}

@Composable
private fun WarningRow(warning: PriceWarning?) {
    if (warning != null) Box(Modifier.fillMaxWidth().background(Ink.paper).padding(horizontal = 18.dp, vertical = 10.dp)) { WarningLine(warning) }
}

/** One thing about the item. Tapping asks for just that. */
@Composable
internal fun Line(icon: ImageVector, title: String, value: String, more: String = "", art: Aisle? = null, onClick: () -> Unit) = PaperRow(onClick = onClick) {
    if (art != null) GroupArt(art, Modifier.size(40.dp)) else Icon(icon, null, Modifier.size(26.dp), Ink.soft)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (more.isNotEmpty()) Text(more, style = MaterialTheme.typography.bodyMedium, color = Ink.dark)
        if (value.isEmpty() && more.isEmpty()) Text("–", style = MaterialTheme.typography.titleMedium, color = Ink.soft)
    }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(26.dp), Ink.soft)
}

@Composable
private fun ColumnScope.MrpStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    Typing({ Stand(d.product()) { BigAmount(d.mrp) } }) {
        WarningLine(priceWarning(d.pricePaise, d.mrpPaise, null))
        KeyPad(d.mrp, { on.set(d.copy(mrp = it)) })
    }
    Bottom { BigButton(ui.nextLabel(), on::next) }
}

@Composable
private fun ColumnScope.CostStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    Typing({
        Stand(d.product()) {
            BigAmount(d.cost)
            val each = d.costPaise
            if (d.costOf != null && each != null) Text("${oneOf(d.unit)} = ${each.rupees()}", style = MaterialTheme.typography.titleSmall, color = Ink.soft)
        }
    }) {
        WarningLine(priceWarning(d.pricePaise, null, d.costPaise))
        PackChoices(d, d.costOf) { on.set(d.copy(costOf = it, cost = if (it == d.costOf) d.cost else "")) }
        KeyPad(d.cost, { on.set(d.copy(cost = it)) })
    }
    Bottom { BigButton(ui.nextLabel(), on::next) }
}

@Composable
internal fun dateText(day: Long): String = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMM yyyy", LocalConfiguration.current.locales[0]))

@Composable
private fun ColumnScope.ExpiryStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    val today = LocalDate.ofEpochDay(ui.today)
    val picked = d.expiryDay?.let { LocalDate.ofEpochDay(it) }
    var year by rememberSaveable { mutableIntStateOf((picked ?: today.plusMonths(1)).year) }
    var exact by rememberSaveable { mutableStateOf(false) }
    val locale: Locale = LocalConfiguration.current.locales[0]
    val monthName = remember(locale) { DateTimeFormatter.ofPattern("LLL", locale) }
    val month = picked?.takeIf { it.year == year }?.monthValue

    Typing({
        Stand(d.product()) {
            if (picked == null) Text("–", style = priceStyle(52.sp, Ink.soft))
            else {
                Text(dateText(d.expiryDay), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(daysLeftText(d.expiryDay, ui.today), style = MaterialTheme.typography.titleSmall, color = if (picked < today) Ink.redText else Ink.soft)
            }
        }
    }) {
        if (exact && month != null) {
            Tile(dateText(d.expiryDay).substringAfter(' '), true, Modifier.fillMaxWidth().height(48.dp)) { exact = false }
            for (week in (1..picked.lengthOfMonth()).chunked(7)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (day in week) Tile("$day", picked.dayOfMonth == day, Modifier.weight(1f).height(48.dp)) { on.set(d.copy(expiryDay = expiryOf(year, month, day))) }
                repeat(7 - week.size) { Box(Modifier.weight(1f)) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (y in today.year..today.year + 3) Choice("$y", y == year, { year = y }, Modifier.weight(1f).height(48.dp))
            }
            for (row in (1..12).chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in row) {
                    // Months gone by look faded, but old stock can still be put in truthfully.
                    val gone = year == today.year && m < today.monthValue
                    Tile(LocalDate.of(year, m, 1).format(monthName), month == m, Modifier.weight(1f).height(52.dp).alpha(if (gone) .4f else 1f)) { on.set(d.copy(expiryDay = expiryOf(year, m, null))) }
                }
            }
            if (month != null) MoreLink(stringResource(R.string.edit_exact), Icons.Rounded.CalendarMonth) { exact = true }
        }
        // Reading the date from a photo needs the stock to be in first.
        if (d.qtyMilli > 0 && picked == null) MoreLink(stringResource(R.string.edit_expiry_photo), Icons.Rounded.PhotoCamera) { on.save(openExpiry = true) }
        if (picked != null) MoreLink(stringResource(R.string.edit_no_date), Icons.Rounded.Close) { on.set(d.copy(expiryDay = null)); exact = false }
    }
    Bottom {
        if (ui.adding) BigButton(stringResource(if (picked == null) R.string.edit_add_no_date else R.string.edit_add), { on.save() }, enabled = !ui.busy)
        else BigButton(ui.nextLabel(), on::next)
    }
}

@Composable
internal fun Tile(text: String, picked: Boolean, modifier: Modifier, size: TextUnit = 16.sp, onClick: () -> Unit) = Box(
    modifier.clip(RoundedCornerShape(12.dp)).background(if (picked) Ink.brand else Ink.paper).selectable(picked, role = Role.RadioButton, onClick = onClick), Alignment.Center,
) { Text(text, style = MaterialTheme.typography.titleSmall.copy(fontSize = size), color = if (picked) Color.White else Ink.dark, maxLines = 1) }

@Composable
private fun ColumnScope.CodeStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    Typing({ Stand(d.product()) { CodeText(d.barcode) { on.set(d.copy(barcode = "")) } } }) {
        LineButton(stringResource(R.string.edit_code_photo), on::camera, Modifier.fillMaxWidth(), Icons.Rounded.PhotoCamera)
        KeyPad(d.barcode, { on.set(d.copy(barcode = it)) }, decimals = 0, maxDigits = 14, keepZeros = true)
    }
    Bottom { BigButton(ui.nextLabel(), on::next) }
}

@Composable
internal fun CodeText(code: String, onClear: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(code.ifEmpty { "–" }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, color = if (code.isEmpty()) Ink.soft else Ink.dark, maxLines = 2)
    if (code.isNotEmpty()) IconButton(onClear, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.delete), tint = Ink.soft) }
}
