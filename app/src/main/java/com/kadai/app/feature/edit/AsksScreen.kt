package com.kadai.app.feature.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.data.MissedAsk
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Empty
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import com.kadai.app.ui.Pose
import com.kadai.app.ui.rememberListen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AsksViewModel(private val app: KadaiApp) : ViewModel() {
    /** Null while loading. */
    val asks: StateFlow<List<MissedAsk>?> = app.shop.asks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun add(text: String, onDone: (Boolean) -> Unit) = run(onDone) { app.shop.addAsk(cleanText(text, 60)) }
    fun remove(ask: MissedAsk, onDone: (Boolean) -> Unit) = run(onDone) { app.shop.deleteAsk(ask.id) }
    fun putBack(ask: MissedAsk, times: Int, onDone: (Boolean) -> Unit) = run(onDone) { repeat(times) { app.shop.addAsk(ask.text) } }

    /** Takes back one asking, the way it was before a wrong word was heard. */
    fun takeBack(text: String, onDone: (Boolean) -> Unit) = run(onDone) {
        val clean = cleanText(text, 60)
        asks.value?.firstOrNull { it.text == clean }?.let { ask ->
            app.shop.deleteAsk(ask.id)
            repeat(ask.count - 1) { app.shop.addAsk(ask.text) }
        }
    }

    private fun run(onDone: (Boolean) -> Unit, work: suspend () -> Unit) {
        app.scope.launch {
            onDone(try { work(); true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false })
        }
    }
}

@Composable
fun AsksRoute(nav: NavController) {
    val app = kadai()
    val vm = viewModel { AsksViewModel(app) }
    val asks by vm.asks.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val res = LocalResources.current
    val report = { ok: Boolean -> if (!ok) toasts.failed(res.getString(R.string.edit_failed)) }
    fun add(text: String) = vm.add(text) { ok ->
        if (ok) toasts.say(res.getString(R.string.edit_ask_added, text.trim())) { vm.takeBack(text, report) } else report(false)
    }
    val listen = rememberListen { heard -> add(heard.first()) }
    AsksContent(
        asks, { nav.popBackStack() }, ::add, listen, { nav.navigate(Go.edit(name = it.text)) },
        { ask -> vm.remove(ask) { ok -> if (ok) toasts.say(res.getString(R.string.edit_ask_removed)) { vm.putBack(ask, ask.count, report) } else report(false) } },
    )
}

@Composable
fun AsksContent(asks: List<MissedAsk>?, onBack: () -> Unit, onAdd: (String) -> Unit, onListen: () -> Unit, onShelf: (MissedAsk) -> Unit, onRemove: (MissedAsk) -> Unit) =
    Page(stringResource(R.string.edit_asks_title), onBack, Modifier.fillMaxSize()) {
        var text by rememberSaveable { mutableStateOf("") }
        val send = { if (text.isNotBlank()) { onAdd(text); text = "" } }
        Box(Modifier.weight(1f)) {
            if (asks != null && asks.isEmpty()) Empty(stringResource(R.string.edit_asks_empty), Modifier.align(Alignment.Center), Pose.WRITE)
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(Card), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                items(asks.orEmpty(), { it.id }) { ask ->
                    Row(Modifier.animateItem().fillMaxWidth().background(Ink.paper).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ask.text, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.edit_asked_times, ask.count, ask.count), style = MaterialTheme.typography.titleSmall, color = if (ask.count >= 3) Ink.amberText else Ink.soft)
                        }
                        SmallAction(Icons.Rounded.Add, stringResource(R.string.edit_ask_shelf)) { onShelf(ask) }
                        SmallAction(Icons.Rounded.Check, stringResource(R.string.edit_ask_bought)) { onRemove(ask) }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
            Field(text, { text = it }, stringResource(R.string.edit_ask_hint)) { send() }
            if (text.isBlank()) BigButton(stringResource(R.string.edit_say), onListen, icon = Icons.Rounded.Mic)
            else BigButton(stringResource(R.string.edit_ask_write), { send() })
        }
    }

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) = Column(
    Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 4.dp),
    Arrangement.Center, Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(26.dp), Ink.brand)
    Text(label, style = MaterialTheme.typography.labelSmall, color = Ink.brand, textAlign = TextAlign.Center)
}
