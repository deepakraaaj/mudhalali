package com.kadai.app.feature.setup

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.BuildConfig
import com.kadai.app.R
import com.kadai.app.feature.update.UpdateSheet
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.MoneyLock
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.Page
import com.kadai.app.ui.PaperRow
import com.kadai.app.ui.Pose
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.rememberListen
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsState(
    val shopName: String = "", val language: String = "ta", val hasPin: Boolean = false,
    /** Null means never. */
    val daysSinceBackup: Long? = null, val unpriced: Int = 0, val working: Boolean = false,
) {
    val backupIsOld get() = daysSinceBackup == null || daysSinceBackup > BACKUP_REMIND_DAYS
}

/** One backup at a time in the whole app, because saving to the phone goes on after this screen is closed. */
private val backingUp = MutableStateFlow(false)

class SettingsVm(private val app: KadaiApp) : ViewModel() {
    private val local = MutableStateFlow(read())
    val state = combine(local, app.db.setup().countUnpriced(), backingUp) { s, n, working -> s.copy(unpriced = n, working = working) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), local.value)

    private fun read() = SettingsState(
        app.prefs.shopName, app.prefs.language, app.prefs.hasPin, lastBackupAt(app.prefs)?.let { daysSince(it, app.shop.now()) },
    )

    /** Call when the screen comes back, in case the PIN changed on another one. */
    fun refresh() { local.value = read() }
    fun rename(name: String) { app.prefs.shopName = name; refresh() }
    fun backedUp() { markBackedUp(app.prefs, app.shop.now()); refresh() }

    /** Makes the backup file and hands it to [use]. In [scope], so that work started in the app's own scope is finished. */
    fun backUp(scope: CoroutineScope, onFail: () -> Unit, use: suspend (File) -> Unit) = scope.launch {
        if (!backingUp.compareAndSet(false, true)) return@launch onFail()
        try { use(Backups(app, app.db, app.prefs).make(app.shop.now())) } catch (e: CancellationException) { throw e } catch (_: Exception) { onFail() } finally { backingUp.value = false }
    }
}

@Composable
fun SettingsRoute(nav: NavController) {
    val app = kadai()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val vm: SettingsVm = viewModel { SettingsVm(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.setup_backup_failed)
    val savedText = stringResource(R.string.setup_backup_saved)
    val sendTitle = stringResource(R.string.setup_send_title)
    var naming by rememberSaveable { mutableStateOf(false) }
    val checking = stringResource(R.string.update_checking); val newest = stringResource(R.string.update_newest); val offline = stringResource(R.string.update_offline)
    /** How the last look for a new version went. */
    var update by remember { mutableStateOf<String?>(null) }
    var updating by rememberSaveable { mutableStateOf(false) }
    /** What to do once the owner has shown the money PIN: the file holds everything the PIN hides. */
    var afterPin by remember { mutableStateOf<(() -> Unit)?>(null) }

    val open = moneyVisible()
    fun guarded(action: () -> Unit) { if (open) action() else afterPin = action }

    LaunchedEffect(Unit) { vm.refresh() }
    OnShared { vm.backedUp() }
    val saveAs = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.backUp(app.scope, { app.forget(uri); toasts.failed(failed) }) { file ->
            withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "w")!!.use { out -> file.inputStream().use { it.copyTo(out) } } }
            vm.backedUp()
            toasts.say(savedText)
        }
    }

    afterPin?.let { action ->
        BackHandler { afterPin = null }
        return MoneyLock { LaunchedEffect(Unit) { action(); afterPin = null } }
    }
    if (naming) return NamePage(state.shopName, { naming = false }) { vm.rename(it); naming = false }
    SettingsScreen(
        state, onBack = { nav.popBackStack() },
        onSend = { guarded { vm.backUp(vm.viewModelScope, { toasts.failed(failed) }) { context.sendBackup(it, sendTitle) } } },
        onSaveToPhone = { guarded { saveAs.launch("kadai-backup-${LocalDate.now()}.zip") } },
        onRestore = { nav.navigate(RESTORE) }, onName = { naming = true },
        onLanguage = { if (it != app.prefs.language) { app.prefs.language = it; activity?.recreate() } },
        onPin = { nav.navigate(pin(it)) }, onList = { nav.navigate(Go.pick()) }, onPrices = { nav.navigate(PRICES) }, onAbout = { nav.navigate(ABOUT) },
        update = update, onUpdate = {
            update = checking
            vm.viewModelScope.launch {
                update = try { if (app.updates.check()) { updating = true; null } else newest } catch (_: IOException) { offline }
            }
        },
    )
    if (updating) UpdateSheet { updating = false }
}

private const val SHARED = "com.kadai.app.BACKUP_SHARED"

/** Opens the share sheet. [OnShared] hears when an app was picked in it. */
private fun Context.sendBackup(file: File, title: String) {
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val picked = PendingIntent.getBroadcast(this, 0, Intent(SHARED).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    startActivity(Intent.createChooser(send, title, picked.intentSender))
}

/** Closing the share sheet without choosing an app must not count as a backup. */
@Composable
private fun OnShared(then: () -> Unit) {
    val context = LocalContext.current.applicationContext
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = then() }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(SHARED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

/** Removes a half-written file so it is never mistaken for a backup. */
private fun Context.forget(uri: Uri) = try { DocumentsContract.deleteDocument(contentResolver, uri); Unit } catch (_: Exception) { }

@Composable
fun SettingsScreen(
    state: SettingsState, onBack: () -> Unit, onSend: () -> Unit, onSaveToPhone: () -> Unit, onRestore: () -> Unit, onName: () -> Unit,
    onLanguage: (String) -> Unit, onPin: (PinTask) -> Unit, onList: () -> Unit, onPrices: () -> Unit, onAbout: () -> Unit,
    update: String? = null, onUpdate: () -> Unit = {},
) = Page(stringResource(R.string.setup_settings), onBack, Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
        BackupPart(state, onSend, onSaveToPhone, onRestore)
        Block {
            LineRow(Icons.Rounded.Storefront, stringResource(R.string.setup_shop_name), state.shopName.ifBlank { stringResource(R.string.setup_none) }, onClick = onName)
            Line()
            PaperRow {
                Icon(Icons.Rounded.Language, stringResource(R.string.setup_language), Modifier.size(26.dp), Ink.brand)
                Choice(stringResource(R.string.setup_tamil), state.language == "ta", { onLanguage("ta") }, Modifier.weight(1f).heightIn(min = 48.dp))
                Choice(stringResource(R.string.setup_english), state.language == "en", { onLanguage("en") }, Modifier.weight(1f).heightIn(min = 48.dp))
            }
            Line()
            if (state.hasPin) {
                LineRow(Icons.Rounded.Lock, stringResource(R.string.setup_pin), stringResource(R.string.setup_pin_on))
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
                    LineButton(stringResource(R.string.setup_pin_change), { onPin(PinTask.CHANGE) }, Modifier.weight(1f))
                    LineButton(stringResource(R.string.setup_pin_remove), { onPin(PinTask.REMOVE) }, Modifier.weight(1f))
                }
            } else {
                LineRow(Icons.Rounded.LockOpen, stringResource(R.string.setup_pin), stringResource(R.string.setup_pin_off)) { onPin(PinTask.SET) }
            }
        }
        Block {
            LineRow(Icons.Rounded.Checklist, stringResource(R.string.setup_pick_title), onClick = onList)
            if (state.unpriced > 0) {
                Line()
                LineRow(Icons.Rounded.Sell, stringResource(R.string.setup_price_title), stringResource(R.string.setup_prices_left, state.unpriced), Ink.amberText, onClick = onPrices)
            }
            Line()
            LineRow(Icons.Rounded.SystemUpdate, stringResource(R.string.update_check), update ?: stringResource(R.string.update_version, BuildConfig.VERSION_NAME), onClick = onUpdate)
            Line()
            LineRow(Icons.Rounded.Info, stringResource(R.string.setup_about), onClick = onAbout)
        }
    }
}

@Composable
private fun BackupPart(state: SettingsState, onSend: () -> Unit, onSaveToPhone: () -> Unit, onRestore: () -> Unit) = Block {
    val days = state.daysSinceBackup
    val ink = if (state.backupIsOld) Ink.amberText else Ink.greenText
    Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(if (state.backupIsOld) Icons.Rounded.Warning else Icons.Rounded.CheckCircle, null, Modifier.size(30.dp), ink)
        Text(
            when (days) {
                null -> stringResource(R.string.setup_backup_never)
                0L -> stringResource(R.string.setup_backup_today)
                else -> pluralStringResource(R.plurals.setup_backup_days, days.toInt(), days.toInt())
            },
            style = MaterialTheme.typography.titleLarge, color = ink,
        )
    }
    Text(stringResource(R.string.setup_backup_why), Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
    BigButton(stringResource(if (state.working) R.string.setup_backup_making else R.string.setup_backup_send), onSend, Modifier.padding(horizontal = 18.dp), Icons.Rounded.Send, !state.working)
    Text(stringResource(R.string.setup_backup_private), Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 14.dp), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
    Line()
    LineRow(Icons.Rounded.PhoneAndroid, stringResource(R.string.setup_backup_save), enabled = !state.working, onClick = onSaveToPhone)
    Line()
    LineRow(Icons.Rounded.SettingsBackupRestore, stringResource(R.string.setup_restore), onClick = onRestore)
}

/** One setting. Without [onClick] it only tells something. */
@Composable
private fun LineRow(icon: ImageVector, title: String, under: String? = null, underInk: Color = Ink.soft, enabled: Boolean = true, onClick: (() -> Unit)? = null) = PaperRow(Modifier.alpha(if (enabled) 1f else .4f), onClick.takeIf { enabled }) {
    Icon(icon, null, Modifier.size(26.dp), Ink.brand)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (under != null) Text(under, style = MaterialTheme.typography.bodySmall, color = underInk)
    }
    if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), Ink.soft)
}

/** Starts under the words, not under the sign. */
@Composable private fun Line() = Spacer(Modifier.padding(start = 56.dp).fillMaxWidth().height(1.dp).background(Ink.line))

@Composable
private fun NamePage(name: String, onBack: () -> Unit, onSave: (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(name) }
    val listen = rememberListen { typed = it.first().take(MAX_SHOP_NAME) }
    BackHandler(onBack = onBack)
    Page(stringResource(R.string.setup_shop_name), onBack, Modifier.fillMaxSize()) {
        ShopFront(typed.ifBlank { stringResource(R.string.setup_name_hint) }, Modifier.weight(1f), typed.isBlank())
        Foot {
            ShopNameField(typed, { typed = it.take(MAX_SHOP_NAME) }, listen, { onSave(typed) }, Ink.paper)
            BigButton(stringResource(R.string.save), { onSave(typed) })
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) = Page(stringResource(R.string.setup_about), onBack, Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    val licence = remember { context.assets.open("ofl.txt").bufferedReader().readText().split("\n\n").map { it.trim() }.filter { it.isNotEmpty() } }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp).background(Ink.paper, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Mudhalali(Pose.VANAKKAM) }
        item { Text(stringResource(R.string.app_name) + " " + version, style = MaterialTheme.typography.headlineSmall, color = Ink.brand) }
        item { Text(stringResource(R.string.setup_about_private), style = MaterialTheme.typography.bodyMedium) }
        item { Text(stringResource(R.string.setup_about_food), style = MaterialTheme.typography.bodySmall, color = Ink.soft) }
        item { Text(stringResource(R.string.setup_about_font), style = MaterialTheme.typography.bodySmall, color = Ink.soft) }
        items(licence) { Text(it, style = MaterialTheme.typography.bodySmall, color = Ink.soft) }
    }
}
