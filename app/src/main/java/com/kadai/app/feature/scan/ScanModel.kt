package com.kadai.app.feature.scan

import android.database.SQLException
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kadai.app.data.Found
import com.kadai.app.data.Shop
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One barcode in one frame. [shaky] kinds are sometimes misread, so they need two frames in a row. */
data class Glimpse(val raw: String, val square: Boolean, val shaky: Boolean)

enum class ScanStep { CAMERA, TYPE, UNKNOWN, LIST }

data class ScanState(
    val step: ScanStep = ScanStep.CAMERA,
    val many: Boolean = false,
    val typed: String = "",
    /** The typed number breaks the barcode's own check, so a digit is wrong. */
    val typedWrong: Boolean = false,
    val unknown: ScannedCode? = null,
    val seen: List<Seen> = emptyList(),
)

sealed interface ScanEvent {
    data class Open(val found: Found, val expiryDay: Long?) : ScanEvent
    data object Read : ScanEvent
    data object Failed : ScanEvent
}

class ScanModel(private val shop: Shop, private val saved: SavedStateHandle = SavedStateHandle(), private val clock: () -> Long = SystemClock::elapsedRealtime) : ViewModel() {
    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state
    private val _events = Channel<ScanEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var last = emptySet<String>()
    private var job: Job? = null
    private var finished = false
    private var skip: String? = null
    private var skipUntil = 0L

    init {
        // Android may have closed the app behind the camera while a new item was being photographed.
        val codes = saved.get<ArrayList<ScannedCode>>("codes").orEmpty()
        val times = saved.get<IntArray>("times")
        if (codes.isNotEmpty() && times != null) work {
            val seen = codes.mapIndexed { i, code -> Seen(code, find(code), times[i], 0) }
            _state.update { it.copy(step = ScanStep.LIST, many = true, seen = seen) }
        }
    }

    private fun keep(seen: List<Seen>) {
        _state.update { it.copy(seen = seen) }
        saved["codes"] = ArrayList(seen.map { it.code })
        saved["times"] = seen.map { it.times }.toIntArray()
    }

    /** Barcodes in the newest frame, nearest to the middle first. */
    fun saw(codes: List<Glimpse>) {
        val before = last
        last = codes.mapTo(HashSet()) { it.raw }
        if (finished || state.value.step != ScanStep.CAMERA || job?.isActive == true) return
        val sure = codes.filter { !it.shaky || it.raw in before }.mapNotNull { readCode(it.raw, it.square) }.distinctBy { it.code }
        if (sure.isNotEmpty()) work { if (state.value.many) sure.forEach { add(it) } else openFirst(sure) }
    }

    private suspend fun openFirst(codes: List<ScannedCode>) {
        for (code in codes) find(code)?.let { return open(it, code) }
        // A pack often has a second barcode for the factory. The item's own number has a check digit.
        val code = codes.firstOrNull { checkDigitRight(it.code) } ?: codes.first()
        if (code.code == skip && clock() < skipUntil) return
        _events.trySend(ScanEvent.Read)
        _state.update { it.copy(step = ScanStep.UNKNOWN, unknown = code) }
    }

    private fun open(found: Found, code: ScannedCode) {
        finished = true
        _events.trySend(ScanEvent.Read)
        _events.trySend(ScanEvent.Open(found, code.expiryDay))
    }

    private suspend fun add(code: ScannedCode) {
        val known = state.value.seen.firstOrNull { it.code.code == code.code }
        val found = if (known != null) known.found else find(code)
        val old = state.value.seen
        val new = old.see(code, found, clock())
        if (new.size != old.size || new.sumOf { it.times } != old.sumOf { it.times }) _events.trySend(ScanEvent.Read)
        keep(new)
    }

    private suspend fun find(code: ScannedCode): Found? = code.spellings.firstNotNullOfOrNull { shop.findBarcode(it) }

    fun type(text: String) = _state.update { it.copy(typed = text, typedWrong = false) }

    fun findTyped() = work {
        val text = state.value.typed
        val code = readCode(text) ?: return@work
        val found = find(code)
        when {
            found == null && text.length in 12..14 && !checkDigitRight(text) -> _state.update { it.copy(typedWrong = true) }
            state.value.many -> { add(code); _state.update { it.copy(step = ScanStep.CAMERA, typed = "") } }
            found != null -> open(found, code)
            else -> _state.update { it.copy(step = ScanStep.UNKNOWN, unknown = code) }
        }
    }

    fun setMany(many: Boolean) = _state.update { it.copy(many = many) }

    fun show(step: ScanStep) {
        if (step == ScanStep.CAMERA) { skip = state.value.unknown?.code; skipUntil = clock() + 2000 }
        _state.update { it.copy(step = step, typed = "", typedWrong = false, unknown = null) }
    }

    /** After coming back from adding or changing an item. */
    fun refresh() {
        if (state.value.seen.isEmpty()) return
        work {
            keep(state.value.seen.map { it.copy(found = find(it.code)) })
        }
    }

    private fun work(block: suspend () -> Unit) {
        val previous = job
        job = viewModelScope.launch {
            previous?.join()
            try { block() } catch (_: SQLException) { _events.trySend(ScanEvent.Failed) }
        }
    }
}
