package com.kadai.app.feature.voice

import android.os.Bundle
import com.kadai.app.data.PackKind
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.Shop
import kotlinx.coroutines.flow.first

/*
 * An open card, kept when Android closes the app. People and items are kept by id and read again, so the card
 * comes back with the balance and price of now.
 */

internal fun Draft.toBundle() = Bundle().apply {
    fun put(key: String, n: Long?) { if (n != null) putLong(key, n) }
    fun put(key: String, s: Spoken?) { if (s != null) putStringArray(key, arrayOf(s.milli.toString(), s.weight?.name, s.pack?.name)) }
    putString("kind", kind.name); putString("said", said); putString("note", note); putString("mode", mode.name)
    put("person", person?.id); putString("newPerson", person?.name); putString("partyKind", partyKind.name)
    putString("personWords", personWords); putLongArray("personOptions", personOptions.map { it.id }.toLongArray())
    put("item", item?.id); putString("itemWords", itemWords); putLongArray("itemOptions", itemOptions.map { it.id }.toLongArray())
    put("count", count); put("weight", weight); put("saidPaise", saidPaise); put("typedPaise", typedPaise)
    put("amount", amount?.countMilli); put("amountPack", amount?.pack?.id)
    back?.let { putBoolean("back", it) }
}

/** The card kept in [b]. What was removed from the shop meanwhile is asked again. */
internal suspend fun Shop.draftFrom(b: Bundle, priced: suspend (Product) -> Product): Draft {
    fun long(key: String) = if (b.containsKey(key)) b.getLong(key) else null
    fun text(key: String) = b.getString(key).orEmpty()
    fun spoken(key: String) = b.getStringArray(key)?.let { (n, weight, pack) -> Spoken(n!!.toLong(), weight?.let(SellUnit::valueOf), pack?.let(PackKind::valueOf)) }
    suspend fun person(id: Long) = party(id).first()?.takeIf { !it.archived }
    suspend fun item(id: Long) = product(id).first()?.takeIf { !it.archived }

    val partyKind = PartyKind.valueOf(text("partyKind"))
    val item = long("item")?.let { item(it) }
    val packs = item?.let { packs(it.id).first() }.orEmpty()
    val pack = long("amountPack")?.let { id -> packs.firstOrNull { it.id == id } }
    return Draft(
        DraftKind.valueOf(text("kind")), text("said"),
        person = long("person")?.let { if (it == 0L) Party(kind = partyKind, name = text("newPerson")) else person(it) },
        personOptions = b.getLongArray("personOptions")!!.toList().mapNotNull { person(it) }, personWords = text("personWords"), partyKind = partyKind,
        item = item?.let { priced(it) }, itemOptions = b.getLongArray("itemOptions")!!.toList().mapNotNull { item(it) }, itemWords = text("itemWords"), packs = packs,
        count = spoken("count"), weight = spoken("weight"), saidPaise = long("saidPaise"),
        amount = long("amount")?.takeIf { item != null && (pack != null || !b.containsKey("amountPack")) }?.let { Amount(it, pack) },
        typedPaise = long("typedPaise"), mode = PayMode.valueOf(text("mode")), back = if (b.containsKey("back")) b.getBoolean("back") else null, note = text("note"),
    )
}
