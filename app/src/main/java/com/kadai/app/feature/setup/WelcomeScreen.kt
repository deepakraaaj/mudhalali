package com.kadai.app.feature.setup

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.BuildConfig
import com.kadai.app.R
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.Pose
import com.kadai.app.ui.rememberListen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val MAX_SHOP_NAME = 40

@Composable
fun WelcomeRoute(nav: NavController) {
    val app = kadai()
    val activity = LocalActivity.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(app.prefs.shopName) }
    val listen = rememberListen { name = it.first().take(MAX_SHOP_NAME) }
    BackHandler(step > 0) { step-- }
    WelcomeScreen(
        step = step, language = app.prefs.language, shopName = name,
        onLanguage = { if (it != app.prefs.language) { app.prefs.language = it; activity?.recreate() } },
        onShopName = { name = it.take(MAX_SHOP_NAME) }, onListen = listen,
        onNext = { if (step == 1) app.prefs.shopName = name; step++ },
        onOpen = { leaveWelcome(nav, app, it) },
        onRestore = { nav.navigate(RESTORE) },
    )
}

/**
 * Finishes setup and opens the shelf, then [then] on top of it. Once setup is done the root rebuilds its
 * map of screens to start at the shelf, which would close anything opened before that, so wait for it.
 */
private fun leaveWelcome(nav: NavController, app: KadaiApp, then: String?) {
    app.prefs.setupDone = true
    // Everything is new to a new shop.
    app.prefs.newsSeen = BuildConfig.VERSION_NAME
    nav.navigate(Go.SHELF) { popUpTo(Go.WELCOME) { inclusive = true } }
    if (then != null) app.scope.launch(Dispatchers.Main) {
        withTimeoutOrNull(2000) { nav.currentBackStackEntryFlow.first { nav.graph.startDestinationRoute == Go.SHELF } }
        nav.navigate(then)
    }
}

@Composable
fun WelcomeScreen(
    step: Int, language: String, shopName: String, onLanguage: (String) -> Unit, onShopName: (String) -> Unit,
    onListen: () -> Unit, onNext: () -> Unit, onOpen: (String?) -> Unit, onRestore: () -> Unit,
) = Column(Modifier.fillMaxSize().background(Ink.brand)) {
    val naming = step == 1 && shopName.isBlank()
    ShopFront(if (naming) stringResource(R.string.setup_name_hint) else shopName.ifBlank { stringResource(R.string.app_name) }, Modifier.weight(1f), naming, when (step) { 0 -> Pose.VANAKKAM; 1 -> Pose.LISTEN; else -> Pose.POINT })
    Column(
        Modifier.fillMaxWidth().background(Ink.paper, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 16.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        when (step) {
            0 -> LanguageStep(language, onLanguage, onNext)
            1 -> NameStep(shopName, onShopName, onListen, onNext)
            else -> FillStep(onOpen, onRestore)
        }
    }
}

@Composable
private fun LanguageStep(language: String, onLanguage: (String) -> Unit, onNext: () -> Unit) {
    // Each language is written in itself, so it can be found whatever the screen shows now.
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        LanguageCard(stringResource(R.string.setup_tamil), stringResource(R.string.setup_tamil_hello), language == "ta", { onLanguage("ta") }, Modifier.weight(1f))
        LanguageCard(stringResource(R.string.setup_english), stringResource(R.string.setup_english_hello), language == "en", { onLanguage("en") }, Modifier.weight(1f))
    }
    BigButton(stringResource(R.string.setup_next), onNext)
}

@Composable
private fun LanguageCard(name: String, hello: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) = Surface(
    selected, onClick, modifier.heightIn(min = 88.dp), shape = RoundedCornerShape(16.dp), color = if (selected) Ink.brandSoft else Ink.field,
) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.headlineSmall, color = if (selected) Ink.brand else Ink.dark)
            Text(hello, style = MaterialTheme.typography.bodySmall, color = Ink.soft)
        }
        if (selected) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp), Ink.brand)
    }
}

@Composable
private fun NameStep(name: String, onName: (String) -> Unit, onListen: () -> Unit, onNext: () -> Unit) {
    Text(stringResource(R.string.setup_name_ask), style = MaterialTheme.typography.titleLarge)
    ShopNameField(name, onName, onListen, onNext)
    BigButton(stringResource(if (name.isBlank()) R.string.setup_later else R.string.setup_next), onNext)
}

@Composable
fun ShopNameField(name: String, onName: (String) -> Unit, onListen: () -> Unit, onDone: () -> Unit, back: Color = Ink.field) = OutlinedTextField(
    name, onName, Modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.titleLarge,
    placeholder = { Text(stringResource(R.string.setup_name_hint), style = MaterialTheme.typography.titleMedium, color = Ink.soft, maxLines = 1) },
    trailingIcon = { IconButton(onListen, Modifier.size(52.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.setup_speak), Modifier.size(28.dp), Ink.brand) } },
    shape = RoundedCornerShape(14.dp), colors = fieldColors(back), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { onDone() }),
)

@Composable
private fun FillStep(onOpen: (String?) -> Unit, onRestore: () -> Unit) {
    Text(stringResource(R.string.setup_fill_ask), style = MaterialTheme.typography.titleLarge)
    BigButton(stringResource(R.string.setup_fill_list), { onOpen(Go.pick()) }, icon = Icons.Rounded.Checklist)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        LineButton(stringResource(R.string.setup_fill_bill), { onOpen(Go.BILL) }, Modifier.weight(1f), Icons.Rounded.ReceiptLong)
        LineButton(stringResource(R.string.setup_fill_scan), { onOpen(Go.SCAN) }, Modifier.weight(1f), Icons.Rounded.QrCodeScanner)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        QuietButton(stringResource(R.string.setup_have_backup), onRestore)
        QuietButton(stringResource(R.string.setup_skip), { onOpen(null) })
    }
}

/** A way out that should not compete with the buttons. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(22.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
    }
