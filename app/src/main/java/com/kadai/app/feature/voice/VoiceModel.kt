package com.kadai.app.feature.voice

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.db.SimpleSQLiteQuery
import com.kadai.app.data.DaySummary
import com.kadai.app.data.EntryType
import com.kadai.app.data.MoneyType
import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.Shop
import com.kadai.app.feature.edit.addWithUndo
import com.kadai.app.feature.shelf.bundle
import com.kadai.app.feature.shelf.unitPrice
import com.kadai.app.domain.unitCost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface VoiceState {
    data object Ready : VoiceState
    data class Card(val draft: Draft) : VoiceState
    /** Price or stock of one item, or a few to choose from, or none ([words] is what was asked). */
    data class ItemAnswer(val said: String, val words: String, val item: Product?, val packs: List<Pack>, val options: List<Product>, val aboutStock: Boolean) : VoiceState
    data class OwedAnswer(val said: String, val words: String, val person: Party?, val options: List<Party>) : VoiceState
    data class TodayAnswer(val said: String, val day: DaySummary) : VoiceState
    /** Stock went in; its expiry date is still unknown. */
    data class Stocked(val item: Product, val batchId: Long) : VoiceState
    data class Lost(val said: String, val oneAtATime: Boolean) : VoiceState
}

private const val CARD = "card"

/** [scope] outlives the screen, so a save or undo is never cut short. [saved] keeps the open card when Android closes the app. */
class VoiceModel(private val shop: Shop, private val scope: CoroutineScope, saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Ready)
    val state: StateFlow<VoiceState> = _state
    val people: StateFlow<List<Party>> = combine(shop.people(PartyKind.CUSTOMER), shop.people(PartyKind.SUPPLIER)) { a, b -> a + b }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var saving = false
    /** The answer already read aloud, so coming back to the screen does not repeat it. */
    var spoken: VoiceState? = null

    init {
        val kept = saved.get<Bundle>(CARD)
        // A card already being written is not kept, or it could be written twice.
        saved.setSavedStateProvider(CARD) { (_state.value as? VoiceState.Card)?.takeIf { !saving }?.draft?.toBundle() ?: Bundle() }
        if (kept != null && !kept.isEmpty) viewModelScope.launch { _state.compareAndSet(VoiceState.Ready, VoiceState.Card(shop.draftFrom(kept, ::priced).withOffer())) }
    }

    fun reset() { _state.value = VoiceState.Ready }
    fun change(draft: Draft) { _state.value = VoiceState.Card(draft) }

    fun heard(alternatives: List<String>) = viewModelScope.launch { _state.value = answer(alternatives) }

    fun showItem(product: Product) = viewModelScope.launch {
        val now = _state.value as? VoiceState.ItemAnswer ?: return@launch
        _state.value = now.copy(item = priced(product), packs = shop.packs(product.id).first())
    }

    fun showPerson(party: Party) { (_state.value as? VoiceState.OwedAnswer)?.let { _state.value = it.copy(person = party) } }

    fun chooseItem(draft: Draft, product: Product) = viewModelScope.launch { change(draft.put(product)) }

    private suspend fun Draft.put(product: Product): Draft = withItem(priced(product), shop.packs(product.id).first()).withOffer()

    private suspend fun Draft.withOffer(): Draft = if (item == null) this else copy(bundle = bundle(item.pricePaise, shop.offer(item.id).first()?.offerPaise))

    /** With today's offer price when one is running, as on the item's own screen. */
    private suspend fun priced(p: Product): Product {
        val offer = shop.offer(p.id).first()?.offerPaise
        return p.copy(pricePaise = unitPrice(p.pricePaise, offer))
    }

    internal suspend fun answer(alternatives: List<String>): VoiceState {
        val everyone = shop.people(PartyKind.CUSTOMER).first() + shop.people(PartyKind.SUPPLIER).first()
        val goods = lookUp(withContext(Dispatchers.Default) { nameWords(alternatives, everyone) }.take(12))
        val heard = withContext(Dispatchers.Default) { understand(alternatives, goods, everyone) }
        val said = alternatives.firstOrNull().orEmpty()
        draftOf(heard, said)?.let { draft ->
            val item = when (heard) { is Heard.Sale -> heard.item.sure; is Heard.StockIn -> heard.item.sure; else -> null }
            return VoiceState.Card(if (item == null) draft else draft.put(item))
        }
        return when (heard) {
            is Heard.PriceOf -> itemAnswer(said, heard.item, false)
            is Heard.StockOf -> itemAnswer(said, heard.item, true)
            is Heard.OwedBy -> VoiceState.OwedAnswer(said, heard.person.words, heard.person.sure, heard.person.options)
            Heard.Today -> VoiceState.TodayAnswer(said, shop.day(shop.today()).first())
            else -> VoiceState.Lost(said, heard == Heard.OneAtATime)
        }
    }

    private suspend fun itemAnswer(said: String, guess: Guess<Product>, stock: Boolean) =
        VoiceState.ItemAnswer(said, guess.words, guess.sure?.let { priced(it) }, guess.sure?.let { shop.packs(it.id).first() }.orEmpty(), guess.options, stock)

    /** Items whose names could be one of [words]. Never loads the whole shelf. */
    private suspend fun lookUp(words: List<String>): List<Product> {
        val found = linkedMapOf<Long, Product>()
        for (word in words) for (round in searchRounds(word)) {
            val hits = withAny(round)
            val close = withContext(Dispatchers.Default) { hits.filter { mightBe(word, it) } }
            close.forEach { found[it.id] = it }
            if (close.isNotEmpty()) break
        }
        return found.values.toList()
    }

    /** Items with any of [texts] in their names, in one pass over the shelf: a round can hold two dozen spellings. */
    private suspend fun withAny(texts: List<String>): List<Product> = shop.db.products().list(
        SimpleSQLiteQuery(
            "SELECT * FROM product WHERE archived = 0 AND (${texts.joinToString(" OR ") { "instr(searchKey, ?) > 0" }}) ORDER BY nameEn COLLATE NOCASE, id LIMIT 1000",
            texts.toTypedArray(),
        ),
    )

    /** For the item chooser: what was typed, in any script. */
    suspend fun search(text: String): List<Product> = shop.find(text, 30).ifEmpty { lookUp(text.trim().split(' ').filter { it.length > 1 }).take(30) }

    /** [onDone] gets a way to take the change back, or null when there is none. */
    fun save(draft: Draft, onDone: (undo: (() -> Unit)?) -> Unit, onFail: () -> Unit) {
        // A second tap reaches the saved card while it fades out.
        if (saving || (_state.value as? VoiceState.Card)?.draft != draft) return
        saving = true
        scope.launch {
            try {
                val (after, undo) = write(draft)
                _state.value = after
                onDone(undo?.let { take -> { scope.launch { try { take(); _state.compareAndSet(after, VoiceState.Ready) } catch (e: CancellationException) { throw e } catch (_: Exception) { onFail() } } } })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onFail()
            } finally {
                saving = false
            }
        }
    }

    internal suspend fun write(d: Draft): Pair<VoiceState, (suspend () -> Unit)?> {
        check(d.missing == null) { "Not complete" }
        suspend fun personId() = d.person!!.let { if (it.id == 0L) shop.saveParty(it) else it.id }
        return when (d.kind) {
            DraftKind.SALE -> {
                val onCredit = d.mode == PayMode.CREDIT
                val sale = shop.sell(d.item!!.id, d.amount!!.qtyMilli, d.mode, if (onCredit) personId() else null, d.paise)
                VoiceState.Ready to { shop.undoSale(sale) }
            }
            DraftKind.PERSON -> {
                val back = d.back!!
                val type = when (d.person!!.kind) {
                    PartyKind.CUSTOMER -> if (back) EntryType.PAYMENT else EntryType.CREDIT
                    PartyKind.SUPPLIER -> if (back) EntryType.PAID else EntryType.BILL
                }
                val entry = shop.addEntry(personId(), type, d.paise!!, if (back) d.mode else null, d.note)
                VoiceState.Ready to { shop.deleteEntry(entry) }
            }
            DraftKind.STOCK_IN -> {
                val item = d.item!!
                val (batch, undo) = shop.addWithUndo(item.id, d.amount!!.qtyMilli, d.paise?.takeIf { it > 0 }?.let { unitCost(it, d.amount.qtyMilli) }, null)
                (if (item.trackExpiry) VoiceState.Stocked(item, batch) else VoiceState.Ready) to undo
            }
            DraftKind.EXPENSE -> {
                val id = shop.addMoney(MoneyType.EXPENSE, d.paise!!, d.mode, expenseCategory(d.note), d.note)
                VoiceState.Ready to { shop.deleteMoney(id) }
            }
            DraftKind.ASKED -> {
                shop.addAsk(d.note)
                // Asked before: removing the line would lose the earlier customers too, so there is no undo.
                val row = shop.asks().first().firstOrNull { it.text == d.note.trim() && it.count == 1 }
                VoiceState.Ready to row?.let { r -> { shop.deleteAsk(r.id) } }
            }
        }
    }
}
