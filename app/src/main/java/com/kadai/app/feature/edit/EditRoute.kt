package com.kadai.app.feature.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.R
import com.kadai.app.data.PackKind
import com.kadai.app.inLanguage
import com.kadai.app.kadai
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.names
import com.kadai.app.ui.rememberListen
import com.kadai.app.ui.stock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Everything the questions can ask for. Empty by default so pictures and tests need none of it. */
interface EditActions {
    fun set(draft: Draft) {}
    fun next() {}
    fun back() {}
    fun go(step: Step) {}
    fun save(openExpiry: Boolean = false) {}
    fun startAdding() {}
    fun holdsIs(milli: Long?) {}
    fun camera() {}
    fun gallery() {}
    fun chooseGroup(name: String) {}
    fun chooseBrand(name: String) {}
    fun listen() {}
    fun useName(name: String) {}
    fun takeSuggestion() {}
    fun editPack(index: Int) {}
    fun newPack(kind: PackKind) {}
    fun acceptPack() {}
    fun delete() {}
}

@Composable
fun EditRoute(nav: NavController, id: Long, barcode: String, name: String, stock: Boolean) {
    val app = kadai()
    val vm = viewModel { EditViewModel(app, createSavedStateHandle(), id, barcode, name, stock) }
    val ui by vm.ui.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate) // At once, or a text field can lose letters while Tamil is typed.
    val toasts = LocalToasts.current
    fun undo(work: suspend () -> Unit): () -> Unit = {
        app.scope.launch { try { work() } catch (_: Exception) { toasts.failed(app.inLanguage(app.prefs.language).getString(R.string.edit_failed)) } }
    }
    val res = LocalResources.current
    val camera = rememberCamera { vm.picture(it) }
    val gallery = rememberGallery { vm.picture(it, fit = true) }
    val listen = rememberListen(vm::heard)
    var askDelete by rememberSaveable { mutableStateOf(false) }
    var askLeave by rememberSaveable { mutableStateOf(false) }

    fun leave() {
        val now = vm.ui.value
        if (vm.back()) return
        if (!now.isNew && now.changed) askLeave = true else nav.popBackStack()
    }
    fun replaceWith(route: String) = nav.navigate(route) { popUpTo(Go.EDIT) { inclusive = true } }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is EditEvent.Saved -> {
                    if (e.openExpiry && e.batchId != null) replaceWith(Go.expiry(e.batchId))
                    else if (id == 0L && barcode.isNotBlank()) replaceWith(Go.product(e.id))
                    else nav.popBackStack()
                    toasts.say(res.getString(R.string.edit_saved), e.undo?.let(::undo))
                }
                is EditEvent.Added -> {
                    if (e.openExpiry) replaceWith(Go.expiry(e.batchId)) else nav.popBackStack()
                    val d = vm.ui.value.draft
                    toasts.say(res.getString(R.string.edit_added, res.stock(e.milli, d.unit, toPacks(d.packs))), undo(e.undo))
                }
                is EditEvent.Open -> { replaceWith(Go.product(e.id, e.packId)); toasts.warn(res.getString(R.string.edit_already)) }
                is EditEvent.CodeTaken -> toasts.warn(
                    e.by?.let { res.getString(R.string.edit_code_taken, it.names(app.prefs.language).first) } ?: res.getString(R.string.edit_code_twice),
                )
                is EditEvent.Deleted -> {
                    // The item's own page is behind this one and has nothing to show any more.
                    if (!nav.popBackStack(Go.PRODUCT, true)) nav.popBackStack()
                    toasts.say(res.getString(R.string.edit_deleted), undo(e.undo))
                }
                EditEvent.Gone -> nav.popBackStack()
                EditEvent.NoPhoto -> toasts.failed(res.getString(R.string.edit_no_photo))
                EditEvent.NoCode -> toasts.warn(res.getString(R.string.edit_no_code))
                EditEvent.Failed -> toasts.failed(res.getString(R.string.edit_failed))
            }
        }
    }
    BackHandler { leave() }

    val actions = object : EditActions {
        override fun set(draft: Draft) = vm.set(draft)
        override fun next() = vm.next()
        override fun back() = leave()
        override fun go(step: Step) = vm.go(step)
        override fun save(openExpiry: Boolean) = vm.save(openExpiry)
        override fun startAdding() = vm.startAdding()
        override fun holdsIs(milli: Long?) = vm.holdsIs(milli)
        override fun camera() = camera.invoke()
        override fun gallery() = gallery.invoke()
        override fun chooseGroup(name: String) = vm.chooseGroup(name)
        override fun chooseBrand(name: String) = vm.chooseBrand(name)
        override fun listen() = listen.invoke()
        override fun useName(name: String) { vm.useName(name) }
        override fun takeSuggestion() = vm.takeSuggestion()
        override fun editPack(index: Int) = vm.editPack(index)
        override fun newPack(kind: PackKind) = vm.newPack(kind)
        override fun acceptPack() = vm.acceptPack()
        override fun delete() { askDelete = true }
    }
    if (ui.ready) {
        if (ui.step == Step.FIND) FindPhoto(photoWords(ui.draft.product()), ::leave, camera, gallery, vm::usePhoto)
        else EditContent(ui, moneyVisible(), actions)
    }

    if (askDelete) Ask(stringResource(R.string.edit_delete_q, ui.draft.product().let { listOf(it.names(app.prefs.language).first, it.sizeLabel) }.filter { it.isNotBlank() }.joinToString(" ")), stringResource(R.string.delete), stringResource(R.string.cancel), { askDelete = false; vm.delete() }, { askDelete = false }, { askDelete = false }, Ink.redText)
    if (askLeave) Ask(
        stringResource(R.string.edit_leave_q), stringResource(R.string.save), stringResource(R.string.edit_dont_save),
        { askLeave = false; vm.save() }, { if (askLeave) { askLeave = false; nav.popBackStack() } }, { askLeave = false },
    )
}

@Composable
private fun Ask(question: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit, onClose: () -> Unit, yesColor: Color = Ink.dark) = AlertDialog(
    onClose,
    { TextButton(onYes, Modifier.heightIn(min = 48.dp)) { Text(yes, style = MaterialTheme.typography.titleMedium, color = yesColor) } },
    dismissButton = { TextButton(onNo, Modifier.heightIn(min = 48.dp)) { Text(no, style = MaterialTheme.typography.titleMedium, color = Ink.soft) } },
    title = { Text(question, style = MaterialTheme.typography.titleLarge) },
    shape = RoundedCornerShape(16.dp),
)
