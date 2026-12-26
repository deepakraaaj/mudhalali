package com.kadai.app.feature.voice

import com.kadai.app.data.Pack
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.feature.shelf.Sale
import com.kadai.app.feature.shelf.loosePrice

enum class DraftKind { SALE, PERSON, STOCK_IN, EXPENSE, ASKED }

/** The parts of a card that can be corrected by tapping. */
enum class Part { PERSON, ITEM, AMOUNT, BACK, MONEY, NOTE }

/** What will be saved when the owner confirms. Nothing is written before that. */
data class Draft(
    val kind: DraftKind,
    /** The words as the phone heard them. */
    val said: String,
    /** Id 0 means a new person, saved together with the entry. */
    val person: Party? = null,
    val personOptions: List<Party> = emptyList(),
    val personWords: String = "",
    val partyKind: PartyKind = PartyKind.CUSTOMER,
    val item: Product? = null,
    val itemOptions: List<Product> = emptyList(),
    val itemWords: String = "",
    val packs: List<Pack> = emptyList(),
    /** Kept so that choosing another item reads the same words again. */
    val count: Spoken? = null,
    val weight: Spoken? = null,
    val saidPaise: Long? = null,
    val amount: Amount? = null,
    /** Said or typed money. For a sale null means the shelf price; for stock it is the whole buying cost. */
    val typedPaise: Long? = null,
    val mode: PayMode = PayMode.CASH,
    /** See [Heard.PersonMoney.back]. */
    val back: Boolean? = null,
    val note: String = "",
    /** A running offer like "4 for ₹7" on loose pieces of [item]. */
    val bundle: Sale? = null,
) {
    val paise: Long? get() = typedPaise ?: if (kind == DraftKind.SALE && item != null && amount != null) shelfPrice(item, amount) else null

    private fun shelfPrice(item: Product, amount: Amount) =
        if (bundle != null && amount.pack?.pricePaise == null) loosePrice(amount.qtyMilli, item.pricePaise, bundle) else priceFor(item, amount)

    /** The first thing still to be asked, or null when the card can be saved. */
    val missing: Part?
        get() = when (kind) {
            DraftKind.SALE -> when {
                mode == PayMode.CREDIT && person == null -> Part.PERSON
                item == null -> Part.ITEM
                amount == null -> Part.AMOUNT
                (paise ?: 0) <= 0 -> Part.MONEY
                else -> null
            }
            DraftKind.PERSON -> if (person == null) Part.PERSON else if ((paise ?: 0) <= 0) Part.MONEY else if (back == null) Part.BACK else null
            DraftKind.STOCK_IN -> if (item == null) Part.ITEM else if (amount == null) Part.AMOUNT else null
            DraftKind.EXPENSE -> if ((paise ?: 0) <= 0) Part.MONEY else null
            DraftKind.ASKED -> if (note.isBlank()) Part.NOTE else null
        }

    /** What the person's balance becomes, or null when this card does not change one. */
    val balanceAfter: Long?
        get() {
            val now = person?.balancePaise ?: return null
            val money = paise ?: return null
            return when {
                kind == DraftKind.SALE && mode == PayMode.CREDIT || kind == DraftKind.PERSON && back == false -> now + money
                kind == DraftKind.PERSON && back == true -> now - money
                else -> null
            }
        }

    val overLimit get() = person?.limitPaise?.let { limit -> person.kind == PartyKind.CUSTOMER && (balanceAfter ?: 0) > limit && balanceAfter!! > person.balancePaise } == true

    fun withItem(product: Product, itsPacks: List<Pack>): Draft {
        val selling = kind == DraftKind.SALE
        val amount = amountOf(product, itsPacks, count, weight, saidPaise, selling)
        return copy(item = product, packs = itsPacks, amount = amount, typedPaise = if (selling) saidTotal(product, amount, saidPaise) else saidPaise)
    }

    fun withPerson(party: Party): Draft = copy(person = party, partyKind = party.kind)
    fun withNewPerson(name: String): Draft = withPerson(Party(kind = partyKind, name = name))

    /** A corrected quantity goes back to the shelf price, because the money said was for another quantity. */
    fun withAmount(amount: Amount): Draft =
        copy(amount = amount, typedPaise = if (kind == DraftKind.SALE && item != null && priceFor(item, amount) != null) null else typedPaise)
}

/** The card for what was heard, or null when it was a question or not clear. Call [Draft.withItem] next when the item is sure. */
fun draftOf(heard: Heard, said: String): Draft? = when (heard) {
    is Heard.Sale -> Draft(
        DraftKind.SALE, said, person = heard.person?.sure, personOptions = heard.person?.options.orEmpty(), personWords = heard.person?.words.orEmpty(),
        itemOptions = heard.item.options, itemWords = heard.item.words, count = heard.count, weight = heard.weight, saidPaise = heard.paise,
        typedPaise = heard.paise, mode = heard.mode,
    )
    is Heard.PersonMoney -> Draft(
        DraftKind.PERSON, said, person = heard.person?.sure, personOptions = heard.person?.options.orEmpty(), personWords = heard.person?.words.orEmpty(),
        partyKind = heard.kind, typedPaise = heard.paise, back = heard.back, mode = heard.mode, note = heard.note,
    )
    is Heard.StockIn -> Draft(
        DraftKind.STOCK_IN, said, itemOptions = heard.item.options, itemWords = heard.item.words, count = heard.count, weight = heard.weight,
        saidPaise = heard.costPaise, typedPaise = heard.costPaise,
    )
    is Heard.Expense -> Draft(DraftKind.EXPENSE, said, typedPaise = heard.paise, mode = heard.mode, note = heard.note)
    is Heard.Asked -> Draft(DraftKind.ASKED, said, note = heard.text)
    else -> null
}
