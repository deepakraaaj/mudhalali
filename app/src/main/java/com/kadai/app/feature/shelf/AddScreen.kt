package com.kadai.app.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.data.Product
import com.kadai.app.data.notCounted
import com.kadai.app.feature.setup.Aisle
import com.kadai.app.feature.setup.StarterItem
import com.kadai.app.feature.setup.find
import com.kadai.app.feature.setup.readBrands
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.shelfPrices
import com.kadai.app.feature.setup.withBrands
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.Page
import com.kadai.app.ui.Pose
import com.kadai.app.ui.names
import com.kadai.app.ui.rememberListen
import com.kadai.app.ui.stockText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Where goods come into the shop: stock for what it has, and new items from a bill, a packet or the ready list. */
@Composable
fun AddScreen(nav: NavController, start: String = "") {
    val app = kadai()
    val groups by remember { app.db.shelf().groups() }.collectAsStateWithLifecycle(emptyList())
    val list = remember { lazy { withBrands(app.readStarter(), app.readBrands()) } }
    var search by rememberSaveable { mutableStateOf(start) }
    // Null while looking, so "not found" does not flash.
    var found by remember { mutableStateOf<List<Product>?>(null) }
    var ready by remember { mutableStateOf(emptyList<StarterItem>()) }
    LaunchedEffect(search) {
        found = null
        if (search.isNotBlank()) {
            delay(200)
            // The shop's own items at once; the long list takes a cheap phone a moment.
            ready = emptyList()
            val own = app.shop.find(search, 30)
            if (own.isNotEmpty()) found = own
            ready = withContext(Dispatchers.IO) { list.value.find(search, app.db.setup().names().shelfPrices()).take(40) }
            found = own
        }
    }
    val listen = rememberListen { search = it.first() }
    AddContent(groups, search, found, app.prefs.language, { search = it }, listen, { nav.popBackStack() }, { nav.navigate(it) }, ready)
}

@Composable
fun AddContent(
    groups: List<GroupCount>, search: String, found: List<Product>?, language: String,
    onSearch: (String) -> Unit, onSpeak: () -> Unit, onBack: () -> Unit, open: (String) -> Unit, ready: List<StarterItem> = emptyList(),
) = Page(stringResource(R.string.shelf_goods), onBack, Modifier.fillMaxSize()) {
    SearchBox(search, onSearch, onSpeak, stringResource(R.string.shelf_stock_search), Modifier.padding(horizontal = 14.dp), Ink.paper)
    if (search.isNotBlank()) Found(search.trim(), found, ready, language, open) else LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Way(R.string.shelf_from_bill, Icons.Rounded.ReceiptLong) { open(Go.BILL) } }
        item { Way(R.string.shelf_by_scan, Icons.Rounded.QrCodeScanner) { open(Go.SCAN) } }
        item { Way(R.string.shelf_one_item, Icons.Rounded.Edit) { open(Go.edit()) } }
        item(span = { GridItemSpan(3) }) { Text(stringResource(R.string.shelf_from_list), Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium) }
        val have = groups.associate { it.name to it.items }
        items(Aisle.entries, { it.name }, contentType = { 1 }) { aisle -> GroupTile(aisle, stringResource(aisle.label), have[aisle.name]) { open(if (aisle.name in have) Go.group(aisle.name) else Go.pick(aisle.name)) } }
    }
}

@Composable
private fun Way(label: Int, icon: ImageVector, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(16.dp)).background(Ink.brandSoft).clickable(role = Role.Button, onClick = onClick).fillMaxWidth().heightIn(min = 112.dp).padding(8.dp),
    Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(32.dp), Ink.brand)
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = Ink.brand, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** The shop's own items first: a tap goes to where stock is typed in. Then what the ready list has, to put on the shelf. */
@Composable
private fun Found(search: String, found: List<Product>?, ready: List<StarterItem>, language: String, open: (String) -> Unit) = LazyColumn(
    Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    items(found.orEmpty(), { it.id }) { p ->
        FoundRow(
            p, listOf(p.names(language).first, p.sizeLabel).filter { it.isNotBlank() }.joinToString("  "),
            if (p.notCounted) stringResource(R.string.voice_unknown_stock) else stringResource(R.string.shelf_have, stockText(p)), stringResource(R.string.shelf_add_stock),
        ) { open(Go.addStock(p.id)) }
    }
    if (found != null && ready.isNotEmpty()) {
        item { Text(stringResource(R.string.shelf_from_list), Modifier.padding(start = 4.dp, top = 6.dp), style = MaterialTheme.typography.titleMedium) }
        items(ready, { "ready ${it.nameEn}" }) { i ->
            FoundRow(i.product(), if (language == "ta") i.nameTa else i.nameEn, stringResource(i.aisle.label), stringResource(R.string.shelf_add_it)) { open(Go.pick(i.aisle.name, i.nameEn)) }
        }
    }
    // Something like it is there, but it may not be the one.
    if (found != null && (found.isNotEmpty() || ready.isNotEmpty())) item { LineButton(stringResource(R.string.shelf_one_item), { open(Go.edit(name = search)) }, Modifier.fillMaxWidth(), Icons.Rounded.Edit) }
    else if (found != null) item {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Mudhalali(Pose.ILLA)
            Text(stringResource(R.string.shelf_not_found, search), Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            BigButton(stringResource(R.string.shelf_add_it), { open(Go.edit(name = search)) }, icon = Icons.Rounded.Add)
        }
    }
}

@Composable
private fun FoundRow(art: Product, name: String, under: String, does: String, onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(16.dp)).background(Ink.paper).clickable(onClickLabel = does, role = Role.Button, onClick = onClick).fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    GoodsArt(art, Modifier.size(52.dp))
    Column(Modifier.weight(1f)) {
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(under, style = MaterialTheme.typography.bodySmall, color = Ink.soft)
    }
    Icon(Icons.Rounded.Add, null, Modifier.size(28.dp), Ink.brand)
}
