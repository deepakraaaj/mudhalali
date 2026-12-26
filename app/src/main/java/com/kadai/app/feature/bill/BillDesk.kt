package com.kadai.app.feature.bill

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.room.withTransaction
import com.kadai.app.KadaiApp
import com.kadai.app.data.BillLine
import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.Shop
import com.kadai.app.domain.ONE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** How the owner settled the bill. [paid] null means it is still owed. */
data class Settle(val supplierId: Long?, val supplierName: String, val totalPaise: Long, val dueDay: Long?, val paid: PayMode?)

/** A batch that came in without an expiry date. */
data class NeedsDate(val batchId: Long, val product: Product)

/**
 * Bills being read or not finished yet. Lives as long as the app, so the owner can walk away from the
 * screen while a bill is read. Each unfinished bill is a JSON file beside its photos in [folder].
 */
class BillDesk(
    private val shop: Shop, val folder: File, private val memory: SharedPreferences, private val scope: CoroutineScope,
    private val ownName: () -> String, private val words: suspend (File) -> List<TextBox>,
) {
    private val list = MutableStateFlow<List<Draft>?>(null)
    /** Null until the files have been read. Newest first. */
    val drafts: StateFlow<List<Draft>?> = list
    private val reading = Mutex()
    private val saving = Mutex()
    @OptIn(ExperimentalCoroutinesApi::class) private val disk = Dispatchers.IO.limitedParallelism(1)

    init {
        scope.launch {
            val found = withContext(disk) {
                folder.mkdirs()
                folder.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
                    try { draftOf(f.readText()) } catch (e: Exception) { Log.w("Kadai", "Unfinished bill ${f.name} is damaged", e); null }
                }
            }
            list.update { now -> (now.orEmpty() + found).sortedByDescending { it.id } }
            found.filter { it.state == DraftState.READING }.forEach { read(it.id) }
        }
    }

    fun draft(id: Long): Draft? = list.value?.firstOrNull { it.id == id }

    fun start(pages: List<File>): Long {
        val draft = Draft(newId(), if (pages.isEmpty()) DraftState.READY else DraftState.READING, pages.map { it.path }, lines = if (pages.isEmpty()) listOf(blankLine(0)) else emptyList())
        put(draft)
        if (pages.isNotEmpty()) scope.launch { read(draft.id) }
        return draft.id
    }

    fun newId(): Long = maxOf(System.currentTimeMillis(), (list.value?.maxOfOrNull { it.id } ?: 0) + 1)

    fun change(id: Long, how: (Draft) -> Draft) { draft(id)?.let { put(how(it)) } }

    private fun put(draft: Draft) {
        list.update { all -> (all.orEmpty().filterNot { it.id == draft.id } + draft).sortedByDescending { it.id } }
        scope.launch(disk) {
            val file = File(folder, "${draft.id}.json")
            val fresh = File(folder, "${draft.id}.tmp")
            try {
                fresh.writeText(draft.toJson())
                if (!fresh.renameTo(file)) throw IOException("Could not replace $file")
            } catch (e: IOException) {
                Log.w("Kadai", "Could not keep the unfinished bill", e)
            }
        }
    }

    fun discard(id: Long) {
        val pages = draft(id)?.pages.orEmpty()
        forget(id)
        scope.launch(disk) { pages.forEach { File(it).delete() } }
    }

    private fun forget(id: Long) {
        list.update { all -> all?.filterNot { it.id == id } }
        scope.launch(disk) { File(folder, "$id.json").delete() }
    }

    // ---- Reading ----

    private suspend fun read(id: Long) = reading.withLock {
        val draft = draft(id) ?: return@withLock
        val done = try {
            val pages = draft.pages.map { words(File(it)) }
            val bill = withContext(Dispatchers.Default) { readBill(pages, ownName()) }
            if (bill.lines.isEmpty()) draft.copy(state = DraftState.UNREADABLE) else match(draft, bill)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Kadai", "Bill could not be read", e)
            draft.copy(state = DraftState.UNREADABLE)
        } catch (e: OutOfMemoryError) {
            Log.w("Kadai", "Not enough memory to read the bill", e)
            draft.copy(state = DraftState.UNREADABLE)
        }
        // It may have been thrown away meanwhile.
        change(id) { done }
    }

    private suspend fun match(draft: Draft, bill: ReadBill): Draft {
        val supplier = findSupplier(bill.supplier)
        val products = shop.find("", Int.MAX_VALUE)
        val alive = products.mapTo(HashSet()) { it.id }
        return withContext(Dispatchers.Default) {
            val shelf = ShelfWords(products.map { Known(it.id, "${it.nameEn} ${it.sizeLabel}", it.mrpPaise) })
            val lines = bill.lines.mapIndexed { i, l ->
                val told = supplier?.let { memory.getLong(wordKey(it.id, l.name), 0) }?.takeIf { it in alive }
                val found = if (told != null) emptyList() else shelf.find(l.name, l.mrpPaise)
                val line = DraftLine(i, l, found.map { it.id }, told ?: found.certain())
                if (line.productId == null && found.isEmpty()) line.itemIsNew() else line
            }
            // Bills are never dated ahead, and a date long ago is a misread year.
            val day = bill.day?.takeIf { it in shop.today() - 200..shop.today() }
            draft.copy(
                state = DraftState.READY, supplierName = bill.supplier.orEmpty(), supplierId = supplier?.id, billNo = bill.billNo.orEmpty(), day = day,
                totalPaise = bill.totalPaise, taxPaise = bill.taxPaise, discountPaise = bill.discountPaise, lines = lines,
            )
        }
    }

    private suspend fun findSupplier(printed: String?): Party? {
        if (printed.isNullOrBlank()) return null
        val all = shop.people(PartyKind.SUPPLIER).first()
        val told = memory.getLong(supplierKey(printed), 0)
        return all.firstOrNull { it.id == told } ?: all.filter { sameSupplier(printed, it.name) }.singleOrNull()
    }

    private fun wordKey(supplierId: Long, name: String) = "item|$supplierId|${Wording(name).key}"
    private fun supplierKey(printed: String) = "supplier|${Wording(printed).key}"

    // ---- Saving ----

    suspend fun alreadySaved(supplierId: Long, billNo: String): Boolean {
        fun bare(t: String) = t.uppercase().filter { it.isLetterOrDigit() }.trimStart('0')
        return bare(billNo).isNotEmpty() && shop.db.extra().watchBills(supplierId).first().any { bare(it.billNo) == bare(billNo) }
    }

    /** The bill saved last, so it can be taken back. */
    @Volatile var lastBill: Long? = null
        private set

    /** Puts the bill in, all or nothing. Null when it is not there any more: a second tap, or already saved. */
    suspend fun save(id: Long, settle: Settle): List<NeedsDate>? = saving.withLock {
        val draft = draft(id) ?: return@withLock null
        val learned = mutableMapOf<String, Long>()
        val need = shop.db.withTransaction {
            val supplierId = settle.supplierId ?: shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = settle.supplierName))
            val created = HashMap<Pair<String, String>, Long>()
            val prices = mutableListOf<Pair<Long, Long>>()
            val lines = draft.goods.map { line ->
                val item = line.productId?.let { stocked(it) }
                val units = requireNotNull(line.units(item)) { "Quantity is not known" }
                val pack = line.newPack?.let { Pack(0, 0, it, line.holdsMilli!!) }
                val productId = if (item != null) {
                    if (pack != null) stocked(item.product.id)!!.packs.let { now -> if (now.none { it.kind == pack.kind && it.holdsMilli == pack.holdsMilli }) shop.saveProduct(item.product, now + pack) }
                    item.product.id
                } else {
                    val new = requireNotNull(line.fresh) { "Item is not known" }
                    created.getOrPut(new.nameEn.ifBlank { new.nameTa }.lowercase() to new.sizeLabel) { shop.saveProduct(new.product(line), listOfNotNull(pack)) }
                }
                if (line.read.name.isNotBlank()) learned[wordKey(supplierId, line.read.name)] = productId
                line.newPricePaise?.let { prices += productId to it }
                BillLine(productId, units, draft.costOf(line, item), null)
            }.filter { it.qtyMilli > 0 }
            val billId = shop.saveBill(
                supplierId, lines, settle.totalPaise, draft.billNo, draft.day ?: shop.today(), if (settle.paid == null) settle.dueDay else null, draft.pages.firstOrNull(), settle.paid,
            )
            lastBill = billId
            for ((product, price) in prices) shop.setPrice(product, price)
            if (draft.supplierName.isNotBlank()) learned[supplierKey(draft.supplierName)] = supplierId
            lines.map { it.productId }.distinct().flatMap { pid ->
                val product = shop.product(pid).first()!!
                if (!product.trackExpiry) emptyList() else shop.batches(pid).first().filter { it.billId == billId && it.expiryDay == null }.map { NeedsDate(it.id, product) }
            }
        }
        memory.edit { learned.forEach { (key, value) -> putLong(key, value) } }
        forget(id)
        need
    }

    suspend fun stocked(id: Long): Stocked? = shop.product(id).first()?.takeIf { !it.archived }?.let { Stocked(it, shop.packs(id).first()) }

    private fun NewItem.product(line: DraftLine) = Product(
        nameEn = nameEn.ifBlank { nameTa }, nameTa = nameTa, sizeLabel = sizeLabel, unit = unit, shape = shape, color = packColor(nameEn.ifBlank { nameTa }),
        pricePaise = pricePaise, mrpPaise = line.read.mrpPaise?.takeIf { line.holds(null) == ONE },
    )

    companion object {
        @Volatile private var desk: BillDesk? = null

        fun of(app: KadaiApp): BillDesk = desk ?: BillDesk(
            app.shop, File(app.filesDir, "bill"), app.getSharedPreferences("bill_words", 0), app.scope, { app.prefs.shopName }, ::readWords,
        ).also { desk = it }
    }
}

private val packColors = listOf(0x6A4C93, 0x8A6D3B, 0xC48A12, 0x2F6F5E, 0xC98A1B, 0x7A2E1D, 0x355C8A, 0x8C5A14, 0x9A3B45, 0x4B6B3A)

fun packColor(name: String): Int = packColors[Math.floorMod(name.lowercase().hashCode(), packColors.size)]
