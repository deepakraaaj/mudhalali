package com.kadai.app.ui

import android.net.Uri

/** Every screen's address. Features open each other only through these. */
object Go {
    // Shelf
    const val SHELF = "shelf"
    const val PRODUCT = "product/{id}?pack={pack}"
    /** [packId] when a box barcode was scanned, so the sale starts at one box. */
    fun product(id: Long, packId: Long? = null) = "product/$id?pack=${packId ?: 0}"
    const val EDIT = "edit?id={id}&barcode={barcode}&name={name}&stock={stock}"
    fun edit(id: Long = 0, barcode: String = "", name: String = "") = "edit?id=$id&barcode=${Uri.encode(barcode)}&name=${Uri.encode(name)}"
    /** Straight to "How many came in?". */
    fun addStock(id: Long) = "edit?id=$id&stock=true"
    /** Looks for a photo of one item on Google and keeps the one chosen. */
    const val FIND_PHOTO = "findPhoto/{id}"
    fun findPhoto(id: Long) = "findPhoto/$id"
    const val COUNT = "count?ids={ids}"
    /** How many there are of [items], one by one, or of the few most worth counting. */
    fun count(items: List<Long> = emptyList()) = "count?ids=${items.joinToString(",")}"
    /** The shop's own items in one group. */
    const val GROUP = "group/{name}"
    fun group(name: String) = "group/$name"
    /** Where stock and new items come in. */
    const val ADD = "add?search={search}"
    fun add(search: String = "") = "add?search=${Uri.encode(search)}"
    const val ASKS = "asks"

    // Camera
    const val SCAN = "scan"
    const val BILL = "bill"
    /** Reads the printed date for one batch. */
    const val EXPIRY = "expiry/{batch}"
    fun expiry(batchId: Long) = "expiry/$batchId"

    // Money
    const val CREDIT = "credit"
    const val SUPPLIERS = "suppliers"
    const val PARTY = "party/{id}"
    fun party(id: Long) = "party/$id"
    const val EDIT_PARTY = "editParty?id={id}&kind={kind}"
    fun editParty(kind: String, id: Long = 0) = "editParty?id=$id&kind=$kind"
    const val MONEY = "money"
    const val CLOSE_DAY = "closeDay"

    // Today
    const val TODAY = "today"
    const val VOICE = "voice"
    const val OFFER = "offer/{id}"
    fun offer(productId: Long) = "offer/$productId"
    const val SALESMAN = "salesman/{id}"
    fun salesman(partyId: Long) = "salesman/$partyId"
    const val FESTIVALS = "festivals"

    // Setup
    const val WELCOME = "welcome"
    /** The ready list of Tamil Nadu items to tap. */
    const val PICK = "pick?aisle={aisle}&search={search}"
    fun pick(aisle: String = "", search: String = "") = "pick?aisle=$aisle&search=${Uri.encode(search)}"
    const val SETTINGS = "settings"
}
