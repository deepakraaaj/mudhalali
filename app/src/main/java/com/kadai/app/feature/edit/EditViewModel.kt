package com.kadai.app.feature.edit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.map
import com.kadai.app.KadaiApp
import com.kadai.app.data.Found
import com.kadai.app.data.PackKind
import com.kadai.app.data.Product
import com.kadai.app.domain.ONE
import com.kadai.app.feature.setup.StarterItem
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.withBrands
import com.kadai.app.feature.shelf.holder
import com.kadai.app.feature.shelf.setHolds
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import com.kadai.app.feature.setup.readBrands
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One question each. ALL lists everything about the item, and each line there opens its question. */
enum class Step { NAME, PICTURE, PRICE, QTY, ALL, PACKS, PACK, MRP, COST, EXPIRY, CODE, GROUP, BRAND, FIND }

/** The questions for a new item, in order. The name goes first: it finds the photo and the group. */
val NEW_STEPS = listOf(Step.NAME, Step.PICTURE, Step.PRICE, Step.QTY)

data class EditUi(
    val draft: Draft = Draft(),
    /** Questions opened so far, the last one showing. */
    val trail: List<Step> = listOf(Step.NAME),
    val isNew: Boolean = true,
    /** Putting more stock into an item that is already on the shelf. */
    val adding: Boolean = false,
    val changed: Boolean = false,
    val stockMilli: Long = 0,
    /** Off for things that never expire, so nobody is asked for a date. */
    val asksExpiry: Boolean = true,
    val today: Long = 0,
    val suggestion: Suggestion? = null,
    /** What the phone thinks was said, best first. */
    val heard: List<String> = emptyList(),
    /** Brands to choose from: those of this group on the shelf first, then those of the ready list. */
    val brands: List<String> = emptyList(),
    /** Set while adding to a jar, box or strip nobody has said the size of: asked before how many came. */
    val asksHolds: PackKind? = null,
    val busy: Boolean = false,
    /** False until the item is read, so no wrong question flashes by. */
    val ready: Boolean = true,
) {
    val step get() = trail.last()
}

sealed interface EditEvent {
    data class Saved(val id: Long, val batchId: Long?, val openExpiry: Boolean, val undo: (suspend () -> Unit)? = null) : EditEvent
    data class Added(val milli: Long, val batchId: Long, val openExpiry: Boolean, val undo: suspend () -> Unit) : EditEvent
    data class Open(val id: Long, val packId: Long?) : EditEvent
    data class CodeTaken(val by: Product?) : EditEvent
    data class Deleted(val undo: suspend () -> Unit) : EditEvent
    data object Gone : EditEvent
    data object NoPhoto : EditEvent
    data object NoCode : EditEvent
    data object Failed : EditEvent
}

class EditViewModel(
    private val app: KadaiApp, private val saved: SavedStateHandle, private val id: Long, barcode: String, name: String, stock: Boolean = false,
    private val search: suspend (String) -> Suggestion? = ::lookUp,
) : ViewModel() {
    private val shop = app.shop
    private var original = Draft()
    private val _ui = MutableStateFlow(EditUi(isNew = id == 0L, today = shop.today(), ready = false))
    val ui: StateFlow<EditUi> = _ui
    private var guess: GroupGuess? = null
    private var starters: List<StarterItem> = emptyList()
    private val _events = Channel<EditEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        val kept = saved.get<Draft>("draft")
        val keptTrail = saved.get<ArrayList<Step>>("trail")
        viewModelScope.launch {
            withContext(Dispatchers.IO) { starters = app.readStarter(); GroupGuess(starters, withBrands(starters, app.readBrands()).all) }.let { guess = it }
            if (id == 0L && _ui.value.ready) update { it }
            if (_ui.value.step == Step.BRAND) loadBrands()
        }
        viewModelScope.launch {
            if (id == 0L) {
                val code = barcode.trim()
                val known = if (code.isEmpty()) null else shop.findBarcode(code)
                if (known != null) return@launch open(known)
                val clean = cleanText(name, 60)
                original = Draft(barcode = code, nameTa = if (isTamil(clean)) clean else "", nameEn = if (isTamil(clean)) "" else clean)
                _ui.update { it.copy(draft = kept ?: original, trail = keptTrail ?: listOf(Step.NAME), ready = true).guessed() }
                if (code.isNotEmpty() && kept?.hasName != true) { val found = search(code); _ui.update { it.copy(suggestion = found) } }
            } else {
                val product = shop.product(id).first() ?: return@launch _events.send(EditEvent.Gone)
                original = draftOf(product, shop.packs(id).first())
                val draft = kept ?: original
                _ui.update {
                    it.copy(draft = draft, trail = keptTrail ?: listOf(Step.ALL), adding = saved["adding"] ?: false, changed = draft != original, stockMilli = product.stockMilli, asksExpiry = product.trackExpiry, ready = true)
                }
                if (stock && keptTrail == null) startAdding()
            }
        }
    }

    private suspend fun open(found: Found) = _events.send(EditEvent.Open(found.product.id, found.pack?.id))

    private fun update(change: (EditUi) -> EditUi) {
        _ui.update { change(it).guessed().let { new -> new.copy(changed = new.draft.copy(editRow = null, editIndex = 0) != original) } }
        saved["draft"] = _ui.value.draft
        saved["trail"] = ArrayList(_ui.value.trail)
        saved["adding"] = _ui.value.adding
    }

    /** A new item stands in the group its name points to, until the owner chooses one. */
    private fun EditUi.guessed(): EditUi {
        val by = guess
        if (!isNew || draft.groupPicked || by == null) return this
        return copy(draft = draft.copy(category = (by(draft.nameEn) ?: by(draft.nameTa))?.name.orEmpty()))
    }

    fun set(draft: Draft) = update { it.copy(draft = draft) }
    fun go(step: Step) {
        update { it.copy(trail = it.trail + step, heard = emptyList()) }
        if (step == Step.BRAND) loadBrands()
    }

    // A quick second tap lands when the choice is already made.
    fun chooseGroup(name: String) { if (_ui.value.step == Step.GROUP) { update { it.copy(draft = it.draft.copy(category = name, groupPicked = true)) }; back() } }
    fun chooseBrand(name: String) { if (_ui.value.step == Step.BRAND) { update { it.copy(draft = it.draft.copy(brand = name)) }; back() } }

    private fun loadBrands() {
        val group = _ui.value.draft.category
        viewModelScope.launch {
            val own = app.db.shelf().brands(group).first().map { it.name }
            val ready = starters.filter { it.aisle.name == group }.map { it.brand } + withContext(Dispatchers.IO) { app.readBrands() }.values.filter { it.group == group }.flatMap { c -> c.brands.map { it.nameEn } }
            _ui.update { it.copy(brands = (own + ready).filter { b -> b.isNotBlank() }.distinctBy { b -> b.lowercase() }) }
        }
    }

    /** Back one question. False when there is none left, so the screen should close. */
    fun back(): Boolean {
        val now = _ui.value
        if (now.trail.size == 1) return false
        update {
            val left = it.trail.dropLast(1)
            // Leaving "add stock" without adding forgets the amount typed there.
            val leaves = it.adding && left == listOf(Step.ALL)
            it.copy(
                trail = left, heard = emptyList(), asksHolds = null, adding = it.adding && !leaves,
                draft = if (leaves) original else if (it.step == Step.PACK) it.draft.copy(editRow = null) else it.draft,
            )
        }
        return true
    }

    /** The main button: back to the list when it was opened from there, otherwise the next question. */
    fun next() {
        val now = _ui.value
        val next = NEW_STEPS.getOrNull(NEW_STEPS.indexOf(now.step) + 1).takeIf { now.step in NEW_STEPS }
        update { it.copy(heard = emptyList(), draft = if (it.step == Step.BRAND) it.draft.copy(brand = knownBrand(it.draft.brand, it.brands)) else it.draft) }
        if (next == null || Step.ALL in now.trail) back() else go(next)
    }

    fun startAdding() = update {
        val holder = it.draft.product().holder
        val at = it.draft.packs.indexOfFirst { p -> p.kind == holder }.takeIf { i -> i >= 0 }
        // Candy comes by the jar and packets by the strip, so that is what is counted unless the owner says otherwise.
        it.copy(adding = true, trail = it.trail + Step.QTY, draft = it.draft.copy(qtyOf = at), asksHolds = holder.takeIf { at == null })
    }

    /** What one jar holds, kept for good. Null counts single pieces this time. */
    fun holdsIs(milli: Long?) {
        val holder = _ui.value.asksHolds ?: return
        if (milli == null) return _ui.update { it.copy(asksHolds = null) }
        viewModelScope.launch {
            try { shop.setHolds(id, holder, milli) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { return@launch _events.send(EditEvent.Failed) }
            val packs = toRows(shop.packs(id).first())
            original = original.copy(packs = packs)
            update { it.copy(asksHolds = null, draft = it.draft.copy(packs = packs, qtyOf = packs.indexOfFirst { p -> p.kind == holder })) }
        }
    }

    fun takeSuggestion() {
        val s = _ui.value.suggestion ?: return
        update { it.copy(suggestion = null, draft = it.draft.copy(nameTa = if (isTamil(s.name)) s.name else it.draft.nameTa, nameEn = if (isTamil(s.name)) it.draft.nameEn else s.name, size = s.size)) }
    }

    fun heard(all: List<String>) {
        val names = all.map { cleanText(it, 60) }.filter { it.isNotEmpty() }.distinct().take(4)
        if (_ui.value.step == Step.BRAND) {
            val brands = _ui.value.brands
            val brand = names.map { knownBrand(it, brands) }.let { said -> said.firstOrNull { it in brands } ?: said.firstOrNull() } ?: return
            return update { it.copy(draft = it.draft.copy(brand = brand)) }
        }
        names.firstOrNull()?.let { useName(it) }
        update { it.copy(heard = names) }
    }

    fun useName(name: String) = update { it.copy(draft = if (isTamil(name)) it.draft.copy(nameTa = name) else it.draft.copy(nameEn = name)) }

    fun editPack(index: Int) = update { it.copy(trail = it.trail + Step.PACK, draft = it.draft.copy(editIndex = index, editRow = it.draft.packs[index])) }

    fun newPack(kind: PackKind) = update {
        val packs = it.draft.packs
        // The biggest pack so far is most likely what goes inside the next one.
        val inside = packs.indices.maxByOrNull { i -> holds(packs, i) }?.takeIf { kind != PackKind.DOZEN && kind != PackKind.PACKET }
        val row = PackRow(kind, if (kind == PackKind.DOZEN) 12 * ONE else 0, inside)
        it.copy(trail = it.trail + Step.PACK, draft = it.draft.copy(editIndex = packs.size, editRow = row))
    }

    fun acceptPack() {
        val d = _ui.value.draft
        update { it.copy(draft = it.draft.copy(packs = d.packsWithEdit())) }
        back()
    }

    /** With [fit] all of the picture is kept. A camera picture keeps its middle. */
    fun picture(file: File, fit: Boolean = false) {
        val forCode = _ui.value.step == Step.CODE || _ui.value.step == Step.PACK
        viewModelScope.launch {
            if (!forCode) {
                usePhoto(keepPhoto(app, file, fit) ?: return@launch _events.send(EditEvent.NoPhoto))
            } else {
                val code = readCode(file) ?: return@launch _events.send(EditEvent.NoCode)
                update {
                    val row = it.draft.editRow
                    it.copy(draft = if (row != null) it.draft.copy(editRow = row.copy(barcode = code)) else it.draft.copy(barcode = code))
                }
            }
        }
    }

    /** A second try replaces the first. The item's saved photo stays until the item is saved. */
    fun usePhoto(path: String) {
        _ui.value.draft.photoPath?.takeIf { it != original.photoPath }?.let { File(it).delete() }
        update { it.copy(draft = it.draft.copy(photoPath = path)) }
        if (_ui.value.step == Step.FIND) back()
    }

    /** [openExpiry] goes on to photograph the printed date. */
    fun save(openExpiry: Boolean = false) = write {
        val now = _ui.value
        val d = now.draft
        if (now.adding) {
            val (batch, undo) = shop.addWithUndo(id, d.qtyMilli, d.costPaise.takeIf { d.cost != original.cost || d.costOf != original.costOf }, d.expiryDay)
            return@write _events.send(EditEvent.Added(d.qtyMilli, batch, openExpiry, undo))
        }
        val before = if (id == 0L) null else app.db.products().get(id)
        val packs = if (id == 0L) emptyList() else app.db.products().packs(id)
        when (val r = shop.saveDraft(d)) {
            is SaveResult.Done -> _events.send(EditEvent.Saved(r.id, r.batchId, openExpiry, before?.let { { shop.saveProduct(it, packs); Unit } }))
            is SaveResult.AlreadyThere -> _events.send(EditEvent.Open(r.id, r.packId))
            is SaveResult.CodeTaken -> { _ui.update { it.copy(busy = false) }; _events.send(EditEvent.CodeTaken(r.by)) }
        }
    }

    fun delete() = write { _events.send(EditEvent.Deleted(shop.removeItem(id))) }

    /** Runs in the app's scope so it finishes even if the screen goes away. Stays busy after success: the screen closes. */
    private fun write(work: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true) }
        app.scope.launch {
            try { work() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
                _ui.update { it.copy(busy = false) }
                _events.send(EditEvent.Failed)
            }
        }
    }
}

/** The packs with the one being edited put in its place. */
fun Draft.packsWithEdit(): List<PackRow> {
    val row = editRow ?: return packs
    return if (editIndex < packs.size) packs.mapIndexed { i, r -> if (i == editIndex) row else r } else packs + row
}
