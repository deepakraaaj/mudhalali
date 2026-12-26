package com.kadai.app.feature.setup

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.domain.rupees
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.Page
import com.kadai.app.ui.ShelfEdge
import com.kadai.app.ui.priceStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface RestoreState {
    data object Choose : RestoreState
    data object Checking : RestoreState
    data class Bad(val reason: BadBackup) : RestoreState
    data class Ready(val shopName: String, val madeAt: Long, val coming: ShopCounts, val now: ShopCounts) : RestoreState
    data object Swapping : RestoreState
    /** The old data is safe, but the app has to start again. */
    data object SwapFailed : RestoreState
}

class RestoreVm(private val app: KadaiApp) : ViewModel() {
    private val _state = MutableStateFlow<RestoreState>(RestoreState.Choose)
    val state: StateFlow<RestoreState> = _state
    private val backups = Backups(app, app.db, app.prefs)
    private var checked: CheckedBackup? = null

    fun open(uri: Uri) {
        _state.value = RestoreState.Checking
        viewModelScope.launch {
            _state.value = try {
                val found = withContext(Dispatchers.IO) {
                    val input = app.contentResolver.openInputStream(uri) ?: throw BadBackupException(BadBackup.DAMAGED)
                    input.use { backups.check(it) }
                }
                checked = found
                RestoreState.Ready(found.shopName, found.madeAt, found.counts, app.db.setup().counts())
            } catch (e: CancellationException) {
                throw e
            } catch (e: BadBackupException) {
                RestoreState.Bad(e.reason)
            } catch (_: Exception) {
                RestoreState.Bad(BadBackup.DAMAGED)
            }
        }
    }

    fun useIt(restart: () -> Unit) {
        val backup = checked ?: return
        checked = null
        _state.value = RestoreState.Swapping
        app.scope.launch {
            try { backups.swapIn(backup) } catch (_: Exception) { _state.value = RestoreState.SwapFailed; return@launch }
            restart()
        }
    }

    override fun onCleared() { checked?.stage?.deleteRecursively() }
}

@Composable
fun RestoreRoute(nav: NavController) {
    val app = kadai()
    val context = LocalContext.current.applicationContext
    val vm: RestoreVm = viewModel { RestoreVm(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Any type: WhatsApp and Drive often forget that the file is a zip.
    val choose = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) vm.open(it) }
    BackHandler(state is RestoreState.Swapping || state is RestoreState.SwapFailed) { }
    RestoreScreen(state, { nav.popBackStack() }, { choose.launch(arrayOf("*/*")) }, { vm.useIt { context.restartApp() } }, { context.restartApp() })
}

@Composable
fun RestoreScreen(state: RestoreState, onBack: () -> Unit, onChoose: () -> Unit, onUse: () -> Unit, onRestart: () -> Unit) {
    val leaving = state is RestoreState.Swapping || state is RestoreState.SwapFailed
    Page(stringResource(R.string.setup_restore), if (leaving) null else onBack, Modifier.fillMaxSize()) {
        when (state) {
            RestoreState.Choose -> {
                Say(Icons.Rounded.SettingsBackupRestore, null, stringResource(R.string.setup_restore_how))
                Foot { BigButton(stringResource(R.string.setup_restore_choose), onChoose, icon = Icons.Rounded.FolderOpen) }
            }
            RestoreState.Checking -> Waiting(stringResource(R.string.setup_restore_checking))
            RestoreState.Swapping -> Waiting(stringResource(R.string.setup_restore_swapping))
            is RestoreState.Bad -> {
                Say(Icons.Rounded.ErrorOutline, stringResource(state.reason.words()), stringResource(R.string.setup_restore_untouched))
                Foot { BigButton(stringResource(R.string.setup_restore_another), onChoose, icon = Icons.Rounded.FolderOpen) }
            }
            RestoreState.SwapFailed -> {
                Say(Icons.Rounded.ErrorOutline, stringResource(R.string.setup_restore_failed), stringResource(R.string.setup_restore_untouched))
                Foot { BigButton(stringResource(R.string.setup_restart), onRestart) }
            }
            is RestoreState.Ready -> Ready(state, onUse, onBack)
        }
    }
}

/** What is in the file beside what is on the phone, so the owner sees what would be lost. */
@Composable
private fun ColumnScope.Ready(state: RestoreState.Ready, onUse: () -> Unit, onBack: () -> Unit) {
    val made = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", LocalResources.current.configuration.locales[0])
        .format(Instant.ofEpochMilli(state.madeAt).atZone(ZoneId.systemDefault()))
    val now = state.now.takeIf { !it.isEmpty }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
        Block {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(state.shopName.ifBlank { stringResource(R.string.setup_restore_found) }, style = MaterialTheme.typography.headlineSmall, color = Ink.brand)
                Text(made, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
            }
            if (now != null) Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 6.dp)) {
                Spacer(Modifier.weight(1f))
                for (word in listOf(R.string.setup_restore_found, R.string.setup_restore_here)) Text(stringResource(word), Modifier.width(FIGURE), style = MaterialTheme.typography.labelMedium, color = Ink.soft, textAlign = TextAlign.End)
            }
            Count(R.string.setup_count_items, "${state.coming.items}", now?.let { "${it.items}" })
            Count(R.string.setup_count_customers, "${state.coming.customers}", now?.let { "${it.customers}" })
            Count(R.string.setup_count_owed, state.coming.customersOwePaise.rupees(), now?.customersOwePaise?.rupees())
            Count(R.string.setup_count_suppliers, "${state.coming.suppliers}", now?.let { "${it.suppliers}" })
        }
        if (now != null) Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(26.dp), Ink.redText)
            Text(stringResource(R.string.setup_restore_loses), style = MaterialTheme.typography.titleSmall, color = Ink.redText)
        }
    }
    Foot {
        BigButton(stringResource(if (now == null) R.string.setup_restore_use else R.string.setup_restore_replace), onUse, color = if (now == null) Ink.brand else Ink.redText)
        LineButton(stringResource(R.string.cancel), onBack, Modifier.fillMaxWidth())
    }
}

private val FIGURE = 86.dp

@Composable
private fun Count(name: Int, coming: String, now: String?) {
    ShelfEdge()
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(name), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(coming, if (now == null) Modifier else Modifier.width(FIGURE), style = priceStyle(24.sp), textAlign = TextAlign.End, maxLines = 1)
        if (now != null) Text(now, Modifier.width(FIGURE), style = priceStyle(20.sp, Ink.redText), textAlign = TextAlign.End, maxLines = 1)
    }
}

/** One message in the middle. [problem] is what went wrong, when something did. */
@Composable
private fun ColumnScope.Say(icon: ImageVector, problem: String?, text: String) = Column(
    Modifier.weight(1f).fillMaxWidth().padding(28.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    if (problem == null) RoundIcon(icon) else RoundIcon(icon, ink = Ink.redText, back = Color(0xFFFBE3E2))
    if (problem != null) Text(problem, style = MaterialTheme.typography.titleLarge, color = Ink.redText, textAlign = TextAlign.Center)
    Text(text, style = MaterialTheme.typography.bodyLarge, color = if (problem == null) Ink.dark else Ink.soft, textAlign = TextAlign.Center)
}

@Composable
private fun ColumnScope.Waiting(text: String) = Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    CircularProgressIndicator(color = Ink.brand)
    Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
}

private fun BadBackup.words(): Int = when (this) {
    BadBackup.NOT_OURS -> R.string.setup_bad_not_ours
    BadBackup.DAMAGED -> R.string.setup_bad_damaged
    BadBackup.TOO_NEW -> R.string.setup_bad_too_new
    BadBackup.NO_SPACE -> R.string.setup_bad_no_space
}
