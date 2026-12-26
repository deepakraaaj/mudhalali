package com.kadai.app.feature.edit

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Icecream
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Soap
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.kadai.app.R
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.Photo

private fun aisleOf(name: String) = Aisle.entries.firstOrNull { it.name == name }

/** Where the item stands and who makes it: two lines of a white block. */
@Composable
internal fun GroupLines(d: Draft, on: EditActions) {
    val aisle = aisleOf(d.category)
    Line(Icons.Rounded.Category, stringResource(R.string.edit_group), stringResource(aisle?.label ?: R.string.edit_group_none), art = aisle) { on.go(Step.GROUP) }
    Line(Icons.Rounded.BookmarkBorder, stringResource(R.string.edit_brand), d.brand) { on.go(Step.BRAND) }
}

/** The same pictures as the front of the shelf. One tap chooses. */
@Composable
internal fun ColumnScope.GroupStep(ui: EditUi, on: EditActions) = LazyVerticalGrid(
    GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    items(listOf<Aisle?>(null) + Aisle.entries, { it?.name ?: "none" }) { aisle ->
        val picked = aisleOf(ui.draft.category) == aisle
        Column(
            Modifier.fillMaxWidth().clip(Card).background(if (picked) Ink.brand else Ink.paper).selectable(picked, role = Role.RadioButton) { on.chooseGroup(aisle?.name.orEmpty()) }.padding(8.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            GroupArt(aisle, Modifier.size(66.dp))
            Box(Modifier.heightIn(min = 36.dp), Alignment.Center) {
                Text(
                    stringResource(aisle?.label ?: R.string.edit_group_none), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (picked) Color.White else Ink.dark, textAlign = TextAlign.Center, maxLines = 2,
                )
            }
        }
    }
}

@Composable
internal fun GroupArt(aisle: Aisle?, modifier: Modifier) {
    val icon = groupIcon(aisle)
    if (icon == null) Photo("group_${aisle!!.name.lowercase()}", modifier.clip(RoundedCornerShape(12.dp)).background(Ink.paper))
    else Box(modifier.background(Ink.brandSoft, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.fillMaxSize(.52f), Ink.brand) }
}

/** The same signs as the shelf, for groups without a photo yet. Null when there is one. */
private fun groupIcon(aisle: Aisle?): ImageVector? = when (aisle) {
    null -> Icons.Rounded.Inventory2
    Aisle.MILLET -> Icons.Rounded.Grain
    Aisle.BAKERY -> Icons.Rounded.BakeryDining
    Aisle.SWEET -> Icons.Rounded.Icecream
    Aisle.TEA -> Icons.Rounded.Coffee
    Aisle.DRINK -> Icons.Rounded.LocalDrink
    Aisle.PICKLE -> Icons.Rounded.SoupKitchen
    Aisle.DRYFRUIT -> Icons.Rounded.Spa
    Aisle.VEG -> Icons.Rounded.Eco
    Aisle.FRUIT -> Icons.Rounded.ShoppingBasket
    Aisle.BATH -> Icons.Rounded.Soap
    Aisle.WASH -> Icons.Rounded.LocalLaundryService
    Aisle.CLEAN -> Icons.Rounded.CleaningServices
    Aisle.POOJA -> Icons.Rounded.LocalFireDepartment
    Aisle.STATIONERY -> Icons.Rounded.EditNote
    Aisle.BABY -> Icons.Rounded.ChildCare
    Aisle.HOME -> Icons.Rounded.Lightbulb
    else -> null
}

@Composable
internal fun ColumnScope.BrandStep(ui: EditUi, on: EditActions) {
    val d = ui.draft
    val focus = LocalFocusManager.current
    Body {
        Field(d.brand, { on.set(d.copy(brand = it)) }, stringResource(R.string.edit_brand_new), max = 40) { focus.clearFocus() }
        LineButton(stringResource(R.string.edit_say), on::listen, Modifier.fillMaxWidth(), Icons.Rounded.Mic)
        if (ui.brands.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            for (brand in ui.brands) Choice(brand, brand == d.brand, { on.chooseBrand(brand) }, Modifier.heightIn(min = 48.dp))
            Choice(stringResource(R.string.edit_brand_none), d.brand.isEmpty(), { on.chooseBrand("") }, Modifier.heightIn(min = 48.dp))
        }
    }
    Bottom { BigButton(stringResource(R.string.edit_ok), on::next) }
}
